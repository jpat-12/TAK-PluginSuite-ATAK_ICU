package com.atakmap.android.icu.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.atakmap.android.icu.serve.MediaServerConfig;

import org.junit.Test;

/**
 * Credentials in scanned stream URLs, encoded the way tools/icu-qr-generator.html encodes
 * them ({@code encodeURIComponent}) and typed raw. All hosts and credentials are made up.
 */
public class StreamUrlParserTest {

    /** A made-up password holding every reserved character, percent-encoded. */
    private static final String FAKE_ENCODED = "p%23ss%3Aw%2Fd%3F";

    @Test public void rtspUserinfoIsDecoded() {
        StreamUrlParser.Parsed p = StreamUrlParser.parse(
                "rtsp://pub%40ops:" + FAKE_ENCODED + "@media.example.invalid:8554/cam7");
        assertEquals(MediaServerConfig.PushProtocol.RTSP, p.protocol);
        assertEquals("media.example.invalid", p.host);
        assertEquals(8554, p.port);
        assertEquals("cam7", p.path);
        assertEquals("pub@ops", p.username);
        assertEquals("p#ss:w/d?", p.password);
    }

    @Test public void rtspPlusInPasswordStaysPlus() {
        assertEquals("a+b", StreamUrlParser.parse("rtsp://u:a+b@h:8554/x").password);
        assertEquals("a+b", StreamUrlParser.parse("rtsp://u:a%2Bb@h:8554/x").password);
    }

    @Test public void rtspRawReservedCharactersInPasswordStillParse() {
        StreamUrlParser.Parsed p = StreamUrlParser.parse("rtsp://admin:p#ss@media.example.invalid:8554/cam");
        assertEquals("media.example.invalid", p.host);
        assertEquals("cam", p.path);
        assertEquals("admin", p.username);
        assertEquals("p#ss", p.password);

        p = StreamUrlParser.parse("rtsp://admin:p@ss@10.0.0.5:8554/live");
        assertEquals("10.0.0.5", p.host);
        assertEquals("p@ss", p.password);
    }

    @Test public void rtspWithoutCredentials() {
        StreamUrlParser.Parsed p = StreamUrlParser.parse("rtsp://10.0.0.5:8554/live?name=Cam%201");
        assertNull(p.username);
        assertNull(p.password);
        assertEquals("Cam 1", p.name);
    }

    @Test public void rtmpQueryCredentialsDecodeLikeAForm() {
        // MediaMTX reads RTMP ?user=&pass= as a form query, where '+' is a space; the QR
        // generator therefore sends '+' as %2B.
        StreamUrlParser.Parsed p = StreamUrlParser.parse(
                "rtmp://media.example.invalid:1935/live?user=pub&pass=p%23s%26s%2B1");
        assertEquals(MediaServerConfig.PushProtocol.RTMP, p.protocol);
        assertEquals("pub", p.username);
        assertEquals("p#s&s+1", p.password);
    }

    @Test public void srtStreamIdCredentialsDecodeEachPart() {
        StreamUrlParser.Parsed p = StreamUrlParser.parse(
                "srt://media.example.invalid:8890?streamid=publish:cam%3A1:pub:p%23s%3Ass+x&passphrase=long%23phrase1");
        assertEquals(MediaServerConfig.PushProtocol.SRT, p.protocol);
        assertEquals("cam:1", p.path);
        assertEquals("pub", p.username);
        assertEquals("p#s:ss+x", p.password);
        assertEquals("long#phrase1", p.passphrase);
    }

    @Test public void defaultPortsPerProtocol() {
        assertEquals(8554, StreamUrlParser.parse("rtsp://h/x").port);
        assertEquals(1935, StreamUrlParser.parse("rtmp://h/x").port);
        assertEquals(8890, StreamUrlParser.parse("srt://h?streamid=read:x").port);
    }

    @Test(expected = IllegalArgumentException.class)
    public void unsupportedScheme() { StreamUrlParser.parse("http://h/x"); }

    @Test(expected = IllegalArgumentException.class)
    public void missingHost() { StreamUrlParser.parse("rtsp:///x"); }
}
