package com.dedsec.applauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.widget.Toast;
import java.lang.ref.WeakReference;

/** Explicit PackageInstaller callback. Only a visible Launcher can present Android's prompt. */
public final class LauncherInstallResult extends BroadcastReceiver {
    private static WeakReference<Activity> visible=new WeakReference<>(null);
    static void foreground(Activity a){visible=new WeakReference<>(a);}
    static void background(Activity a){if(visible.get()==a)visible.clear();}

    @Override public void onReceive(Context context,Intent intent) {
        Context c=context.getApplicationContext();
        SharedPreferences p=LauncherUpdateManager.prefs(c);
        int session=p.getInt("install_session",-1);
        if(session<0||!String.valueOf(session).equals(intent.getAction()))return;
        if(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,session)!=session)return;
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        boolean el=LauncherUpdateManager.isGreek(c);
        String message;
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Activity activity=visible.get();
            Intent prompt=intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if(prompt!=null&&activity!=null&&!activity.isFinishing()&&!activity.isDestroyed()){
                try {activity.startActivity(prompt);return;}
                catch(RuntimeException ignored){/* Leave the verified download available. */}
            }
            try{c.getPackageManager().getPackageInstaller().abandonSession(session);}catch(RuntimeException ignored){}
            message=el?"Κράτησε ανοιχτές τις ρυθμίσεις και πάτησε ξανά εγκατάσταση.":
                "Keep Launcher settings open and tap Install downloaded update again.";
        }else if(status==PackageInstaller.STATUS_SUCCESS){
            p.edit().remove("install_session").remove("install_error").apply();
            LauncherUpdateManager.bootstrap(c);
            return;
        }else{
            int reason=intent.getIntExtra("android.content.pm.extra.LEGACY_STATUS",0);
            String detail=intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            message=(el?"Εγκατάσταση Android ":"Android installation ")+status
                +(reason==0?"":" ("+reason+")")+(detail==null?"":" · "+detail);
        }
        p.edit().remove("install_session").putString("install_error",message).apply();
        LauncherUpdateManager.changed(c);
        if(visible.get()!=null)Toast.makeText(c,message,Toast.LENGTH_LONG).show();
    }
}
