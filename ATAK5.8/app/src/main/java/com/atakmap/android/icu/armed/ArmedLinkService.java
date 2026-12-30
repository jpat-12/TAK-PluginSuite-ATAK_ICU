package com.atakmap.android.icu.armed;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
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
import com.atakmap.android.icu.util.Prefs;

import java.security.MessageDigest;
import java.util.Arrays;

/**
 * The one door from ATAK to the armed service. It has to be exported because ATAK is a
 * different app, so <b>every message</b> is checked with {@link CallerPolicy} against the
 * sender's uid, which Android supplies and the sender can't fake.
 */
public final class ArmedLinkService extends Service implements ArmedState.Listener {

    private static final String TAG = "ICU.ArmedLink";

    static final int MSG_HELLO = 1;        // CONFIG; replies go to replyTo from then on
    static final int MSG_PANEL_LIVE = 2;   // LIVE
    static final int MSG_STOP = 3;
    static final int MSG_DISARM = 4;
    static final int MSG_START = 5;        // the panel handed its stream over
    static final int EVT_STATUS = 10;
    static final int EVT_STOP_PANEL = 11;

    static final String CONFIG = "config";
    static final String ARMED = "armed";
    static final String APPROVED = "approved";
    static final String NEEDS_ARM = "needs_arm";
    static final String LIVE = "live";
    static final String BUSY = "busy";
    static final String RECONNECTING = "reconnecting";
    static final String NOTE = "note";

    private ArmedStore store;
    private Messenger atak;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable remindIfUnarmed = () -> {
        if (store.approved() && !ArmedState.armed) ArmedCaptureService.remind(this);
    };

    @Override public void onCreate() {
        super.onCreate();
        store = new ArmedStore(this);
        ArmedState.add(this);
    }

    @Override public IBinder onBind(Intent i) {
        return new Messenger(new Handler(Looper.getMainLooper(), this::receive)).getBinder();
    }

    @Override public void onDestroy() {
        // ATAK closed or unloaded the plugin, so its panel can't be holding the camera.
        main.removeCallbacks(remindIfUnarmed);
        ArmedState.remove(this);
        ArmedState.panelLive = false;
        super.onDestroy();
    }

    private boolean receive(Message m) {
        String who = identity(m.sendingUid);
        CallerPolicy.Verdict v = CallerPolicy.judge(who, store.caller());
        if (v == CallerPolicy.Verdict.REFUSED) {
            DiagLog.w(TAG, "refused a message from uid " + m.sendingUid);
            return true;
        }
        if (v == CallerPolicy.Verdict.NEW) {
            // First contact, or ATAK was replaced by a differently signed build.
            if (m.what != MSG_HELLO) return true;
            ArmedCaptureService.disarm();
            store.setCaller(who);
        }
        switch (m.what) {
            case MSG_HELLO: hello(m); break;
            case MSG_PANEL_LIVE: ArmedState.panelLive = m.getData().getBoolean(LIVE); break;
            case MSG_STOP: ArmedCaptureService.stopStream(""); break;
            case MSG_START: ArmedCaptureService.startStream(); break;
            case MSG_DISARM:
                store.setApproved(false);
                ArmedCaptureService.disarm();
                break;
            default: break;
        }
        return true;
    }

    private void hello(Message m) {
        MediaServerConfig srv = new MediaServerConfig();
        EncoderConfig enc = new EncoderConfig();
        try {
            ConfigCodec.decode(m.getData().getString(CONFIG), srv, enc);
        } catch (IllegalArgumentException e) {
            DiagLog.w(TAG, "unreadable settings from ATAK");   // never log the text: it has the password
            return;
        }
        MediaServerConfig oldSrv = new MediaServerConfig();
        EncoderConfig oldEnc = new EncoderConfig();
        store.loadConfig(oldSrv, oldEnc);
        store.saveConfig(srv, enc);
        store.loadConfig(srv, enc);     // compare like with like
        // Same rule as a .pref import: a live stream never moves to a new place by itself.
        if (!Prefs.targetSnapshot(oldSrv, oldEnc).equals(Prefs.targetSnapshot(srv, enc)))
            ArmedCaptureService.stopStream("Settings changed. Double-press again to start.");
        atak = m.replyTo;
        onStateChanged();
        // ATAK normally re-arms by itself now. If it can't (it is in the background), say so.
        main.removeCallbacks(remindIfUnarmed);
        main.postDelayed(remindIfUnarmed, 5_000);
    }

    /** {@code package/sha256-of-signers} for the ATAK app behind a uid, or null. */
    @SuppressWarnings("deprecation")
    private String identity(int uid) {
        PackageManager pm = getPackageManager();
        String pkg = CallerPolicy.atakPackage(pm.getPackagesForUid(uid));
        if (pkg == null) return null;
        try {
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                sigs = pi.signingInfo.getApkContentsSigners();
            } else {
                sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            }
            if (sigs == null || sigs.length == 0) return null;
            String[] hex = new String[sigs.length];
            for (int i = 0; i < sigs.length; i++) {
                StringBuilder sb = new StringBuilder();
                for (byte b : MessageDigest.getInstance("SHA-256").digest(sigs[i].toByteArray()))
                    sb.append(String.format("%02x", b));
                hex[i] = sb.toString();
            }
            Arrays.sort(hex);
            return pkg + "/" + android.text.TextUtils.join("+", hex);
        } catch (Exception e) {
            DiagLog.w(TAG, "can't read ATAK's signature: " + e);
            return null;
        }
    }

    // ── To ATAK ──────────────────────────────────────────────────────────────────

    @Override public void onStateChanged() {
        MediaServerConfig srv = new MediaServerConfig();
        EncoderConfig enc = new EncoderConfig();
        store.loadConfig(srv, enc);
        Bundle b = new Bundle();
        b.putBoolean(ARMED, ArmedState.armed);
        b.putBoolean(APPROVED, store.approved());
        b.putBoolean(NEEDS_ARM, ArmedState.needsArm(ArmedState.armed, enc.streamAudio,
                ArmedState.micArmed, store.micDeclined()));
        b.putBoolean(LIVE, ArmedState.phase == ArmedState.Phase.LIVE);
        b.putBoolean(BUSY, ArmedState.phase != ArmedState.Phase.IDLE);
        b.putBoolean(RECONNECTING, ArmedState.reconnecting);
        b.putString(NOTE, ArmedState.note);
        send(EVT_STATUS, b);
    }

    @Override public void onStopPanelRequested() { send(EVT_STOP_PANEL, null); }

    private void send(int what, Bundle data) {
        if (atak == null) return;
        Message m = Message.obtain(null, what);
        if (data != null) m.setData(data);
        try {
            atak.send(m);
        } catch (RemoteException e) {
            atak = null;                    // ATAK is gone; it says hello again when it's back
            ArmedState.panelLive = false;
        }
    }
}
