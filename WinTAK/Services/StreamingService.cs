using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Runtime.InteropServices.ComTypes;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using ICUVideoStreamer.Models;

namespace ICUVideoStreamer.Services
{
    public class StreamingService : IDisposable
    {
        private readonly AppSettings _settings;
        private Process _ffmpeg;
        private bool _disposed;

        public bool IsStreaming { get; private set; }
        public bool IsRecording => IsStreaming && _settings.EnableRecording;

        public event Action<int> BitrateUpdated;
        public event Action<string> StatusChanged;
        public event Action Stopped;

        private static readonly Regex BitrateRegex =
            new Regex(@"bitrate=\s*([\d.]+)kbits", RegexOptions.Compiled);

        private readonly System.Collections.Generic.Queue<string> _stderrLines =
            new System.Collections.Generic.Queue<string>(10);

        public StreamingService(AppSettings settings)
        {
            _settings = settings;
        }

        // Diagnostic copy of the FFmpeg command line, credentials masked. Removed when the
        // stream stops, so nothing about the stream lingers in %TEMP%.
        private static string CommandLogPath =>
            Path.Combine(Path.GetTempPath(), "ICUVideoStreamer_ffmpeg_cmd.txt");

        private static void DeleteCommandLog()
        {
            try { if (File.Exists(CommandLogPath)) File.Delete(CommandLogPath); }
            catch { /* non-fatal */ }
        }

        /// <summary>Streams <paramref name="source"/>, the one the panel shows, and nothing else.</summary>
        public void Start(VideoSource source, string klvPipeName = null)
        {
            if (IsStreaming) return;

            if (source == null)
            {
                StatusChanged?.Invoke("Choose a camera, or tick Screen Share.");
                return;
            }

            if (_settings.FfmpegMissing)
            {
                StatusChanged?.Invoke(AppSettings.FfmpegMissingText);
                return;
            }

            string invalid = _settings.Validate();
            if (invalid != null)
            {
                StatusChanged?.Invoke(invalid);
                return;
            }

            lock (_stderrLines) _stderrLines.Clear();
            string args = FfmpegArguments.Build(_settings, source, klvPipeName, DateTime.Now);

            // Write the FFmpeg command to a temp file for diagnostics, credentials masked.
            // Check %TEMP%\ICUVideoStreamer_ffmpeg_cmd.txt while streaming if KLV is not
            // appearing; it is deleted when the stream stops.
            try
            {
                File.WriteAllText(CommandLogPath,
                    DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "\r\n"
                    + _settings.ResolvedFfmpegPath + "\r\n"
                    + UrlRedactor.Redact(args) + "\r\n");
            }
            catch { /* non-fatal */ }

            _ffmpeg = new Process
            {
                StartInfo = new ProcessStartInfo
                {
                    FileName = _settings.ResolvedFfmpegPath,
                    Arguments = args,
                    UseShellExecute = false,
                    RedirectStandardInput = true,
                    RedirectStandardError = true,
                    CreateNoWindow = true,
                },
                EnableRaisingEvents = true,
            };

            _ffmpeg.ErrorDataReceived += OnFfmpegStderr;
            _ffmpeg.Exited += OnFfmpegExited;

            try
            {
                // Set first: FFmpeg can exit at once, and OnFfmpegExited must have the last word.
                IsStreaming = true;
                _ffmpeg.Start();
                HostExit.Tie(_ffmpeg);
                _ffmpeg.BeginErrorReadLine();

                string p = _settings.EffectiveProtocol;
                bool klvSkipped = klvPipeName != null &&
                                  (p == "RTSP" || p == "RTSPS" || p == "RTMP" || p == "RTMPS");
                string status = klvSkipped
                    ? "Streaming " + source + " (no KLV on " + p + " — publish SRT to send KLV)"
                    : "Streaming " + source;
                // Not silent: the server login is crossing the network unencrypted.
                if (_settings.CredentialsWithoutTls)
                    status += " — warning: password sent without TLS (turn on \"Use TLS\")";
                else if (p == "RTSPS")
                    status += " — note: FFmpeg can't check the server certificate over RTSPS; use RTMPS to verify it";
                else if (p == "RTMPS" && _settings.TlsCaFile == null)
                    status += " — note: server certificate not checked (set a CA certificate in Settings)";
                StatusChanged?.Invoke(status);
            }
            catch (Exception ex)
            {
                IsStreaming = false;
                StatusChanged?.Invoke("Failed to start FFmpeg: " + UrlRedactor.Redact(ex.Message));
                _ffmpeg = null;
                DeleteCommandLog();
            }
        }

        /// <summary>FFmpeg gets <paramref name="graceMs"/> to finish the recording, then it is ended.</summary>
        public void Stop(int graceMs = 3000)
        {
            var ffmpeg = _ffmpeg;
            if (ffmpeg == null || !IsStreaming) return;
            IsStreaming = false;
            _ffmpeg = null; // OnFfmpegExited ignores a process that isn't the current one

            try
            {
                ffmpeg.StandardInput.Write("q");
                ffmpeg.StandardInput.Flush();
                ffmpeg.WaitForExit(graceMs);
            }
            catch { /* it may have exited already; the kill below covers the rest */ }
            // Separate, so a failed "q" can't leave FFmpeg streaming after the panel says Stopped.
            try { if (!ffmpeg.HasExited) ffmpeg.Kill(); }
            catch { /* exited in between */ }

            DeleteCommandLog();
            StatusChanged?.Invoke("Stopped");
            Stopped?.Invoke();
        }

