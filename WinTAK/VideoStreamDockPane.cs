using System;
using System.Collections.ObjectModel;
using System.ComponentModel.Composition;
using System.Globalization;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;
using System.Xml;
using Prism.Commands;
using WinTak.Common.Location;
using WinTak.Common.Services;
using WinTak.CursorOnTarget.Services;
using WinTak.Framework.Docking;
using WinTak.Framework.Docking.Attributes;
using ICUVideoStreamer.Cot;
using ICUVideoStreamer.Models;
using ICUVideoStreamer.Services;

namespace ICUVideoStreamer
{
    [DockPane(ID, "WinTAK-ICU", Content = typeof(VideoStreamView))]
    [Export(typeof(IDockPane))]
    public class VideoStreamDockPane : DockPane
    {
        internal const string ID = "ICUVideoStreamer_VideoStreamDockPane";

        // WinTAK-injected services
        private readonly ILocationService   _locationService;
        private readonly ICotMessageSender  _cotSender;

        // Plugin-owned services
        private AppSettings          _settings;
        private VideoSourceSelection _source;   // what the panel shows and Start streams
        private StreamingService     _streamingService;
        private CameraPreviewService _previewService;
        private KlvService           _klvService;

        // Timers
        private DispatcherTimer _clockTimer;
        private DispatcherTimer _streamTimer;
        private DispatcherTimer _sensorCotTimer; // periodically re-sends video CoT with updated sensor data
        private DateTime        _streamStart;

        // Location (updated from ILocationService or manual override)
        private double _lat;
        private double _lon;
        private double _alt;
        private bool   _manualPosition; // the user typed it, so GPS must not replace it

        private readonly HostExit _hostExit;

        // ── Observable properties ────────────────────────────────────────────────

        private string _clockText = "";
        public string ClockText { get => _clockText; private set => SetProperty(ref _clockText, value); }

        private string _statusText = "Ready";
        public string StatusText { get => _statusText; private set => SetProperty(ref _statusText, value); }

        private string _bitrateText = "";
        public string BitrateText { get => _bitrateText; private set => SetProperty(ref _bitrateText, value); }

        private Brush _streamDotColor = Brushes.Red;
        public Brush StreamDotColor { get => _streamDotColor; private set => SetProperty(ref _streamDotColor, value); }

        private string _streamElapsedText = "";
        public string StreamElapsedText { get => _streamElapsedText; private set => SetProperty(ref _streamElapsedText, value); }

        private bool _isStreaming;
        public bool IsStreaming
        {
            get => _isStreaming;
            private set => SetProperty(ref _isStreaming, value);
        }

        // False from the moment Start is pressed: FFmpeg only starts 600 ms later.
        public bool CanChangeSource => !_source.IsLocked;

        private System.Windows.Media.ImageSource _frozenPreviewBitmap;
        public System.Windows.Media.ImageSource PreviewBitmap => _previewService?.Bitmap ?? _frozenPreviewBitmap;

        private Visibility _recBadgeVisibility = Visibility.Collapsed;
        public Visibility RecBadgeVisibility { get => _recBadgeVisibility; private set => SetProperty(ref _recBadgeVisibility, value); }

        private string _streamUrlDisplay = "";
        public string StreamUrlDisplay { get => _streamUrlDisplay; private set => SetProperty(ref _streamUrlDisplay, value); }

        // Credential-free public stream URL shown as a clickable link over the preview
        // (bottom-left). Clicking copies it to the clipboard.
        private string _streamUrlLink = "";
        public string StreamUrlLink
        {
            get => _streamUrlLink;
            private set
            {
                if (SetProperty(ref _streamUrlLink, value))
                    OnPropertyChanged(new System.ComponentModel.PropertyChangedEventArgs(nameof(StreamUrlLinkVisibility)));
            }
        }

