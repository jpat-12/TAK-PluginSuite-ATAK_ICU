package com.atakmap.android.icu.serve.rtsp;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The Digest {@code username="…"} value must stay one quoted-string. */
public class RtspPusherQuotingTest {

    @Test public void plainNamesAreUnchanged() {
        assertEquals("publisher", RtspPusher.quoted("publisher"));
        assertEquals("p#u@x:y/z?", RtspPusher.quoted("p#u@x:y/z?"));
        assertEquals("", RtspPusher.quoted(null));
    }

    @Test public void quotesAndBackslashesAreEscaped() {
        assertEquals("a\\\"b", RtspPusher.quoted("a\"b"));
        assertEquals("a\\\\b", RtspPusher.quoted("a\\b"));
        assertEquals("\\\\\\\"", RtspPusher.quoted("\\\""));
    }
}
