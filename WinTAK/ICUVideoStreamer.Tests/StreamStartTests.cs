// The stream must start at once, and a viewer who joins late must see a picture soon.
using System;
using System.Diagnostics;
using System.IO;
using ICUVideoStreamer.Models;
using ICUVideoStreamer.Services;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class StreamStartTests
    {
        private static AppSettings Settings(string protocol) => new AppSettings
        {
            StreamProtocol = protocol, StreamUrl = protocol.ToLowerInvariant() + "://192.0.2.10:5004",
            StreamKey = "", FrameRate = 15, StreamUsername = "u", StreamPassword = "p"
        };

        private static string Command(AppSettings s, string pipe) =>
            FfmpegArguments.Build(s, VideoSource.ForCamera("Cam A"), pipe, new DateTime(2026, 1, 2, 3, 4, 5));

        [Fact]
        public void AFullPicture_ComesEveryTwoSeconds() =>
            Assert.Contains("-r 15 -g 30 ", Command(Settings("RTMP"), null));

        [Theory]
        [InlineData("RTMP", true)]
        [InlineData("UDP", false)] // sends no login
        public void PasswordWarning_OnlyWhereAPasswordIsSent(string protocol, bool warns) =>
            Assert.Equal(warns, Settings(protocol).CredentialsWithoutTls);

        // Runs FFmpeg with the real position data and a made-up live picture, when ICU_TEST_FFMPEG
        // names an ffmpeg.exe. With a larger probesize this took 31 s.
        [Fact]
        public void WithPositionData_VideoStartsWithinSeconds()
        {
            string ffmpeg = Environment.GetEnvironmentVariable("ICU_TEST_FFMPEG");
            if (string.IsNullOrEmpty(ffmpeg)) return;

            string file = Path.Combine(Path.GetTempPath(), "icu-start-" + Guid.NewGuid() + ".ts");
            using (var klv = new KlvService())
            {
                klv.UpdateLocation(41.25, -88.5, 200);
                klv.Start();
                string cmd = Command(Settings("UDP"), klv.PipeName)
                    .Replace("-f dshow -i \"video=Cam A\"", "-re -f lavfi -i testsrc2=s=640x480:r=30")
                    .Replace("udp://192.0.2.10:5004", file);
                Assert.Contains(file, cmd);
                var p = Process.Start(new ProcessStartInfo(ffmpeg, cmd)
                    { UseShellExecute = false, RedirectStandardError = true, RedirectStandardInput = true });
                p.ErrorDataReceived += (s, e) => { };
                p.BeginErrorReadLine();
                try
                {
                    var clock = Stopwatch.StartNew();
                    while (clock.Elapsed.TotalSeconds < 10 && !(File.Exists(file) && new FileInfo(file).Length > 100_000))
                        System.Threading.Thread.Sleep(100);
                    Assert.True(clock.Elapsed.TotalSeconds < 10, "no video after 10 s");
                    System.Threading.Thread.Sleep(2000);
                    p.StandardInput.Write("q");
                    p.StandardInput.Flush();
                    Assert.True(p.WaitForExit(5000));

                    var i = Process.Start(new ProcessStartInfo(ffmpeg, "-hide_banner -i \"" + file + "\"")
                        { UseShellExecute = false, RedirectStandardError = true });
                    string info = i.StandardError.ReadToEnd();
                    i.WaitForExit();
                    Assert.Contains("h264", info);
                    Assert.Contains("klv", info);
                }
                finally
                {
                    if (!p.HasExited) { p.Kill(); p.WaitForExit(); }
                    File.Delete(file);
                }
            }
        }
    }
}