        public Visibility StreamUrlLinkVisibility =>
            string.IsNullOrWhiteSpace(_streamUrlLink) ? Visibility.Collapsed : Visibility.Visible;

        public string BuildDateText { get; } =
            "Built " + System.IO.File.GetLastWriteTime(
                System.Reflection.Assembly.GetExecutingAssembly().Location)
                .ToString("yyyy-MM-dd HH:mm");

        // GPS status (replaces TAK server status — WinTAK manages the connection)
        private Brush _gpsDotColor = Brushes.Red;
        public Brush GpsDotColor { get => _gpsDotColor; private set => SetProperty(ref _gpsDotColor, value); }

        private string _gpsStatusText = "No GPS";
        public string GpsStatusText { get => _gpsStatusText; private set => SetProperty(ref _gpsStatusText, value); }

        private string _latText = "0.0000000";
        public string LatText { get => _latText; private set => SetProperty(ref _latText, value); }

        private string _lonText = "0.0000000";
        public string LonText { get => _lonText; private set => SetProperty(ref _lonText, value); }

        private string _altText = "0.0";
        public string AltText { get => _altText; private set => SetProperty(ref _altText, value); }

        public string SelectedCamera
        {
            get => _source.SelectedCamera;
            set { if (_source.SelectCamera(value)) OnSourceChosen(); }
        }

        public bool IsScreenShare
        {
            get => _source.IsScreenShare;
            set { if (_source.SetScreenShare(value)) OnSourceChosen(); }
        }

        private void OnSourceChosen()
        {
            _settings.SaveSource();
            NotifySource();
            ShowSourceStatus();
            UpdatePreview();
        }

        // What is still missing before Start, or "Ready". Also clears an old "choose a camera".
        private void ShowSourceStatus() =>
            StatusText = IsFfmpegMissing
                ? AppSettings.FfmpegMissingText
                : _source.Problem(CameraDevices.Count) ?? "Ready";

        // The panel has no copy of the source to keep in step; it only has to look again.
        private void NotifySource()
        {
            Notify(nameof(SelectedCamera));
            Notify(nameof(IsScreenShare));
            Notify(nameof(CanChangeSource));
        }

        private void Notify(string property) =>
            OnPropertyChanged(new System.ComponentModel.PropertyChangedEventArgs(property));

        private void LockSource(bool locked)
        {
            _source.IsLocked = locked;
            NotifySource();
            StartStreamCommand.RaiseCanExecuteChanged();
            RefreshDevicesCommand.RaiseCanExecuteChanged();
        }

        public bool   IsFfmpegMissing   => _settings.FfmpegMissing;
        public string FfmpegMissingText => AppSettings.FfmpegMissingText;

        private string _manualLat = "";
        public string ManualLat { get => _manualLat; set => SetProperty(ref _manualLat, value); }

        private string _manualLon = "";
        public string ManualLon { get => _manualLon; set => SetProperty(ref _manualLon, value); }

        private string _manualAlt = "";
        public string ManualAlt { get => _manualAlt; set => SetProperty(ref _manualAlt, value); }

        private bool _isManualLocationExpanded;
        public bool IsManualLocationExpanded
        {
            get => _isManualLocationExpanded;
            set => SetProperty(ref _isManualLocationExpanded, value);
        }

        // Sensor heading (0–360°) — KLV tag 5 + CoT sensor azimuth, drives the UI arrow
        private double _sensorHeading;
        public double SensorHeading
        {
            get => _sensorHeading;
            set
            {
                if (SetProperty(ref _sensorHeading, value))
                {
                    _klvService?.UpdateHeading(value);
                    SendSensorCot(); // update map cone immediately
                }
            }
        }

        // Sensor elevation angle (−90 to +90°) — KLV tag 19 + CoT sensor elevation
        private double _sensorElevation;
        public double SensorElevation
        {
            get => _sensorElevation;
            set
            {
                if (SetProperty(ref _sensorElevation, value))
                {
                    _klvService?.UpdateElevation(value);
                    SendSensorCot(); // update map cone immediately
                }
            }
        }

