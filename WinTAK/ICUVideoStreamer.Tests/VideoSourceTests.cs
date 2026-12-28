// What the panel shows is what gets streamed. Camera names are made up.
using System;
using System.Collections.ObjectModel;
using ICUVideoStreamer.Models;
using ICUVideoStreamer.Services;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class VideoSourceTests
    {
        private static readonly string[] Cameras = { "Cam A", "Cam B" };

        private static VideoSourceSelection Opened(AppSettings s, params string[] connected)
        {
            var source = new VideoSourceSelection(s);
            source.Refresh(new ObservableCollection<string>(), connected);
            return source;
        }

        private static string Command(AppSettings s, VideoSource source) =>
            FfmpegArguments.Build(s, source, null, new DateTime(2026, 1, 2, 3, 4, 5));

        [Fact]
        public void SavedScreenShare_IsShownAndStreamed()
        {
            var s = new AppSettings { EnableScreenShare = true, VideoDevice = "Cam A" };
            var source = Opened(s, Cameras);
            Assert.True(source.IsScreenShare);
            Assert.True(source.Current.IsScreen);
            Assert.Contains("-i desktop", Command(s, source.Current));
        }

        [Fact]
        public void ScreenShareChangedInSettings_IsShownAtOnce()
        {
            var s = new AppSettings { VideoDevice = "Cam A" };
            var source = Opened(s, Cameras);
            s.EnableScreenShare = true; // what the Settings window does
            Assert.True(source.IsScreenShare);
            Assert.True(source.Current.IsScreen);
        }

        [Fact]
        public void ACameraStream_NeverSendsTheDesktop_WhateverTheSettingsSay()
        {
            var s = new AppSettings { EnableScreenShare = true };
            string cmd = Command(s, VideoSource.ForCamera("Cam B"));
            Assert.Contains("-f dshow -i \"video=Cam B\"", cmd);
            Assert.DoesNotContain("desktop", cmd);
        }

        [Theory]
        [InlineData(true)]
        [InlineData(false)]
        public void WhileStreaming_TheShownSourceCantChange(bool screen)
        {
            var s = new AppSettings { EnableScreenShare = screen, VideoDevice = "Cam A" };
            var source = Opened(s, Cameras);
            source.IsLocked = true;
            Assert.False(source.SetScreenShare(!screen));
            Assert.False(source.SelectCamera("Cam B"));
            source.Refresh(new ObservableCollection<string>(), new[] { "Cam B" });
            Assert.Equal(screen, source.IsScreenShare);
            Assert.Equal("Cam A", source.SelectedCamera);
        }

        [Fact]
        public void SavedCamera_IsRestored_NotTheFirstOne() =>
            Assert.Equal("Cam B", Opened(new AppSettings { VideoDevice = "Cam B" }, Cameras).SelectedCamera);

        [Theory]
        [InlineData("")]
        [InlineData("Unplugged Cam")]
        public void WithoutTheSavedCamera_NoCameraIsPicked(string saved)
        {
            var s = new AppSettings { VideoDevice = saved };
            var source = Opened(s, Cameras);
            Assert.Null(source.SelectedCamera);
            Assert.Null(source.Current);
            Assert.Equal(saved, s.VideoDevice); // kept for when it is plugged in again
            Assert.Contains(saved, source.Problem(2));
        }

        [Fact]
        public void Refresh_KeepsTheCamera_WhenTheEmptiedListWritesNull()
        {
            var s = new AppSettings { VideoDevice = "Cam B" };
            var source = new VideoSourceSelection(s);
            var list = new ObservableCollection<string>(Cameras);
            source.Refresh(list, Cameras);
            list.CollectionChanged += (o, e) => source.SelectCamera(null);                      // as the ComboBox does
            list.CollectionChanged += (o, e) => source.SelectCamera(list.Count > 0 ? list[0] : null);
            source.Refresh(list, Cameras);
            Assert.Equal("Cam B", source.SelectedCamera);
            Assert.Equal("Cam B", s.VideoDevice);
        }

        [Fact]
        public void ChosenCamera_IsTheOneStreamed()
        {
            var s = new AppSettings();
            var source = Opened(s, Cameras);
            Assert.True(source.SelectCamera("Cam B"));
            Assert.Equal("Cam B", s.VideoDevice);
            Assert.Contains("video=Cam B", Command(s, source.Current));
        }
    }
}
