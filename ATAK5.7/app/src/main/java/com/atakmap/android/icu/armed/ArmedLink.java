package com.atakmap.android.icu.armed;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;
import com.atakmap.android.icu.util.DiagLog;

/**
 * ATAK's end of the connection to the armed service, which runs in the plugin's own app.
 * Sends settings, receives status. Main thread only.
 */
public final class ArmedLink {

    private static final String TAG = "ICU.ArmedLink";

    /** What the armed service last reported. */
    public static final class Status {
        public final boolean armed, approved, needsArm, live, busy, reconnecting;
        public final String note;
        Status(Bundle b) {
            armed = b.getBoolean(ArmedLinkService.ARMED);
            approved = b.getBoolean(ArmedLinkService.APPROVED);
            needsArm = b.getBoolean(ArmedLinkService.NEEDS_ARM);
            live = b.getBoolean(ArmedLinkService.LIVE);
            busy = b.getBoolean(ArmedLinkService.BUSY);
            reconnecting = b.getBoolean(ArmedLinkService.RECONNECTING);
            String n = b.getString(ArmedLinkService.NOTE);
            note = n == null ? "" : n;
        }
        private Status() {
            armed = approved = needsArm = live = busy = reconnecting = false;
            note = "";
        }
        /** Nothing is running, or the connection is gone. */
        static Status none() { return new Status(); }
    }

    public interface Listener {
        void onArmedStatus(Status s);
        /** The user double-pressed power while the panel's own broadcast was live. */
        void onStopPanelBroadcast();
    }

    private final Context atak;
    private final String pluginPackage;
    private final Listener listener;
    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper(), this::receive));

    private Messenger service;
    private boolean bound;
    private String config;
    private boolean panelLive;
    /** Open the arm screen on the next status that needs it, even without prior approval:
     *  set when the user has just turned the setting on or saved it. */
    private boolean askUser;
    private boolean armScreenOpened;
    private Status status = Status.none();

    public ArmedLink(Context atak, String pluginPackage, Listener listener) {
        this.atak = atak;
        this.pluginPackage = pluginPackage;
        this.listener = listener;
    }

    public Status status() { return status; }

    /**
     * Apply the current settings.
     *
     * @param userAsked true from Settings → Save; false at start-up or after an import,
     *                  when an unapproved setup must not pop a screen up by itself
     */
    public void apply(boolean enabled, MediaServerConfig srv, EncoderConfig enc, boolean userAsked) {
        if (!enabled) {
            config = null;
            if (service != null) disarmAndLeave();
            else connect();                 // it may still be armed from an earlier session
            return;
        }
        config = ConfigCodec.encode(srv, enc);
        askUser = userAsked;
        armScreenOpened = false;
        if (service != null) sendHello(); else connect();
    }

    /** Tell the service whether the panel's own broadcast is using the camera. */
    public void setPanelLive(boolean live) {
        if (panelLive == live) return;
        panelLive = live;
        if (service != null) sendPanelLive();
    }

    /** Take over the stream the panel just stopped. Works only while armed. */
    public void startStream() { if (service != null) send(ArmedLinkService.MSG_START, null); }

    public void stopStream() { if (service != null) send(ArmedLinkService.MSG_STOP, null); }

    /** Off means off: nothing keeps the plugin's own process running. */
    private void disarmAndLeave() {
        send(ArmedLinkService.MSG_DISARM, null);
        dispose();
        update(Status.none());
    }

    public void dispose() {
        if (bound) {
            try { atak.unbindService(connection); } catch (Throwable ignored) { }
        }
        bound = false;
        service = null;
    }

    private void connect() {
        if (bound) return;
        try {
            Intent i = new Intent().setComponent(
                    new ComponentName(pluginPackage, ArmedLinkService.class.getName()));
            bound = atak.bindService(i, connection, Context.BIND_AUTO_CREATE);
            if (!bound) {
                DiagLog.w(TAG, "armed service not reachable");
                atak.unbindService(connection);
            }
        } catch (Throwable t) {
            DiagLog.w(TAG, "bind: " + t);
        }
    }

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            service = new Messenger(b);
            if (config == null) { disarmAndLeave(); return; }
            sendHello();
            sendPanelLive();
        }
        @Override public void onServiceDisconnected(ComponentName n) {
            // The plugin's process died. Android reconnects and calls onServiceConnected.
            service = null;
            armScreenOpened = false;
            update(Status.none());
        }
    };

    private void sendHello() {
        Bundle b = new Bundle();
        b.putString(ArmedLinkService.CONFIG, config);
        send(ArmedLinkService.MSG_HELLO, b);
    }

    private void sendPanelLive() {
        Bundle b = new Bundle();
        b.putBoolean(ArmedLinkService.LIVE, panelLive);
        send(ArmedLinkService.MSG_PANEL_LIVE, b);
    }

    private void send(int what, Bundle data) {
        Message m = Message.obtain(null, what);
        if (data != null) m.setData(data);
        m.replyTo = inbox;
        try {
            service.send(m);
        } catch (RemoteException e) {
            DiagLog.w(TAG, "send: " + e);
        }
    }

    private boolean receive(Message m) {
        if (m.what == ArmedLinkService.EVT_STATUS) update(new Status(m.getData()));
        else if (m.what == ArmedLinkService.EVT_STOP_PANEL) listener.onStopPanelBroadcast();
        return true;
    }

    private void update(Status s) {
        status = s;
        listener.onArmedStatus(s);
        if (config == null || !s.needsArm || armScreenOpened || !(askUser || s.approved)) return;
        armScreenOpened = true;
        askUser = false;
        try {
            atak.startActivity(new Intent().setComponent(
                    new ComponentName(pluginPackage, ArmActivity.class.getName())));
        } catch (Throwable t) {
            DiagLog.w(TAG, "arm screen: " + t);
        }
    }
}
