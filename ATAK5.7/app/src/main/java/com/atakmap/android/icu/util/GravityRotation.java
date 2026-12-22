package com.atakmap.android.icu.util;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;

/**
 * Reads which way up the phone is held, once, from gravity. With the screen dark or locked
 * the display always reports upright, so "Auto" orientation can't come from it.
 */
public final class GravityRotation {

    public interface Callback { void onRotation(int degrees); }

    private static final long TIMEOUT_MS = 400;

    private GravityRotation() {}

    /** Calls back once on the main thread with 0, 90, 180 or 270 (0 if unknown). */
    public static void read(Context ctx, Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        final Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        final boolean[] done = new boolean[1];
        final SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (done[0]) return;
                done[0] = true;
                sm.unregisterListener(this);
                cb.onRotation(fromGravity(e.values[0], e.values[1], e.values[2]));
            }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        if (s == null || !sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI, main)) {
            main.post(() -> cb.onRotation(0));
            return;
        }
        main.postDelayed(() -> {
            if (done[0]) return;
            done[0] = true;
            sm.unregisterListener(l);
            cb.onRotation(0);
        }, TIMEOUT_MS);
    }

    /**
     * The capture rotation for a gravity reading, in the same terms as
     * {@code CapturePipeline.resolveRotation}: 0 upright, 270 landscape with the phone's
     * left edge down, 90 with its right edge down, 180 upside down. Lying flat has no
     * "up", so it counts as upright.
     */
    static int fromGravity(float x, float y, float z) {
        float flat = x * x + y * y;
        if (flat * 4 < z * z) return 0;
        // The sensor reads +g on the axis that points up.
        if (Math.abs(x) > Math.abs(y)) return x > 0 ? 270 : 90;
        return y >= 0 ? 0 : 180;
    }
}
