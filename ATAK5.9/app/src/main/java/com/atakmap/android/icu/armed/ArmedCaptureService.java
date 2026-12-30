package com.atakmap.android.icu.armed;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.atakmap.android.icu.capture.CapturePipeline;
import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.plugin.R;
import com.atakmap.android.icu.serve.MediaServerConfig;
import com.atakmap.android.icu.serve.OnDeviceRtspTransport;
import com.atakmap.android.icu.serve.RtmpPushTransport;
import com.atakmap.android.icu.serve.RtspPushTransport;
import com.atakmap.android.icu.serve.SrtTransport;
import com.atakmap.android.icu.serve.TransportManager;
import com.atakmap.android.icu.util.DiagLog;
import com.atakmap.android.icu.util.GravityRotation;
import com.atakmap.android.icu.util.NetworkMonitor;
import com.atakmap.android.icu.util.PowerPressDetector;

import java.io.File;

/**
 * Waits for a double press of the power button and streams, with the screen dark or the
 * phone locked.
 *
 * <p>Runs in the plugin's <b>own app process</b>, not inside ATAK. Android only lets an app
 * use the camera from the background through a camera foreground service that was started
 * while the app was on screen, and a plugin can't add such a service to ATAK. So
 * {@link ArmActivity} starts this one while it is visible ("arming"), and it then keeps
 * its camera access for as long as it runs. The camera itself stays closed until a double
 * press.</p>
 *
 * <p>No ATAK class exists in this process. Everything reachable from here logs through
 * {@code util.Log} and must not import ATAK. The map marker and server feed listing are
 * done by ATAK's side, through {@link ArmedLinkService}.</p>
 *
 * <p>Not exported: only this app can start it. All fields are main-thread only.</p>
 */
public final class ArmedCaptureService extends Service {

    private static final String TAG = "ICU.Armed";

    private static final String ARM    = "com.atakmap.android.icu.armed.ARM";
    private static final String DISARM = "com.atakmap.android.icu.armed.DISARM";
    private static final String STOP   = "com.atakmap.android.icu.armed.STOP_STREAM";

    static final String CHANNEL = "icu_armed";
    private static final int NOTE_ID = 1001;

    private static final long TICK_MS = 500;
    /** How often to ask whether a second press has put the phone back to sleep. */
    private static final long ASLEEP_CHECK_MS = 40;
    /** No video for this long means the camera is not really ours. */
    private static final long STALL_MS = 12_000;
    /** A network camera has to be dialled first. */
    private static final long STALL_NETWORK_MS = 25_000;

    private static final long[] PULSE_LIVE    = { 0, 400 };
    private static final long[] PULSE_STOPPED = { 0, 150, 120, 150 };
    private static final long[] PULSE_FAILED  = { 0, 60, 80, 60, 80, 60 };

    private static ArmedCaptureService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final PowerPressDetector presses = new PowerPressDetector();
    private final MediaServerConfig server = new MediaServerConfig();
    private EncoderConfig config = new EncoderConfig();

    private CapturePipeline pipeline;
    private TransportManager transports;
    private NetworkMonitor network;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private boolean listening;

    /** Bumped on every start and stop, so late callbacks from an earlier run are dropped. */
    private int run;
    private volatile long lastFrameMs;
    private volatile boolean gotFrame;
    private long screenOnMs;
    private boolean retried;

    // ── Entry points (same process) ──────────────────────────────────────────────

    /** Call only from a visible activity: that is what earns the camera access. */
    static void arm(Context ctx) { ctx.startService(intent(ctx, ARM)); }

    static void disarm() {
        if (instance != null) instance.shutDown();
    }

    /** Same as a double press, for a stream the panel hands over as the screen goes off. */
    static void startStream() {
        if (instance != null && ArmedState.armed && ArmedState.phase == ArmedState.Phase.IDLE)
            instance.start();
    }

    static void stopStream(String why) {
        if (instance != null && ArmedState.phase != ArmedState.Phase.IDLE) instance.stop(why, PULSE_STOPPED);
    }

