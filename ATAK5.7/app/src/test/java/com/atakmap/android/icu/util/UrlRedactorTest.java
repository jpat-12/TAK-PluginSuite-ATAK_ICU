package com.atakmap.android.icu.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** All hosts and credentials below are made up. */
public class UrlRedactorTest {

    @Test public void stripsUserinfo() {
        assertEquals("rtsp://10.0.0.5:8554/live?tcp",
                UrlRedactor.stripCredentials("rtsp://user:secret@10.0.0.5:8554/live?tcp"));
        assertEquals("rtmp://example.invalid:1935/app",
                UrlRedactor.stripCredentials("rtmp://user@example.invalid:1935/app"));
    }

    @Test public void stripsUserinfoWithRawAtInPassword() {
        assertEquals("rtsp://cam.local:554/stream1",
                UrlRedactor.stripCredentials("rtsp://admin:p@ss@cam.local:554/stream1"));
    }

    @Test public void stripsSecretQueryParams() {
        assertEquals("rtmp://h:1935/app/key",
                UrlRedactor.stripCredentials("rtmp://h:1935/app/key?user=u&pass=p"));
        assertEquals("rtsp://h/live?tcp",
                UrlRedactor.stripCredentials("rtsp://h/live?tcp&Password=x"));
        assertEquals("srt://h:8890?streamid=read:cam",
                UrlRedactor.stripCredentials("srt://h:8890?streamid=read:cam&passphrase=longsecret1"));
    }

    @Test public void stripsMediaMtxStreamIdCredentials() {
        assertEquals("srt://h:8890?streamid=publish:cam",
                UrlRedactor.stripCredentials("srt://h:8890?streamid=publish:cam:user:secret"));
        // Non-MediaMTX stream ids are left alone.
        assertEquals("srt://h:8890?streamid=#!::r=cam,m=publish",
                UrlRedactor.stripCredentials("srt://h:8890?streamid=#!::r=cam,m=publish"));
    }

    @Test public void leavesCleanUrlsUnchanged() {
        String[] clean = {
                "rtsp://10.0.0.5:8554/live", "rtsp://h:8554/p?tcp",
                "srt://h:8890?streamid=read:cam", "rtmp://h/app"
        };
        for (String u : clean) {
            assertEquals(u, UrlRedactor.stripCredentials(u));
            assertFalse(UrlRedactor.hasCredentials(u));
        }
        assertNull(UrlRedactor.stripCredentials(null));
    }

    @Test public void detectsCredentials() {
        assertTrue(UrlRedactor.hasCredentials("rtsp://a:b@h/x"));
        assertTrue(UrlRedactor.hasCredentials("rtmp://h/x?pass=1"));
    }

    @Test public void redactsFreeText() {
        assertEquals("DESCRIBE rtsp://***@cam.local:554/s -> 401",
                UrlRedactor.redact("DESCRIBE rtsp://admin:hunter2@cam.local:554/s -> 401"));
        assertEquals("push rtmp://h/app?user=*** &pass=***",
                UrlRedactor.redact("push rtmp://h/app?user=u1 &pass=p1"));
        assertEquals("streamid=publish:cam:***",
                UrlRedactor.redact("streamid=publish:cam:u:p"));
        assertEquals("no url here", UrlRedactor.redact("no url here"));
    }

    @Test public void stripsRawReservedCharactersInPassword() {
        assertEquals("rtsp://cam.local:554/stream1",
                UrlRedactor.stripCredentials("rtsp://admin:p#ss@cam.local:554/stream1"));
        assertEquals("rtsp://cam.local/stream1?tcp",
                UrlRedactor.stripCredentials("rtsp://admin:a/b?c@cam.local/stream1?tcp"));
        assertEquals("rtsp://cam.local/s", UrlRedactor.stripCredentials("rtsp://u:p%23ss@cam.local/s"));
    }

    @Test public void redactsRawReservedCharactersInFreeText() {
        assertEquals("open rtsp://***@cam.local:554/s failed",
                UrlRedactor.redact("open rtsp://admin:p#ss@cam.local:554/s failed"));
        assertEquals("a rtsp://***@h1/x and rtsp://***@h2/y",
                UrlRedactor.redact("a rtsp://u:a/b@h1/x and rtsp://v:c?d@h2/y"));
        assertEquals("rtsp://cam.local:554/path@x", UrlRedactor.redact("rtsp://cam.local:554/path@x"));
    }
}