        public ObservableCollection<string> CameraDevices { get; } = new ObservableCollection<string>();

        // ── Commands ─────────────────────────────────────────────────────────────

        public DelegateCommand StartStreamCommand          { get; }
        public DelegateCommand StopStreamCommand           { get; }
        public DelegateCommand OpenSettingsCommand         { get; }
        public DelegateCommand RefreshDevicesCommand       { get; }
        public DelegateCommand ApplyLocationCommand        { get; }
        public DelegateCommand UseGpsCommand               { get; }
        public DelegateCommand ToggleManualLocationCommand { get; }
        public DelegateCommand CopyStreamUrlCommand        { get; }

        // ── Constructor ──────────────────────────────────────────────────────────

        [ImportingConstructor]
        public VideoStreamDockPane(ILocationService locationService, ICotMessageSender cotSender)
        {
            _locationService = locationService;
            _cotSender       = cotSender;
            _settings        = AppSettings.Load();
            _source          = new VideoSourceSelection(_settings);

            StartStreamCommand          = new DelegateCommand(OnStartStream, () => CanChangeSource);
            StopStreamCommand           = new DelegateCommand(OnStopStream,  () => IsStreaming);
            OpenSettingsCommand         = new DelegateCommand(OnOpenSettings);
            RefreshDevicesCommand       = new DelegateCommand(OnRefreshDevices, () => CanChangeSource);
            ApplyLocationCommand        = new DelegateCommand(OnApplyLocation);
            UseGpsCommand               = new DelegateCommand(OnUseGps, () => _manualPosition);
            ToggleManualLocationCommand = new DelegateCommand(() =>
                IsManualLocationExpanded = !IsManualLocationExpanded);
            CopyStreamUrlCommand        = new DelegateCommand(OnCopyStreamUrl);

            InitializeServices();
            StartClockTimer();
            OnRefreshDevices();
            RefreshStreamUrlDisplay();

            // Subscribe to WinTAK's GPS
            _locationService.PositionChanged          += OnPositionChanged;
            _locationService.ConnectionStatusChanged  += OnGpsConnectionChanged;

            // Seed current position
            SyncPositionFromService();
            UpdateGpsStatus();

            // Broadcast the sensor CoT immediately and every 10 s regardless of
            // streaming state so other ATAK devices always see the sensor marker.
            SendSensorCot();
            StartSensorCotTimer();

            _hostExit = new HostExit(graceMs =>
            {
                _previewService?.Stop();
                _streamingService?.Stop(graceMs);
            });
        }

        // ── WinTAK GPS integration ────────────────────────────────────────────────

        private void OnPositionChanged(object sender, PositionChangedEventArgs e)
        {
            double lat = e.Position.Latitude, lon = e.Position.Longitude, alt = e.Position.Altitude;

            // All on the UI thread, so an update already under way can't undo a typed position.
            Application.Current?.Dispatcher.InvokeAsync(() =>
            {
                if (_manualPosition) return;
                SetPosition(lat, lon, alt);
                GpsDotColor  = Brushes.LimeGreen;
                GpsStatusText = "GPS Active";
            });
        }

        private void SetPosition(double lat, double lon, double alt)
        {
            _lat = lat;
            _lon = lon;
            _alt = alt;
            LatText = lat.ToString("F7");
            LonText = lon.ToString("F7");
            AltText = alt.ToString("F1");
            _klvService?.UpdateLocation(lat, lon, alt);
        }

        private void OnGpsConnectionChanged(object sender, EventArgs e)
        {
            Application.Current?.Dispatcher.InvokeAsync(UpdateGpsStatus);
        }

        private void SyncPositionFromService()
        {
            try
            {
                var pos = _locationService.GetGpsPosition();
                if (pos != null) SetPosition(pos.Latitude, pos.Longitude, pos.Altitude);
            }
            catch { }
        }

