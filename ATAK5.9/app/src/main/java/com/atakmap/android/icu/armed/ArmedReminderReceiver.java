package com.atakmap.android.icu.armed;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a reboot or a plugin update the armed service is gone, and Android doesn't let a
 *  camera service start itself. Say so, instead of leaving the user to find out. */
public final class ArmedReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (new ArmedStore(ctx).approved() && !ArmedState.armed) ArmedCaptureService.remind(ctx);
    }
}
