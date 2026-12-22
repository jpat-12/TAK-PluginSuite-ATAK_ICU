package com.atakmap.android.icu.menu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class RadialButtonFilterTest {

    // Shapes that mirror the SDK getters RadialButtonFilter reads by reflection.
    public static class FakeRef {
        private final String uri;
        FakeRef(String uri) { this.uri = uri; }
        public String toUri() { return uri; }
    }
    public static class FakeIcon {
        private final FakeRef ref;
        FakeIcon(String uri) { ref = new FakeRef(uri); }
        public FakeRef getIconRef(int state) { return ref; }
    }
    public static class FakeIntent {
        private final String action;
        FakeIntent(String action) { this.action = action; }
        public String getAction() { return action; }
    }
    public static class FakeAction {
        private final FakeIntent intent;
        FakeAction(String action) { intent = new FakeIntent(action); }
        public FakeIntent getIntent() { return intent; }
        @Override public String toString() { return "FakeAction"; }
    }
    public static class FakeButton {
        private final FakeIcon icon;
        private final FakeAction action;
        FakeButton(String iconUri, String intentAction) {
            icon = iconUri == null ? null : new FakeIcon(iconUri);
            action = intentAction == null ? null : new FakeAction(intentAction);
        }
        public FakeIcon getWidgetIcon() { return icon; }
        public FakeAction getOnClickAction() { return action; }
    }
    public static class ThrowingButton {
        public Object getWidgetIcon() { throw new IllegalStateException("boom"); }
    }

    @Test
    public void matchesFovIcon() {
        assertTrue(RadialButtonFilter.isFovOrVideo(
                RadialButtonFilter.describe(new FakeButton("asset://icons/sensor_FOV.png", null))));
    }

    @Test
    public void matchesVideoAction() {
        assertTrue(RadialButtonFilter.isFovOrVideo(RadialButtonFilter.describe(
                new FakeButton("asset://icons/play.png", "com.atakmap.maps.VIDEO_SELECT"))));
    }

    @Test
    public void keepsOrdinaryButtons() {
        assertFalse(RadialButtonFilter.isFovOrVideo(RadialButtonFilter.describe(
                new FakeButton("asset://icons/compass.png", "com.atakmap.android.maps.COMPASS"))));
    }

    @Test
    public void describeReadsIconActionClassAndIntent() {
        List<String> d = RadialButtonFilter.describe(
                new FakeButton("asset://icons/a.png", "x.Y"));
        assertEquals(Arrays.asList("asset://icons/a.png", FakeAction.class.getName(),
                "FakeAction", "x.Y"), d);
    }

    @Test
    public void unreadableButtonsAreKept() {
        assertEquals(Collections.emptyList(), RadialButtonFilter.describe(new ThrowingButton()));
        assertEquals(Collections.emptyList(), RadialButtonFilter.describe(new Object()));
        assertEquals(Collections.emptyList(), RadialButtonFilter.describe(null));
        assertFalse(RadialButtonFilter.isFovOrVideo(null));
        assertFalse(RadialButtonFilter.isFovOrVideo(Arrays.asList((String) null)));
    }
}
