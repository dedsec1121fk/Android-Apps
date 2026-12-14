package com.dedsec.antivirus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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
    private Button apps, files, root;
    private boolean greek;
    private String t(String en,String el){return greek?el:en;}
    private TextView text(String s){TextView v=new TextView(this);v.setText(s);v.setTextSize(15);v.setTextIsSelectable(true);v.setPadding(12,12,12,12);return v;}
    private Button button(LinearLayout l,String s,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->action.run());l.addView(b);return b;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(12,12,12,12);
        l.addView(text("Anti-Virus • "+t("Security review","Έλεγχος ασφάλειας")));
        l.addView(text(t("Local heuristic scan, not a signature antivirus. Hidden icons, permissions and background processes can be legitimate. No files are uploaded or deleted.","Τοπικός ευρετικός έλεγχος, όχι antivirus υπογραφών. Κρυφά εικονίδια, δικαιώματα και διεργασίες μπορεί να είναι νόμιμα. Δεν αποστέλλονται ούτε διαγράφονται αρχεία.")));
        apps=button(l,t("Review installed apps","Έλεγχος εφαρμογών"),()->run(this::scanApps));
        files=button(l,t("Review selected files","Έλεγχος επιλεγμένων αρχείων"),()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,42);}catch(Exception e){showError(e);}});
        root=button(l,t("Read running processes (root)","Διεργασίες (root)"),()->new AlertDialog.Builder(this).setMessage(t("Request read-only root access to list processes. A process listing does not establish malicious behavior.","Αίτημα root μόνο για ανάγνωση διεργασιών. Η λίστα δεν αποδεικνύει κακόβουλη συμπεριφορά.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->run(this::scanRoot)).show());
        button(l,t("Back","Πίσω"),this::finish);
        ScrollView scroll=new ScrollView(this);results=new LinearLayout(this);results.setOrientation(1);scroll.addView(results);l.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(l);
    }
    private void busy(boolean b){apps.setEnabled(!b);files.setEnabled(!b);root.setEnabled(!b);}
    private interface Job{void run()throws Exception;}
    private void run(Job j){results.removeAllViews();busy(true);new Thread(()->{try{j.run();}catch(Exception e){showError(e);}finally{runOnUiThread(()->busy(false));}},"security-review").start();}
    private void showError(Exception e){post(t("Scan incomplete: ","Ατελής έλεγχος: ")+e.getClass().getSimpleName(),null);}
    private void post(String s,String pkg){runOnUiThread(()->{if(isFinishing()||isDestroyed())return;results.addView(text(s));if(pkg!=null)button(results,t("App info / review","Πληροφορίες εφαρμογής"),()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)));}catch(Exception ignored){}});});}
    private void scanApps(){
        PackageManager pm=getPackageManager();int reviewed=0,flagged=0;
        Set<String> launchable=new HashSet<>();
        for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0))launchable.add(ri.activityInfo.packageName);
        for(PackageInfo p:pm.getInstalledPackages(PackageManager.GET_PERMISSIONS|PackageManager.GET_SERVICES)){
            if(p.applicationInfo==null)continue;reviewed++;
            ApplicationInfo a=p.applicationInfo;
            boolean system=(a.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
            if(system||p.packageName.equals(getPackageName()))continue;
            List<String> reasons=new ArrayList<>();
            if(!launchable.contains(p.packageName))reasons.add(t("No launcher entry; may be a plugin/service.","Χωρίς εικονίδιο εκκίνησης· ίσως πρόσθετο/υπηρεσία."));
            if(a.icon==0)reasons.add(t("No declared application icon.","Δεν δηλώνεται εικονίδιο."));
            if(a.targetSdkVersion<26)reasons.add(t("Very old target SDK.","Πολύ παλιό target SDK."));
            if(p.requestedPermissions!=null)for(String perm:p.requestedPermissions){
                if(Arrays.asList("android.permission.SYSTEM_ALERT_WINDOW","android.permission.REQUEST_INSTALL_PACKAGES","android.permission.MANAGE_EXTERNAL_STORAGE","android.permission.RECEIVE_BOOT_COMPLETED").contains(perm))reasons.add(t("Requests capability: ","Ζητά δυνατότητα: ")+perm.substring(19));
            }
            if(p.services!=null)for(ServiceInfo si:p.services)if("android.permission.BIND_ACCESSIBILITY_SERVICE".equals(si.permission)||"android.permission.BIND_NOTIFICATION_LISTENER_SERVICE".equals(si.permission))reasons.add(t("Declares privileged service (not necessarily enabled): ","Δηλώνει προνομιούχα υπηρεσία (όχι απαραίτητα ενεργή): ")+si.name);
            if(!reasons.isEmpty()){flagged++;post(a.loadLabel(pm)+"\n"+p.packageName+"\n"+String.join("\n• ",reasons),p.packageName);}
        }
        post(t("Packages visible/reviewed: ","Ορατά πακέτα/ελέγχθηκαν: ")+reviewed+t("; non-system apps with indicators: ","· εφαρμογές χρήστη με ενδείξεις: ")+flagged+t(". No indicator does not mean safe.","· Η απουσία ενδείξεων δεν σημαίνει ασφάλεια."),null);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=42||result!=RESULT_OK||data==null)return;
        List<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int i=0;i<Math.min(100,data.getClipData().getItemCount());i++)uris.add(data.getClipData().getItemAt(i).getUri());}else if(data.getData()!=null)uris.add(data.getData());
        run(()->{for(Uri u:uris){try{scanFile(u);}catch(Exception e){showError(e);}}});
    }
    private void scanFile(Uri uri)throws Exception{
        String name=t("Selected file","Επιλεγμένο αρχείο");
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);}
        String lower=name.toLowerCase(Locale.ROOT);List<String> notes=new ArrayList<>();
        if(lower.matches(".*\\.(pdf|jpg|png|txt|docx)\\.(apk|exe|sh|js|bat)$"))notes.add(t("Misleading double extension.","Παραπλανητική διπλή κατάληξη."));
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[32768];long count=0;boolean complete=true;boolean first=true;
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();int n;while((n=in.read(buf))!=-1){if(n==0)continue;if(first){first=false;if(n>=4&&buf[0]==0x7f&&buf[1]=='E'&&buf[2]=='L'&&buf[3]=='F')notes.add(t("Native executable (ELF); verify origin.","Εκτελέσιμο ELF· έλεγξε προέλευση."));}count+=n;if(count>64L*1024*1024){complete=false;break;}md.update(buf,0,n);}}
        if(lower.endsWith(".apk"))notes.add(t("Installable Android package; verify its signer and source before installing.","Πακέτο Android· έλεγξε υπογραφή και προέλευση πριν την εγκατάσταση."));
        StringBuilder hash=new StringBuilder();if(complete)for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
        post(name+"\n"+(complete?"SHA-256: "+hash:t("Hash skipped above 64 MiB.","Παράλειψη hash πάνω από 64 MiB."))+"\n"+(notes.isEmpty()?t("No simple file indicators; content is not proven safe.","Χωρίς απλές ενδείξεις· δεν αποδεικνύεται ασφάλεια."):String.join("\n",notes)),null);
    }
    private void scanRoot()throws Exception{
        Process p=new ProcessBuilder("su","-c","if [ \"$(id -u)\" = 0 ]; then echo ROOT_OK; ps -A | head -n 150; else exit 1; fi").redirectErrorStream(true).start();
        ByteArrayOutputStream data=new ByteArrayOutputStream();Thread reader=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1){if(data.size()+n<=65536)data.write(b,0,n);}}catch(IOException ignored){}});reader.start();
        try{if(!p.waitFor(20,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Root timeout");}reader.join(1000);if(reader.isAlive())throw new IOException("Incomplete process output");String out=data.toString("UTF-8");if(p.exitValue()!=0||!out.startsWith("ROOT_OK"))throw new IOException("Root denied");post(t("Read-only process snapshot (first 149 rows); inspect unknown processes in App Monitor. Not a malware classification.\n","Στιγμιότυπο διεργασιών μόνο για ανάγνωση (έως 149). Δεν αποτελεί ταξινόμηση malware.\n")+out,null);}finally{p.destroy();}
    }
}
