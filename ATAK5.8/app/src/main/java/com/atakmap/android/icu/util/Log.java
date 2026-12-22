package com.atakmap.android.icu.util;

/**
 * Logging for code that runs in two places. Inside ATAK it writes to ATAK's own log. In
 * the plugin's own app process (see {@code armed.ArmedCaptureService}) ATAK's classes do
 * not exist, so it writes to logcat. Anything reachable from that service must use this
 * class, never {@code com.atakmap.coremap.log.Log}.
 */
public final class Log {

    private static final boolean IN_ATAK = inAtak();

    private Log() {}

    private static boolean inAtak() {
        try {
            AtakLog.d("ICU.Log", "logging through ATAK");
            return true;
        } catch (Throwable t) {   // NoClassDefFoundError outside ATAK
            return false;
        }
    }

    public static void d(String tag, String msg) {
        if (IN_ATAK) AtakLog.d(tag, msg); else logcat(android.util.Log.DEBUG, tag, msg, null);
    }

    public static void i(String tag, String msg) {
        if (IN_ATAK) AtakLog.i(tag, msg); else logcat(android.util.Log.INFO, tag, msg, null);
    }

    public static void w(String tag, String msg) {
        if (IN_ATAK) AtakLog.w(tag, msg); else logcat(android.util.Log.WARN, tag, msg, null);
    }

    public static void w(String tag, String msg, Throwable t) {
        if (IN_ATAK) AtakLog.w(tag, msg, t); else logcat(android.util.Log.WARN, tag, msg, t);
    }

    public static void e(String tag, String msg) {
        if (IN_ATAK) AtakLog.e(tag, msg); else logcat(android.util.Log.ERROR, tag, msg, null);
    }

    public static void e(String tag, String msg, Throwable t) {
        if (IN_ATAK) AtakLog.e(tag, msg, t); else logcat(android.util.Log.ERROR, tag, msg, t);
    }

    private static void logcat(int level, String tag, String msg, Throwable t) {
        try {
            if (t != null) msg = msg + '\n' + android.util.Log.getStackTraceString(t);
            android.util.Log.println(level, tag, msg);
        } catch (Throwable ignored) {
            // JVM unit tests have no logcat. Logging must never break the caller.
        }
    }

    /** Kept apart so ATAK's class is only resolved when a method here is called. */
    private static final class AtakLog {
        static void d(String t, String m) { com.atakmap.coremap.log.Log.d(t, m); }
        static void i(String t, String m) { com.atakmap.coremap.log.Log.i(t, m); }
        static void w(String t, String m) { com.atakmap.coremap.log.Log.w(t, m); }
        static void w(String t, String m, Throwable e) { com.atakmap.coremap.log.Log.w(t, m, e); }
        static void e(String t, String m) { com.atakmap.coremap.log.Log.e(t, m); }
        static void e(String t, String m, Throwable e) { com.atakmap.coremap.log.Log.e(t, m, e); }
    }
}
