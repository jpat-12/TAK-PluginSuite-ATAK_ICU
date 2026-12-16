package com.atakmap.android.icu.serve;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LanAccessPolicyTest {

    @Test public void cellularNames() {
        for (String n : new String[]{ "rmnet_data0", "rmnet0", "v4-rmnet_data1", "ccmni1",
                "v4-ccmni0", "wwan0", "pdp0", "clat4", "rev_rmnet0", "seth_lte0" })
            assertTrue(n, LanAccessPolicy.isCellularInterfaceName(n));
    }

    @Test public void lanNames() {
        for (String n : new String[]{ "wlan0", "wlan1", "eth0", "usb0", "rndis0", "tun0",
                "ap0", "swlan0", "p2p-wlan0-0", "bt-pan", "", null })
            assertFalse(String.valueOf(n), LanAccessPolicy.isCellularInterfaceName(n));
    }
}