        private void OnFfmpegStderr(object sender, DataReceivedEventArgs e)
        {
            if (string.IsNullOrEmpty(e.Data)) return;

            // Keep a rolling window of the last 5 lines for error reporting. FFmpeg quotes
            // the output URL in its errors, so mask credentials before they reach the UI.
            lock (_stderrLines)
            {
                if (_stderrLines.Count >= 5) _stderrLines.Dequeue();
                _stderrLines.Enqueue(UrlRedactor.Redact(e.Data.Trim()));
            }

            var match = BitrateRegex.Match(e.Data);
            if (match.Success && double.TryParse(match.Groups[1].Value,
                    NumberStyles.Float, CultureInfo.InvariantCulture, out double kbps))
                BitrateUpdated?.Invoke((int)kbps);
        }

        private void OnFfmpegExited(object sender, EventArgs e)
        {
            if (!ReferenceEquals(sender, _ffmpeg)) return; // stopped on purpose, see Stop()
            IsStreaming = false;
            DeleteCommandLog();

            string lastOutput;
            lock (_stderrLines)
                lastOutput = _stderrLines.Count > 0
                    ? string.Join(" | ", _stderrLines)
                    : "no output captured";

            StatusChanged?.Invoke("FFmpeg stopped: " + lastOutput);
            Stopped?.Invoke();
        }

        public static List<string> EnumerateVideoDevices(string ffmpegPath)
        {
            var devices = EnumerateVideoDevicesNative();
            if (devices.Count > 0) return devices;

            // Fallback: ask FFmpeg to list DirectShow devices
            try
            {
                string exe = AppSettings.ResolveFfmpeg(ffmpegPath);
                var p = new Process
                {
                    StartInfo = new ProcessStartInfo
                    {
                        FileName = exe,
                        Arguments = "-list_devices true -f dshow -i dummy",
                        UseShellExecute = false,
                        RedirectStandardError = true,
                        CreateNoWindow = true,
                    }
                };
                p.Start();
                string output = p.StandardError.ReadToEnd();
                p.WaitForExit(5000);

                bool inVideoSection = false;
                foreach (string line in output.Split('\n'))
                {
                    if (line.Contains("DirectShow video devices")) { inVideoSection = true; continue; }
                    if (line.Contains("DirectShow audio devices")) break;
                    if (inVideoSection)
                    {
                        var m = Regex.Match(line, "\"([^\"]+)\"");
                        if (m.Success) devices.Add(m.Groups[1].Value);
                    }
                }
            }
            catch { }
            return devices;
        }

        // DirectShow COM interop — enumerates video capture devices without FFmpeg.
        private static List<string> EnumerateVideoDevicesNative()
        {
            var devices = new List<string>();
            try
            {
                var devEnumType = Type.GetTypeFromCLSID(new Guid("62BE5D10-60EB-11d0-BD3B-00A0C911CE86"));
                var devEnumObj = Activator.CreateInstance(devEnumType);
                var devEnum = devEnumObj as ICreateDevEnum;
                if (devEnum == null) return devices;

                var videoCat = new Guid("860BB310-5D01-11d0-BD3B-00A0C911CE86");
                devEnum.CreateClassEnumerator(ref videoCat, out IEnumMoniker enumMoniker, 0);
                if (enumMoniker == null) return devices;

                var monikers = new IMoniker[1];
                while (enumMoniker.Next(1, monikers, IntPtr.Zero) == 0 && monikers[0] != null)
                {
                    object bagObj = null;
                    var bagGuid = typeof(IPropertyBag).GUID;
                    monikers[0].BindToStorage(null, null, ref bagGuid, out bagObj);
                    var bag = bagObj as IPropertyBag;
                    if (bag != null)
                    {
                        object val = "";
                        bag.Read("FriendlyName", ref val, IntPtr.Zero);
                        if (val is string name && !string.IsNullOrEmpty(name))
                            devices.Add(name);
                        Marshal.ReleaseComObject(bag);
                    }
                    Marshal.ReleaseComObject(monikers[0]);
                }
                Marshal.ReleaseComObject(enumMoniker);
                Marshal.ReleaseComObject(devEnumObj);
            }
            catch { }
            return devices;
        }

        [ComImport, Guid("29840822-5B84-11D0-BD3B-00A0C911CE86"),
         InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        private interface ICreateDevEnum
        {
            [PreserveSig]
            int CreateClassEnumerator([In] ref Guid pType, [Out] out IEnumMoniker ppEnumMoniker, [In] int dwFlags);
        }

        [ComImport, Guid("55272A00-42CB-11CE-8135-00AA004BB851"),
         InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        private interface IPropertyBag
        {
            [PreserveSig]
            int Read([In, MarshalAs(UnmanagedType.LPWStr)] string pszPropName,
                     [In, Out] ref object pVar, IntPtr pErrorLog);
            [PreserveSig]
            int Write([In, MarshalAs(UnmanagedType.LPWStr)] string pszPropName,
                      [In] ref object pVar);
        }

        public void Dispose()
        {
            if (_disposed) return;
            _disposed = true;
            Stop();
        }
    }
}
