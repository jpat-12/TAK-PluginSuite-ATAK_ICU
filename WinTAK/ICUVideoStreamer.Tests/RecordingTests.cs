// Recording must never end the stream. Checked with FFmpeg 8.1.1: "-c copy" to MP4 fails for
// raw camera video (YUYV, NV12, BMP) and takes the stream down with it.
using System;
using System.Diagnostics;
using System.IO;
using ICUVideoStreamer.Models;
using ICUVideoStreamer.Services;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class RecordingTests
    {
        private static AppSettings Settings(string protocol = "RTMP", string codec = "H264") => new AppSettings
        {
            StreamProtocol = protocol, StreamUrl = protocol.ToLowerInvariant() + "://192.0.2.10:5004/live",
            StreamKey = "", VideoCodec = codec, EnableRecording = true, RecordingPath = Path.GetTempPath()
        };

        private static string Command(AppSettings s, string klvPipe = null) =>
            FfmpegArguments.Build(s, VideoSource.ForCamera("Cam A"), klvPipe, new DateTime(2026, 1, 2, 3, 4, 5));

        private static string RecordingPart(string cmd) => cmd.Substring(cmd.IndexOf("-map 0:v:0", StringComparison.Ordinal));

        [Theory]
        [InlineData("RTMP", null)]
        [InlineData("SRT", "klvpipe")]
        [InlineData("UDP", "klvpipe")]
        public void Recording_IsEncoded_NotCopied(string protocol, string klvPipe)
        {
            string rec = RecordingPart(Command(Settings(protocol, "AV1"), klvPipe));
            Assert.StartsWith("-map 0:v:0 -vcodec libx264", rec);
            Assert.DoesNotContain("copy", rec);
            Assert.DoesNotContain("-map 1", rec); // no KLV in the file
            Assert.Contains("20260102_030405.mp4", rec);
        }

        [Fact]
        public void RecordingOff_WritesNoFile()
        {
            var s = Settings();
            s.EnableRecording = false;
            Assert.DoesNotContain(".mp4", Command(s));
        }

        [Fact]
        public void G711Sound_IsRecordedAsAac()
        {
            var s = Settings();
            s.AudioDevice = "Mic";
            s.AudioCodec = "G711";
            Assert.Contains("-acodec aac", RecordingPart(Command(s)));
        }

        [Fact]
        public void MissingRecordingFolder_IsRefusedWithAReason()
        {
            var s = Settings();
            Assert.Null(s.Validate());
            s.RecordingPath = Path.Combine(Path.GetTempPath(), "no-such-folder-icu");
            Assert.Contains("doesn't exist", s.Validate());
            s.RecordingPath = "";
            Assert.Contains("isn't set", s.Validate());
        }

        // Runs the real command with made-up raw video in place of the camera, when
        // ICU_TEST_FFMPEG names an ffmpeg.exe. Does nothing otherwise.
        [Theory]
        [InlineData("yuyv422")]
        [InlineData("nv12")]
        [InlineData("bgr24")]
        public void RawVideo_StreamsAndRecords(string pixelFormat)
        {
            string ffmpeg = Environment.GetEnvironmentVariable("ICU_TEST_FFMPEG");
            if (string.IsNullOrEmpty(ffmpeg)) return;

            string dir = Directory.CreateDirectory(Path.Combine(Path.GetTempPath(), "icu-rec-" + Guid.NewGuid())).FullName;
            try
            {
                var s = Settings();
                s.RecordingPath = dir;
                string stream = Path.Combine(dir, "stream.flv");
                string cmd = Command(s)
                    .Replace("-f dshow -i \"video=Cam A\"",
                             "-f lavfi -i testsrc2=s=640x480:r=30:d=1,format=" + pixelFormat)
                    .Replace("rtmp://192.0.2.10:5004/live", stream);
                var p = Process.Start(new ProcessStartInfo(ffmpeg, "-nostdin " + cmd) { UseShellExecute = false, RedirectStandardError = true });
                string err = p.StandardError.ReadToEnd();
                p.WaitForExit();
                Assert.True(p.ExitCode == 0, err);
                foreach (string f in new[] { stream, Path.Combine(dir, "20260102_030405.mp4") })
                {
                    var i = Process.Start(new ProcessStartInfo(ffmpeg, "-hide_banner -i \"" + f + "\"") { UseShellExecute = false, RedirectStandardError = true });
                    string info = i.StandardError.ReadToEnd();
                    i.WaitForExit();
                    Assert.Contains("h264", info);
                    Assert.Contains("yuv420p", info); // what phones can decode
                }
            }
            finally { Directory.Delete(dir, true); }
        }
    }
}
