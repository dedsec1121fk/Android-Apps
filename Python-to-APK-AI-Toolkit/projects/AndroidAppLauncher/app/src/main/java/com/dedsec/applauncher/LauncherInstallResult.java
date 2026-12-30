package com.dedsec.applauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Bundle;
import android.widget.Toast;

/** Explicit, non-exported destination for the Android installer only. */
public final class LauncherInstallResult extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent=getIntent();
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        boolean el=LauncherUpdateManager.isGreek(this);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent prompt=intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if(prompt!=null) {
                try { startActivity(prompt); finish(); return; }
                catch(RuntimeException ignored) { /* allow a manual retry */ }
            }
        }
        if(status==PackageInstaller.STATUS_SUCCESS) {
            LauncherUpdateManager.bootstrap(this);
        } else {
            String detail=intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            String message=(el?"Εγκατάσταση Android ":"Android installation ")+status
                +(detail==null?"":" · "+detail);
            LauncherUpdateManager.prefs(this).edit().putString("install_error",message).apply();
            LauncherUpdateManager.changed(this);
            Toast.makeText(this,message,Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
