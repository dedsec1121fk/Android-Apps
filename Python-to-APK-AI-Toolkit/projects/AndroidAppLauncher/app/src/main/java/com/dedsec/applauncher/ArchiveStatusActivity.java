package com.dedsec.applauncher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public final class ArchiveStatusActivity extends Activity {
    static void request(Activity activity,String packageName){
        if(android.os.Build.VERSION.SDK_INT<35||DedSecCatalog.byPackage(packageName)==null)return;
        Intent result=new Intent(activity,ArchiveStatusActivity.class)
            .setData(Uri.fromParts("package",packageName,null));
        PendingIntent callback=PendingIntent.getActivity(activity,0,result,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
        try{
            activity.getPackageManager().getPackageInstaller().requestArchive(packageName,callback.getIntentSender());
        }catch(Exception e){Toast.makeText(activity,e.getLocalizedMessage(),Toast.LENGTH_LONG).show();}
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(state==null){
            int status=getIntent().getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            Intent confirmation=getIntent().getParcelableExtra(Intent.EXTRA_INTENT);
            if(status==PackageInstaller.STATUS_PENDING_USER_ACTION&&confirmation!=null){
                startActivity(confirmation);
            }else{
                boolean greek="el".equals(LauncherLanguage.current(this));
                String fallback=greek?"Η αρχειοθέτηση απέτυχε":"Archive failed";
                String message=status==PackageInstaller.STATUS_SUCCESS?(greek?"Αρχειοθετήθηκε με διατήρηση δεδομένων":"Archived with data retained"):
                    getIntent().getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Toast.makeText(this,message==null?fallback:message,Toast.LENGTH_LONG).show();
            }
        }
        finish();
    }
}
