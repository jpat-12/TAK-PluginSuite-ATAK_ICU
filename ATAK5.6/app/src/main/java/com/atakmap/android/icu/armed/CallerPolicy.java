package com.atakmap.android.icu.armed;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Decides whether an app talking to {@link ArmedLinkService} is the ATAK the user
 * approved. The service holds camera access and takes a stream destination, so any other
 * app that could drive it could watch through this phone's camera.
 *
 * <p>The identity is ATAK's package name plus its signing certificate. The first one seen
 * is remembered. A different one is {@link Verdict#NEW}: the service disarms and needs the
 * user's approval on the arm screen again before it will do anything.</p>
 */
final class CallerPolicy {

    enum Verdict { REFUSED, NEW, TRUSTED }

    private static final Set<String> ATAK_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "com.atakmap.app.civ", "com.atakmap.app.mil", "com.atakmap.app.gov")));

    private CallerPolicy() {}

    /** The ATAK package among a uid's packages, or null when there is none. */
    static String atakPackage(String[] packagesOfUid) {
        if (packagesOfUid != null)
            for (String p : packagesOfUid) if (ATAK_PACKAGES.contains(p)) return p;
        return null;
    }

    /**
     * @param identity   {@code package/certificate-digest}, or null if it can't be read
     * @param remembered the identity the user approved, or empty if none yet
     */
    static Verdict judge(String identity, String remembered) {
        if (identity == null || identity.isEmpty()) return Verdict.REFUSED;
        return identity.equals(remembered) ? Verdict.TRUSTED : Verdict.NEW;
    }
}
