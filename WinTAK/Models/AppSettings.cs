using System;
using System.IO;
using System.Reflection;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Security.Cryptography;
using System.Text;
using ICUVideoStreamer.Services;

namespace ICUVideoStreamer.Models
{
    [DataContract]
    public class AppSettings
    {
        private static readonly string SettingsPath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
            "ICU-VideoStreamer", "settings.json");

        // Stream
        [DataMember] public string StreamProtocol { get; set; } = "RTMP";
        [DataMember] public string StreamUrl      { get; set; } = "rtmp://localhost/live";
        [DataMember] public string StreamKey      { get; set; } = "stream";
        [DataMember] public string StreamUsername { get; set; } = "";
        [DataMember] public bool   UseTls         { get; set; } = false;
        [DataMember] public string CertificatePath{ get; set; } = "";

        // Credentials — stored DPAPI-encrypted; runtime prop is NOT serialized
        [DataMember] public string StreamPasswordProtected { get; set; } = "";

        public string StreamPassword { get; set; } = "";

        // Video
        [DataMember] public string VideoDevice       { get; set; } = "";
        [DataMember] public string VideoCodec        { get; set; } = "H264";
        [DataMember] public int    VideoBitrate      { get; set; } = 2000;
        [DataMember] public string Resolution        { get; set; } = "1280x720";
        [DataMember] public int    FrameRate         { get; set; } = 30;
        [DataMember] public bool   EnableRecording   { get; set; } = false;
        [DataMember] public string RecordingPath     { get; set; } = "";
        [DataMember] public bool   EnableScreenShare { get; set; } = false;

        // Audio
        [DataMember] public string AudioDevice  { get; set; } = "";
        [DataMember] public string AudioCodec   { get; set; } = "AAC";
        [DataMember] public int    AudioBitrate { get; set; } = 128;
        [DataMember] public bool   MuteAudio    { get; set; } = false;

        // KLV / Sensor Metadata — matches MISB ST 0601 fields sent by TAK ICU
        [DataMember] public string SensorName { get; set; } = "WinTAK-ICU";
        [DataMember] public double SensorHFov { get; set; } = 60.0;  // Tag 16, degrees
        [DataMember] public double SensorVFov { get; set; } = 34.0;  // Tag 17, degrees

        // Identity — UID persisted so it's stable across restarts; callsign comes from WinTAK at runtime
        [DataMember] public string Uid { get; set; } = "";

        // Map-anchored status widget (the floating plugin-icon HUD). Position is stored
        // as an offset from the WinTAK main window's top-left so it tracks the window.
        // WidgetPositioned=false means "auto-place at bottom-left" until the user drags it.
        [DataMember] public bool   WidgetPositioned { get; set; } = false;
        [DataMember] public double WidgetOffsetX    { get; set; } = 0;
        [DataMember] public double WidgetOffsetY    { get; set; } = 0;

        // FFmpeg — empty means use the bundled binary resolved at runtime
        [DataMember] public string FfmpegPath { get; set; } = "";

