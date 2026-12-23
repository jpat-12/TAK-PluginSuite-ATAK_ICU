package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class RtspRequestTest {

    private static InputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test public void parsesRequest() throws IOException {
        RtspRequest r = RtspRequest.read(in(
                "SETUP rtsp://10.0.0.5:8554/live/trackID=1 RTSP/1.0\r\n"
                        + "CSeq: 3\r\ntransport: RTP/AVP;unicast;client_port=5000-5001\r\n\r\n"));
        assertEquals("SETUP", r.method);
        assertEquals("3", r.cseq());
        assertEquals(1, RtspRequest.parseTrackId(r.uri));
        assertEquals(5000, RtspRequest.parseClientPort(r.header("Transport")));
    }

    @Test public void endOfStreamIsNull() throws IOException {
        assertNull(RtspRequest.read(in("")));
        assertNull(RtspRequest.read(in("OPTIONS * RTSP/1.0\r\nCSeq: 1\r\n")));   // no blank line
    }

    @Test public void rejectsOverlongLine() {
        char[] big = new char[RtspRequest.MAX_LINE + 10];
        Arrays.fill(big, 'A');
        try {
            RtspRequest.read(in(new String(big)));
            fail("expected IOException");
        } catch (IOException expected) { }
    }

    @Test public void rejectsTooManyHeaders() {
        StringBuilder sb = new StringBuilder("OPTIONS * RTSP/1.0\r\n");
        for (int i = 0; i <= RtspRequest.MAX_HEADERS; i++) sb.append("X-H: v\r\n");
        sb.append("\r\n");
        try {
            RtspRequest.read(in(sb.toString()));
            fail("expected IOException");
        } catch (IOException expected) { }
    }

    @Test public void clientPortRangeChecked() {
        assertEquals(-1, RtspRequest.parseClientPort(null));
        assertEquals(-1, RtspRequest.parseClientPort("RTP/AVP/TCP;interleaved=0-1"));
        assertEquals(-1, RtspRequest.parseClientPort("client_port=0-1"));
        assertEquals(-1, RtspRequest.parseClientPort("client_port=65535"));
        assertEquals(-1, RtspRequest.parseClientPort("client_port=99999"));
        // Would overflow Integer.parseInt if read whole; only 5 digits are taken.
        assertEquals(-1, RtspRequest.parseClientPort("client_port=99999999999999999999"));
        assertEquals(65534, RtspRequest.parseClientPort("client_port=65534-65535"));
    }

    @Test public void trackIdRangeChecked() {
        assertEquals(0, RtspRequest.parseTrackId("rtsp://h/live"));
        assertEquals(2, RtspRequest.parseTrackId("rtsp://h/live/trackID=2"));
        assertEquals(-1, RtspRequest.parseTrackId("rtsp://h/live/trackID=7"));
        assertEquals(-1, RtspRequest.parseTrackId("rtsp://h/live/trackID=99999999999999999999"));
        assertEquals(-1, RtspRequest.parseTrackId("rtsp://h/live/trackID=x"));
    }

    @Test public void cseqCannotInjectHeaders() throws IOException {
        RtspRequest r = RtspRequest.read(in("OPTIONS * RTSP/1.0\r\nCSeq: 7\rX-Evil: 1\r\n\r\n"));
        assertEquals("71", r.cseq());
        RtspRequest none = RtspRequest.read(in("OPTIONS * RTSP/1.0\r\n\r\n"));
        assertEquals("0", none.cseq());
    }

    @Test public void emptyRequestLineIsHarmless() throws IOException {
        RtspRequest r = RtspRequest.read(in("\r\n\r\n   \r\n\r\n"));
        assertEquals("", r.method);
    }
}
