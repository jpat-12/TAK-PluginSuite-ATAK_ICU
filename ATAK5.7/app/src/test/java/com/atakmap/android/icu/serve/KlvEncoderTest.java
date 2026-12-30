package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

/** Checks the packet against MISB ST 0601. The position is made up. */
public class KlvEncoderTest {
    private static final byte[] PACKET =
            KlvEncoder.build(30, -40, 100, 90, 0, 0, 60, 34, "ATAK-ICU");

    @Test public void checksumAddsUpPairsOfBytes() {
        // 0x0103 + 0x0204 + 0x0500
        assertEquals(0x0807, KlvEncoder.checksum(new byte[] { 1, 3, 2, 4, 5 }, 5));
        // 0xFFFF + 0x0002 wraps round
        assertEquals(1, KlvEncoder.checksum(new byte[] { -1, -1, 0, 2 }, 4));
    }

    @Test public void packetEndsWithTheChecksumOfEverythingBeforeIt() {
        int n = PACKET.length;
        assertEquals(1, PACKET[n - 4]);
        assertEquals(2, PACKET[n - 3]);
        int sum = 0;
        for (int i = 0; i < n - 2; i += 2)
            sum += (PACKET[i] & 0xFF) * 256 + (i + 1 < n - 2 ? PACKET[i + 1] & 0xFF : 0);
        assertEquals(sum % 65536, (PACKET[n - 2] & 0xFF) * 256 + (PACKET[n - 1] & 0xFF));
    }

    @Test public void namesAndVersionUseTheStandardsTags() {
        Map<Integer, byte[]> items = items(PACKET);
        assertEquals("ATAK-ICU", new String(items.get(11), StandardCharsets.UTF_8));
        assertEquals("Geodetic WGS84", new String(items.get(12), StandardCharsets.UTF_8));
        assertArrayEquals(new byte[] { 17 }, items.get(65));
        assertFalse("9 is airspeed", items.containsKey(9));
        assertFalse("10 is the aircraft's name", items.containsKey(10));
    }

    private static Map<Integer, byte[]> items(byte[] p) {
        int at = 16; // after the key
        int first = p[at++] & 0xFF;
        if (first >= 0x80) at += first & 0x7F;
        Map<Integer, byte[]> found = new LinkedHashMap<>();
        while (at < p.length) {
            int tag = p[at++];
            byte[] value = new byte[p[at++]];
            System.arraycopy(p, at, value, 0, value.length);
            at += value.length;
            found.put(tag, value);
        }
        return found;
    }
}
