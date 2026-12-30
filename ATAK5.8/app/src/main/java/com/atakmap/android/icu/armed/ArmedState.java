package com.atakmap.android.icu.armed;

import java.util.concurrent.CopyOnWriteArrayList;

/** Live state shared by the armed service, its link to ATAK and the arm screen. All three
 *  run in the plugin's own process. Main thread only. */
final class ArmedState {

    enum Phase { IDLE, STARTING, LIVE }

    interface Listener {
        void onStateChanged();
        /** A double press arrived while ATAK's own panel is broadcasting. */
        void onStopPanelRequested();
    }

    static boolean armed;
    /** The service was armed with microphone access, not only the camera. */
    static boolean micArmed;
    /** ATAK's own panel is broadcasting, so the camera is in use there. */
    static boolean panelLive;
    static Phase phase = Phase.IDLE;
    /** A live stream has lost its server and is dialing again. */
    static boolean reconnecting;
    /** Why the last stream ended or could not start; empty when all is well. */
    static String note = "";

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private ArmedState() {}

    static void add(Listener l) { LISTENERS.addIfAbsent(l); }
    static void remove(Listener l) { LISTENERS.remove(l); }
    static void changed() { for (Listener l : LISTENERS) l.onStateChanged(); }
    static void requestPanelStop() { for (Listener l : LISTENERS) l.onStopPanelRequested(); }

    /** The arm screen has to run (again) before a double press can work fully. */
    static boolean needsArm(boolean armed, boolean wantsMic, boolean micArmed, boolean micDeclined) {
        return !armed || (wantsMic && !micArmed && !micDeclined);
    }
}
