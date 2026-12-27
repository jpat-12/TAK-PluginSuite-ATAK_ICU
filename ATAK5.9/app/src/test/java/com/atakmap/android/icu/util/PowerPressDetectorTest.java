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

    // Times from a Pixel 7: two presses 250 ms apart from a dark screen. Android announces
    // "on" at once and "off" 1.28 s later, when the screen has finished fading.

    @Test
    public void doublePressFromADarkScreen() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenOn(53_178));
        assertTrue(d.onAsleep(53_440));
        assertFalse("the same press, announced late", d.onScreenOff(54_462));
    }

    @Test
    public void lateOffDoesNotPairWithTheNextPress() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenOn(1_000);
        assertTrue(d.onAsleep(1_250));
        assertFalse(d.onScreenOff(2_900));     // a slow fade, past the cooldown
        assertFalse(d.onScreenOn(3_200));      // one press to look at the phone
    }

    @Test
    public void stoppingFromADarkScreenWorksTheSameWay() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        d.onScreenOn(1_000);
        assertTrue(d.onAsleep(1_250));
        d.onScreenOff(2_300);
        assertFalse(d.onScreenOn(60_000));
        assertTrue(d.onAsleep(60_300));
    }

    @Test
    public void doublePressWithTheScreenLitStillWorks() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenOff(1_000));
        assertTrue(d.onScreenOn(1_020));
        assertFalse(d.onScreenOff(1_600));     // third press, cooling down
    }

    @Test
    public void lookingAtThePhoneAndPuttingItAwayDoesNothing() {
        PowerPressDetector d = new PowerPressDetector(700, 1500);
        assertFalse(d.onScreenOn(1_000));
        assertFalse(d.onScreenOff(6_000));
    }
}
