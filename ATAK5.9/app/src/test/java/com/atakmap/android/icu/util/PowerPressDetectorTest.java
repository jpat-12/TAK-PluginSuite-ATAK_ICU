package com.atakmap.android.icu.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PowerPressDetectorTest {

    @Test
    public void singlePressIsNotADoublePress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenFlip(1_000));
    }

    @Test
    public void twoFlipsInsideWindowAreADoublePress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenFlip(1_000));
        assertTrue(d.onScreenFlip(1_400));
    }

    @Test
    public void flipsAtExactlyTheWindowCount() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(1_000);
        assertTrue(d.onScreenFlip(1_700));
    }

    @Test
    public void slowPressesAreNotADoublePress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenFlip(1_000));
        assertFalse(d.onScreenFlip(2_000));   // screen off, then on a second later
        assertTrue(d.onScreenFlip(2_300));    // ...but a quick one after that counts
    }

    @Test
    public void thirdPressInsideCooldownDoesNotToggleBack() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(1_000);
        assertTrue(d.onScreenFlip(1_300));
        assertFalse(d.onScreenFlip(1_600));   // third press
        assertFalse(d.onScreenFlip(1_900));   // fourth press, still cooling down
    }

    @Test
    public void doublePressAfterCooldownWorksAgain() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(1_000);
        assertTrue(d.onScreenFlip(1_300));
        assertFalse(d.onScreenFlip(5_000));
        assertTrue(d.onScreenFlip(5_300));
    }

    @Test
    public void flipDuringCooldownDoesNotPairWithFirstFlipAfterIt() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(1_000);
        assertTrue(d.onScreenFlip(1_300));
        assertFalse(d.onScreenFlip(2_700));   // in cooldown (ends 2_800)
        assertFalse(d.onScreenFlip(2_900));   // first flip after cooldown starts fresh
    }

    @Test
    public void resetForgetsHalfPress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(1_000);
        d.reset();
        assertFalse(d.onScreenFlip(1_200));
    }

    @Test
    public void clockGoingBackwardsIsNotADoublePress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenFlip(5_000);
        assertFalse(d.onScreenFlip(4_900));
    }
}
