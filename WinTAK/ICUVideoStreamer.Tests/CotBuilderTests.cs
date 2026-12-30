// Tests for the camera marker CoT built by CotBuilder. All values are synthetic.
using System;
using System.Globalization;
using System.Threading;
using System.Xml.Linq;
using ICUVideoStreamer.Cot;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class CotBuilderTests
    {
        private const string Uid = "TEST-UID-1234-SENSOR";

        private static XElement Build(string url, string callsign = "CAM-1")
        {
            var xml = CotBuilder.BuildVideoEvent(Uid, callsign, url, 38.8977, -77.0365,
                sensorAzimuth: 123.5, sensorElevation: -12.25, hfov: 61.5);
            return XDocument.Parse(xml).Root; // throws if the XML is not well-formed
        }

        private static DateTime Time(XElement ev, string attr) =>
            DateTime.ParseExact((string)ev.Attribute(attr), "yyyy-MM-dd'T'HH:mm:ss.fff'Z'",
                CultureInfo.InvariantCulture, DateTimeStyles.AdjustToUniversal | DateTimeStyles.AssumeUniversal);

        [Fact]
        public void Event_IsACameraMarker_ThatGoesStaleAfterAMinute()
        {
            var ev = Build("rtsp://192.0.2.10:8554/live/cam1");
            Assert.Equal("b-m-p-s-p-loc", (string)ev.Attribute("type"));
            Assert.Equal(Uid, (string)ev.Attribute("uid"));
            Assert.Equal(Time(ev, "time"), Time(ev, "start"));
            Assert.Equal(TimeSpan.FromMinutes(1), Time(ev, "stale") - Time(ev, "time"));
        }

        [Fact]
        public void Detail_DescribesStreamAndCameraDirection()
        {
            const string url = "rtsp://192.0.2.10:8554/live/cam1";
            var detail = Build(url).Element("detail");

            Assert.Equal("CAM-1", (string)detail.Element("contact").Attribute("callsign"));
            Assert.Equal(url, (string)detail.Element("__video").Attribute("url"));
            Assert.Equal(Uid + "-VIDEO", (string)detail.Element("__video").Attribute("uid"));

            var ce = detail.Element("ConnectionEntry");
            Assert.Equal("rtsp", (string)ce.Attribute("protocol"));
            Assert.Equal("192.0.2.10", (string)ce.Attribute("address"));
            Assert.Equal("8554", (string)ce.Attribute("port"));
            Assert.Equal("/live/cam1", (string)ce.Attribute("path"));

            Assert.Equal("123.5000", (string)detail.Element("sensor").Attribute("azimuth"));
            Assert.Equal("61.5000", (string)detail.Element("sensor").Attribute("fov"));
            Assert.Equal("-12.2500", (string)detail.Element("device").Attribute("pitch"));
        }

        [Theory]
        [InlineData("rtsp://user:secret@192.0.2.10:8554/live")]
        [InlineData("rtmp://192.0.2.10:1935/live?user=u&pass=secret")]
        [InlineData("srt://192.0.2.10:8890?streamid=publish:cam1:u:secret&passphrase=secret")]
        public void Credentials_NeverAppearInTheEvent(string url) =>
            Assert.DoesNotContain("secret", Build(url).ToString());

        [Fact]
        public void SpecialCharacters_AreEscaped()
        {
            var ev = Build("rtsp://192.0.2.10:8554/live?a=1&b=2", "Cam \"A\" <1> & 2");
            Assert.Equal("Cam \"A\" <1> & 2",
                (string)ev.Element("detail").Element("contact").Attribute("callsign"));
        }

        [Theory]
        [InlineData("de-DE")] // decimal comma
        [InlineData("fi-FI")] // '.' as time separator
        [InlineData("th-TH")] // Buddhist calendar
        public void Output_DoesNotDependOnWindowsRegionalSettings(string culture)
        {
            var saved = Thread.CurrentThread.CurrentCulture;
            try
            {
                Thread.CurrentThread.CurrentCulture = new CultureInfo(culture);
                var ev = Build("rtsp://192.0.2.10:8554/live");
                Assert.Equal("38.8977000", (string)ev.Element("point").Attribute("lat"));
                Assert.Equal("-77.0365000", (string)ev.Element("point").Attribute("lon"));
                Assert.Equal("123.5000", (string)ev.Element("detail").Element("sensor").Attribute("azimuth"));
                Assert.InRange(Time(ev, "time").Year, DateTime.UtcNow.Year - 1, DateTime.UtcNow.Year + 1);
            }
            finally
            {
                Thread.CurrentThread.CurrentCulture = saved;
            }
        }
    }
}