        private void UpdateGpsStatus()
        {
            if (_manualPosition)
            {
                GpsDotColor   = Brushes.Orange;
                GpsStatusText = "Typed position, GPS not used";
                return;
            }
            bool hasGps = _locationService.HasConnections;
            GpsDotColor   = hasGps ? Brushes.LimeGreen : Brushes.Red;
            GpsStatusText = hasGps ? "GPS Active" : "No GPS";
        }

        // ── Service setup ────────────────────────────────────────────────────────

        private void InitializeServices()
        {
            _streamingService?.Dispose();

            _streamingService = new StreamingService(_settings);
            _streamingService.BitrateUpdated += kbps =>
                Application.Current?.Dispatcher.InvokeAsync(() =>
                    BitrateText = kbps > 0 ? kbps + " kbps" : "");
            _streamingService.StatusChanged += s =>
                Application.Current?.Dispatcher.InvokeAsync(() => StatusText = s);
            _streamingService.Stopped += () =>
                Application.Current?.Dispatcher.InvokeAsync(OnStreamStopped);

            // KlvService is independent of transport settings — create once
            if (_klvService == null)
                _klvService = new KlvService();

            // Always sync sensor metadata from settings (user may have changed them)
            _klvService.SensorName = _settings.SensorName;
            _klvService.UpdateFov(_settings.SensorHFov, _settings.SensorVFov);
            _klvService.UpdateHeading(_sensorHeading);
            _klvService.UpdateElevation(_sensorElevation);
            _klvService.UpdateLocation(_lat, _lon, _alt);

            RefreshStreamUrlDisplay();
            Notify(nameof(IsFfmpegMissing));
        }

        private void StartClockTimer()
        {
            _clockTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            _clockTimer.Tick += (s, e) => ClockText = DateTime.Now.ToString("HH:mm:ss");
            _clockTimer.Start();
        }

        // ── Stream control ───────────────────────────────────────────────────────

        private void UpdatePreview()
        {
            bool shouldPreview = !string.IsNullOrEmpty(SelectedCamera)
                                 && !IsScreenShare
                                 && !_source.IsLocked
                                 && !IsFfmpegMissing
                                 && !(_hostExit?.IsClosing ?? false);

            if (shouldPreview)
            {
                _previewService?.Stop();
                _previewService = new CameraPreviewService();
                _previewService.StatusChanged += s =>
                    Application.Current?.Dispatcher.InvokeAsync(() => StatusText = s);
                _previewService.Start(SelectedCamera, _settings.ResolvedFfmpegPath,
                    Application.Current.Dispatcher);
                OnPropertyChanged(new System.ComponentModel.PropertyChangedEventArgs(nameof(PreviewBitmap)));
            }
            else
            {
                _previewService?.Stop();
                _previewService = null;
                OnPropertyChanged(new System.ComponentModel.PropertyChangedEventArgs(nameof(PreviewBitmap)));
            }
        }

        private void OnStartStream()
        {
            if (_source.IsLocked) return;
            // Taken once, here: this is the source on screen when the user pressed Start.
            VideoSource source = _source.Current;
            if (source == null)
            {
                StatusText = _source.Problem(CameraDevices.Count);
                return;
            }
            LockSource(true);

            _frozenPreviewBitmap = _previewService?.Bitmap; // keep last frame visible while streaming
            _previewService?.Stop();
            _previewService = null;
            OnPropertyChanged(new System.ComponentModel.PropertyChangedEventArgs(nameof(PreviewBitmap)));

            // Start KLV pipe server — must be listening before FFmpeg connects to it
            _klvService?.UpdateLocation(_lat, _lon, _alt);
            _klvService?.UpdateHeading(_sensorHeading);
            _klvService?.UpdateElevation(_sensorElevation);
            _klvService?.Start();

            // Give DirectShow time to fully release the camera before FFmpeg opens it
            System.Threading.Tasks.Task.Delay(600).ContinueWith(_ =>
                Application.Current?.Dispatcher.InvokeAsync(() => StartStreamCore(source)));
        }

