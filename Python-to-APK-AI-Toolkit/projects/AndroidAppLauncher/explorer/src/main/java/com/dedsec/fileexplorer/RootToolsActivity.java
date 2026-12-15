package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Local, interactive administration in the current app UID, only after explicit user approval. */
public final class RootToolsActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout panel;
    private ScrollView scroll;
    private TextView status;
    private boolean greek,busy;
    private String directory;
    private android.net.Uri firstQmg;
    private static final int PICK_MODULES=21,SAVE_MODULE_PACK=22,SAVE_BUNDLED_MODULE=23,PICK_SAMSUNG_ZIP=24;
    private int bundledModule=-1;
    private ArrayList<android.net.Uri> selectedModules=new ArrayList<>();
    private final String user=Integer.toString(android.os.Process.myUid()/100000);
    private String t(String en,String el){return greek?el:en;}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);greek=getIntent().getBooleanExtra("greek",false);
        if(!RootEntry.PACKAGE.equals(getPackageName())&&!"com.dedsec.applauncher".equals(getPackageName())){finish();return;}
        scroll=new ScrollView(this);panel=new LinearLayout(this);
        panel.setOrientation(1);int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        scroll.addView(panel);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
            scroll.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        if(saved!=null){bundledModule=saved.getInt("bundled_module",-1);firstQmg=saved.getParcelable("first_qmg");ArrayList<android.net.Uri> restored=saved.getParcelableArrayList("module_pack_sources");if(restored!=null)selectedModules=restored;}
        menu();
        if(saved==null){
            if(getIntent().getBooleanExtra("request_root",false))requestRoot();
            else{
                String page=getIntent().getStringExtra("root_page");
                if("modules".equals(page))moduleCatalog();
                else if(RootEntry.rootVerified()){
                    if("package".equals(page))packageActions(getIntent().getStringExtra("root_package"));
                    else if("system_apps".equals(page))systemPackages();
                    else if("boot".equals(page))animation();
                }
            }
        }
    }
    private void label(String text){TextView v=new TextView(this);v.setText(text);v.setTextSize(17);panel.addView(v);}
    private void button(String text,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setOnClickListener(v->{if(!busy)action.run();});panel.addView(b);}
    private void rootButton(String text,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setEnabled(RootEntry.rootVerified());b.setOnClickListener(v->{if(!busy&&RootEntry.rootVerified())action.run();});panel.addView(b);}
    private void menu(){
        directory=null;panel.removeAllViews();label(t("Root tools","Εργαλεία root"));
        status=new TextView(this);panel.addView(status);status.setText(RootEntry.rootStatus(greek));
        button(t("Check root access","Έλεγχος πρόσβασης root"),this::checkRoot);
        button(t("Request root access","Αίτημα πρόσβασης root"),this::requestRoot);
        rootButton(t("Browse system /","Περιήγηση συστήματος /"),()->browse("/"));
        rootButton(t("Open root folder path","Άνοιγμα διαδρομής root"),this::chooseRootPath);
        rootButton(t("Review optional preinstalled apps","Έλεγχος προαιρετικών προεγκατεστημένων εφαρμογών"),()->packages(true));
        rootButton(t("Manage any installed package","Διαχείριση εγκατεστημένων πακέτων"),()->packages(false));
        rootButton(t("Uninstall system / preinstalled apps","Απεγκατάσταση εφαρμογών συστήματος"),this::systemPackages);
        rootButton(t("Restore removed system apps","Επαναφορά αφαιρεμένων εφαρμογών συστήματος"),this::restore);
        rootButton(t("System animation speed","Ταχύτητα εφέ συστήματος"),this::speed);
        rootButton(t("Boot animation (Magisk)","Κινούμενη εικόνα εκκίνησης (Magisk)"),this::animation);
        rootButton(t("Restore disabled system apps","Επαναφορά απενεργοποιημένων εφαρμογών"),this::restoreDisabled);
        rootButton(t("Installed Magisk modules","Εγκατεστημένες μονάδες Magisk"),this::modules);
        button(t("Available Magisk modules","Διαθέσιμες μονάδες Magisk"),this::moduleCatalog);
        button(t("Pack selected Magisk ZIPs","Πακέτο επιλεγμένων ZIP Magisk"),this::selectModulePack);
    }
    private void requestRoot(){
        new AlertDialog.Builder(this).setTitle(t("Request root access","Αίτημα πρόσβασης root"))
            .setMessage(t("Magisk may ask to grant this entire app superuser access. All built-in code shares its Android UID. Only grant it if you trust the entire APK. You can deny or revoke it in Magisk.",
                "Το Magisk μπορεί να ζητήσει root για ολόκληρη την εφαρμογή. Όλος ο ενσωματωμένος κώδικας μοιράζεται το UID. Δώσε άδεια μόνο αν εμπιστεύεσαι όλο το APK. Μπορείς να την αρνηθείς ή να την ανακαλέσεις στο Magisk."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Ask Magisk","Αίτημα στο Magisk"),(d,w)->checkRoot()).show();
    }
    private void checkRoot(){
        task(()->{
            try{String uid=su("id -u").trim();RootEntry.recordRootCheck(uid.equals("0"));return uid;}
            catch(Exception e){RootEntry.recordRootCheck(false);throw e;}
        },uid->{menu();status.setText(uid.equals("0")?
            t("Root granted (UID 0)","Πρόσβαση root (UID 0)"):t("Root unavailable","Χωρίς root"));});
    }
    static String quote(String value){return "'"+value.replace("'","'\"'\"'")+"'";}
    static String su(String command)throws Exception{
        Process process;
        try{process=RootEntry.startSu("if [ \"$(id -u)\" != 0 ]; then echo \"Superuser UID 0 not granted\"; exit 126; fi; "+command);}
        catch(IOException e){RootEntry.recordRootCheck(false);throw e;}
        try{
            process.getOutputStream().close();
            FutureTask<byte[]> read=new FutureTask<>(()->{
                try(InputStream in=process.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[8192];int n;
                    while((n=in.read(buf))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Listing too large");out.write(buf,0,n);}return out.toByteArray();
                }
            });
            Thread reader=new Thread(read,"root-response");reader.setDaemon(true);reader.start();
            if(!process.waitFor(90,TimeUnit.SECONDS))throw new IOException("Root request timed out");
            String result=new String(read.get(5,TimeUnit.SECONDS),StandardCharsets.UTF_8);
            if(process.exitValue()!=0&&(process.exitValue()==126||result.trim().isEmpty()||result.toLowerCase(Locale.ROOT).contains("permission denied")||result.toLowerCase(Locale.ROOT).contains("root denied")))RootEntry.recordRootCheck(false);
            if(process.exitValue()!=0)throw new IOException((result.trim().isEmpty()?"Root denied or command unavailable":result.trim())+" (exit "+process.exitValue()+"). Check Magisk > Superuser for the current app.");
            RootEntry.recordRootCheck(true);
            return result;
        }finally{process.destroyForcibly();}
    }
    private <T> void task(Callable<T> work,Consumer<T> success){
        if(busy)return;busy=true;status.setText(t("Working…","Σε εξέλιξη…"));
        worker.execute(()->{
            try{T result=work.call();runOnUiThread(()->{if(isDestroyed())return;busy=false;status.setText("");success.accept(result);
                if(status.length()>0)scroll.post(()->scroll.smoothScrollTo(0,0));});}
            catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;if(!RootEntry.rootVerified())menu();status.setText(t("Could not complete: ","Αποτυχία: ")+e.getMessage());scroll.post(()->scroll.smoothScrollTo(0,0));
                Toast.makeText(this,t("Could not complete. See root status above.","Αποτυχία. Ελέγξτε την κατάσταση root."),Toast.LENGTH_LONG).show();});}
        });
    }
    private void chooseRootPath(){
        EditText path=new EditText(this);path.setSingleLine(true);path.setText("/");
        new AlertDialog.Builder(this).setTitle(t("Root folder path","Διαδρομή root")).setView(path)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Open","Άνοιγμα"),(d,w)->{
                String value=path.getText().toString().trim();
                if(value.startsWith("/")&&value.indexOf((char)0)<0)browse(value);
            }).show();
    }
    private void browse(String path){
        task(()->su("cd "+quote(path)+" || exit 1; for f in .[!.]* ..?* *; do [ -e \"$f\" ] || [ -L \"$f\" ] || continue; if [ -d \"$f\" ]; then k=d; else k=f; fi; printf '%s%s\\0' \"$k\" \"$f\"; done"),output->{
            directory=path;panel.removeAllViews();label(path);status=new TextView(this);panel.addView(status);
            button(t("Root tools","Εργαλεία root"),this::menu);
            button(t("Up","Πάνω"),this::onBackPressed);
            String[] entries=output.split("\u0000");Arrays.sort(entries,String.CASE_INSENSITIVE_ORDER);
            List<String> visible=new ArrayList<>();List<String> names=new ArrayList<>();
            for(String e:entries)if(e.length()>1){names.add(e.substring(1));visible.add((e.charAt(0)=='d'?"▸  ":"    ")+e.substring(1));}
            ListView list=new ListView(this);setContentViewForList(list);
            list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,visible));
            list.setOnItemClickListener((p,v,n,id)->{
                String child=new File(path,names.get(n)).getPath();
                if(visible.get(n).startsWith("▸"))browse(child);
                else new AlertDialog.Builder(this).setTitle(names.get(n)).setItems(new String[]{t("File information","Πληροφορίες αρχείου"),t("Preview regular file (64 KiB max)","Προεπισκόπηση αρχείου (έως 64 KiB)")},(d,which)->task(()->su(which==0?"ls -ldn -- "+quote(child):"test -f "+quote(child)+" && test ! -L "+quote(child)+" && head -c 65536 -- "+quote(child)),result->new AlertDialog.Builder(this).setTitle(names.get(n)).setMessage(result.replace((char)0,' ')).setPositiveButton(android.R.string.ok,null).show())).show();
            });
        });
    }
    private void setContentViewForList(ListView list){
        panel.addView(list,new LinearLayout.LayoutParams(-1,Math.max(300,getResources().getDisplayMetrics().heightPixels*2/3)));
    }
    // Conservative review list; never treat an entire vendor or prefix as safe.
    private static final Set<String> OPTIONAL=new HashSet<>(Arrays.asList(
        "com.facebook.appmanager","com.facebook.services","com.facebook.system",
        "com.microsoft.skydrive","com.linkedin.android","com.netflix.partner.activation",
        "com.samsung.android.app.tips","com.samsung.android.app.spage",
        "com.samsung.android.kidsinstaller","com.samsung.android.game.gamehome",
        "com.samsung.android.app.notes.addons","com.samsung.android.app.watchmanagerstub"));
    private Set<String> protectedPackages(){
        Set<String> result=new HashSet<>(Arrays.asList(getPackageName(),"com.dedsec.applauncher","com.dedsec.fileexplorer"));
        PackageManager pm=getPackageManager();
        for(Intent intent:new Intent[]{
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                new Intent(Intent.ACTION_DIAL,android.net.Uri.parse("tel:123")),
                new Intent(Intent.ACTION_SENDTO,android.net.Uri.parse("smsto:123"))}){
            ResolveInfo info=pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY);
            if(info!=null&&info.activityInfo!=null)result.add(info.activityInfo.packageName);
        }
        try{
            android.app.admin.DevicePolicyManager dpm=(android.app.admin.DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
            if(dpm!=null&&dpm.getActiveAdmins()!=null)
                for(ComponentName admin:dpm.getActiveAdmins())result.add(admin.getPackageName());
        }catch(RuntimeException ignored){}
        return result;
    }
    private void restoreDisabled(){
        task(()->{
            TreeMap<String,String> rows=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            PackageManager pm=getPackageManager();
            for(ApplicationInfo a:pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)){
                if((a.flags&ApplicationInfo.FLAG_SYSTEM)!=0&&!a.enabled)
                    rows.put(a.loadLabel(pm)+"\n"+a.packageName,a.packageName);
            }
            return rows;
        },rows->{
            if(rows.isEmpty()){status.setText(t("No disabled system apps found.","Δεν βρέθηκαν απενεργοποιημένες εφαρμογές."));return;}
            String[] labels=rows.keySet().toArray(new String[0]),ids=rows.values().toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle(t("Restore disabled system apps","Επαναφορά απενεργοποιημένων εφαρμογών"))
                .setItems(labels,(d,n)->confirm(Collections.singletonList(ids[n]),1))
                .setNegativeButton(android.R.string.cancel,null).show();
        });
    }
    private void modules(){
        task(()->su("test -d /data/adb/modules || exit 1; for d in /data/adb/modules/*; do [ -d \"$d\" ] || continue; id=${d##*/}; state=enabled; [ ! -e \"$d/disable\" ] || state=disabled; [ ! -e \"$d/remove\" ] || state=removal_pending; printf '%s: %s\\n' \"$id\" \"$state\"; done"),output->{
            ArrayList<String> labels=new ArrayList<>(),ids=new ArrayList<>(),states=new ArrayList<>();
            for(String line:output.split("\\r?\\n")){
                int colon=line.lastIndexOf(": ");if(colon<1)continue;
                String id=line.substring(0,colon),state=line.substring(colon+2);
                if(!id.matches("[A-Za-z][A-Za-z0-9._-]{0,127}")||!Arrays.asList("enabled","disabled","removal_pending").contains(state))continue;
                ids.add(id);states.add(state);labels.add(id+" · "+state);
            }
            if(ids.isEmpty()){status.setText(t("No installed modules found.","Δεν βρέθηκαν μονάδες."));return;}
            new AlertDialog.Builder(this).setTitle(t("Installed Magisk modules","Εγκατεστημένες μονάδες Magisk"))
                .setItems(labels.toArray(new String[0]),(d,n)->{
                    String id=ids.get(n),state=states.get(n);
                    if("removal_pending".equals(state)){status.setText(t("Removal pending; review in Magisk.","Εκκρεμεί αφαίρεση· ελέγξτε στο Magisk."));return;}
                    boolean enable="disabled".equals(state);
                    String verb=enable?t("Enable","Ενεργοποίηση"):t("Disable","Απενεργοποίηση");
                    new AlertDialog.Builder(this).setTitle(verb+" "+id+"?")
                        .setMessage(t("This changes the installed module's state on the next reboot. Enabling an incompatible module can prevent startup. Review your recovery options first. No new modules will be installed.",
                            "Η αλλαγή ισχύει στην επόμενη εκκίνηση. Ασύμβατη μονάδα μπορεί να εμποδίσει την εκκίνηση. Ελέγξτε πρώτα τις επιλογές ανάκτησης. Δεν εγκαθίστανται νέες μονάδες."))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(verb,(a,w)->task(()->{
                            String dir=quote("/data/adb/modules/"+id);
                            String marker=quote("/data/adb/modules/"+id+"/disable");
                            return su("test -d "+dir+" && test ! -L "+dir+" && test ! -e "+quote("/data/adb/modules/"+id+"/remove")+" && test ! -L "+marker+" && "+(enable?"rm -f -- ":"touch -- ")+marker);
                        },r->status.setText(t("Module state changed. Reboot when ready.","Η κατάσταση άλλαξε. Επανεκκινήστε όταν είστε έτοιμοι.")))).show();
                }).setNegativeButton(android.R.string.cancel,null).show();
        });
    }
    private void systemPackages(){
        task(()->{
            TreeMap<String,String> rows=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            PackageManager pm=getPackageManager();Set<String> protectedIds=protectedPackages();
            for(ApplicationInfo a:pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)){
                if((a.flags&ApplicationInfo.FLAG_SYSTEM)==0)continue;
                String state=protectedIds.contains(a.packageName)?t(" · Critical/default"," · Κρίσιμη/προεπιλογή"):OPTIONAL.contains(a.packageName)?t(" · Optional candidate"," · Προαιρετική"):"";
                if(!a.enabled)state+=t(" · Disabled"," · Απενεργοποιημένη");
                rows.put(a.loadLabel(pm)+"\n"+a.packageName+state,a.packageName);
            }
            return rows;
        },rows->{
            if(rows.isEmpty()){status.setText(t("No preinstalled apps visible.","Δεν εμφανίζονται προεγκατεστημένες εφαρμογές."));return;}
            EditText filter=new EditText(this);filter.setSingleLine(true);filter.setHint(t("Search app or package","Αναζήτηση εφαρμογής ή πακέτου"));
            ListView list=new ListView(this);ArrayList<String> labels=new ArrayList<>(rows.keySet());
            ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(labels));
            list.setAdapter(adapter);
            LinearLayout content=new LinearLayout(this);content.setOrientation(1);content.addView(filter);content.addView(list,new LinearLayout.LayoutParams(-1,(int)(getResources().getDisplayMetrics().heightPixels*.48)));
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("System and preinstalled apps","Εφαρμογές συστήματος")).setView(content)
                .setNegativeButton(android.R.string.cancel,null).create();
            filter.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){String term=s.toString().toLowerCase(Locale.ROOT);ArrayList<String> filtered=new ArrayList<>();for(String label:labels)if(label.toLowerCase(Locale.ROOT).contains(term))filtered.add(label);adapter.clear();adapter.addAll(filtered);}
                public void afterTextChanged(android.text.Editable s){}
            });
            list.setOnItemClickListener((p,v,n,id)->{
                String pkg=rows.get(adapter.getItem(n));if(pkg==null)return;dialog.dismiss();packageActions(pkg);
            });dialog.show();
        });
    }
    private void packageActions(String pkg){
        if(pkg==null||!pkg.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*"))return;
        try{getPackageManager().getApplicationInfo(pkg,PackageManager.MATCH_DISABLED_COMPONENTS);}
        catch(PackageManager.NameNotFoundException e){status.setText(t("Package not installed.","Το πακέτο δεν είναι εγκατεστημένο."));return;}
        new AlertDialog.Builder(this).setTitle(pkg).setItems(new String[]{
            t("Disable (reversible)","Απενεργοποίηση (αναστρέψιμη)"),t("Enable","Ενεργοποίηση"),
            t("Uninstall for this user","Απεγκατάσταση για αυτόν τον χρήστη")},(d,which)->confirm(Collections.singletonList(pkg),which))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void moduleCatalog(){BundledRootCatalog.show(this,greek);}
    void installBundledModule(int choice){
        task(()->BundledRootCatalog.install(this,choice),result->status.setText(t("Magisk install result. Review before reboot: ","Αποτέλεσμα εγκατάστασης. Ελέγξτε πριν την επανεκκίνηση: ")+result));
    }
    void saveBundledModule(int choice){
        bundledModule=choice;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,BundledRootCatalog.name(choice)),SAVE_BUNDLED_MODULE);
    }
    private void packages(boolean optional){
        task(()->{
            TreeMap<String,String> rows=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            PackageManager pm=getPackageManager();
            Set<String> protectedIds=protectedPackages();
            for(ApplicationInfo a:pm.getInstalledApplications(0)){
                if(optional&&(!OPTIONAL.contains(a.packageName)||(a.flags&ApplicationInfo.FLAG_SYSTEM)==0||!a.enabled||protectedIds.contains(a.packageName)))continue;
                rows.put(a.loadLabel(pm)+"\n"+a.packageName,a.packageName);
            }
            return rows;
        },rows->{
            if(rows.isEmpty()){status.setText(t("No matching optional packages on this device.","Δεν βρέθηκαν προαιρετικά πακέτα σε αυτή τη συσκευή."));return;}
            String[] labels=rows.keySet().toArray(new String[0]);String[] ids=rows.values().toArray(new String[0]);
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(optional?t("Select apps to disable","Επιλογή εφαρμογών για απενεργοποίηση"):t("Installed packages","Εγκατεστημένα πακέτα"));
            if(optional){
                boolean[] selected=new boolean[ids.length];
                dialog.setMultiChoiceItems(labels,selected,(d,i,on)->selected[i]=on)
                    .setPositiveButton(t("Review","Έλεγχος"),(d,w)->{
                        List<String> chosen=new ArrayList<>();for(int i=0;i<ids.length;i++)if(((AlertDialog)d).getListView().isItemChecked(i))chosen.add(ids[i]);
                        if(!chosen.isEmpty())new AlertDialog.Builder(this).setTitle(t("Choose action","Επιλογή ενέργειας")).setItems(new String[]{t("Disable selected (recommended)","Απενεργοποίηση επιλεγμένων"),t("Uninstall selected for this user","Απεγκατάσταση επιλεγμένων για αυτόν τον χρήστη")},(a,n)->confirm(chosen,n==0?0:2)).show();
                    });
            }else dialog.setItems(labels,(d,i)->new AlertDialog.Builder(this).setTitle(ids[i]).setItems(new String[]{
                t("Disable","Απενεργοποίηση"),t("Enable","Ενεργοποίηση"),t("Uninstall for this user","Απεγκατάσταση για αυτόν τον χρήστη")},(a,n)->confirm(Collections.singletonList(ids[i]),n)).show());
            if(optional)dialog.setNeutralButton(t("Select all","Επιλογή όλων"),null);
            AlertDialog shown=dialog.setNegativeButton(android.R.string.cancel,null).show();
            if(optional)shown.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                ListView list=shown.getListView();
                for(int i=0;i<ids.length;i++)list.setItemChecked(i,true);
            });
        });
    }
    private void confirm(List<String> ids,int action){
        String[] commands={"disable-user","enable","uninstall -k","install-existing"};
        String[] actions={t("Disable","Απενεργοποίηση"),t("Enable","Ενεργοποίηση"),t("Uninstall","Απεγκατάσταση"),t("Restore","Επαναφορά")};
        String message=String.join("\n",ids);
        if(action==0)message+="\n\n"+t("Disable is reversible. Restore disabled system apps from the Root tools menu. Even optional apps can affect features you use.","Η απενεργοποίηση είναι αναστρέψιμη. Επαναφορά από τα εργαλεία root. Ακόμη και προαιρετικές εφαρμογές μπορεί να επηρεάζουν λειτουργίες.");
        if(action==0||action==2)message+="\n\n"+t("Removing a dialer, launcher or system service can break calls, navigation or startup. A user-installed app may need its original APK to reinstall.","Η αφαίρεση τηλεφώνου, launcher ή υπηρεσίας μπορεί να διακόψει κλήσεις, πλοήγηση ή εκκίνηση. Μια εφαρμογή χρήστη μπορεί να χρειαστεί το αρχικό APK για επανεγκατάσταση.");
        new AlertDialog.Builder(this).setTitle(actions[action]).setMessage(message).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(actions[action],(d,w)->task(()->{
                StringBuilder report=new StringBuilder();for(String pkg:ids){
                    try{String result=su("pm "+commands[action]+" --user "+user+" "+quote(pkg)).trim();
                        report.append(pkg).append(": ").append(result).append('\n');}
                    catch(Exception error){report.append(pkg).append(": ").append(error.getMessage()).append('\n');}
                }return report.toString();
            },result->status.setText(result))).show();
    }
    private void restore(){
        task(()->{
            Set<String> all=new TreeSet<>(Arrays.asList(su("pm list packages -s -u --user "+user).split("\\s+")));
            all.removeAll(Arrays.asList(su("pm list packages -s --user "+user).split("\\s+")));
            ArrayList<String> result=new ArrayList<>();for(String pkg:all)if(pkg.startsWith("package:"))result.add(pkg.substring(8));return result;
        },rows->{
            if(rows.isEmpty()){status.setText(t("No removed system apps found.","Δεν βρέθηκαν αφαιρεμένες εφαρμογές συστήματος."));return;}
            new AlertDialog.Builder(this).setTitle(t("Restore for this user","Επαναφορά για αυτόν τον χρήστη")).setItems(rows.toArray(new String[0]),(d,n)->confirm(Collections.singletonList(rows.get(n)),3)).show();
        });
    }
    private void speed(){
        String[] factors={"0","0.5","1","1.5","2"};
        new AlertDialog.Builder(this).setTitle(t("System animation scale (default 1×)","Κλίμακα εφέ συστήματος (αρχική 1×)")).setItems(factors,(d,n)->task(()->su(
            "for k in window_animation_scale transition_animation_scale animator_duration_scale; do settings put global \"$k\" "+factors[n]+" || exit 1; done"),r->status.setText(factors[n]+"×"))).show();
    }
    private void animation(){
        new AlertDialog.Builder(this).setTitle(t("Boot animation","Εικόνα εκκίνησης")).setItems(new String[]{
            t("Choose bootanimation.zip","Επιλογή bootanimation.zip"),t("Choose Samsung startup and loop QMG files","Επιλογή QMG εκκίνησης και επανάληψης Samsung"),t("Remove DedSec overlay on next reboot","Αφαίρεση επικάλυψης DedSec στην επόμενη εκκίνηση"),t("Built-in Android boot animations","Ενσωματωμένες εικόνες εκκίνησης Android"),t("Samsung QMG animation catalog","Κατάλογος εικόνων Samsung QMG"),t("Import downloaded Samsung theme ZIP","Εισαγωγή ZIP θέματος Samsung")},
            (d,n)->{if(n<2){firstQmg=null;pickArt(n==0?17:18);}
                else if(n==2)task(()->su("test -d /data/adb/modules/dedsec_boot_visual && touch /data/adb/modules/dedsec_boot_visual/remove"),r->status.setText(t("Removal scheduled for next reboot.","Η αφαίρεση θα γίνει στην επόμενη εκκίνηση.")));else if(n==3)bootPresets();else if(n==4)samsungPresets();else pickSamsungZip();}).show();
    }
    private void pickSamsungZip(){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_SAMSUNG_ZIP);
    }
    private void bootPresets(){
        String[] names={"DedSec Purple","DedSec Green","DedSec Monochrome"};
        new AlertDialog.Builder(this).setTitle(t("Built-in Android boot animations","Ενσωματωμένες εικόνες εκκίνησης Android")).setItems(names,(d,n)->
            new AlertDialog.Builder(this).setTitle(names[n])
                .setMessage(t("Original offline animation for devices using bootanimation.zip. Samsung One UI normally requires QMG instead. No firmware partitions are modified. Remove other boot animation modules before installing.",
                    "Αρχική εικόνα για συσκευές με bootanimation.zip. Το Samsung One UI συνήθως απαιτεί QMG. Δεν αλλάζει το firmware. Αφαιρέστε άλλες μονάδες εικόνας πριν την εγκατάσταση."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(t("Install with Magisk","Εγκατάσταση με Magisk"),(a,w)->task(()->BootVisual.installPreset(this,n,greek),status::setText)).show()).show();
    }
    private void samsungPresets(){
        new AlertDialog.Builder(this).setTitle(t("Samsung QMG animation catalog","Κατάλογος εικόνων Samsung QMG"))
            .setMessage(t("SMbootFX by John0n1 offers DedSec, Android Purple, Blue Lines and Linux/Android QMG themes. These are external downloads, not embedded files. The Galaxy A22 is not explicitly tested by the author. Verify compatibility, licensing and recovery options; install only one theme at a time.",
                "Το SMbootFX του John0n1 διαθέτει QMG DedSec, Android Purple, Blue Lines και Linux/Android. Είναι εξωτερικές λήψεις. Το Galaxy A22 δεν αναφέρεται ως δοκιμασμένο. Ελέγξτε συμβατότητα, άδειες και ανάκτηση· μία εικόνα κάθε φορά."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Choose theme","Επιλογή θέματος"),(d,w)->{
                String[] names={"DedSec","Android Purple","Blue Lines","Linux / Android"};
                String[] files={"dedsec","android","blue-lines-a","linux"};
                new AlertDialog.Builder(this).setTitle(t("Samsung themes · external downloads","Θέματα Samsung · εξωτερικές λήψεις"))
                    .setItems(names,(a,n)->BundledRootCatalog.open(this,"https://github.com/John0n1/SMbootFX/releases/download/3.1.0/"+files[n]+"-bootfx-3.1.0-magisk.zip"))
                    .setNeutralButton(t("Source & credits","Πηγή και δημιουργοί"),(a,n)->BundledRootCatalog.open(this,"https://github.com/John0n1/SMbootFX"))
                    .setNegativeButton(android.R.string.cancel,null).show();
            }).show();
    }
    private void selectModulePack(){
        new AlertDialog.Builder(this).setTitle(t("Pack selected Magisk ZIPs","Πακέτο επιλεγμένων ZIP Magisk"))
            .setMessage(t("Choose trusted module ZIPs already on your phone. The backup preserves their original bytes and SHA-256 checksums. It is not flashable and does not install modules. Up to 32 files, 512 MiB total.",
                "Επίλεξε έμπιστα ZIP μονάδων από το κινητό. Το πακέτο διατηρεί τα αρχικά αρχεία και SHA-256. Δεν είναι εγκαταστάσιμο και δεν εγκαθιστά μονάδες. Έως 32 αρχεία, 512 MiB συνολικά."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Choose ZIPs","Επιλογή ZIP"),(d,w)->{
                selectedModules.clear();
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),PICK_MODULES);
            }).show();
    }
    private void pickArt(int request){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,request==18?"bootsamsung.qmg":request==19?"bootsamsungloop.qmg":"bootanimation.zip"),request);
    }
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putInt("bundled_module",bundledModule);state.putParcelable("first_qmg",firstQmg);state.putParcelableArrayList("module_pack_sources",selectedModules);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK_SAMSUNG_ZIP){
            if(result!=RESULT_OK||data==null||data.getData()==null)return;
            android.net.Uri source=data.getData();
            new AlertDialog.Builder(this).setTitle(t("Apply Samsung QMG theme?","Εφαρμογή θέματος Samsung QMG;"))
                .setMessage(t("Only the startup and loop QMG files are extracted. No third-party installation scripts run. The data-only overlay requires Magisk; remove conflicting boot themes first.",
                    "Εξάγονται μόνο τα αρχεία QMG εκκίνησης και επανάληψης. Δεν εκτελούνται scripts τρίτων. Απαιτείται Magisk· αφαιρέστε πρώτα άλλα θέματα εκκίνησης."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(t("Install with Magisk","Εγκατάσταση με Magisk"),(d,w)->task(()->BootVisual.installSamsungZip(this,source,greek),status::setText)).show();
            return;
        }
        if(request==SAVE_BUNDLED_MODULE){
            int choice=bundledModule;bundledModule=-1;
            if(result!=RESULT_OK||data==null||data.getData()==null||(choice<0||choice==2||choice>3))return;
            android.net.Uri target=data.getData();
            task(()->{
                try(OutputStream out=getContentResolver().openOutputStream(target,"w")){
                    if(out==null)throw new IOException("Cannot write ZIP");
                    BundledRootCatalog.export(this,choice,out);
                }
                return BundledRootCatalog.name(choice);
            },name->status.setText(t("Saved: ","Αποθηκεύτηκε: ")+name));return;
        }
        if(request==PICK_MODULES){
            selectedModules.clear();
            if(result!=RESULT_OK||data==null)return;
            LinkedHashSet<android.net.Uri> picked=new LinkedHashSet<>();
            if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++){
                android.net.Uri uri=data.getClipData().getItemAt(i).getUri();if(uri!=null)picked.add(uri);
            }
            if(data.getData()!=null)picked.add(data.getData());
            if(picked.isEmpty()||picked.size()>32){status.setText(t("Select 1–32 ZIP files.","Επίλεξε 1–32 ZIP."));return;}
            selectedModules.addAll(picked);
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"DedSec-Magisk-Modules.zip"),SAVE_MODULE_PACK);
            return;
        }
        if(request==SAVE_MODULE_PACK){
            ArrayList<android.net.Uri> sources=new ArrayList<>(selectedModules);selectedModules.clear();
            if(result!=RESULT_OK||data==null||data.getData()==null||sources.isEmpty())return;
            android.net.Uri target=data.getData();
            task(()->ModulePack.export(this,sources,target),count->status.setText(count+t(" module ZIPs exported with checksums."," ZIP μονάδων εξήχθησαν με αθροίσματα ελέγχου.")));
            return;
        }
        if(result!=RESULT_OK||data==null||data.getData()==null){firstQmg=null;return;}
        if(request==18){
            firstQmg=data.getData();new AlertDialog.Builder(this).setMessage(t("Now choose bootsamsungloop.qmg.","Τώρα επέλεξε το bootsamsungloop.qmg."))
                .setPositiveButton(android.R.string.ok,(d,w)->pickArt(19)).show();return;
        }
        if(request==17||request==19&&firstQmg!=null){
            android.net.Uri uri=request==17?data.getData():firstQmg;
            android.net.Uri loop=request==19?data.getData():null;firstQmg=null;
            new AlertDialog.Builder(this).setTitle(t("Install boot animation with Magisk?","Εγκατάσταση μέσω Magisk;"))
                .setMessage(t("Changes take effect on your next reboot. You can disable the DedSec Boot Visual module in Magisk.","Η αλλαγή ισχύει στην επόμενη εκκίνηση. Η μονάδα DedSec Boot Visual απενεργοποιείται από το Magisk."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->task(()->BootVisual.install(this,uri,loop,greek),status::setText)).show();
        }
    }
    @Override public void onBackPressed(){if(directory==null)super.onBackPressed();else if(directory.equals("/"))menu();else browse(new File(directory).getParent());}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
