package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.icu.capture.EncoderConfig;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/** The send queue between the encoder and a (possibly slow) network transport. */
public class AsyncTransportTest {

    private static final byte[] B = new byte[] {1};
    private FakeTransport fake;
    private AsyncTransport async;

    @After public void tearDown() {
        if (fake != null && fake.gate != null) fake.gate.countDown();
        if (async != null) async.stop();
    }

    private void startWith(FakeTransport t) throws Exception {
        fake = t;
        async = new AsyncTransport(t);
        async.start(new EncoderConfig());
    }

    /** Waits until the sender has delivered {@code n} media events (stop/start excluded). */
    private List<String> awaitMedia(int n) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            List<String> m = media();
            if (m.size() >= n) return m;
            Thread.sleep(5);
        }
        return media();
    }

    private List<String> media() {
        List<String> m = new ArrayList<>();
        for (String e : fake.events) if (!e.equals("start") && !e.equals("stop") && !e.equals("reconnect")) m.add(e);
        return m;
    }

    @Test public void deliversInOrderOnItsOwnThread() throws Exception {
        startWith(new FakeTransport("t"));
        async.onFormat(B, B);
        async.onNal(B, true, 1);
        async.onAudioFormat(B, 48000, 1);
        async.onAudioSample(B, 2);
        async.onNal(B, false, 3);
        async.onKlv(B, 4);
        assertEquals(Arrays.asList("format", "K1", "aformat48000", "a2", "v3", "klv4"), awaitMedia(6));
    }

    @Test public void encoderCallsNeverBlockOnASlowTransport() throws Exception {
        LogAvailable.assume();   // overflow is logged
        FakeTransport slow = new FakeTransport("slow");
        slow.gate = new CountDownLatch(1);
        startWith(slow);
        long t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) async.onNal(B, i % 30 == 0, i);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("onNal blocked for " + ms + " ms", ms < 1000);
    }

    @Test public void overflowDropsVideoUntilTheNextKeyframe() throws Exception {
        LogAvailable.assume();
        FakeTransport slow = new FakeTransport("slow");
        slow.gate = new CountDownLatch(1);
        startWith(slow);
        async.onNal(B, true, 0);                 // taken by the sender, which then blocks
        Thread.sleep(50);
        for (int i = 1; i <= 200; i++) async.onNal(B, false, i);   // overflows the 96-slot queue
        async.onNal(B, false, 500);              // still dropping: not a keyframe
        async.onNal(B, true, 600);               // clean GOP boundary: resumes here
        async.onNal(B, false, 601);
        slow.gate.countDown();

        List<String> got = awaitMedia(3);
        Thread.sleep(50);
        got = media();
        assertFalse(got.contains("v500"));
        int k = got.indexOf("K600");
        assertTrue("keyframe after overflow delivered: " + got, k >= 0);
        assertEquals("v601", got.get(k + 1));
        for (int i = 1; i < k; i++) assertTrue("only dropped-before video ahead of K600", got.get(i).startsWith("v"));
    }

    @Test public void codecConfigIsNeverDroppedOnOverflow() throws Exception {
        FakeTransport slow = new FakeTransport("slow");
        slow.gate = new CountDownLatch(1);
        startWith(slow);
        async.onNal(B, true, 0);
        Thread.sleep(50);
        for (int i = 1; i <= 96; i++) async.onNal(B, false, i);   // queue now full of video
        async.onFormat(B, B);                                       // must evict video, not itself
        async.onAudioFormat(B, 44100, 2);
        slow.gate.countDown();
        List<String> got = awaitMedia(10);
        Thread.sleep(50);
        got = media();
        assertTrue(got.toString(), got.contains("format"));
        assertTrue(got.toString(), got.contains("aformat44100"));
    }

    @Test public void reconnectClearsStagedFramesAndWaitsForAKeyframe() throws Exception {
        LogAvailable.assume();   // stop() logs the dropped frame
        FakeTransport slow = new FakeTransport("slow");
        slow.gate = new CountDownLatch(1);
        startWith(slow);
        async.onNal(B, true, 0);
        Thread.sleep(50);
        for (int i = 1; i <= 10; i++) async.onNal(B, false, i);
        async.reconnect(new EncoderConfig());
        async.onNal(B, false, 20);               // dropped: waiting for a keyframe
        async.onNal(B, true, 30);
        slow.gate.countDown();
        awaitMedia(2);
        Thread.sleep(50);
        List<String> got = media();
        assertEquals(Arrays.asList("K0", "K30"), got);
        assertTrue(fake.events.contains("reconnect"));
    }

    @Test public void aThrowingTransportDoesNotStopTheSender() throws Exception {
        LogAvailable.assume();   // the throw is logged
        FakeTransport flaky = new FakeTransport("flaky") {
            int n;
            @Override public void onNal(byte[] d, boolean key, long pts) {
                if (n++ == 0) throw new IllegalStateException("socket closed");
                super.onNal(d, key, pts);
            }
        };
        startWith(flaky);
        async.onNal(B, true, 1);
        async.onNal(B, false, 2);
        assertEquals(Arrays.asList("v2"), awaitMedia(1));
    }

    @Test public void statusCallsPassStraightThrough() throws Exception {
        FakeTransport t = new FakeTransport("server");
        t.connecting = true; t.auth = true; t.status = "Server RTSP: live"; t.failure = "401"; t.viewers = 3;
        t.endpoints.add(new StreamEndpoint("RTSP", "rtsp://h/x"));
        startWith(t);
        assertEquals("server", async.name());
        assertTrue(async.isConnecting());
        assertTrue(async.usingAuth());
        assertEquals("Server RTSP: live", async.statusLine());
        assertEquals("401", async.failureReason());
        assertEquals(3, async.viewerCount());
        assertSame(t.endpoints.get(0), async.endpoints().get(0));
    }

    @Test public void stopStopsTheDelegateAndDropsTheQueue() throws Exception {
        FakeTransport slow = new FakeTransport("slow");
        slow.gate = new CountDownLatch(1);
        startWith(slow);
        async.onNal(B, true, 0);
        Thread.sleep(50);
        async.onNal(B, false, 1);
        slow.gate.countDown();
        async.stop();
        async = null;
        assertTrue(fake.events.contains("stop"));
    }
}
