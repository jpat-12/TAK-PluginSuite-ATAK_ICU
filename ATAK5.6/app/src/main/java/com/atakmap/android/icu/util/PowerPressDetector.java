package com.atakmap.android.icu.util;

/**
 * Spots a double press of the power button from the screen-state broadcasts it causes.
 *
 * <p>Apps can't read the power key itself. Every press does flip the screen, though, and
 * Android announces each flip ({@code ACTION_SCREEN_OFF} / {@code ACTION_SCREEN_ON}). Two
 * flips close together are a double press: on, off, on (or off, on, off). Feed every
 * flip to {@link #onScreenFlip(long)}; it returns true on the flip that completes a double
 * press.</p>
 *
 * <p>After a double press, flips are ignored for a short cooldown so a third press (or
 * a slow screen settling) can't toggle the broadcast straight back. Pure logic, no
 * Android types, so it's unit-tested on the JVM.</p>
 */
public final class PowerPressDetector {

    /** Longest gap between the two presses, in ms. */
    public static final long DEFAULT_WINDOW_MS = 700;
    /** After a double press, ignore flips for this long, in ms. */
    public static final long DEFAULT_COOLDOWN_MS = 1500;

    private final long windowMs;
    private final long cooldownMs;
    private long lastFlipMs = Long.MIN_VALUE;
    private long cooldownUntilMs = Long.MIN_VALUE;

    public PowerPressDetector() { this(DEFAULT_WINDOW_MS, DEFAULT_COOLDOWN_MS); }

    public PowerPressDetector(long windowMs, long cooldownMs) {
        this.windowMs = windowMs;
        this.cooldownMs = cooldownMs;
    }

    /**
     * Record a screen flip at {@code nowMs} (a monotonic clock, e.g.
     * {@code SystemClock.elapsedRealtime()}).
     *
     * @return true if this flip completes a double press
     */
    public synchronized boolean onScreenFlip(long nowMs) {
        if (cooldownUntilMs != Long.MIN_VALUE && nowMs < cooldownUntilMs) {
            lastFlipMs = Long.MIN_VALUE;
            return false;
        }
        boolean isDouble = lastFlipMs != Long.MIN_VALUE
                && nowMs >= lastFlipMs
                && nowMs - lastFlipMs <= windowMs;
        if (isDouble) {
            lastFlipMs = Long.MIN_VALUE;
            cooldownUntilMs = nowMs + cooldownMs;
            return true;
        }
        lastFlipMs = nowMs;
        return false;
    }

    /** Forget any half-seen press (e.g. when the feature is switched off). */
    public synchronized void reset() {
        lastFlipMs = Long.MIN_VALUE;
        cooldownUntilMs = Long.MIN_VALUE;
    }
}
