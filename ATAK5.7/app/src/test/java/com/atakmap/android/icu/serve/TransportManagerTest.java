package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.icu.capture.EncoderConfig;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Fan-out to every registered transport, and the pane's aggregate status. */
public class TransportManagerTest {

    private final TransportManager tm = new TransportManager();

    @After public void tearDown() { tm.stopAll(); }

    private static void await(FakeTransport t, String event) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (!t.events.contains(event) && System.currentTimeMillis() < deadline) Thread.sleep(5);
    }

    @Test public void oneFailedTransportDoesNotStopTheOthers() throws Exception {
        LogAvailable.assume();
        FakeTransport lan = new FakeTransport("lan");
        FakeTransport bad = new FakeTransport("server");
        bad.failStart = new IllegalStateException("No media server configured");
        tm.register(lan);
        tm.register(bad);
        List<String> errors = new ArrayList<>();
        tm.setErrorListener((name, msg) -> errors.add(name + ": " + msg));

        tm.startAll(new EncoderConfig());

        assertEquals(1, tm.activeCount());
        assertEquals(Arrays.asList("server: No media server configured"), errors);
        tm.onNal(new byte[] {1}, true, 7);
        await(lan, "K7");
        assertTrue(lan.events.contains("K7"));
        assertFalse(bad.events.contains("K7"));
    }

    @Test public void mediaReachesEveryTransport() throws Exception {
        LogAvailable.assume();
        FakeTransport a = new FakeTransport("a"), b = new FakeTransport("b");
        tm.register(a);
        tm.register(b);
        tm.startAll(new EncoderConfig());
        tm.onFormat(new byte[] {1}, new byte[] {2});
        tm.onKlv(new byte[] {3}, 9);
        for (FakeTransport t : new FakeTransport[] {a, b}) {
            await(t, "klv9");
            assertEquals(Arrays.asList("start", "format", "klv9"), t.events);
        }
        tm.stopAll();
        assertTrue(a.events.contains("stop"));
        assertTrue(b.events.contains("stop"));
    }

    @Test public void aggregatesStatusAcrossTransports() {
        FakeTransport a = new FakeTransport("a"), b = new FakeTransport("b");
        a.viewers = 2; b.viewers = -1;               // -1 = unknown, not subtracted
        a.status = "LAN: 2 viewers"; b.status = null;
        a.endpoints.add(new StreamEndpoint("RTSP", "rtsp://10.0.0.2:8554/live"));
        b.endpoints.add(new StreamEndpoint("RTMP", "rtmp://h/app"));
        b.auth = true;
        b.failure = "RTMP publish failed: refused";
        tm.register(a);
        tm.register(b);

        assertEquals(2, tm.totalViewers());
        assertEquals(Arrays.asList("LAN: 2 viewers"), tm.statusLines());
        assertEquals(2, tm.allEndpoints().size());
        assertTrue(tm.usingAuth());
        assertEquals("RTMP publish failed: refused", tm.failureReason());
        assertFalse(tm.reconnecting());
        b.connecting = true;
        assertTrue(tm.reconnecting());
    }

    @Test public void healthyTransportsReportNoFailure() {
        tm.register(new FakeTransport("a"));
        assertNull(tm.failureReason());
        assertFalse(tm.usingAuth());
        assertEquals(0, tm.totalViewers());
        tm.clear();
        assertEquals(0, tm.activeCount());
    }

    @Test public void reconnectReachesEveryTransport() {
        FakeTransport a = new FakeTransport("a"), b = new FakeTransport("b");
        tm.register(a);
        tm.register(b);
        tm.reconnectAll(new EncoderConfig());
        assertTrue(a.events.contains("reconnect"));
        assertTrue(b.events.contains("reconnect"));
    }
}