        private void StartStreamCore(VideoSource source)
        {
            if (_hostExit.IsClosing) return;
            _hostExit.WatchMainWindow();
            _streamingService.Start(source, _klvService?.PipeName);
            if (!_streamingService.IsStreaming)
            {
                // Refused, with the reason in the status bar. Give the source and preview back.
                _klvService?.Stop();
                _frozenPreviewBitmap = null;
                LockSource(false);
                UpdatePreview();
                return;
            }

            IsStreaming         = true;
            StreamStatusHub.IsStreaming = true; // drive the floating status widget
            StreamDotColor      = Brushes.LimeGreen;
            StatusText          = "Streaming " + source;
            RecBadgeVisibility  = _settings.EnableRecording ? Visibility.Visible : Visibility.Collapsed;
            RefreshStreamUrlDisplay();
            StartStreamTimer();

            // Fire an immediate update so the video URL appears in the sensor CoT
            // as soon as the stream starts (timer is already running from constructor).
            SendSensorCot();

            StopStreamCommand.RaiseCanExecuteChanged();
        }

        // ── Sensor CoT (map FOV cone) ────────────────────────────────────────────

        /// <summary>
        /// Sends a b-m-p-s-p-loc sensor CoT with FOV cone and embedded video link.
        /// Uses uid + "-SENSOR" so other ATAK devices see it as a NEW, separate
        /// entity on the map rather than merging it into WinTAK's own SA marker.
        /// </summary>
        private void SendSensorCot()
        {
            // No position yet: a marker at 0,0 would put this camera in the Gulf of Guinea on
            // every map. While streaming it is still sent, because it carries the video link.
            if (_lat == 0 && _lon == 0 && !_manualPosition && !IsStreaming) return;

            var (uid, callsign) = GetSelfIdentity();
            // Append "-SENSOR" so this is a distinct map entity from the WinTAK
            // device dot.  ICU does the same by being a physically separate device
            // with its own UID; we replicate that by creating a dedicated sensor UID.
            SendCot(CotBuilder.BuildVideoEvent(
                uid + "-SENSOR", callsign, _settings.PublicStreamUrl, _lat, _lon,
                sensorAzimuth:   _sensorHeading,
                sensorElevation: _sensorElevation,
                hfov:            _settings.SensorHFov,
                vfov:            _settings.SensorVFov,
                sensorModel:     _settings.SensorName));
        }

        private void StartSensorCotTimer()
        {
            _sensorCotTimer?.Stop();
            _sensorCotTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(10) };
            _sensorCotTimer.Tick += (s, e) => SendSensorCot();
            _sensorCotTimer.Start();
        }

        private void StopSensorCotTimer()
        {
            _sensorCotTimer?.Stop();
            _sensorCotTimer = null;
        }

        private void OnStopStream()
        {
            _streamingService.Stop();
            OnStreamStopped();
        }

        private void OnStreamStopped()
        {
            _klvService?.Stop();

            IsStreaming        = false;
            StreamStatusHub.IsStreaming = false; // drive the floating status widget
            StreamDotColor     = Brushes.Red;
            BitrateText        = "";
            RecBadgeVisibility = Visibility.Collapsed;
            StopStreamTimer();
            LockSource(false);
            StopStreamCommand.RaiseCanExecuteChanged();

            RefreshStreamUrlDisplay();

            // Delay preview restart so the streaming FFmpeg fully releases the camera
            System.Threading.Tasks.Task.Delay(1000).ContinueWith(_ =>
                Application.Current?.Dispatcher.InvokeAsync(() =>
                {
                    _frozenPreviewBitmap = null;
                    UpdatePreview();
                }));
        }