        // Bundled ffmpeg.exe lives next to the plugin DLL in a ffmpeg\ subfolder.
        public static readonly string BundledFfmpegPath = Path.Combine(
            Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location),
            "ffmpeg", "ffmpeg.exe");

        public string ResolvedFfmpegPath => ResolveFfmpeg(FfmpegPath);

        /// <summary>The FFmpeg to run: the one chosen in Settings if it is really there, otherwise
        /// the one packed with the plugin. A path left over from an older version (moved, deleted,
        /// or a zip or folder picked by mistake) must never stop the video.</summary>
        public static string ResolveFfmpeg(string chosen)
        {
            chosen = (chosen ?? "").Trim().Trim('"');
            string name = chosen.Substring(chosen.LastIndexOfAny(new[] { '\\', '/' }) + 1);
            bool usable = name.StartsWith("ffmpeg", StringComparison.OrdinalIgnoreCase)
                       && name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)
                       && File.Exists(chosen);
            return usable ? chosen : BundledFfmpegPath;
        }

        /// <summary>No FFmpeg to run. The .wpk includes one, so the installation is damaged
        /// (antivirus removing it is the likely cause) or it is a developer build.</summary>
        public bool FfmpegMissing => !File.Exists(ResolvedFfmpegPath);

        public const string FfmpegMissingText =
            "ICU's video program (ffmpeg.exe) is missing, so there is no video. Install the ICU "
            + "plugin again. If it goes missing again, check whether your antivirus removed it.";

        // ── Derived URLs ─────────────────────────────────────────────────────────

        /// <summary>
        /// The protocol actually used. "Use TLS" upgrades RTMP to RTMPS and RTSP to RTSPS;
        /// SRT and UDP have no TLS form (see <see cref="Validate"/>).
        /// </summary>
        public string EffectiveProtocol
        {
            get
            {
                string p = (StreamProtocol ?? "RTMP").ToUpperInvariant();
                if (UseTls && p == "RTMP") return "RTMPS";
                if (UseTls && p == "RTSP") return "RTSPS";
                return p;
            }
        }

        /// <summary>True when the stream (and any credentials) travel inside TLS.</summary>
        public bool IsEncryptedTransport
        {
            get { string p = EffectiveProtocol; return p == "RTMPS" || p == "RTSPS"; }
        }

        /// <summary>
        /// CA certificate FFmpeg checks the server against, or null when none is set.
        /// FFmpeg honours it for RTMPS; its RTSPS client does not pass TLS options on.
        /// </summary>
        public string TlsCaFile
        {
            get
            {
                string path = (CertificatePath ?? "").Trim();
                return path.Length > 0 && IsEncryptedTransport ? path : null;
            }
        }

        /// <summary>The configured URL with its scheme matching <see cref="EffectiveProtocol"/>,
        /// so a URL typed as rtmp:// still goes out over TLS when "Use TLS" is on.</summary>
        public string EffectiveBaseUrl
        {
            get
            {
                string url = (StreamUrl ?? "").Trim().TrimEnd('/');
                string p = EffectiveProtocol;
                if (p == "RTMPS") return SwapScheme(url, "rtmp://", "rtmps://");
                if (p == "RTSPS") return SwapScheme(url, "rtsp://", "rtsps://");
                return url;
            }
        }

        private static string SwapScheme(string url, string from, string to)
        {
            return url.StartsWith(from, StringComparison.OrdinalIgnoreCase)
                ? to + url.Substring(from.Length)
                : url;
        }

        /// <summary>Full URL passed to FFmpeg — includes injected credentials.</summary>
        public string FullStreamUrl
        {
            get
            {
                string proto = EffectiveProtocol;

                // Build base URL + stream key for all protocols
                string baseUrl = EffectiveBaseUrl;
                string streamKey = StreamKey ?? "";
                string fullUrl = string.IsNullOrEmpty(streamKey)
                    ? baseUrl
                    : baseUrl + "/" + streamKey;

                // Inject credentials using the correct format per protocol:
                // RTSP uses standard userinfo in the URL (rtsp://user:pass@host/path)
                // SRT uses MediaMTX's stream id (streamid=publish:path:user:pass)
                // RTMP/others use MediaMTX query-string format (?user=X&pass=Y)
                // Every value is percent-encoded (Uri.EscapeDataString), so '#', '@', ':',
                // '/', '?', '&', '+' and '%' in a password survive; FFmpeg decodes them.
                if (!string.IsNullOrEmpty(StreamUsername) && !string.IsNullOrEmpty(StreamPassword))
                {
                    string p = proto;
                    if (p == "SRT")
                    {
                        // FFmpeg's libsrt ignores ?user=/&pass=, so they never reached the
                        // server. MediaMTX reads them from the stream id instead; Validate()
                        // refuses the cases that can't be expressed there.
                        fullUrl = AppendSrtStreamIdCredentials(fullUrl, StreamUsername, StreamPassword);
                    }
                    else if (p == "RTSP" || p == "RTSPS")
                    {
                        // FFmpeg publishes via RTSP ANNOUNCE + digest auth challenge-response.
                        // Credentials must be in the URL userinfo so FFmpeg can answer the 401.
                        int schemeEnd = fullUrl.IndexOf("://");
                        if (schemeEnd >= 0)
                        {
                            string userInfo = Uri.EscapeDataString(StreamUsername) + ":"
                                           + Uri.EscapeDataString(StreamPassword) + "@";
                            fullUrl = fullUrl.Substring(0, schemeEnd + 3) + userInfo
                                    + fullUrl.Substring(schemeEnd + 3);
                        }
                    }
                    else
                    {
                        // RTMP/SRT/others: MediaMTX query-string format (?user=X&pass=Y)
                        string sep = fullUrl.Contains("?") ? "&" : "?";
                        fullUrl += sep
                                 + "user=" + Uri.EscapeDataString(StreamUsername)
                                 + "&pass=" + Uri.EscapeDataString(StreamPassword);
                    }
                }

                return fullUrl;
            }
        }

        private static readonly System.Text.RegularExpressions.Regex SrtStreamId =
            new System.Text.RegularExpressions.Regex(@"([?&]streamid=)([^&#]*)",
                System.Text.RegularExpressions.RegexOptions.IgnoreCase);

        /// <summary>The stream id of an SRT URL, still percent-encoded, or null.</summary>
        internal static string SrtStreamIdOf(string url)
        {
            var m = SrtStreamId.Match(url ?? "");
            return m.Success ? m.Groups[2].Value : null;
        }

        /// <summary><c>streamid=publish:path</c> → <c>streamid=publish:path:user:pass</c>.</summary>
        internal static string AppendSrtStreamIdCredentials(string url, string user, string pass)
        {
            var m = SrtStreamId.Match(url ?? "");
            if (!m.Success) return url;
            string creds = ":" + Uri.EscapeDataString(user) + ":" + Uri.EscapeDataString(pass);
            return url.Substring(0, m.Groups[2].Index + m.Groups[2].Length) + creds
                 + url.Substring(m.Groups[2].Index + m.Groups[2].Length);
        }

        /// <summary>Display-safe URL — credentials masked.</summary>
        public string DisplayStreamUrl => UrlRedactor.Redact(FullStreamUrl);

        /// <summary>
        /// Public stream URL without any credentials — safe to broadcast in CoT. Strips a
        /// login typed into the Stream URL box too, not just the separate password field.
        /// </summary>
        public string PublicStreamUrl
        {
            get
            {
                string url = EffectiveBaseUrl;
                string key = StreamKey ?? "";
                if ((StreamProtocol ?? "").Equals("UDP", StringComparison.OrdinalIgnoreCase))
                    key = "";   // UDP sends to the address as given; no stream key path
                return UrlRedactor.StripCredentials(string.IsNullOrEmpty(key) ? url : url + "/" + key);
            }
        }

        // ── Validation ───────────────────────────────────────────────────────────

        // TAK's own multicast groups and well-known CoT ports. Streaming video into them
        // floods every TAK client on the network with MPEG-TS it tries to parse as CoT.
        private static readonly string[] ReservedTakGroups = { "239.2.3.1", "224.10.10.1" };
        private static readonly int[]    ReservedTakPorts  = { 4242, 6969, 17012 };

        /// <summary>
        /// Why these settings can't be streamed, or null if they can. Checked before FFmpeg
        /// starts so a bad setting is refused with a reason instead of silently ignored.
        /// </summary>
        public string Validate()
        {
            string p = (StreamProtocol ?? "RTMP").ToUpperInvariant();

            if (UseTls && (p == "SRT" || p == "UDP"))
                return "\"Use TLS\" isn't available for " + p + ". Use RTMPS or RTSPS, or turn TLS off"
                     + (p == "SRT" ? " and protect the SRT stream with a passphrase." : ".");

            if (p == "SRT" && !string.IsNullOrEmpty(StreamUsername) && !string.IsNullOrEmpty(StreamPassword))
            {
                // MediaMTX takes SRT credentials from "publish:path:user:pass" and splits it
                // on ':', so neither part can contain one, and there must be a stream id.
                string sid = SrtStreamIdOf(EffectiveBaseUrl + (string.IsNullOrEmpty(StreamKey) ? "" : "/" + StreamKey));
                string decoded = sid == null ? null : Uri.UnescapeDataString(sid);
                if (decoded == null || decoded.Split(':').Length != 2)
                    return "SRT with a username and password needs a stream id in the URL, e.g. "
                         + "srt://server:8890?streamid=publish:mystream (leave Stream Key empty).";
                if (StreamUsername.Contains(":") || StreamPassword.Contains(":"))
                    return "For SRT, the username and password can't contain ':' (MediaMTX "
                         + "separates them with ':'). Change the password, or use RTSPS/RTMPS.";
            }

            if (p == "UDP")
            {
                if (!Uri.TryCreate((StreamUrl ?? "").Trim(), UriKind.Absolute, out Uri u)
                    || !u.Scheme.Equals("udp", StringComparison.OrdinalIgnoreCase)
                    || string.IsNullOrEmpty(u.Host) || u.Port <= 0)
                    return "UDP needs a stream URL like udp://239.255.0.1:5004.";
                string host = u.Host.Trim('[', ']');
                if (Array.IndexOf(ReservedTakGroups, host) >= 0)
                    return "udp://" + host + " is a TAK situational-awareness/chat multicast group. "
                         + "Pick a different group for video (e.g. udp://239.255.0.1:5004).";
                if (Array.IndexOf(ReservedTakPorts, u.Port) >= 0)
                    return "UDP port " + u.Port + " is used by TAK for CoT. Pick a different port "
                         + "for video (e.g. 5004).";
            }

            // FFmpeg ends the whole stream when it can't write the recording.
            if (EnableRecording && (string.IsNullOrWhiteSpace(RecordingPath) || !Directory.Exists(RecordingPath)))
                return "Recording is on, but its folder "
                     + (string.IsNullOrWhiteSpace(RecordingPath) ? "isn't set" : "doesn't exist: " + RecordingPath)
                     + ". Choose a folder in Settings, or turn recording off.";

            string ca = TlsCaFile;
            if (ca != null)
            {
                string ext = Path.GetExtension(ca).ToLowerInvariant();
                if (ext == ".p12" || ext == ".pfx")
                    return "The certificate must be a PEM CA file (.pem/.crt/.cer), not " + ext + ".";
                if (!File.Exists(ca))
                    return "Certificate not found: " + ca;
            }
            return null;
        }

        /// <summary>True when a password is set but would travel without TLS. UDP has no login,
        /// so nothing is sent there.</summary>
        public bool CredentialsWithoutTls =>
            EffectiveProtocol != "UDP" && !string.IsNullOrEmpty(StreamUsername) && !string.IsNullOrEmpty(StreamPassword)
            && !IsEncryptedTransport;

        // ── Persistence ──────────────────────────────────────────────────────────

        public static AppSettings Load()
        {
            try
            {
                if (File.Exists(SettingsPath))
                {
                    using (var fs = File.OpenRead(SettingsPath))
                    {
                        var s = (AppSettings)new DataContractJsonSerializer(typeof(AppSettings))
                                    .ReadObject(fs);
                        if (string.IsNullOrEmpty(s.Uid))
                            s.Uid = Guid.NewGuid().ToString();

                        // DataContractJsonSerializer zeroes missing fields instead of
                        // using declared initialiser values.  Patch fields that were
                        // added after the initial release so old settings files still
                        // get sensible defaults on first load after an upgrade.
                        if (string.IsNullOrEmpty(s.SensorName)) s.SensorName = "WinTAK-ICU";
                        if (s.SensorHFov   <= 0) s.SensorHFov   = 60.0;
                        if (s.SensorVFov   <= 0) s.SensorVFov   = 34.0;
                        if (s.FrameRate    <= 0) s.FrameRate     = 30;
                        if (s.VideoBitrate <= 0) s.VideoBitrate  = 2000;
                        if (s.AudioBitrate <= 0) s.AudioBitrate  = 128;

                        // Decrypt credentials into runtime-only property
                        s.StreamPassword = Unprotect(s.StreamPasswordProtected);
                        return s;
                    }
                }
            }
            catch { }

            var defaults = new AppSettings { Uid = Guid.NewGuid().ToString() };
            defaults.Save();
            return defaults;
        }

        public void Save()
        {
            try
            {
                // Encrypt credentials before persisting
                StreamPasswordProtected = Protect(StreamPassword);

                string dir = Path.GetDirectoryName(SettingsPath);
                Directory.CreateDirectory(dir);
                RestrictDirectoryToCurrentUser(dir);

                using (var fs = File.Create(SettingsPath))
                    new DataContractJsonSerializer(typeof(AppSettings)).WriteObject(fs, this);
            }
            catch { }
        }

        /// <summary>
        /// Saves only the chosen camera and Screen Share, so the panel opens with them next time.
        /// Merged into the file on disk, because the floating widget saves its position there.
        /// </summary>
        public void SaveSource()
        {
            var onDisk = Load();
            onDisk.VideoDevice       = VideoDevice;
            onDisk.EnableScreenShare = EnableScreenShare;
            onDisk.Save();
        }

        // ── DPAPI helpers ─────────────────────────────────────────────────────────

        private static string Protect(string plaintext)
        {
            if (string.IsNullOrEmpty(plaintext)) return "";
            try
            {
                byte[] encrypted = ProtectedData.Protect(
                    Encoding.UTF8.GetBytes(plaintext),
                    null,
                    DataProtectionScope.CurrentUser);
                return Convert.ToBase64String(encrypted);
            }
            catch { return ""; }
        }

        private static string Unprotect(string ciphertext)
        {
            if (string.IsNullOrEmpty(ciphertext)) return "";
            try
            {
                byte[] decrypted = ProtectedData.Unprotect(
                    Convert.FromBase64String(ciphertext),
                    null,
                    DataProtectionScope.CurrentUser);
                return Encoding.UTF8.GetString(decrypted);
            }
            catch { return ""; }
        }

        // ── File ACL ──────────────────────────────────────────────────────────────

        private static void RestrictDirectoryToCurrentUser(string path)
        {
            try
            {
                var di   = new System.IO.DirectoryInfo(path);
                var acl  = di.GetAccessControl();
                var user = System.Security.Principal.WindowsIdentity.GetCurrent().User;

                // Remove inherited rules and grant current user full control only
                acl.SetAccessRuleProtection(isProtected: true, preserveInheritance: false);
                acl.AddAccessRule(new System.Security.AccessControl.FileSystemAccessRule(
                    user,
                    System.Security.AccessControl.FileSystemRights.FullControl,
                    System.Security.AccessControl.InheritanceFlags.ContainerInherit |
                    System.Security.AccessControl.InheritanceFlags.ObjectInherit,
                    System.Security.AccessControl.PropagationFlags.None,
                    System.Security.AccessControl.AccessControlType.Allow));
                di.SetAccessControl(acl);
            }
            catch { /* non-fatal — ACL hardening is best-effort */ }
        }
    }
}
