using System.Collections.Generic;
using System.Text;
using ICUVideoStreamer.Services;
using Xunit;

namespace ICUVideoStreamer.Tests
{
    // Checks the packet against MISB ST 0601. The position is made up.
    public class KlvPacketTests
    {
        private static readonly byte[] Packet =
            KlvService.BuildPacket(30, -40, 100, 90, 0, 60, 34, "WinTAK-ICU");

        [Fact]
        public void ChecksumAddsUpPairsOfBytes()
        {
            Assert.Equal(0x0807, KlvService.Checksum(new byte[] { 1, 3, 2, 4, 5 }, 5));
            Assert.Equal(1, KlvService.Checksum(new byte[] { 0xFF, 0xFF, 0, 2 }, 4));
        }

        [Fact]
        public void PacketEndsWithTheChecksumOfEverythingBeforeIt()
        {
            int n = Packet.Length;
            Assert.Equal(1, Packet[n - 4]);
            Assert.Equal(2, Packet[n - 3]);
            int sum = 0;
            for (int i = 0; i < n - 2; i += 2)
                sum += Packet[i] * 256 + (i + 1 < n - 2 ? Packet[i + 1] : 0);
            Assert.Equal(sum % 65536, Packet[n - 2] * 256 + Packet[n - 1]);
        }

        [Fact]
        public void NamesAndVersionUseTheStandardsTags()
        {
            var items = Items(Packet);
            Assert.Equal("WinTAK-ICU", Encoding.UTF8.GetString(items[11]));
            Assert.Equal("Geodetic WGS84", Encoding.UTF8.GetString(items[12]));
            Assert.Equal(new byte[] { 17 }, items[65]);
            Assert.False(items.ContainsKey(9), "9 is airspeed");
            Assert.False(items.ContainsKey(10), "10 is the aircraft's name");
        }

        private static Dictionary<int, byte[]> Items(byte[] p)
        {
            int at = 16; // after the key
            int first = p[at++];
            if (first >= 0x80) at += first & 0x7F;
            var found = new Dictionary<int, byte[]>();
            while (at < p.Length)
            {
                int tag = p[at++];
                var value = new byte[p[at++]];
                System.Array.Copy(p, at, value, 0, value.Length);
                at += value.Length;
                found[tag] = value;
            }
            return found;
        }
    }
}
