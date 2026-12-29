using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text.RegularExpressions;
using ICUVideoStreamer.Models;

namespace ICUVideoStreamer.Services
{
    /// <summary>Builds FFmpeg's command line. No process and no WPF, so the tests cover it.</summary>
    public static class FfmpegArguments
    {
        /// <summary>The FFmpeg command line that streams <paramref name="source"/>. The source
        /// comes from the caller, never from the settings, so it is the one the panel shows.</summary>
        public static string Build(AppSettings settings, VideoSource source, string klvPipeName, DateTime now)
        {
            var parts = new List<string>();
            // RTMPS/RTSPS when "Use TLS" is on — FullStreamUrl carries the matching scheme.
            string proto = settings.EffectiveProtocol;

            // KLV requires an MPEG-TS container, so it can only ride SRT / UDP
            // (-f mpegts carries the data PID natively). Direct RTSP publish can
            // NOT carry KLV from FFmpeg: its RTP muxer has no KLV payloader
            // ("Unsupported codec klv"), and -f rtp_mpegts doesn't speak rtsp://
            // at all ("Protocol not found") — both verified against ffmpeg 8.1.1.
            //
            // The working KLV path (verified against MediaMTX v1.19): publish SRT,
            // and MediaMTX re-serves the stream over RTSP with the KLV as a proper
            // SMPTE336M RTP track that TAK clients (Gv2F player) understand.
            bool klvEnabled = klvPipeName != null &&
                              (proto == "SRT" || proto == "UDP");

            // Input 0: camera or screen
            if (source.IsScreen)
            {
                parts.Add("-f gdigrab -framerate 30 -i desktop");
            }
            else
            {
                string videoDevice = SanitizeArg(source.Camera);
                string audioDevice = SanitizeArg(settings.AudioDevice);
                string input = "video=" + videoDevice;
                if (!string.IsNullOrEmpty(audioDevice) && !settings.MuteAudio)
                    input += ":audio=" + audioDevice;
                parts.Add("-f dshow -i \"" + input + "\"");
            }

            // Input 1: KLV metadata pipe (MPEG-TS only).
            //
            // KlvService writes a minimal MPEG-TS stream to the pipe: PAT + PMT
            // declaring stream_type=0x06 with a 'KLVA' registration descriptor,
            // followed by PES-wrapped MISB ST 0601 KLV data.
            //
            // FFmpeg reads it as -f mpegts, recognises the KLVA registration
            // descriptor (see mpegts.c), sets codec_id = AV_CODEC_ID_SMPTE_KLV,
            // and the output mpegts muxer then relays it at stream_type 0x06
            // (STANAG 4609 / SMPTE 336M) in the destination TS.
            //
            // -use_wallclock_as_timestamps 1 gives the data stream wall-clock PTS
            // so the mpegts muxer can interleave it without PCR in the sub-stream.
            if (klvEnabled)
            {
                string pipePath = @"\\.\pipe\" + klvPipeName;
                // Don't probe: FFmpeg opens no output until it has read probesize bytes, and this
                // pipe carries about 300 bytes a second. 8192 held back the video for 31 s.
                // The PAT and PMT in every packet already say what the data is.
                parts.Add(string.Format(
                    "-use_wallclock_as_timestamps 1 -analyzeduration 0 -probesize 32 -f mpegts -i \"{0}\"",
                    pipePath));
            }

            // Video codec
            switch ((settings.VideoCodec ?? "H264").ToUpperInvariant())
            {
                case "H265":
                    parts.Add("-vcodec libx265 -preset ultrafast -tune zerolatency");
                    break;
                case "AV1":
                    parts.Add("-vcodec libaom-av1 -cpu-used 8 -row-mt 1");
                    break;
                default: // H264
                    parts.Add("-vcodec libx264 -preset ultrafast -tune zerolatency");
                    break;
            }

            // Resolution, framerate, bitrate
            string res = IsValidResolution(settings.Resolution) ? settings.Resolution : "1280x720";
            int fps = settings.FrameRate > 0 && settings.FrameRate <= 120 ? settings.FrameRate : 30;
            int bv  = settings.VideoBitrate > 0 && settings.VideoBitrate <= 100_000 ? settings.VideoBitrate : 2000;
            int maxrate = (int)(bv * 1.5);
            int bufsize = bv * 2;

            // yuv420p: otherwise x264 keeps the camera's or screen's own colour format (4:2:2 or
            // 4:4:4), which phones and TAK clients mostly can't decode.
            // -g: a full picture every 2 s. Viewers who join late see nothing until the next one, and
            // the encoder's own choice is 250 frames.
            string sizeRate = string.Format(
                "-vf scale={0} -pix_fmt yuv420p -r {1} -g {5} -b:v {2}k -maxrate {3}k -bufsize {4}k",
                res.Replace("x", ":"), fps, bv, maxrate, bufsize, fps * 2);
            parts.Add(sizeRate);

            // Audio — suppress if muted or no audio device is configured
            bool hasAudio = !string.IsNullOrWhiteSpace(settings.AudioDevice) || source.IsScreen;
            if (settings.MuteAudio || !hasAudio)
            {
                parts.Add("-an");
            }
            else
            {
                int ab = settings.AudioBitrate > 0 && settings.AudioBitrate <= 2000 ? settings.AudioBitrate : 128;
                switch ((settings.AudioCodec ?? "AAC").ToUpperInvariant())
                {
                    case "OPUS":
                        parts.Add(string.Format("-acodec libopus -b:a {0}k", ab));
                        break;
                    case "G711":
                        parts.Add(string.Format("-acodec pcm_mulaw -b:a {0}k", ab));
                        break;
                    default: // AAC
                        parts.Add(string.Format("-acodec aac -b:a {0}k", ab));
                        break;
                }
            }

            // Primary output — sanitize URL to prevent argument injection
            string streamUrl = SanitizeArg(settings.FullStreamUrl);

            // Verify the server certificate against the configured CA. FFmpeg applies these
            // TLS options to RTMPS; its RTSPS client ignores them (see AppSettings.TlsCaFile).
            string caFile = settings.TlsCaFile;
            if (caFile != null && proto == "RTMPS")
                parts.Add(string.Format("-tls_verify 1 -ca_file \"{0}\"", SanitizeArg(caFile)));

            switch (proto)
            {
                case "RTSP":
                case "RTSPS":
                    // Standard RTSP: per-codec RTP streams. FFmpeg cannot payload KLV
                    // over RTP (see klvEnabled above) — video/audio only on this path.
                    // Operators who need KLV should publish SRT to MediaMTX, which
                    // re-serves RTSP with an SMPTE336M KLV track for TAK clients.
                    // Force TCP transport — UDP fails through NAT/firewall.
                    parts.Add(string.Format("-f rtsp -rtsp_transport tcp \"{0}\"", streamUrl));
                    break;
                case "SRT":
                    if (klvEnabled) parts.Add("-map 0 -map 1:d -c:d copy");
                    parts.Add(string.Format("-f mpegts \"{0}\"", streamUrl));
                    break;
                case "UDP":
                    // The configured address (Validate() keeps it off TAK's SA/chat groups).
                    if (klvEnabled) parts.Add("-map 0 -map 1:d -c:d copy");
                    parts.Add(string.Format("-f mpegts \"{0}\"",
                        SanitizeArg((settings.StreamUrl ?? "").Trim())));
                    break;
                default: // RTMP / RTMPS
                    parts.Add(string.Format("-f flv \"{0}\"", streamUrl));
                    break;
            }

            // Optional recording: the picture and sound of input 0, never KLV. It is encoded on its
            // own. "-c copy" would copy the raw camera frames (YUYV, NV12, BMP), which MP4 can't
            // hold, and one output FFmpeg can't open ends the stream too. H.264 and AAC whatever
            // the stream uses, so the file plays anywhere (MP4 can't hold G.711 either).
            if (settings.EnableRecording && !string.IsNullOrEmpty(settings.RecordingPath))
            {
                string recPath = SanitizeArg(Path.Combine(settings.RecordingPath,
                    now.ToString("yyyyMMdd_HHmmss", CultureInfo.InvariantCulture) + ".mp4"));
                parts.Add("-map 0:v:0 -vcodec libx264 -preset ultrafast");
                parts.Add(sizeRate);
                parts.Add(settings.MuteAudio || !hasAudio ? "-an" : "-map 0:a? -acodec aac -b:a 128k");
                parts.Add(string.Format("-f mp4 \"{0}\"", recPath));
            }

            parts.Add("-stats -loglevel warning");
            return string.Join(" ", parts);
        }

        // Strips characters that can escape quoted FFmpeg arguments on Windows.
        private static string SanitizeArg(string s)
        {
            if (s == null) return "";
            return s.Replace("\"", "").Replace("\r", "").Replace("\n", "").Replace("\0", "");
        }

        private static bool IsValidResolution(string s) =>
            s != null && Regex.IsMatch(s, @"^\d{2,5}x\d{2,5}$");
    }
}
