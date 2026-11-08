package com.dedsec.applauncher;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Never trusts broadcast input: checks the exact DownloadManager ID in private preferences. */
public final class LauncherUpdateDownloadReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        if(intent==null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction()))
            return;
        long id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1);
        if(id<0 || id!=LauncherUpdateManager.prefs(context).getLong("download_id",-2))
            return;
        LauncherUpdateJobs.scheduleVerification(context);
    }
}
