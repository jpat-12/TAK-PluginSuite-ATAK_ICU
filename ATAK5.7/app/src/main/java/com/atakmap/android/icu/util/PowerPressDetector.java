package com.atakmap.android.icu.util;

/**
 * Spots a double press of the power button from the screen-state broadcasts it causes.
 *
 * <p>Apps can't read the power key itself. Every press does flip the screen, though, and
 * Android announces each flip ({@code ACTION_SCREEN_OFF} / {@code ACTION_SCREEN_ON}). Two
 * flips close together are a double press. Each method returns true on the flip that
 * completes one.</p>
 *
 * <p>Android announces "on" at once, but "off" only when the screen has finished fading, a
 * second or more after the press. From a dark screen a double press is on, then off, so the
 * second announcement comes far too late. The caller therefore asks Android whether the
 * phone is still awake for {@link #windowMs()} after each "on", and reports the moment it
 * isn't to {@link #onAsleep(long)}. The late announcement of that press is then ignored.</p>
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
    /** This "off" was already counted through {@link #onAsleep}. */
    private boolean offCounted;

    public PowerPressDetector() { this(DEFAULT_WINDOW_MS, DEFAULT_COOLDOWN_MS); }

    public PowerPressDetector(long windowMs, long cooldownMs) {
        this.windowMs = windowMs;
        this.cooldownMs = cooldownMs;
    }

    public long windowMs() { return windowMs; }

    /** {@code ACTION_SCREEN_ON} arrived. */
    public synchronized boolean onScreenOn(long nowMs) {
        offCounted = false;
        return onScreenFlip(nowMs);
    }

    /** The phone went to sleep, seen by asking rather than from the announcement. */
    public synchronized boolean onAsleep(long nowMs) {
        offCounted = true;
        return onScreenFlip(nowMs);
    }

    /** {@code ACTION_SCREEN_OFF} arrived. */
    public synchronized boolean onScreenOff(long nowMs) {
        if (offCounted) {
            offCounted = false;
            return false;
        }
        return onScreenFlip(nowMs);
    }

    /**
     * Record a screen flip at {@code nowMs} (a monotonic clock, e.g.
     * {@code SystemClock.elapsedRealtime()}).
     *
     * @return true if this flip completes a double press
     */
    synchronized boolean onScreenFlip(long nowMs) {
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
        offCounted = false;
    }
}
