// Tests for the stream URL and settings checks. All hosts and passwords are made up.
using System.IO;
using ICUVideoStreamer.Models;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    public class AppSettingsTests
    {
        private static AppSettings Settings(string protocol, string url, bool tls = false,
                                            string user = "", string password = "") =>
            new AppSettings
            {
                StreamProtocol = protocol, StreamUrl = url, StreamKey = "", UseTls = tls,
                StreamUsername = user, StreamPassword = password
            };

        [Theory]
        [InlineData("RTMP", "rtmp://192.0.2.10/live", "rtmps://192.0.2.10/live")]
        [InlineData("RTSP", "rtsp://192.0.2.10/live", "rtsps://192.0.2.10/live")]
        public void UseTls_ChangesTheUrlScheme(string protocol, string url, string expected)
        {
            var s = Settings(protocol, url, tls: true);
            Assert.Equal(expected, s.FullStreamUrl);
            Assert.Null(s.Validate());
        }

        [Fact]
        public void PasswordWithSpecialCharacters_IsPercentEncoded()
        {
            var url = Settings("RTSP", "rtsp://192.0.2.10:8554/live", user: "u", password: "p#@:").FullStreamUrl;
            Assert.EndsWith(":p%23%40%3A" + "@192.0.2.10:8554/live", url);
        }

        [Theory]
        [InlineData("SRT", "srt://192.0.2.10:8890", true)]      // no TLS form
        [InlineData("UDP", "udp://239.2.3.1:6969", false)]      // TAK's own group
        [InlineData("UDP", "udp://239.255.0.1:6969", false)]    // a CoT port
        [InlineData("UDP", "not a url", false)]
        public void UnsafeSettings_AreRefused(string protocol, string url, bool tls) =>
            Assert.NotNull(Settings(protocol, url, tls).Validate());

        [Fact]
        public void CaCertificate_MustExistAndBePem_AndOnlyAppliesWithTls()
        {
            var s = Settings("RTMP", "rtmp://192.0.2.10/live", tls: true);
            var pem = Path.GetTempFileName();
            try
            {
                s.CertificatePath = pem;
                Assert.Equal(pem, s.TlsCaFile);
                Assert.Null(s.Validate());

                s.CertificatePath = pem + ".missing";
                Assert.Contains("not found", s.Validate());

                s.CertificatePath = "client.p12";
                Assert.Contains("PEM", s.Validate());

                s.UseTls = false;
                Assert.Null(s.TlsCaFile);
                Assert.Null(s.Validate());
            }
            finally { File.Delete(pem); }
        }
    }
}
