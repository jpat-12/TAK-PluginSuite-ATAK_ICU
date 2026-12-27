package com.atakmap.android.icu.serve;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.rtsp.RtspPusher;
import com.atakmap.android.icu.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Push H.264 to a server via RTSP publish (ANNOUNCE/RECORD, RTP interleaved over TCP).
 * The handshake needs SPS/PPS, so it runs once the first codec config arrives.
 *
 * <p>The publish is <b>re-established automatically</b> when it drops — a network handover,
 * or the server going away. Redials back off exponentially and only give up, reporting a
 * {@link #failureReason()}, after several failures in a row ({@link RedialBackoff}). Until then
 * the pane shows "reconnecting" rather than either a false LIVE or a broadcast torn down
 * over a handover that was about to succeed.</p>
 *
 * <p>Auth failures are the exception: a rejected credential will be rejected identically on
 * every retry, so those fail fast instead of burning every attempt on a certainty.</p>
 */
public class RtspPushTransport implements Transport {

    private static final String TAG = "ICU.RtspPushT";

    private final MediaServerConfig server;
    private final RedialBackoff backoff;

    // Changes to the fields below happen under this object's lock. Sockets are opened,
    // used and closed outside it, so a slow network can't hold up stop().
    private volatile RtspPusher pusher;
    private RtspPusher dialing;        // the connection being set up, so it can be cancelled
    private volatile boolean up;
    private volatile boolean stopping;
    private volatile String  state = "idle";
    private volatile String  failReason;   // non-null only once we have stopped retrying
    private volatile boolean connecting;   // a connect loop is running

    /** Bumped by every new dial request. A dial that finishes under an older number is dropped. */
    private int generation;

    // Both tracks must be known before the SDP is built. Video (SPS/PPS) always; audio
    // (AAC config) only when the operator enabled it — we wait for it before announcing.
    private volatile boolean audioExpected, audioReady;
    private byte[] vsps, vpps, aAsc;
    private int aRate, aChannels;

    public RtspPushTransport(MediaServerConfig server) { this(server, new RedialBackoff()); }

    RtspPushTransport(MediaServerConfig server, RedialBackoff backoff) {
        this.server = server;
        this.backoff = backoff;
    }

    @Override public String name() { return "RTSP push → server"; }

    @Override
    public void start(EncoderConfig config) throws Exception {
        if (!server.isConfigured()) throw new IllegalStateException("No media server configured");
        audioExpected = config.streamAudio;
        synchronized (this) {
            stopping   = false;
            failReason = null;
            backoff.reset();
            state = "waiting for keyframe…";
        }
    }

    @Override
    public void onFormat(byte[] sps, byte[] pps) {
        if (sps == null || pps == null) return;
        vsps = sps.clone();
        vpps = pps.clone();
        maybeHandshake("codec config ready");
    }

    @Override
    public void onAudioFormat(byte[] asc, int sampleRate, int channels) {
        if (asc == null || asc.length == 0) return;
        aAsc = asc.clone();
        aRate = sampleRate;
        aChannels = channels;
        audioReady = true;
        maybeHandshake("audio config ready");
    }

    /** Dial once video (and, if enabled, audio) formats are known. */
    private synchronized void maybeHandshake(String why) {
        if (stopping || up) return;
        if (vsps == null || vpps == null) return;
        if (audioExpected && !audioReady) return;   // hold for the AAC config

        generation++;
        notifyAll();                                // wake a sleeping backoff
        if (connecting) return;
        connecting = true;
        Log.d(TAG, "dialing: " + why);
        new Thread(this::connectLoop, "ICU-RtspPush").start();
    }

    private void connectLoop() {
        String h = server.host.trim();
        int scheme = h.indexOf("://");
        if (scheme >= 0) h = h.substring(scheme + 3);
        int slash = h.indexOf('/'); if (slash >= 0) h = h.substring(0, slash);
        int colon = h.indexOf(':'); if (colon >= 0) h = h.substring(0, colon);
        final String host = h;

        while (true) {
            final int gen;
            final RtspPusher p;
            synchronized (this) {
                awaitRedial();
                if (stopping) { connecting = false; return; }
                gen   = generation;
                state = backoff.failures() == 0 ? "connecting…"
                        : "reconnecting (attempt " + (backoff.failures() + 1) + ")…";
                p = new RtspPusher(host, server.serverPort, server.streamPath,
                        server.username, server.password);
                dialing = p;           // from here on stop() and reconnect() can close it
            }

            Exception error = null;
            try {
                if (audioExpected && audioReady) p.setAudio(aAsc, aRate, aChannels);
                // KLV is synthesized from sensors rather than the encoder, so there's no
                // format to wait for — announce the track unconditionally and let
                // KlvTelemetryEmitter feed it once broadcasting starts.
                p.setKlv(true);
                p.publish(vsps, vpps);
            } catch (Exception e) {
                error = e;
            }

            final boolean live, done;
            synchronized (this) {
                dialing = null;
                boolean wanted = !stopping && gen == generation;
                live = wanted && error == null;
                if (live) {
                    pusher = p;
                    up         = true;
                    connecting = false;
                    failReason = null;
                    state      = "live";
                    backoff.connected();
                } else if (wanted) {
                    String why = String.valueOf(error.getMessage());
                    Log.w(TAG, "RTSP dial failed: " + why);
                    // Bad credentials are deterministic — retrying just delays the truth.
                    boolean fatal = why.toLowerCase().contains("auth");
                    if (backoff.dialFailed(false) || fatal) giveUp(why);
                }
                done = wanted && !connecting;
            }
            if (live) {
                Log.d(TAG, "RTSP publish established");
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
    public void onAudioSample(byte[] aac, long ptsUs) {
        RtspPusher pr = pusher;
        if (up && pr != null) pr.sendAudioSample(aac, ptsUs);
    }

    @Override
    public void onNal(byte[] data, boolean keyFrame, long ptsUs) {
        RtspPusher pr = pusher;
        if (!up || pr == null) return;
        if (!pr.isAlive()) { noteConnectionLost(pr); return; }
        pr.sendNal(data, keyFrame, ptsUs);
    }

    @Override
    public void onKlv(byte[] klvPacket, long ptsUs) {
        RtspPusher pr = pusher;
        if (up && pr != null && pr.isAlive()) pr.sendKlv(klvPacket, ptsUs);
    }

    private void noteConnectionLost(RtspPusher dead) {
        synchronized (this) {
            if (!up || pusher != dead) return;         // stopped or replaced meanwhile
            up = false;
            pusher = null;
            Log.w(TAG, "RTSP publish lost (" + dead.failureReason() + ")");
            if (backoff.dropped(false)) {
                giveUp("connection keeps dropping: " + dead.failureReason());
            } else {
                state = "connection lost — reconnecting…";
                maybeHandshake("connection lost");
            }
        }
        dead.close();
    }

    @Override
    public void reconnect(EncoderConfig config) {
        final RtspPusher live, dial;
        synchronized (this) {
            if (stopping) return;
            up = false;
            live = pusher;
            dial = dialing;
            pusher = null;
            state = "network changed — reconnecting…";
            backoff.reset();
            maybeHandshake("network changed");
        }
        // Both sockets are bound to an interface that may no longer exist.
        if (live != null) live.close();
        if (dial != null) dial.close();
    }

    @Override
    public void stop() {
        final RtspPusher live, dial;
        synchronized (this) {
            stopping = true;
            up = false;
            state = "idle";
            failReason = null;
            live = pusher;
            dial = dialing;
            pusher = null;
            notifyAll();                       // wake a sleeping backoff so it exits
        }
        if (live != null) live.close();
        if (dial != null) dial.close();        // also ends a dial the server never answers
    }

    @Override
    public List<StreamEndpoint> endpoints() {
        List<StreamEndpoint> eps = new ArrayList<>();
        if (up) eps.add(new StreamEndpoint("RTSP",
                "rtsp://" + server.host + ":" + server.serverPort + "/" + server.streamPath));
        return eps;
    }

    @Override public int viewerCount() { return -1; }

    @Override
    public boolean usingAuth() {
        RtspPusher p = pusher;
        return up && p != null && p.usedAuth();
    }

    @Override public boolean isConnecting() { return !up && connecting; }

    @Override public boolean isUp() { return up; }

    @Override
    public String failureReason() { return failReason; }

    @Override
    public String statusLine() {
        return "Server RTSP (" + server.host + ":" + server.serverPort
                + "/" + server.streamPath + "): " + state;
    }
}
