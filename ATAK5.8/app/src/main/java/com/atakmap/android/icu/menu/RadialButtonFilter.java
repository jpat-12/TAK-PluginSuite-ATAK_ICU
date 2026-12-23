package com.atakmap.android.icu.menu;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Decides which of ATAK's own buttons to drop from the operator's self-marker radial.
 *
 * <p>While broadcasting, the plugin draws a sensor FOV on the self marker. ATAK then adds
 * its sensor buttons to the self radial: an FOV toggle and a video picker (attach / play
 * a video alias). Neither belongs on the operator's own skittle: the FOV is driven by the
 * broadcast, and the feed is the broadcast. The ICU button covers both.</p>
 *
 * <p>ATAK builds those buttons from its menu XML, so there is no public id to match on.
 * They are recognised by what the SDK exposes about them: the icon's URI and the click
 * action. This is read by reflection so that one source file works against the 5.6, 5.7
 * and 5.8 SDKs, whose widget classes differ in detail; anything that can't be read is
 * simply not matched, so an SDK change leaves the menu as ATAK built it rather than
 * breaking it.</p>
 */
public final class RadialButtonFilter {

    /** Lower-case fragments that mark a button as an FOV or video button. */
    private static final String[] TOKENS = { "fov", "video" };

    private RadialButtonFilter() {}

    /** True when any descriptor (icon URI, action class or text) names FOV or video. */
    public static boolean isFovOrVideo(List<String> descriptors) {
        if (descriptors == null) return false;
        for (String d : descriptors) {
            if (d == null) continue;
            String s = d.toLowerCase(Locale.US);
            for (String t : TOKENS) if (s.contains(t)) return true;
        }
        return false;
    }

    /**
     * Everything readable about a radial button: the URI of its default icon, its
     * click action's class and text, and the action's intent action if it has one.
     * Never throws; returns an empty list if nothing could be read.
     */
    public static List<String> describe(Object button) {
        List<String> out = new ArrayList<>();
        if (button == null) return out;

        Object icon = call(button, "getWidgetIcon");
        Object ref = icon == null ? null : call(icon, "getIconRef", 0);
        if (ref != null) {
            Object uri = call(ref, "toUri");
            add(out, uri != null ? uri : ref);
        }

        Object action = call(button, "getOnClickAction");
        if (action != null) {
            add(out, action.getClass().getName());
            add(out, action);
            Object intent = call(action, "getIntent");
            if (intent != null) add(out, call(intent, "getAction"));
        }
        return out;
    }

    private static void add(List<String> out, Object o) {
        if (o == null) return;
        String s = o.toString();
        if (!s.isEmpty()) out.add(s);
    }

    /** Invoke a public no-arg (or single int arg) method by name; null on any failure. */
    private static Object call(Object target, String name, int... intArg) {
        try {
            Method m = intArg.length == 0
                    ? target.getClass().getMethod(name)
                    : target.getClass().getMethod(name, int.class);
            return intArg.length == 0 ? m.invoke(target) : m.invoke(target, intArg[0]);
        } catch (Throwable t) {
            return null;
        }
    }
}
