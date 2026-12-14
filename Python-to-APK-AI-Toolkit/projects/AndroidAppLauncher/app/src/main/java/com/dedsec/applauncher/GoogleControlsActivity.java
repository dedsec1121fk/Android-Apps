package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** Reversible owner-user package state changes; never deletes system files. */
public final class GoogleControlsActivity extends Activity {
    private static final String[] PACKAGES={"com.android.vending","com.google.android.gms","com.google.android.gsf"};
    private android.content.SharedPreferences journal;
    private TextView status;private Button disable,restore;
    private boolean greek;
    private String t(String a,String b){return greek?b:a;}
    @Override public void onCreate(Bundle state){super.onCreate(state);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());journal=getSharedPreferences("google-controls-journal",MODE_PRIVATE);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(18,18,18,18);
        TextView warning=new TextView(this);warning.setText(t("Back up files, contacts, authenticator recovery codes and app data first. Disabling Google Play services, Play Store and Google Services Framework can break login, push notifications, location, payments, backups and apps. No APKs or accounts are deleted. Only owner user 0 is supported. Re-Google restores recorded package states; do not clear launcher data until restored.","Πρώτα πάρε αντίγραφα αρχείων, επαφών, κωδικών ανάκτησης και δεδομένων. Η απενεργοποίηση υπηρεσιών Google, Play Store και Framework μπορεί να διακόψει σύνδεση, ειδοποιήσεις, τοποθεσία, πληρωμές, αντίγραφα και εφαρμογές. Δεν διαγράφονται APK ή λογαριασμοί. Μόνο χρήστης 0. Η επαναφορά χρησιμοποιεί καταγεγραμμένες καταστάσεις· μην διαγράψεις δεδομένα launcher πριν την επαναφορά."));l.addView(warning);
        status=new TextView(this);l.addView(status);disable=new Button(this);disable.setText("De-Google (reversible)");l.addView(disable);restore=new Button(this);restore.setText("Re-Google (restore states)");l.addView(restore);Button back=new Button(this);back.setText(t("Back","Πίσω"));back.setOnClickListener(v->finish());l.addView(back);setContentView(l);
        disable.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("De-Google").setMessage(t("I have backed up essential data, understand the risks and want to disable these three packages without deleting them.","Έχω αντίγραφα και κατανοώ τους κινδύνους. Θέλω απενεργοποίηση χωρίς διαγραφή.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Disable","Απενεργοποίηση"),(d,w)->execute(false)).show());
        restore.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Re-Google").setMessage(t("Restore only states recorded by this tool?","Επαναφορά μόνο καταγεγραμμένων καταστάσεων;")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->execute(true)).show());
        status.setText(t("Pending restoration entries: ","Εκκρεμείς εγγραφές επαναφοράς: ")+journal.getAll().size());
    }
    private String su(String command)throws Exception{
        Process p=new ProcessBuilder("su","-c","[ \"$(id -u)\" = 0 ] && [ \"$(am get-current-user)\" = 0 ] && "+command).redirectErrorStream(true).start();
        ByteArrayOutputStream data=new ByteArrayOutputStream();Thread reader=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[512];int n;while((n=in.read(b))!=-1)if(data.size()+n<8192)data.write(b,0,n);}catch(IOException ignored){}});reader.start();
        try{if(!p.waitFor(20,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Root command timed out");}reader.join(1000);if(reader.isAlive()||p.exitValue()!=0)throw new IOException("Root unavailable or package command failed");return data.toString("UTF-8");}finally{p.destroy();}
    }
    private void execute(boolean undo){disable.setEnabled(false);restore.setEnabled(false);new Thread(()->{
        StringBuilder report=new StringBuilder();
        try{
            su("echo ready");
            for(String pkg:PACKAGES){
                try{
                    PackageManager pm=getPackageManager();int prior=pm.getApplicationEnabledSetting(pkg);
                    if(undo){if(!journal.contains(pkg))continue;int saved=journal.getInt(pkg,-1);
                        String action=saved==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT?"default-state":saved==PackageManager.COMPONENT_ENABLED_STATE_ENABLED?"enable":null;
                        if(action==null)throw new IOException("Unknown prior state");
                        su("pm "+action+" --user 0 "+pkg);
                        if(pm.getApplicationEnabledSetting(pkg)!=saved)throw new IOException("Restored state not verified");
                        if(!journal.edit().remove(pkg).commit())throw new IOException("Journal update failed");
                        report.append(pkg).append(": restored\n");
                    }else{
                        if(journal.contains(pkg)){report.append(pkg).append(": existing recovery entry; restore first\n");continue;}
                        if(prior!=PackageManager.COMPONENT_ENABLED_STATE_DEFAULT&&prior!=PackageManager.COMPONENT_ENABLED_STATE_ENABLED){report.append(pkg).append(": already disabled; unchanged\n");continue;}
                        if(!journal.edit().putInt(pkg,prior).commit())throw new IOException("Cannot persist restoration state");
                        su("pm disable-user --user 0 "+pkg);
                        if(pm.getApplicationEnabledSetting(pkg)!=PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER)throw new IOException("Disabled state not verified");
                        report.append(pkg).append(": disabled\n");
                    }
                }catch(Exception e){report.append(pkg).append(": not completed; any recovery entry retained\n");}
            }
        }catch(Exception e){report.append(t("Root denied, unavailable or not owner user 0.","Root μη διαθέσιμο ή όχι χρήστης 0."));}
        runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){status.setText(report+"\n"+t("Recovery entries: ","Εγγραφές επαναφοράς: ")+journal.getAll().size());disable.setEnabled(true);restore.setEnabled(true);}});
    },"google-controls").start();}
}
