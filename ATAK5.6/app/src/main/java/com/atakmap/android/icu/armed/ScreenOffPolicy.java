package com.atakmap.android.icu.armed;

/**
 * What a panel broadcast may do when the screen goes off. Android takes the phone's camera
 * from ATAK about five seconds after that, so only {@link ArmedCaptureService} can carry on,
 * and only while it is armed. USB and network cameras don't use the phone's camera.
 */
public final class ScreenOffPolicy {

    private ScreenOffPolicy() {}

    /** The armed service must take the stream over when the screen goes off. */
    public static boolean handOver(boolean allowScreenOff, boolean phoneCamera, boolean armed) {
        return allowScreenOff && phoneCamera && armed;
    }

    /** The screen may not time out: the stream would die with it. */
    public static boolean keepScreenOn(boolean allowScreenOff, boolean phoneCamera, boolean armed) {
        return !allowScreenOff || (phoneCamera && !armed);
    }
}
