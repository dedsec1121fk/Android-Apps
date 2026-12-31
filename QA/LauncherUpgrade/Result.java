package com.dedsec.launcherupgrade;
import android.content.*;
import android.content.pm.PackageInstaller;
import static com.dedsec.launcherupgrade.Upgrade.t;

/** Only the explicit PackageInstaller callback can deliver a result. */
public final class Result extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        SharedPreferences p=c.getSharedPreferences("result",0);
        int session=p.getInt("session",-1);
        if(session<0||!String.valueOf(session).equals(i.getAction()))return;
        int code=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        Upgrade ui=Upgrade.foreground;
        if(code==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirm!=null&&ui!=null&&!ui.isFinishing()){
                try{ui.startActivity(confirm);return;}catch(RuntimeException ignored){}
            }
            try{c.getPackageManager().getPackageInstaller().abandonSession(session);}catch(RuntimeException ignored){}
        }
        String text;
        if(code==PackageInstaller.STATUS_SUCCESS){
            text=t("Installed DedSec Launcher 3.3.153","Εγκαταστάθηκε ο DedSec Launcher 3.3.153");
        }else if(code==PackageInstaller.STATUS_PENDING_USER_ACTION){
            text=t("Keep this window open and retry to see Android confirmation.","Κράτησε ανοιχτό το παράθυρο και δοκίμασε ξανά για επιβεβαίωση.");
        }else{
            int reason=i.getIntExtra("android.content.pm.extra.LEGACY_STATUS",0);
            String msg=i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            text=t("Android install result ","Αποτέλεσμα εγκατάστασης Android ")+code+
                (reason!=0?" ("+reason+")":"")+"\n"+(msg==null?"":msg);
        }
        p.edit().remove("session").putString("last",text).apply();
        if(ui!=null)ui.render();
    }
}
