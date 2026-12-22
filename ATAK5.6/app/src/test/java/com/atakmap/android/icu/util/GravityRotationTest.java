package com.atakmap.android.icu.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Matches CapturePipeline.resolveRotation: ROTATION_90 is 270, ROTATION_270 is 90. */
public class GravityRotationTest {
    @Test public void readsWhichWayUpThePhoneIs() {
        assertEquals(0,   GravityRotation.fromGravity(0, 9.8f, 0));
        assertEquals(180, GravityRotation.fromGravity(0, -9.8f, 0));
        assertEquals(270, GravityRotation.fromGravity(9.8f, 0, 0));    // right edge up
        assertEquals(90,  GravityRotation.fromGravity(-9.8f, 0, 0));   // left edge up
    }
    @Test public void lyingFlatCountsAsUpright() {
        assertEquals(0, GravityRotation.fromGravity(1, -1, 9.7f));
        assertEquals(0, GravityRotation.fromGravity(0, 0, -9.8f));
    }
}
