package com.dedsec.applauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-anchor local-midnight checks after reboot, time and timezone changes. */
public final class LauncherUpdateBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(!LauncherUpdateManager.enabled(context))return;
        String action=intent==null?"":intent.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)
            || Intent.ACTION_TIME_CHANGED.equals(action)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            LauncherUpdateJobs.cancelChecks(context);
            LauncherUpdateManager.bootstrap(context);
        }
    }
}
