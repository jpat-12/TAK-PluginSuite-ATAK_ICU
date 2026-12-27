package com.atakmap.android.icu.serve;

/**
 * When a push transport dials again, and when it stops trying.
 *
 * <p>A connection that drops soon after going live counts as a failure. Without that, a
 * server that accepts every stream and then throws it out would be redialed for ever while
 * the pane says LIVE.</p>
 *
 * <p>Not thread-safe: the owning transport calls it under its own lock.</p>
 */
final class RedialBackoff {

    /**
     * Failures in a row before giving up. With the default waits that is about a minute,
     * which covers walking out of Wi-Fi range and waiting for LTE to attach, plus the time
     * each dial takes.
     */
    static final int MAX_FAILURES = 8;

    /**
     * Refusals in a row before giving up, about 15 seconds plus dialing. Not one: after a dropped
     * connection a server can hold the old session for a few seconds and refuse the new one.
     */
    static final int MAX_REFUSALS = 5;

    /** Live for less than this and the connection counts as a failure. */
    private static final long STABLE_MS = 10_000;

    private final long firstMs, maxMs;
    private int  failures, refusals;
    private long nextMs, waitMs, liveSinceNs;

    RedialBackoff() { this(1000, 15_000); }

    RedialBackoff(long firstMs, long maxMs) {
        this.firstMs = firstMs;
        this.maxMs = maxMs;
        reset();
    }

    /** Start counting afresh, e.g. on a new network. */
    void reset() {
        failures = refusals = 0;
        nextMs = firstMs;
        waitMs = 0;
    }

    int failures() { return failures; }

    /** How long to wait before the next dial. */
    long waitMs() { return waitMs; }

    void connected() { liveSinceNs = System.nanoTime(); }

    /** A dial failed. Returns true when it is time to give up. */
    boolean dialFailed(boolean refused) {
        failures++;
        refusals = refused ? refusals + 1 : 0;
        waitMs = nextMs;
        nextMs = Math.min(nextMs * 2, maxMs);
        return failures >= MAX_FAILURES || refusals >= MAX_REFUSALS;
    }

    /**
     * A live connection dropped. Returns true when it is time to give up.
     *
     * @param byServer the server hung up, rather than the network failing. Soon after going
     *     live that counts as a refusal.
     */
    boolean dropped(boolean byServer) {
        return dropped(byServer, (System.nanoTime() - liveSinceNs) / 1_000_000L);
    }

    boolean dropped(boolean byServer, long livedMs) {
        if (livedMs >= STABLE_MS) reset();
        boolean first = failures == 0;
        boolean giveUp = dialFailed(byServer);
        if (first) {            // a single drop is redialed at once
            waitMs = 0;
            nextMs = firstMs;
        }
        return giveUp;
    }
}
