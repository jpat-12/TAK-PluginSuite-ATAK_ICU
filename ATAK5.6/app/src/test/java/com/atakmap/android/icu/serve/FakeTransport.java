package com.atakmap.android.icu.serve;

import com.atakmap.android.icu.capture.EncoderConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records what reaches it; can be made to block, to stand in for a congested link. */
class FakeTransport implements Transport {

    final String name;
    final List<String> events = new CopyOnWriteArrayList<>();
    volatile CountDownLatch gate;            // when set, media calls wait on it
    volatile Exception failStart;
    volatile boolean connecting, auth;
    volatile String status, failure;
    volatile int viewers = -1;
    final List<StreamEndpoint> endpoints = new ArrayList<>();

    FakeTransport(String name) { this.name = name; }

    private void hold() {
        CountDownLatch g = gate;
        if (g != null) try { g.await(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    @Override public String name() { return name; }
    @Override public void start(EncoderConfig c) throws Exception {
        if (failStart != null) throw failStart;
        events.add("start");
    }
    @Override public void onFormat(byte[] sps, byte[] pps) { hold(); events.add("format"); }
    @Override public void onNal(byte[] d, boolean key, long pts) { hold(); events.add((key ? "K" : "v") + pts); }
    @Override public void onAudioFormat(byte[] asc, int rate, int ch) { hold(); events.add("aformat" + rate); }
    @Override public void onAudioSample(byte[] aac, long pts) { hold(); events.add("a" + pts); }
    @Override public void onKlv(byte[] klv, long pts) { hold(); events.add("klv" + pts); }
    @Override public void stop() { events.add("stop"); }
    @Override public void reconnect(EncoderConfig c) { events.add("reconnect"); }
    @Override public boolean isConnecting() { return connecting; }
    @Override public List<StreamEndpoint> endpoints() { return Collections.unmodifiableList(endpoints); }
    @Override public int viewerCount() { return viewers; }
    @Override public String statusLine() { return status; }
    @Override public boolean usingAuth() { return auth; }
    @Override public String failureReason() { return failure; }
}
