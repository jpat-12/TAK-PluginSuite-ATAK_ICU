package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.rtmp.FakeRtmpServer;
import com.atakmap.android.icu.serve.rtmp.FakeRtmpServer.Mode;

import org.junit.After;
import org.junit.Test;

/** Pushing to servers that don't answer, refuse the stream or drop it. */
public class PushConnectionTest {

    private static final byte[] SPS = {0, 0, 0, 1, 0x67, 0x42, 0, 0x1F, 1}, PPS = {0, 0, 0, 1, 0x68, 1};
    private static final byte[] KEY = {0, 0, 0, 1, 0x65, 1, 2, 3};

    private FakeRtmpServer server;
    private Transport push;

    private void start(Mode mode, boolean rtsp) throws Exception {
        server = new FakeRtmpServer(mode);
        MediaServerConfig c = new MediaServerConfig();
        c.host = "127.0.0.1";
        c.serverPort = server.port();
        RedialBackoff quick = new RedialBackoff(20, 40);
        push = rtsp ? new RtspPushTransport(c, quick) : new RtmpPushTransport(c, quick);
        EncoderConfig cfg = new EncoderConfig();
        cfg.streamAudio = false;
        push.start(cfg);
        push.onFormat(SPS, PPS);
    }

    @After public void tearDown() throws Exception {
        if (push != null) push.stop();
        if (server != null) server.close();
    }

    private interface Check { boolean ok(); }

    private void await(String what, int ms, Check c) throws InterruptedException {
        long end = System.nanoTime() + ms * 1_000_000L;
        while (!c.ok()) {
            assertTrue("timed out waiting: " + what + "; " + push.statusLine(), System.nanoTime() < end);
            push.onNal(KEY, true, System.nanoTime() / 1000);
            Thread.sleep(5);
        }
    }

    private static boolean dialing(String thread) {
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals(thread)) return true;
        return false;
    }

    private void silentServerIsRedialed(boolean rtsp) throws Exception {
        start(Mode.SILENT, rtsp);
        await("second dial", 9000, () -> server.connections.get() >= 2);
        assertFalse(push.isUp());
        assertTrue(push.isConnecting());
    }

    @Test public void rtmpSilentServerIsRedialed() throws Exception { silentServerIsRedialed(false); }
    @Test public void rtspSilentServerIsRedialed() throws Exception { silentServerIsRedialed(true); }

    private void stopEndsADialAtOnce(boolean rtsp, String thread) throws Exception {
        start(Mode.SILENT, rtsp);
        await("dial", 2000, () -> server.connections.get() == 1);
        push.stop();
        await("dial thread to end", 1000, () -> !dialing(thread));
        await("socket to close", 1000, server::allClosedByClient);
        assertEquals(1, server.connections.get());
        assertFalse(push.isConnecting());
    }

    @Test public void rtmpStopEndsADialAtOnce() throws Exception { stopEndsADialAtOnce(false, "ICU-RtmpConnect"); }
    @Test public void rtspStopEndsADialAtOnce() throws Exception { stopEndsADialAtOnce(true, "ICU-RtspPush"); }

    private void networkChangeRedialsAtOnce(boolean rtsp) throws Exception {
        start(Mode.SILENT, rtsp);
        await("dial", 2000, () -> server.connections.get() == 1);
        push.reconnect(null);
        await("new dial", 1000, () -> server.connections.get() == 2);
        assertTrue(push.isConnecting());
    }

    @Test public void rtmpNetworkChangeRedialsAtOnce() throws Exception { networkChangeRedialsAtOnce(false); }
    @Test public void rtspNetworkChangeRedialsAtOnce() throws Exception { networkChangeRedialsAtOnce(true); }

    private void refusalIsReported(Mode mode, String... words) throws Exception {
        start(mode, false);
        await("failure", 5000, () -> { assertFalse(push.isUp()); return push.failureReason() != null; });
        for (String w : words) assertTrue(push.failureReason(), push.failureReason().contains(w));
        assertEquals(RedialBackoff.MAX_REFUSALS, server.connections.get());
        assertFalse(push.isConnecting());
    }

    @Test public void refusedPublishIsNeverLive() throws Exception {
        refusalIsReported(Mode.REFUSE_PUBLISH, "refused", "already publishing", "NetStream.Publish.BadName");
    }

    @Test public void refusedPublishWithOnlyACode() throws Exception {
        refusalIsReported(Mode.REFUSE_PUBLISH_CODE_ONLY, "refused", "NetStream.Publish.BadName");
    }

    @Test public void refusedConnectIsNeverLive() throws Exception {
        refusalIsReported(Mode.REFUSE_CONNECT, "refused", "wrong app");
    }

    @Test public void hangingUpOnPublishIsNeverLive() throws Exception {
        start(Mode.HANG_UP, false);
        await("failure", 5000, () -> { assertFalse(push.isUp()); return push.failureReason() != null; });
        assertEquals(RedialBackoff.MAX_REFUSALS, server.connections.get());
    }

    @Test public void aServerThatKeepsDroppingTheStreamIsGivenUpOn() throws Exception {
        start(Mode.ACCEPT_THEN_DROP, false);
        await("failure", 5000, () -> push.failureReason() != null);
        assertEquals(RedialBackoff.MAX_REFUSALS, server.connections.get());
        assertTrue(push.failureReason(), push.failureReason().contains("stream path"));
        assertFalse(push.isUp());
    }

    @Test public void acceptedPublishGoesLiveAndSendsVideo() throws Exception {
        start(Mode.ACCEPT, false);
        await("live", 2000, () -> push.isUp());
        await("video", 2000, () -> server.mediaBytes.get() > 100);
        assertNull(push.failureReason());
    }

    @Test public void recoversWhenTheServerStopsRefusing() throws Exception {
        start(Mode.REFUSE_PUBLISH, false);
        await("refusal", 2000, () -> server.connections.get() >= 2);
        server.mode = Mode.ACCEPT;
        await("live", 2000, () -> push.isUp());
        assertNull(push.failureReason());
    }

    @Test public void aServerThatNeverConfirmsStillGetsTheStream() throws Exception {
        start(Mode.NO_REPLY, false);
        await("live", 7000, () -> push.isUp());
        assertEquals(1, server.connections.get());
    }

    @Test public void backoffCountsOnlyShortConnections() {
        RedialBackoff b = new RedialBackoff();
        assertFalse(b.dropped(false, 60_000));
        assertEquals("a single drop is redialed at once", 0, b.waitMs());
        for (int i = 0; i < 20; i++) assertFalse(b.dropped(false, 60_000));
        for (int i = 2; i < RedialBackoff.MAX_FAILURES; i++) assertFalse(b.dropped(false, 500));
        assertTrue(b.waitMs() > 0);
        assertTrue(b.dropped(false, 500));
        b.reset();
        assertEquals(0, b.waitMs());
    }
}
