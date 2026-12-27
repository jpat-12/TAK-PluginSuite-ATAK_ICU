package com.atakmap.android.icu.armed;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.atakmap.android.icu.capture.EncoderConfig;
import com.atakmap.android.icu.serve.MediaServerConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * The arm screen. Asks for the camera (this app needs its own permission, apart from
 * ATAK's), shows where the video will go, and starts {@link ArmedCaptureService}. Being on
 * screen at that moment is what lets the service use the camera later in the dark.
 *
 * <p>Once the user has approved, opening it again re-arms and closes at once. Any app can
 * open it, but nothing is armed for the first time without the user pressing Arm.</p>
 */
public final class ArmActivity extends Activity {

    private static final int REQ = 7;

    private ArmedStore store;
    private final MediaServerConfig server = new MediaServerConfig();
    private final EncoderConfig config = new EncoderConfig();
    private boolean asking;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new ArmedStore(this);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    // onResume, not onCreate: the service may only be armed while this is really on screen.
    @Override protected void onResume() {
        super.onResume();
        if (asking) return;                 // the permission dialog is covering us
        store.loadConfig(server, config);
        if (!store.configured()) {
            show("Open ICU in ATAK first",
                    "Turn on Settings, Display & power, Power button start/stop. "
                            + "This screen then opens by itself.", null, null);
        } else if (store.approved() && has(Manifest.permission.CAMERA)) {
            armAndClose();
        } else {
            showArm();
        }
    }

    private void showArm() {
        boolean audio = config.streamAudio;
        show("Stream with the power button",
                "When armed, pressing the power button twice starts streaming this phone's camera"
                        + (audio ? " and microphone" : "") + " to "
                        + ArmedCaptureService.destination(server)
                        + ", even with the screen off or the phone locked. Press twice again to stop.\n\n"
                        + "If the screen is dark, don't press too fast: Android ignores a second press "
                        + "that comes before the screen has lit up.\n\n"
                        + "One long vibration: live. Two: stopped. Three short: it could not start.\n\n"
                        + "Turn off your phone's own double-press shortcut for the power button "
                        + "(often called \"Quickly open camera\"), or it takes the press first.\n\n"
                        + "Some phones close background apps to save battery. Set ICU to unrestricted "
                        + "battery use so it stays armed.",
                "Arm", this::askPermissions);
    }

    private void askPermissions() {
        List<String> want = new ArrayList<>();
        if (!has(Manifest.permission.CAMERA)) want.add(Manifest.permission.CAMERA);
        if (config.streamAudio && !has(Manifest.permission.RECORD_AUDIO))
            want.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33 && !has("android.permission.POST_NOTIFICATIONS"))
            want.add("android.permission.POST_NOTIFICATIONS");
        if (want.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            approve();
            return;
        }
        asking = true;
        requestPermissions(want.toArray(new String[0]), REQ);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        asking = false;
        if (code != REQ || p.length == 0) return;       // cancelled; the screen is still there
        if (has(Manifest.permission.CAMERA)) { approve(); return; }
        show("ICU needs the camera",
                "Allow the camera for ICU in Android's app settings, then come back here.",
                "Open settings",
                () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", getPackageName(), null))));
    }

    private void approve() {
        store.setMicDeclined(config.streamAudio && !has(Manifest.permission.RECORD_AUDIO));
        store.setApproved(true);
        // Usually still paused behind the permission dialog here; onResume then arms.
        if (hasWindowFocus()) armAndClose();
    }

    private void armAndClose() {
        ArmedCaptureService.arm(this);
        // Stay visible until the service has gone foreground, then get out of the way.
        getWindow().getDecorView().postDelayed(this::finish, 300);
    }

    private boolean has(String permission) {
        return checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void show(String title, String body, String goLabel, Runnable go) {
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        col.addView(text(title, 20));
        TextView t = text(body, 15);
        t.setPadding(0, pad / 2, 0, pad);
        col.addView(t);
        if (go != null) {
            col.addView(button(goLabel, v -> go.run()));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            col.addView(button("Battery settings", v -> open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        col.addView(button("Not now", v -> finish()));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void open(String action) {
        try { startActivity(new Intent(action)); } catch (RuntimeException ignored) { }
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(l);
        return b;
    }
}
