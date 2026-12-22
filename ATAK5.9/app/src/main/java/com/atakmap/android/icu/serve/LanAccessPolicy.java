package com.atakmap.android.icu.serve;

import java.util.Locale;

/**
 * Which local interfaces the on-device {@link RtspServer} answers on.
 *
 * <p>The server listens on the wildcard address so it keeps working across Wi-Fi,
 * Ethernet, USB-tethered radios and VPNs without being rebound. By default it refuses
 * connections that arrive on a <b>cellular</b> interface: mobile-data addresses
 * (especially IPv6, which carriers route globally) can be reachable from the internet,
 * and the LAN stream is meant for the local network or mesh. Operators who really do
 * want viewers over mobile data turn on {@code lan_allow_cellular}.</p>
 *
 * <p>Pure Java (no Android imports) so it is unit-tested on the JVM.</p>
 */
final class LanAccessPolicy {

    /** Interface-name prefixes Android vendors use for cellular data, including the
     *  464XLAT ("v4-") and reverse-tether variants that sit on top of them. */
    private static final String[] CELLULAR_PREFIXES = {
            "rmnet", "rev_rmnet", "v4-rmnet", "r_rmnet",
            "ccmni", "v4-ccmni",
            "pdp", "wwan", "v4-wwan",
            "seth_lte", "veth_lte", "clat"
    };

    private LanAccessPolicy() {}

    /** True if {@code name} looks like a cellular-data interface. Null/empty → false. */
    static boolean isCellularInterfaceName(String name) {
        if (name == null || name.isEmpty()) return false;
        String n = name.toLowerCase(Locale.US);
        for (String p : CELLULAR_PREFIXES) if (n.startsWith(p)) return true;
        return false;
    }
}