        // ── CoT sending via WinTAK ───────────────────────────────────────────────

        private void SendCot(string cotXml)
        {
            try
            {
                var doc = new XmlDocument();
                doc.LoadXml(cotXml);
                _cotSender.Send(doc);
            }
            catch { }
        }

        // ── Timers ───────────────────────────────────────────────────────────────

        private void StartStreamTimer()
        {
            _streamStart = DateTime.Now;
            _streamTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            _streamTimer.Tick += (s, e) =>
                StreamElapsedText = (DateTime.Now - _streamStart).ToString(@"hh\:mm\:ss");
            _streamTimer.Start();
        }

        private void StopStreamTimer()
        {
            _streamTimer?.Stop();
            _streamTimer = null;
            StreamElapsedText = "";
        }

        // ── WinTAK identity ──────────────────────────────────────────────────────

        private (string uid, string callsign) GetSelfIdentity()
        {
            try
            {
                var doc = _locationService.GetPositionDocument();
                if (doc?.DocumentElement != null)
                {
                    string uid = doc.DocumentElement.GetAttribute("uid");
                    var contact = doc.SelectSingleNode("//contact") as System.Xml.XmlElement;
                    string callsign = contact?.GetAttribute("callsign") ?? "";
                    if (!string.IsNullOrEmpty(uid))
                        return (uid, callsign);
                }
            }
            catch { }
            return (_settings.Uid, "WinTAK-ICU");
        }

        // ── Settings ─────────────────────────────────────────────────────────────

        private void OnOpenSettings()
        {
            var win = new SettingsWindow(_settings);
            win.Owner = Application.Current?.MainWindow;
            if (win.ShowDialog() == true)
            {
                _settings.Save();
                InitializeServices(); // ends a running stream, so it can't outlive a changed source
                RefreshStreamUrlDisplay();
                NotifySource();
                ShowSourceStatus();
                UpdatePreview();
            }
        }

        private void OnRefreshDevices()
        {
            var devices = StreamingService.EnumerateVideoDevices(_settings.FfmpegPath);
            Application.Current?.Dispatcher.InvokeAsync(() =>
            {
                if (_source.IsLocked) return; // a stream started meanwhile
                _source.Refresh(CameraDevices, devices);
                NotifySource();
                UpdatePreview();
                ShowSourceStatus();
            });
        }

        private void OnApplyLocation()
        {
            string problem = ManualPosition.Parse(ManualLat, ManualLon, ManualAlt, _alt,
                CultureInfo.CurrentCulture, out ManualPosition typed);
            if (problem != null)
            {
                StatusText = problem;
                return;
            }
            _manualPosition = true;
            SetPosition(typed.Latitude, typed.Longitude, typed.Altitude);
            UseGpsCommand.RaiseCanExecuteChanged();
            UpdateGpsStatus();
            SendSensorCot(); // move the marker now, not at the next 10 s tick
            StatusText = "Using the typed position until you press Use GPS";
        }

        private void OnUseGps()
        {
            _manualPosition = false;
            UseGpsCommand.RaiseCanExecuteChanged();
            SyncPositionFromService();
            UpdateGpsStatus();
            SendSensorCot();
            StatusText = "Using the position from WinTAK";
        }

        private void RefreshStreamUrlDisplay()
        {
            StreamUrlDisplay = _settings?.DisplayStreamUrl ?? "";
            StreamUrlLink    = _settings?.PublicStreamUrl ?? "";
        }

        private void OnCopyStreamUrl()
        {
            string url = StreamUrlLink;
            if (string.IsNullOrWhiteSpace(url)) return;
            try
            {
                Clipboard.SetText(url);
                StatusText = "Stream URL copied to clipboard";
            }
            catch
            {
                // Clipboard can transiently fail if another process holds it — non-fatal.
                StatusText = "Could not copy stream URL";
            }
        }
    }
}
