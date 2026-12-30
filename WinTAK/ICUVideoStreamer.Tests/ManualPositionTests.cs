// A typed position goes to every map on the server, so a wrong one is refused.
using System.Globalization;
using ICUVideoStreamer.Models;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class ManualPositionTests
    {
        private static string Parse(string lat, string lon, string alt, string culture, out ManualPosition p) =>
            ManualPosition.Parse(lat, lon, alt, 12, new CultureInfo(culture), out p);

        [Theory]
        [InlineData("41.25", "-88.5", "en-US")]
        [InlineData("41.25", "-88.5", "de-DE")] // was read as 4125
        [InlineData("41,25", "-88,5", "de-DE")]
        [InlineData(" 41,25 ", "-88,5", "en-US")]
        public void PointAndComma_BothWork(string lat, string lon, string culture)
        {
            Assert.Null(Parse(lat, lon, "", culture, out var p));
            Assert.Equal(41.25, p.Latitude);
            Assert.Equal(-88.5, p.Longitude);
            Assert.Equal(12, p.Altitude); // empty keeps the current one
        }

        [Theory]
        [InlineData("95", "10", "")]
        [InlineData("41", "-200", "")]
        [InlineData("abc", "10", "")]
        [InlineData("", "10", "")]
        [InlineData("41", "", "")]
        [InlineData("4e1", "10", "")]
        [InlineData("NaN", "10", "")]
        [InlineData("41", "10", "high")]
        [InlineData("41", "10", "20000")]
        [InlineData("41", "10", "1,234")] // 1234 or 1.234?
        [InlineData("41", "10", "1,234.5")]
        public void AnythingElse_IsRefused(string lat, string lon, string alt)
        {
            Assert.Contains("not changed", Parse(lat, lon, alt, "en-US", out var p));
            Assert.Null(p);
        }

        [Theory]
        [InlineData("250.5", "en-US", 250.5)]
        [InlineData("250,5", "de-DE", 250.5)]
        [InlineData("-3", "en-US", -3)]
        public void Altitude_IsRead(string alt, string culture, double expected)
        {
            Assert.Null(Parse("41", "10", alt, culture, out var p));
            Assert.Equal(expected, p.Altitude);
        }
    }
}
