package com.atakmap.android.icu.serve;

import com.atakmap.android.icu.capture.CapturePipeline;
import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * PHASE 2 — owns the active {@link Transport}s and fans the encoded stream out to all
 * of them. Implements {@link CapturePipeline.Sink}, so the capture pipeline feeds SPS/PPS
 * and NAL units straight through to every enabled transport.
 *
 * <p>Register whichever transports the operator has enabled (on-device RTSP by default;
 * RTMP-push / SRT when a media server is configured), then {@link #startAll}.</p>
 */
public class TransportManager implements CapturePipeline.Sink {

    private static final String TAG = "ICU.TransportManager";

    private final CopyOnWriteArrayList<Transport> transports = new CopyOnWriteArrayList<>();

    public interface ErrorListener { void onTransportError(String name, String message); }
    private ErrorListener errorListener;
    public void setErrorListener(ErrorListener l) { this.errorListener = l; }

    /** Every transport is wrapped in {@link AsyncTransport}: media delivery runs on
     *  the transport's own sender thread, so a blocking socket can NEVER stall the
     *  encoder drain thread (and with it capture + the local recording). */
    public void register(Transport t) { transports.add(new AsyncTransport(t)); }
    public void clear() { transports.clear(); }

    /** Transports still registered — {@link #startAll} drops any that failed to start.
     *  Zero means nothing is being published, however healthy the encoder looks. */
    public int activeCount() { return transports.size(); }

    /** Start every registered transport; a failure in one doesn't stop the others. */
    public void startAll(EncoderConfig config) {
        for (Transport t : transports) {
            try {
                t.start(config);
                Log.d(TAG, "started transport: " + t.name());
            } catch (Exception e) {
                Log.w(TAG, "transport failed: " + t.name() + " — " + e.getMessage());
                transports.remove(t);
                if (errorListener != null) errorListener.onTransportError(t.name(), e.getMessage());
            }
        }
    }

    public void stopAll() {
        for (Transport t : transports) {
            try { t.stop(); } catch (Exception ignored) {}
        }
    }

    /**
     * The default network moved. Tell every transport to drop whatever socket it is holding
     * and dial again — the old one is bound to an interface that no longer exists and will
     * never carry another byte. Returns immediately; transports redial in the background.
     */
    public void reconnectAll(EncoderConfig config) {
        for (Transport t : transports) {
            try {
                t.reconnect(config);
            } catch (Exception e) {
                Log.w(TAG, "reconnect failed: " + t.name() + " — " + e.getMessage());
            }
        }
    }

    /** True while any transport is dialing and has nothing usable yet, so the pane can say
     *  "reconnecting" instead of reporting a confident LIVE over a dead connection. */
    public boolean reconnecting() {
        for (Transport t : transports) if (t.isConnecting()) return true;
        return false;
    }

    /** True when there is a transport and every one can carry video right now. */
    public boolean delivering() {
        for (Transport t : transports) if (!t.isUp()) return false;
        return !transports.isEmpty();
    }

    // ── CapturePipeline.Sink ────────────────────────────────────────────────────

    @Override
    public void onFormat(byte[] sps, byte[] pps) {
        for (Transport t : transports) t.onFormat(sps, pps);
    }

    @Override
    public void onNal(byte[] data, boolean keyFrame, long ptsUs) {
        for (Transport t : transports) t.onNal(data, keyFrame, ptsUs);
    }

    @Override
    public void onAudioFormat(byte[] asc, int sampleRate, int channels) {
        for (Transport t : transports) t.onAudioFormat(asc, sampleRate, channels);
    }

    @Override
    public void onAudioSample(byte[] aac, long ptsUs) {
        for (Transport t : transports) t.onAudioSample(aac, ptsUs);
    }

    /** Fed by {@code share.KlvTelemetryEmitter}, not by {@link CapturePipeline} — KLV is
     *  synthesized from position/orientation sensors, not derived from the encoder. */
    public void onKlv(byte[] klvPacket, long ptsUs) {
        for (Transport t : transports) t.onKlv(klvPacket, ptsUs);
    }

    // ── Status ──────────────────────────────────────────────────────────────────

    /** De-duplicated list of every viewable endpoint across all transports. */
    public List<StreamEndpoint> allEndpoints() {
        List<StreamEndpoint> out = new ArrayList<>();
        for (Transport t : transports) out.addAll(t.endpoints());
        return out;
    }

    /** One status line per transport (skips nulls). */
    public List<String> statusLines() {
        List<String> out = new ArrayList<>();
        for (Transport t : transports) {
            String s = t.statusLine();
            if (s != null) out.add(s);
        }
        return out;
    }

    /** True when any active transport is authenticated (drives the pane's "Using Auth"
     *  badge). False for an open on-device server and anonymous pushes. */
    public boolean usingAuth() {
        for (Transport t : transports) if (t.usingAuth()) return true;
        return false;
    }

    /** First terminal failure reason among transports (e.g. RTSP publish auth rejected),
     *  or null if none have failed. Lets the pane replace a false "LIVE" with the reason. */
    public String failureReason() {
        for (Transport t : transports) {
            String r = t.failureReason();
            if (r != null) return r;
        }
        return null;
    }

    public int totalViewers() {
        int sum = 0;
        for (Transport t : transports) {
            int v = t.viewerCount();
            if (v > 0) sum += v;
        }
        return sum;
    }
}
