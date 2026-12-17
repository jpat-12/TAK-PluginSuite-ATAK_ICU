package com.atakmap.android.icu.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.icu.serve.MediaServerConfig;

import org.junit.Test;

/** Type-tolerant reads: a .pref entry with the wrong declared class costs one setting. */
public class PrefReaderTest {

    private static PrefReader reader(Object... kv) {
        FakeSharedPreferences sp = new FakeSharedPreferences();
        for (int i = 0; i < kv.length; i += 2) sp.put((String) kv[i], kv[i + 1]);
        return new PrefReader(sp);
    }

    @Test public void intAcceptsNumbersAndNumericStrings() {
        PrefReader r = reader("a", 8554, "b", "8554", "c", " 30 ", "d", "2.9", "e", 7L, "f", 1.5f);
        assertEquals(8554, r.getInt("a", 0));
        assertEquals(8554, r.getInt("b", 0));
        assertEquals(30, r.getInt("c", 0));
        assertEquals(2, r.getInt("d", 0));
        assertEquals(7, r.getInt("e", 0));
        assertEquals(1, r.getInt("f", 0));
    }

    @Test public void intFallsBackOnGarbageAbsenceAndWrongType() {
        PrefReader r = reader("a", "eighty", "b", "", "c", true);
        assertEquals(-1, r.getInt("a", -1));
        assertEquals(-1, r.getInt("b", -1));
        assertEquals(-1, r.getInt("c", -1));
        assertEquals(-1, r.getInt("missing", -1));
    }

    @Test public void booleanAcceptsCommonSpellings() {
        PrefReader r = reader("t1", true, "t2", "TRUE", "t3", "1", "t4", "yes", "t5", " on ", "t6", 1,
                "f1", false, "f2", "False", "f3", "0", "f4", "no", "f5", "off", "f6", 0);
        for (String k : new String[] {"t1", "t2", "t3", "t4", "t5", "t6"}) assertTrue(k, r.getBoolean(k, false));
        for (String k : new String[] {"f1", "f2", "f3", "f4", "f5", "f6"}) assertFalse(k, r.getBoolean(k, true));
    }

    @Test public void booleanFallsBackOnAnythingElse() {
        PrefReader r = reader("a", "maybe", "b", "");
        assertTrue(r.getBoolean("a", true));
        assertFalse(r.getBoolean("b", false));
        assertTrue(r.getBoolean("missing", true));
    }

    @Test public void stringReturnsAnyStoredTypeAsText() {
        PrefReader r = reader("a", "x", "b", 5, "c", false);
        assertEquals("x", r.getString("a", "d"));
        assertEquals("5", r.getString("b", "d"));
        assertEquals("false", r.getString("c", "d"));
        assertEquals("d", r.getString("missing", "d"));
    }

    @Test public void enumIsCaseInsensitiveWithFallback() {
        PrefReader r = reader("a", "rtmp", "b", " Srt ", "c", "HTTP", "d", 3);
        assertEquals(MediaServerConfig.PushProtocol.RTMP,
                r.getEnum("a", MediaServerConfig.PushProtocol.class, MediaServerConfig.PushProtocol.RTSP));
        assertEquals(MediaServerConfig.PushProtocol.SRT,
                r.getEnum("b", MediaServerConfig.PushProtocol.class, MediaServerConfig.PushProtocol.RTSP));
        assertEquals(MediaServerConfig.PushProtocol.RTSP,
                r.getEnum("c", MediaServerConfig.PushProtocol.class, MediaServerConfig.PushProtocol.RTSP));
        assertEquals(MediaServerConfig.PushProtocol.RTSP,
                r.getEnum("d", MediaServerConfig.PushProtocol.class, MediaServerConfig.PushProtocol.RTSP));
    }

    @Test public void hasReflectsPresence() {
        PrefReader r = reader("a", "");
        assertTrue(r.has("a"));
        assertFalse(r.has("b"));
    }
}
