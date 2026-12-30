package com.atakmap.android.icu.serve.rtmp;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/** The application and stream name must match what a player makes of the same address. */
public class RtmpPathTest {

    private static void split(String path, String app, String name) {
        assertArrayEquals(path, new String[] { app, name }, RtmpPublisher.splitPath(path));
    }

    @Test public void splitsLikeFfmpeg() {
        split("cam", "", "cam");
        split("live/cam", "live", "cam");
        split("a/b/cam", "a/b", "cam");
        split("a/b/c/cam", "a/b", "c/cam");
        split("/live/cam", "live", "cam");
    }

    @Test public void aQueryStaysWithTheStreamName() {
        split("cam?user=u&pass=a/b", "", "cam?user=u&pass=a/b");
        split("live/cam?user=u&pass=a/b", "live", "cam?user=u&pass=a/b");
    }
}
