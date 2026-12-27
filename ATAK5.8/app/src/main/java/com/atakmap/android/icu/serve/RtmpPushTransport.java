package com.atakmap.android.icu.serve;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.rtmp.RtmpPublisher;
import com.atakmap.android.icu.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Push H.264 to a generic media backend over RTMP. Advertises the push URL as the
 * viewable URL (no assumptions about backend re-serving).
 *
 * <p>Uses the dependency-free {@link RtmpPublisher} (no native code). Dialing happens on a
 * background thread so a slow or absent server never blocks Broadcast.</p>
 *
 * <p>The connection is <b>re-established automatically</b> when it drops, whether because
 * the device changed networks or because the server went away. A publish that fails keeps
 * retrying on an exponential backoff, and only after several failures in a row
 * ({@link RedialBackoff}) does it give up and report a {@link #failureReason()} — which is what tears the
 * broadcast down and puts the reason on screen. Reporting failure on the first dropped
 * write instead would end a broadcast that a two-second handover was about to restore.</p>
 */
public class RtmpPushTransport implements Transport {

    private static final String TAG = "ICU.RtmpPush";

    private final MediaServerConfig server;
    private final RedialBackoff backoff;

    // Changes to the fields below happen under this object's lock. Sockets are opened,
    // used and closed outside it, so a slow network can't hold up stop().
    private volatile RtmpPublisher publisher;
    private RtmpPublisher dialing;        // the connection being set up, so it can be cancelled
    private volatile boolean up;
    private volatile boolean stopping;
    private volatile String  state = "idle";
    private volatile String  failReason;   // non-null only once we have stopped retrying
    private volatile boolean connecting;   // a connect loop is running

    /** Bumped by every new dial request. A dial that finishes under an older number is dropped. */
    private int generation;

    // Codec config, kept so a reconnect can re-arm the new publisher's sequence header
    // without waiting for the encoder to emit SPS/PPS again (it only does so once).
    private volatile byte[] sps, pps;

    private String host;

    public RtmpPushTransport(MediaServerConfig server) { this(server, new RedialBackoff()); }

    RtmpPushTransport(MediaServerConfig server, RedialBackoff backoff) {
        this.server = server;
        this.backoff = backoff;
    }

    @Override public String name() { return "RTMP push"; }

    @Override
    public void start(EncoderConfig config) throws Exception {
        if (!server.isConfigured())
            throw new IllegalStateException("No media server configured");

        // Sanitize the host in case a full URL was pasted.
        String h = server.host.trim();
        int scheme = h.indexOf("://");
        if (scheme >= 0) h = h.substring(scheme + 3);
        int slash = h.indexOf('/');
        if (slash >= 0) h = h.substring(0, slash);
        int colon = h.indexOf(':');
        if (colon >= 0) h = h.substring(0, colon);
        synchronized (this) {
            host       = h;
            stopping   = false;
            failReason = null;
            backoff.reset();
            beginConnect("initial publish");
        }
    }

    @Override
    public void onFormat(byte[] sps, byte[] pps) {
        this.sps = sps;
        this.pps = pps;
        RtmpPublisher p = publisher;
        if (p != null) p.setFormat(sps, pps);
    }

    @Override
    public void onNal(byte[] data, boolean keyFrame, long ptsUs) {
        RtmpPublisher p = publisher;
        if (p != null && p.isReady()) {
            p.sendVideo(data, keyFrame, ptsUs);
            return;
        }
        // The publisher closed itself on a write failure. Nothing is reaching the server,
        // so start dialing again rather than dropping frames into a dead socket forever.
        if (up && p != null) noteConnectionLost(p);
    }

    @Override
    public void stop() {
        final RtmpPublisher live, dial;
        synchronized (this) {
            stopping = true;
            up = false;
            state = "idle";
            failReason = null;
            live = publisher;
            dial = dialing;
            publisher = null;
            notifyAll();                       // wake a sleeping backoff so it exits
        }
        if (live != null) live.close();
        if (dial != null) dial.close();        // also ends a dial the server never answers
    }

    @Override
    public void reconnect(EncoderConfig config) {
        final RtmpPublisher live, dial;
        synchronized (this) {
            if (stopping) return;
            up = false;
            live = publisher;
            dial = dialing;
            publisher = null;
            state = "network changed — reconnecting…";
            backoff.reset();
            beginConnect("network changed");
        }
        // Both sockets are bound to an interface that may no longer exist.
        if (live != null) live.close();
        if (dial != null) dial.close();
    }

    private void noteConnectionLost(RtmpPublisher dead) {
        synchronized (this) {
            if (!up || publisher != dead) return;      // stopped or replaced meanwhile
            up = false;
            publisher = null;
            String why = dead.failureReason() != null ? dead.failureReason() : "connection lost";
            Log.w(TAG, "RTMP connection lost (" + why + ")");
            if (backoff.dropped(dead.endedByServer())) {
                giveUp("RTMP publish failed: " + why);
            } else {
                state = "connection lost — reconnecting…";
                beginConnect("connection lost");
            }
        }
        dead.close();
    }

    /**
     * Ask for a (re)dial. Call with the lock held. If a connect loop is already running,
     * bumping the generation is enough: it abandons its backoff or its dial and starts again.
     */
    private void beginConnect(String why) {
        if (stopping) return;
        generation++;
        notifyAll();
        if (connecting) return;
        connecting = true;
        Log.d(TAG, "dialing: " + why);
        new Thread(this::connectLoop, "ICU-RtmpConnect").start();
    }

    private void connectLoop() {
        while (true) {
            final int gen;
            final RtmpPublisher p;
            synchronized (this) {
                awaitRedial();
                if (stopping) { connecting = false; return; }
                gen   = generation;
                state = backoff.failures() == 0 ? "connecting…"
                        : "reconnecting (attempt " + (backoff.failures() + 1) + ")…";
                p = new RtmpPublisher(
                        host, server.serverPort, server.streamPath, server.streamPath);
                dialing = p;           // from here on stop() and reconnect() can close it
            }

            Exception error = null;
            try {
                p.connect();
            } catch (Exception e) {
                error = e;
            }

            final boolean live, done;
            synchronized (this) {
                dialing = null;
                boolean wanted = !stopping && gen == generation;
                live = wanted && error == null;
                if (live) {
                    publisher = p;
                    up         = true;
                    connecting = false;
                    failReason = null;
                    state      = "live";
                    backoff.connected();
                } else if (wanted) {
                    String why = error.getMessage();
                    Log.w(TAG, "RTMP dial failed: " + why);
                    if (backoff.dialFailed(error instanceof RtmpPublisher.RefusedException))
                        giveUp("RTMP publish failed: " + why);
                }
                done = wanted && !connecting;
            }
            if (live) {
                Log.d(TAG, "RTMP publish established → " + server.viewUrl());
                // The encoder emits SPS/PPS only once per broadcast, so give them to every
                // new publisher.
                byte[] s = sps, pp = pps;
                if (s != null && pp != null) p.setFormat(s, pp);
                return;
            }
            p.close();
            if (done) return;
        }
    }

    /** Sleep out the backoff, or less if a stop or a fresh dial request arrives. */
    private void awaitRedial() {
        final int  gen   = generation;
        final long until = System.nanoTime() + backoff.waitMs() * 1_000_000L;
        while (!stopping && gen == generation) {
            long left = (until - System.nanoTime()) / 1_000_000L;
            if (left <= 0) return;
            try {
                wait(left);
            } catch (InterruptedException e) {
                return;                // nobody interrupts this thread; dial early if they do
            }
        }
    }

    /** Stop retrying and say why. Call with the lock held. */
    private void giveUp(String reason) {
        connecting = false;
        failReason = reason;
        state = "FAILED: " + reason;
        Log.w(TAG, "giving up: " + reason);
    }

    @Override
    public List<StreamEndpoint> endpoints() {
        List<StreamEndpoint> eps = new ArrayList<>();
        if (up) eps.add(new StreamEndpoint("RTMP", server.viewUrl()));
        return eps;
    }

    @Override public int viewerCount() { return -1; } // server-side; unknown from here

    @Override public boolean isConnecting() { return !up && connecting; }

    @Override public boolean isUp() { return up; }

    @Override public String failureReason() { return failReason; }

    @Override
    public String statusLine() {
        return "Server RTMP (" + server.host + ":" + server.serverPort
                + "/" + server.streamPath + "): " + state;
    }
}
