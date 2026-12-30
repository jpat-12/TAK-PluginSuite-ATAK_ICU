using System;
using System.Collections.Generic;
using System.Linq;
using ICUVideoStreamer.Models;

namespace ICUVideoStreamer.Services
{
    /// <summary>What a stream shows: the whole desktop, or one camera. Never changes once made,
    /// so a stream keeps the source the panel showed when Start was pressed.</summary>
    public sealed class VideoSource
    {
        public static readonly VideoSource Screen = new VideoSource(null);

        private VideoSource(string camera) { Camera = camera; }

        public static VideoSource ForCamera(string name)
        {
            if (string.IsNullOrWhiteSpace(name)) throw new ArgumentException("No camera name", nameof(name));
            return new VideoSource(name);
        }

        /// <summary>DirectShow device name, or null for the desktop.</summary>
        public string Camera { get; }
        public bool IsScreen => Camera == null;

        public override string ToString() => IsScreen ? "your whole screen" : Camera;
    }

    /// <summary>
    /// The one place that says what will be streamed. The panel shows it and the stream is
    /// started from it. They used to read separate copies, so a Screen Share setting saved in
    /// Settings sent the desktop while the panel showed a camera.
    /// </summary>
    public sealed class VideoSourceSelection
    {
        private readonly AppSettings _settings;
        private bool _refreshing;

        public VideoSourceSelection(AppSettings settings) { _settings = settings; }

        /// <summary>True while a stream is starting or running. The source can't change then.</summary>
        public bool IsLocked { get; set; }

        public bool IsScreenShare => _settings.EnableScreenShare;

        /// <summary>The connected camera that is selected, or null. It can differ from the saved
        /// camera (AppSettings.VideoDevice), which is kept while that camera is unplugged.</summary>
        public string SelectedCamera { get; private set; }

        /// <summary>What Start would stream now, or null when nothing is chosen.</summary>
        public VideoSource Current =>
            IsScreenShare ? VideoSource.Screen
            : SelectedCamera == null ? null
            : VideoSource.ForCamera(SelectedCamera);

        /// <summary>The user ticked or cleared Screen Share. False if the source is locked.</summary>
        public bool SetScreenShare(bool on)
        {
            if (IsLocked || on == _settings.EnableScreenShare) return false;
            _settings.EnableScreenShare = on;
            return true;
        }

        /// <summary>The user picked a camera. False if nothing changed.</summary>
        public bool SelectCamera(string name)
        {
            // Emptying the device list makes the ComboBox write null here. That isn't a choice,
            // and taking it as one lost the saved camera on every refresh.
            if (_refreshing || IsLocked || string.IsNullOrWhiteSpace(name) || name == SelectedCamera) return false;
            SelectedCamera = name;
            _settings.VideoDevice = name;
            return true;
        }

        /// <summary>
        /// Fills the list shown in the panel and selects the saved camera if it is connected.
        /// Never picks another one: that would turn on a camera nobody chose.
        /// </summary>
        public void Refresh(ICollection<string> list, IEnumerable<string> connected)
        {
            if (IsLocked) return;
            var found = connected.ToList();
            _refreshing = true;
            try
            {
                list.Clear();
                foreach (string d in found) list.Add(d);
            }
            finally { _refreshing = false; }

            SelectedCamera = !string.IsNullOrEmpty(_settings.VideoDevice) && found.Contains(_settings.VideoDevice)
                ? _settings.VideoDevice
                : null;
        }

        /// <summary>What the user has to do before a stream can start, or null.</summary>
        public string Problem(int cameraCount)
        {
            if (Current != null) return null;
            if (!string.IsNullOrEmpty(_settings.VideoDevice))
                return "Your saved camera, " + _settings.VideoDevice + ", isn't connected. Connect it and press "
                     + "Refresh Devices, or choose another camera.";
            return cameraCount > 0
                ? "Choose a camera, or tick Screen Share."
                : "No camera found. Connect one and press Refresh Devices, or tick Screen Share.";
        }
    }
}
