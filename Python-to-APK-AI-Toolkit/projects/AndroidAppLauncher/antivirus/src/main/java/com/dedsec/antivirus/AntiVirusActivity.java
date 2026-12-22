package com.dedsec.antivirus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/** Local, read-only security triage. Indicators are not malware verdicts. */
public final class AntiVirusActivity extends Activity {
    private LinearLayout results;
    private TextView status;
    private ScrollView scroll;
    private ProgressBar progress;
    private Button apps, files, root;
    private boolean greek;
    private String t(String en,String el){return greek?el:en;}
    private TextView text(String s){TextView v=new TextView(this);v.setText(s);v.setTextSize(15);v.setTextIsSelectable(true);v.setPadding(12,12,12,12);return v;}
    private Button button(LinearLayout l,String s,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->action.run());l.addView(b);return b;}
    private int dp(int value){
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    @Override protected void attachBaseContext(Context base){
        super.attachBaseContext(com.dedsec.moduleui.ModuleLanguage.wrap(base));
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(com.dedsec.moduleui.ModuleLanguage.current(this));
        LinearLayout screen=new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(dp(16),dp(12),dp(16),dp(12));

        LinearLayout header=new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        button(header,t("Back","Πίσω"),this::finish);
        TextView title=text("Anti-Virus");
        title.setTextSize(24);
        title.setTypeface(null,android.graphics.Typeface.BOLD);
        header.addView(title);
        screen.addView(header);

        scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        body.addView(text(t("Review apps and files on this device. Findings explain what to check next.",
            "Έλεγξε εφαρμογές και αρχεία στη συσκευή. Τα ευρήματα εξηγούν τι να εξετάσεις.")));
        apps=button(body,t("Scan installed apps","Σάρωση εφαρμογών"),()->run(this::scanApps));
        files=button(body,t("Choose files to scan","Επιλογή αρχείων για σάρωση"),this::chooseFiles);
        button(body,t("What does a scan check?","Τι εξετάζει η σάρωση;"),()->new AlertDialog.Builder(this)
            .setTitle(t("About scanning","Σχετικά με τη σάρωση"))
            .setMessage(t("Checks app capabilities and simple file indicators locally. An indicator can have a legitimate explanation. A scan cannot establish that a device is safe.",
                "Εξετάζει τοπικά δυνατότητες εφαρμογών και απλές ενδείξεις αρχείων. Μια ένδειξη μπορεί να έχει νόμιμη εξήγηση. Η σάρωση δεν αποδεικνύει ότι η συσκευή είναι ασφαλής."))
            .setPositiveButton(android.R.string.ok,null).show());

        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(android.view.View.GONE);
        body.addView(progress,new LinearLayout.LayoutParams(-1,dp(8)));
        status=text(t("Choose a scan to get started.","Επίλεξε μια σάρωση για να αρχίσεις."));
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        results=new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results);
        root=button(body,t("Advanced: running processes (root)","Σύνθετα: διεργασίες (root)"),
            ()->new AlertDialog.Builder(this)
                .setMessage(t("Read a list of active processes using root access?",
                    "Να διαβαστεί η λίστα ενεργών διεργασιών με πρόσβαση root;"))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(dialog,which)->run(this::scanRoot)).show());
        screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
    }

    private void chooseFiles(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try{startActivityForResult(intent,42);}
        catch(android.content.ActivityNotFoundException error){status.setText(t("Cannot start file scan.","Αδυναμία έναρξης σάρωσης αρχείων."));showError(error);}
    }

    private void busy(boolean running){
        apps.setEnabled(!running);
        files.setEnabled(!running);
        root.setEnabled(!running);
        progress.setVisibility(running?android.view.View.VISIBLE:android.view.View.GONE);
    }
    private static final class Report {
        int reviewed, flagged, skipped, errors;
        boolean snapshot;
    }
    private interface Job{void run(Report report)throws Exception;}
    private String summary(Report report){
        if(report.snapshot && report.errors==0)return t("Process snapshot complete. Malware status: not assessed.","Το στιγμιότυπο διεργασιών ολοκληρώθηκε. Κατάσταση malware: δεν αξιολογήθηκε.");
        boolean incomplete=report.errors>0||report.skipped>0||report.reviewed==0;
        String heading=incomplete?t("Scan incomplete or limited","Περιορισμένη ή ατελής σάρωση"):t("Scan completed","Η σάρωση ολοκληρώθηκε");
        String findings=report.flagged>0?t("Items with suspicious indicators: ","Στοιχεία με ύποπτες ενδείξεις: ")+report.flagged:
            (report.reviewed>0?t("No suspicious indicators found in reviewed items.","Δεν βρέθηκαν ύποπτες ενδείξεις στα στοιχεία που ελέγχθηκαν."):t("No items successfully reviewed.","Δεν ελέγχθηκαν επιτυχώς στοιχεία."));
        return heading+"\n"+findings+"\n"+t("Reviewed: ","Ελέγχθηκαν: ")+report.reviewed+
            t(" · Skipped/limited: "," · Παραλείψεις/περιορισμοί: ")+report.skipped+t(" · Errors: "," · Σφάλματα: ")+report.errors+
            "\n"+t("Confirmed malware: unknown (no signature detection engine). Review risk categories below. This is not a guarantee of safety.",
            "Επιβεβαιωμένο malware: άγνωστο (χωρίς μηχανή ανίχνευσης υπογραφών). Δες τις κατηγορίες κινδύνου παρακάτω. Δεν αποτελεί εγγύηση ασφάλειας.");
    }
    private void run(Job j){
        results.removeAllViews();status.setText(t("Scanning…","Σάρωση…"));scroll.smoothScrollTo(0,status.getTop());busy(true);
        new Thread(()->{
            Report report=new Report();
            try{j.run(report);}catch(Exception e){report.errors++;showError(e);}
            finally{runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){
                busy(false);status.setText(summary(report));scroll.smoothScrollTo(0,status.getTop());
            }});}
        },"security-review").start();
    }
    private void showError(Exception e){post(t("Scan incomplete: ","Ατελής έλεγχος: ")+e.getClass().getSimpleName(),null);}
    private void post(String s,String pkg){runOnUiThread(()->{if(isFinishing()||isDestroyed())return;LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable border=new android.graphics.drawable.GradientDrawable();
        border.setCornerRadius(dp(12));border.setStroke(dp(1),0xff81758d);card.setBackground(border);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.bottomMargin=dp(10);
        results.addView(card,params);card.addView(text(s));if(pkg!=null)button(card,t("App info / review","Πληροφορίες εφαρμογής"),()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}catch(Exception ignored){}});});}
    private void scanApps(Report report){
        PackageManager pm=getPackageManager();
        Set<String> launchable=new HashSet<>();
        for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0))launchable.add(ri.activityInfo.packageName);
        for(PackageInfo p:pm.getInstalledPackages(PackageManager.GET_PERMISSIONS|PackageManager.GET_SERVICES)){
            if(isDestroyed()||isFinishing())return;
            if(p.applicationInfo==null){report.skipped++;continue;}
            ApplicationInfo a=p.applicationInfo;
            boolean system=(a.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
            if(system||p.packageName.equals(getPackageName()))continue;
            report.reviewed++;
            List<String> reasons=new ArrayList<>(); Set<String> types=new LinkedHashSet<>();
            if(!launchable.contains(p.packageName)){types.add(t("Hidden/background app indicator","Ένδειξη κρυφής εφαρμογής/παρασκηνίου"));reasons.add(t("No launcher entry; may be a plugin/service.","Χωρίς εικονίδιο εκκίνησης· ίσως πρόσθετο/υπηρεσία."));}
            if(a.icon==0){types.add(t("Hidden/background app indicator","Ένδειξη κρυφής εφαρμογής/παρασκηνίου"));reasons.add(t("No declared application icon.","Δεν δηλώνεται εικονίδιο."));}
            if(a.targetSdkVersion<26){types.add(t("Legacy security exposure","Κίνδυνος παλαιάς ασφάλειας"));reasons.add(t("Very old target SDK.","Πολύ παλιό target SDK."));}
            if(p.requestedPermissions!=null)for(String perm:p.requestedPermissions){
                String type=null;
                switch(perm){
                    case "android.permission.SYSTEM_ALERT_WINDOW": type=t("Overlay / phishing capability","Δυνατότητα επικάλυψης / phishing");break;
                    case "android.permission.REQUEST_INSTALL_PACKAGES": type=t("Package installation capability","Δυνατότητα εγκατάστασης πακέτων");break;
                    case "android.permission.MANAGE_EXTERNAL_STORAGE": type=t("Broad file access","Ευρεία πρόσβαση σε αρχεία");break;
                    case "android.permission.RECEIVE_BOOT_COMPLETED": type=t("Startup persistence capability","Δυνατότητα εκκίνησης με το σύστημα");break;
                }
                if(type!=null){types.add(type);reasons.add(t("Requests capability: ","Ζητά δυνατότητα: ")+perm.substring(19));}
            }
            if(p.services!=null)for(ServiceInfo si:p.services){
                if("android.permission.BIND_ACCESSIBILITY_SERVICE".equals(si.permission))types.add(t("Screen interaction / accessibility capability","Δυνατότητα αλληλεπίδρασης / προσβασιμότητας"));
                else if("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE".equals(si.permission))types.add(t("Notification monitoring capability","Δυνατότητα παρακολούθησης ειδοποιήσεων"));
                else continue;
                reasons.add(t("Declares privileged service (not necessarily enabled): ","Δηλώνει προνομιούχα υπηρεσία (όχι απαραίτητα ενεργή): ")+si.name);
            }
            if(!reasons.isEmpty()){report.flagged++;post(a.loadLabel(pm)+"\n"+p.packageName+"\n"+t("Risk categories (not confirmed malware): ","Κατηγορίες κινδύνου (όχι επιβεβαιωμένο malware): ")+String.join(", ",types)+"\n• "+String.join("\n• ",reasons),p.packageName);}
        }
        post(t("Scope: visible non-system apps only. Requested capabilities may be legitimate.","Πεδίο: μόνο ορατές εφαρμογές χρήστη. Οι δυνατότητες μπορεί να είναι νόμιμες."),null);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=42||result!=RESULT_OK||data==null)return;
        List<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<Math.min(100,data.getClipData().getItemCount());i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());
        final int omitted=data.getClipData()==null?0:Math.max(0,data.getClipData().getItemCount()-100);
        run(report->{report.skipped+=omitted;for(Uri u:uris){
            if(isFinishing()||isDestroyed())return;
            int index=report.reviewed+report.errors+1;
            runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())status.setText(t("Scanning file ","Σάρωση αρχείου ")+index+"/"+uris.size());});
            try{scanFile(u,report);}catch(Exception e){report.errors++;showError(e);}}});
    }
    private void scanFile(Uri uri,Report report)throws Exception{
        String name=t("Selected file","Επιλεγμένο αρχείο");
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);}
        String lower=name.toLowerCase(Locale.ROOT);List<String> notes=new ArrayList<>();
        if(lower.matches(".*\\.(pdf|jpg|png|txt|docx)\\.(apk|exe|sh|js|bat)$"))notes.add(t("Misleading double extension.","Παραπλανητική διπλή κατάληξη."));
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[32768];long count=0;boolean complete=true;byte[] header=new byte[4];int filled=0;
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();int n;while((n=in.read(buf))!=-1){if(n==0)continue;if(isFinishing()||isDestroyed())return;
            if(filled<4){int take=Math.min(n,4-filled);System.arraycopy(buf,0,header,filled,take);filled+=take;
            if(filled==4&&header[0]==0x7f&&header[1]=='E'&&header[2]=='L'&&header[3]=='F')notes.add(t("Native executable (ELF); verify origin.","Εκτελέσιμο ELF· έλεγξε προέλευση."));}count+=n;if(count>64L*1024*1024){complete=false;break;}md.update(buf,0,n);}}
        if(lower.endsWith(".apk"))notes.add(t("Installable Android package; verify its signer and source before installing.","Πακέτο Android· έλεγξε υπογραφή και προέλευση πριν την εγκατάσταση."));
        report.reviewed++;if(!complete)report.skipped++;if(!notes.isEmpty())report.flagged++;
        StringBuilder hash=new StringBuilder();if(complete)for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
        post(name+"\n"+(complete?"SHA-256: "+hash:t("Hash skipped above 64 MiB.","Παράλειψη hash πάνω από 64 MiB."))+"\n"+(notes.isEmpty()?t("No simple file indicators; content is not proven safe.","Χωρίς απλές ενδείξεις· δεν αποδεικνύεται ασφάλεια."):t("File risk indicators (not confirmed malware):\n","Ενδείξεις κινδύνου αρχείου (όχι επιβεβαιωμένο malware):\n")+String.join("\n",notes)),null);
    }
    private void scanRoot(Report report)throws Exception{
        report.snapshot=true;
        Process p=new ProcessBuilder("su","-c","if [ \"$(id -u)\" = 0 ]; then echo ROOT_OK; ps -A | head -n 150; else exit 1; fi").redirectErrorStream(true).start();
        ByteArrayOutputStream data=new ByteArrayOutputStream();Thread reader=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1){if(data.size()+n<=65536)data.write(b,0,n);}}catch(IOException ignored){}});reader.start();
        try{if(!p.waitFor(20,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Root timeout");}reader.join(1000);if(reader.isAlive())throw new IOException("Incomplete process output");String out=data.toString("UTF-8");if(p.exitValue()!=0||!out.startsWith("ROOT_OK"))throw new IOException("Root denied");post(t("Read-only process snapshot (first 149 rows); inspect unknown processes in App Monitor. Not a malware classification.\n","Στιγμιότυπο διεργασιών μόνο για ανάγνωση (έως 149). Δεν αποτελεί ταξινόμηση malware.\n")+out,null);}finally{p.destroy();}
    }
}
