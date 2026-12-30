package com.dedsec.launcherupgrade;
import android.app.*;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.TextView;

public class Result extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        Intent i=getIntent();
        int code=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(code==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);
            if(confirm!=null){startActivity(confirm);finish();return;}
        }
        TextView text=new TextView(this);
        text.setPadding(48,80,48,48);text.setTextSize(19);text.setTextIsSelectable(true);
        text.setText(code==PackageInstaller.STATUS_SUCCESS?Upgrade.t("Launcher updated to 3.3.150","Ενημέρωση Launcher σε 3.3.150"):
            Upgrade.t("Android installation result ","Αποτέλεσμα εγκατάστασης Android ")+code+"\n\n"+i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        setContentView(text);
    }
}
