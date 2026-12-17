package com.atakmap.android.icu.serve;

import static org.junit.Assume.assumeTrue;

/**
 * Some paths under test log through ATAK's {@code com.atakmap.coremap.log.Log}, which lives
 * in the compileOnly SDK jar. Those tests are skipped, not failed, when it cannot be called
 * on this test classpath.
 */
final class LogAvailable {
    private LogAvailable() {}

    static void assume() {
        boolean ok;
        try {
            Class<?> log = Class.forName("com.atakmap.coremap.log.Log");
            log.getMethod("d", String.class, String.class).invoke(null, "test", "probe");
            log.getMethod("w", String.class, String.class).invoke(null, "test", "probe");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        assumeTrue("ATAK's Log is not callable on this classpath", ok);
    }
}