    private static Intent intent(Context ctx, String action) {
        return new Intent(ctx, ArmedCaptureService.class).setAction(action);
    }

    // ── Service ──────────────────────────────────────────────────────────────────

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        try {
            DiagLog.init(new File(getExternalFilesDir(null), "logs"));
        } catch (Throwable ignored) { }     // diagnostics only
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String action = i == null ? null : i.getAction();
        if (ARM.equals(action)) goArmed();
        else if (DISARM.equals(action)) {
            new ArmedStore(this).setApproved(false);   // the user turned it off here
            shutDown();
        }
        else if (STOP.equals(action)) stopStream("");
        // Never restarted by Android on its own: a service started from the background gets
        // no camera, so it would look armed and then fail when it is needed.
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        endStream();
        if (listening) {
            try { unregisterReceiver(screen); } catch (Throwable ignored) { }
            main.removeCallbacks(asleepCheck);
            listening = false;
        }
        instance = null;
        ArmedState.armed = false;
        ArmedState.micArmed = false;
        ArmedState.changed();
        super.onDestroy();
    }

    private void goArmed() {
        reload();
        boolean mic = config.streamAudio && granted(android.Manifest.permission.RECORD_AUDIO);
        try {
            goForeground(mic);
        } catch (RuntimeException e) {
            // SecurityException, or ForegroundServiceStartNotAllowedException (API 31+)
            DiagLog.w(TAG, "arming refused by Android: " + e);
            ArmedState.note = "Android refused camera access. Open ATAK and arm again.";
            stopSelf();
            ArmedState.changed();
            return;
        }
        if (!listening) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            registerReceiver(screen, f);       // system-only broadcasts, so no export flag
            listening = true;
        }
        presses.reset();
        ArmedState.armed = true;
        ArmedState.micArmed = mic;
        if (ArmedState.phase == ArmedState.Phase.IDLE) ArmedState.note = "";
        DiagLog.d(TAG, "armed, mic=" + mic);
        cancelReminder(this);
        ArmedState.changed();
    }

    private void goForeground(boolean mic) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
            if (mic) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            startForeground(NOTE_ID, note(), types);
        } else {
            startForeground(NOTE_ID, note());
        }
    }

    private void shutDown() {
        endStream();
        stopForeground(true);
        stopSelf();
        ArmedState.armed = false;
        ArmedState.changed();
    }

    private boolean granted(String permission) {
        return checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void reload() {
        config = new EncoderConfig();
        new ArmedStore(this).loadConfig(server, config);
    }

    // ── The power button ─────────────────────────────────────────────────────────
    // Apps can't read the power key. Each press flips the screen, and Android announces it.

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            long now = SystemClock.elapsedRealtime();
            main.removeCallbacks(asleepCheck);
            if (Intent.ACTION_SCREEN_ON.equals(a)) {
                if (presses.onScreenOn(now)) { onDoublePress(); return; }
                screenOnMs = now;
                asleepCheck.run();
            } else if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                if (presses.onScreenOff(now)) onDoublePress();
            }
        }
    };

    /** Catches the second press of a double press that began with the screen dark: see
     *  {@link PowerPressDetector}. Runs for less than a second after the screen comes on. */
    private final Runnable asleepCheck = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            if (!pm.isInteractive()) {
                if (presses.onAsleep(now)) onDoublePress();
            } else if (now - screenOnMs < presses.windowMs()) {
                main.postDelayed(this, ASLEEP_CHECK_MS);
            }
        }
    };

    private void onDoublePress() {
        DiagLog.d(TAG, "double press, phase=" + ArmedState.phase + " panelLive=" + ArmedState.panelLive);
        if (ArmedState.panelLive) {            // the broadcast in ATAK's panel holds the camera
            ArmedState.requestPanelStop();
            vibrate(PULSE_STOPPED);
        } else if (ArmedState.phase == ArmedState.Phase.IDLE) {
            start();
        } else {
            stop("", PULSE_STOPPED);
        }
    }

    // ── Streaming ────────────────────────────────────────────────────────────────

    private void start() {
        reload();
        final int me = ++run;
        retried = false;
        ArmedState.phase = ArmedState.Phase.STARTING;
        ArmedState.note = "";
        publish();
        holdAwake();

        boolean netCam = EncoderConfig.CAMERA_ID_NETWORK.equals(config.cameraId);
        // USB cameras need a permission prompt on screen, which nobody would see.
        if (EncoderConfig.CAMERA_ID_USB.equals(config.cameraId)) config.cameraId = "";
        // Without the mic the push would wait for audio that never comes.
        if (!ArmedState.micArmed) config.streamAudio = false;

        if (config.rotationDegrees >= 0 || netCam) {
            begin(me);
            return;
        }
        GravityRotation.read(this, degrees -> {
            if (me != run) return;
            config.rotationDegrees = degrees;
            begin(me);
        });
    }

    private void begin(final int me) {
        if (!new ArmedStore(this).configured()) { stop("Open ICU in ATAK once to set it up", PULSE_FAILED); return; }
        final TransportManager t = new TransportManager();
        if (server.pushEnabled()) {
            switch (server.pushProtocol) {
                case RTSP: t.register(new RtspPushTransport(server)); break;
                case SRT:  t.register(new SrtTransport(server, server.serverPort)); break;
                default:   t.register(new RtmpPushTransport(server)); break;
            }
        } else {
            t.register(new OnDeviceRtspTransport());
        }
        final String[] why = { "The stream could not be opened" };
        t.setErrorListener((name, message) -> why[0] = name + ": " + message);
        t.startAll(config);
        if (t.activeCount() == 0) { stop(why[0], PULSE_FAILED); return; }
        transports = t;

        gotFrame = false;
        lastFrameMs = SystemClock.elapsedRealtime();
        final CapturePipeline p = new CapturePipeline();
        pipeline = p;
        p.setSink(t);
        p.start(this, config, null, new CapturePipeline.Listener() {
            @Override public void onStarted() { }
            @Override public void onFrame(int total) {
                gotFrame = true;
                lastFrameMs = SystemClock.elapsedRealtime();
            }
            @Override public void onError(String message) {
                main.post(() -> { if (me == run) cameraFailed(message); });
            }
        });
        network = new NetworkMonitor(this, () -> {
            if (me != run || transports == null) return;
            DiagLog.d(TAG, "network changed, reconnecting");
            transports.reconnectAll(config);
            publish();                          // ATAK re-derives the LAN address
        });
        network.start();
        main.postDelayed(tick, TICK_MS);
    }

    /** Another app (ATAK's preview, say) may still be letting go of the camera, so a first
     *  failure gets one more try. */
    private void cameraFailed(String message) {
        if (gotFrame || retried) { stop("Camera: " + message, PULSE_FAILED); return; }
        DiagLog.w(TAG, "camera: " + message + ", trying once more");
        endStream();
        ArmedState.phase = ArmedState.Phase.STARTING;
        holdAwake();
        retried = true;
        final int me = run;
        main.postDelayed(() -> { if (me == run) begin(me); }, 1_000);
    }

    /** Watches a run: when it is really live, when it stalls, when the server refuses it. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (transports == null) return;
            String failure = transports.failureReason();
            if (failure != null) { stop(failure, PULSE_FAILED); return; }

            boolean netCam = EncoderConfig.CAMERA_ID_NETWORK.equals(config.cameraId);
            long quiet = SystemClock.elapsedRealtime() - lastFrameMs;
            if (quiet > (netCam ? STALL_NETWORK_MS : STALL_MS)) {
                stop("The camera sent no video", PULSE_FAILED);
                return;
            }
            // Live means video is leaving the phone, not just that the camera opened.
            if (ArmedState.phase == ArmedState.Phase.STARTING && gotFrame && transports.delivering()) {
                ArmedState.phase = ArmedState.Phase.LIVE;
                DiagLog.d(TAG, "live");
                vibrate(PULSE_LIVE);
                publish();
            }
            boolean lost = ArmedState.phase == ArmedState.Phase.LIVE && !transports.delivering();
            if (lost != ArmedState.reconnecting) {
                ArmedState.reconnecting = lost;
                publish();
            }
            main.postDelayed(this, TICK_MS);
        }
    };

    private void stop(String why, long[] pulse) {
        endStream();
        ArmedState.note = why == null ? "" : why;
        if (!ArmedState.note.isEmpty()) DiagLog.w(TAG, "stream ended: " + ArmedState.note);
        vibrate(pulse);
        publish();
    }

    private void endStream() {
        run++;
        main.removeCallbacks(tick);
        if (network != null) { network.stop(); network = null; }
        if (pipeline != null) { pipeline.stop(); pipeline = null; }
        if (transports != null) { transports.stopAll(); transports = null; }
        releaseAwake();
        ArmedState.phase = ArmedState.Phase.IDLE;
        ArmedState.reconnecting = false;
    }

    /** Tell ATAK and refresh the notification. */
    private void publish() {
        if (ArmedState.armed) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTE_ID, note());
        }
        ArmedState.changed();
    }

    // ── Keeping the phone working while dark ─────────────────────────────────────

    @SuppressWarnings("deprecation")
    private void holdAwake() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ICU:ArmedStream");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm != null) {
                // Not LOW_LATENCY: that mode only works while the screen is on.
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ICU:ArmedStream");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }
        } catch (Throwable t) {
            DiagLog.w(TAG, "keep awake: " + t.getMessage());
        }
    }

    private void releaseAwake() {
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Throwable ignored) { }
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Throwable ignored) { }
        wifiLock = null;
        wakeLock = null;
    }

    @SuppressWarnings("deprecation")
    private void vibrate(long[] pattern) {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            // Android drops ordinary vibrations when the screen goes off; alarm ones stay.
            AudioAttributes alarm = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM).build();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                v.vibrate(VibrationEffect.createWaveform(pattern, -1), alarm);
            else v.vibrate(pattern, -1, alarm);
        } catch (Throwable t) {
            DiagLog.w(TAG, "vibrate: " + t.getMessage());
        }
    }

    // ── Notifications ────────────────────────────────────────────────────────────

    private Notification note() {
        boolean idle = ArmedState.phase == ArmedState.Phase.IDLE;
        String title = idle ? "ICU is armed"
                : ArmedState.reconnecting ? "ICU is reconnecting"
                : ArmedState.phase == ArmedState.Phase.LIVE ? "ICU is streaming" : "ICU is starting";
        String text = !idle ? "Sending to " + destination(server) + ". Double-press power to stop."
                : ArmedState.note.isEmpty() ? "Double-press the power button to start streaming."
                : "Last stream: " + ArmedState.note;
        Notification.Builder b = builder(this)
                .setSmallIcon(R.drawable.ic_broadcast)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        String label = idle ? "Disarm" : "Stop streaming";
        PendingIntent act = PendingIntent.getService(this, idle ? 1 : 2,
                intent(this, idle ? DISARM : STOP), immutable());
        b.addAction(new Notification.Action.Builder(R.drawable.ic_stop, label, act).build());
        return b.build();
    }

    static String destination(MediaServerConfig s) {
        return s.pushEnabled() ? s.host : "the local network";
    }

    /** Posted after a reboot or update, when Android won't let the service start itself.
     *  Tapping it opens the arm screen, which counts as the app being on screen. */
    static void remind(Context ctx) {
        PendingIntent open = PendingIntent.getActivity(ctx, 3,
                new Intent(ctx, ArmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), immutable());
        Notification n = builder(ctx)
                .setSmallIcon(R.drawable.ic_broadcast)
                .setContentTitle("ICU is not armed")
                .setContentText("Tap to turn power-button streaming back on.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        NotificationManager nm = (NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTE_ID + 1, n);
    }

    private static void cancelReminder(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTE_ID + 1);
    }

    private static int immutable() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? f | PendingIntent.FLAG_IMMUTABLE : f;
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder builder(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return new Notification.Builder(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                "Power-button streaming", NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(ctx, CHANNEL);
    }
}
