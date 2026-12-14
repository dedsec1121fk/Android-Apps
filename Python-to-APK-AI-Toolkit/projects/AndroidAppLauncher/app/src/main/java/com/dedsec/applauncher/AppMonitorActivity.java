package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Installed-app inventory, module sessions and on-demand resource sampling. */
public final class AppMonitorActivity extends Activity {
    private boolean greek,visible,measuring,showInactive=true,runningOnly,rootEnabled;
    private AppResourceSampler.Sample previousRoot;
    private long previousCpu,previousCpuAt;
    private Map<String,AppResourceSampler.Usage> live=Collections.emptyMap();
    private Button rootControl;
    private boolean rootSampleAvailable;
    private long inventoryAt,batteryAt;
    private Map<Integer,Double> battery=Collections.emptyMap();
    private List<Row> inventory=Collections.emptyList();
    private int bg,fg,accent;
    private TextView summary;
    private ListView list;
    private final ArrayList<Row> rows=new ArrayList<>();
    private BaseAdapter adapter;
    private String previous="";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->refresh();
    private static final class Row {
        final DedSecCatalog.Item item;final ModuleApplication.Status status;
        final String pkg,label,detail;final int uid;final boolean system;
        Row(DedSecCatalog.Item i,ModuleApplication.Status s){item=i;status=s;pkg=i.packageName;label=i.name;detail="";uid=-1;system=false;}
        Row(String p,String n,String d,int appUid){this(p,n,d,appUid,false);}
        Row(String p,String n,String d,int appUid,boolean system){item=null;status=null;pkg=p;label=n;detail=d;uid=appUid;this.system=system;}
        String resourceKey(){return uid+":"+pkg;}
        boolean heading(){return uid==-2;}
        boolean active(){return status!=null&&status.active();}
    }
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}
    private String t(String en,String el){return greek?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size){TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(fg);return view;}
    private Button action(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);return b;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        android.content.SharedPreferences prefs=getSharedPreferences(HomeActivity.PREF,MODE_PRIVATE);
        bg=LauncherPersonalization.background(this,prefs);fg=LauncherPersonalization.foreground(this,prefs);accent=LauncherHardwareSkin.LAVENDER;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(8),dp(12),dp(8));root.setBackgroundColor(bg);
        LauncherSafeInsets.apply(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        Button back=action(t("Back","Πίσω"));back.setOnClickListener(v->finish());header.addView(back);
        TextView title=text(t("App Monitor","Παρακολούθηση εφαρμογών"),21);title.setTextColor(accent);title.setGravity(Gravity.CENTER);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button refresh=action(t("Refresh","Ανανέωση"));refresh.setOnClickListener(v->{inventoryAt=0;refresh();});header.addView(refresh);root.addView(header);
        summary=text(t("Checking built-in apps…","Έλεγχος ενσωματωμένων εφαρμογών…"),14);root.addView(summary);
        TextView info=text(t("CPU is a share of total CPU capacity. Root mode reports resident RAM (RSS); shared pages can count in more than one process.",
            "Η CPU δείχνει ποσοστό της συνολικής ισχύος CPU. Με root, η RAM είναι RSS· κοινές σελίδες μπορεί να μετρηθούν σε περισσότερες διεργασίες."),12);root.addView(info);
        rootControl=action(t("Enable live apps (root)","Ενεργές εφαρμογές (root)"));
        rootControl.setOnClickListener(v->toggleRoot());root.addView(rootControl);
        CheckBox running=new CheckBox(this);
        running.setText(t("Show measured apps only","Μόνο εφαρμογές με μέτρηση"));
        running.setTextColor(fg);
        running.setOnCheckedChangeListener((v,on)->{runningOnly=on;previous="";refresh();});
        root.addView(running);
        CheckBox all=new CheckBox(this);all.setText(t("Show inactive built-in modules","Εμφάνιση ανενεργών ενσωματωμένων εφαρμογών"));all.setChecked(true);all.setTextColor(fg);all.setOnCheckedChangeListener((v,on)->{showInactive=on;previous="";refresh();});root.addView(all);
        Button installed=action(t("Usage access / refresh","Πρόσβαση χρήσης / ανανέωση"));
        installed.setOnClickListener(v->showInstalledApps());root.addView(installed);
        list=new ListView(this);list.setDividerHeight(dp(1));list.setItemsCanFocus(true);
        adapter=new BaseAdapter(){
            @Override public int getCount(){return rows.size();}
            @Override public Object getItem(int position){return rows.get(position);}
            @Override public long getItemId(int position){Row row=rows.get(position);return row.item!=null?row.item.iconId:100L+(row.pkg.hashCode()&0xffffffffL);}
            @Override public boolean hasStableIds(){return true;}
            @Override public boolean areAllItemsEnabled(){return false;}
            @Override public boolean isEnabled(int position){return !rows.get(position).heading();}
            @Override public View getView(int position,View old,ViewGroup parent){
                Row row=rows.get(position);ModuleApplication.Status s=row.status;
                if(row.heading()){
                    TextView heading=text(row.label,16);
                    heading.setPadding(dp(6),dp(14),dp(6),dp(6));
                    heading.setTextColor(accent);
                    heading.setTypeface(null,android.graphics.Typeface.BOLD);
                    if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
                    return heading;
                }
                LinearLayout line=new LinearLayout(AppMonitorActivity.this);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(dp(4),dp(7),dp(4),dp(7));
                if(row.item!=null)line.addView(new DedSecIconView(AppMonitorActivity.this,row.item.iconId,accent,true,false,true),new LinearLayout.LayoutParams(dp(44),dp(44)));
                else{ImageView icon=new ImageView(AppMonitorActivity.this);try{icon.setImageDrawable(getPackageManager().getApplicationIcon(row.pkg));}catch(Exception ignored){icon.setImageResource(android.R.drawable.sym_def_app_icon);}icon.setScaleType(ImageView.ScaleType.FIT_CENTER);line.addView(icon,new LinearLayout.LayoutParams(dp(44),dp(44)));}
                LinearLayout details=new LinearLayout(AppMonitorActivity.this);details.setOrientation(LinearLayout.VERTICAL);details.setPadding(dp(8),0,dp(4),0);
                TextView name=text(row.label,15);details.addView(name);
                String state=s==null?row.detail:s.visible?t("Visible session","Ορατή συνεδρία"):s.retained?t("Background session","Συνεδρία στο παρασκήνιο"):s.service?t("Service running","Ενεργή υπηρεσία"):t("Inactive","Ανενεργή");
                if(s!=null&&s.service&&(s.visible||s.retained))state+=t(" + service"," + υπηρεσία");
                details.addView(text(state,12));
                if(s==null){
                    details.addView(text(resourceText(row),12));
                    Double estimate=battery.get(row.uid);
                    if(estimate!=null)details.addView(text(t("Battery (UID): ","Μπαταρία (UID): ")
                        +String.format(Locale.getDefault(),"%.2f mAh",estimate),12));
                }
                line.addView(details,new LinearLayout.LayoutParams(0,-2,1));
                LinearLayout actions=new LinearLayout(AppMonitorActivity.this);
                actions.setOrientation(LinearLayout.VERTICAL);
                if(s==null){
                    Button info=action(t("App info","Πληροφορίες"));info.setOnClickListener(v->openAppInfo(row.pkg));actions.addView(info);
                    if(canOfferStop(row)){
                        boolean direct=rootSampleAvailable&&live.containsKey(row.resourceKey());
                        Button stop=action(direct?t("Stop","Διακοπή"):t("Stop in Settings","Διακοπή στις Ρυθμίσεις"));
                        stop.setOnClickListener(v->{if(direct)confirmStopApp(row);else openAppInfo(row.pkg);});
                        actions.addView(stop);
                    }
                }else if(s.active()){
                    Button stop=action(t("Stop","Διακοπή"));stop.setOnClickListener(v->confirmStop(row.item));actions.addView(stop);
                }
                line.addView(actions);
                return line;
            }
        };
        list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    private void toggleRoot(){
        if(rootEnabled){
            rootEnabled=false;rootSampleAvailable=false;previousRoot=null;live=Collections.emptyMap();battery=Collections.emptyMap();batteryAt=0;
            rootControl.setText(t("Enable live apps (root)","Ενεργές εφαρμογές (root)"));refresh();return;
        }
        new AlertDialog.Builder(this).setTitle(t("Live app resources","Πόροι ενεργών εφαρμογών"))
            .setMessage(t("Allow read-only root access to measure CPU, RAM and estimated battery use for other installed apps. Sampling runs while App Monitor is open.",
                "Επίτρεψε πρόσβαση root μόνο για ανάγνωση και μέτρηση CPU, RAM και εκτιμώμενης χρήσης μπαταρίας άλλων εφαρμογών. Η μέτρηση γίνεται όσο είναι ανοιχτή η παρακολούθηση."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Enable","Ενεργοποίηση"),(d,w)->{
                rootEnabled=true;rootControl.setText(t("Disable live apps (root)","Απενεργοποίηση μέτρησης root"));refresh();
            }).show();
    }

    private String resourceText(Row row){
        AppResourceSampler.Usage usage=live.get(row.resourceKey());
        if(usage==null) return rootSampleAvailable
            ?t("No matching process in this sample","Χωρίς αντιστοιχισμένη διεργασία στη μέτρηση")
            :t("Live CPU and RAM unavailable","Μη διαθέσιμη ζωντανή CPU και RAM");
        String ram=String.format(Locale.getDefault(),"%.1f MiB",usage.kib/1024.0);
        String cpu=Double.isFinite(usage.cpu)
            ?String.format(Locale.getDefault(),"%.1f%%",Math.min(100,usage.cpu))
            :t("sampling","μέτρηση");
        return (rootSampleAvailable?"RAM (RSS) ":t("RAM (PSS, this process) ","RAM (PSS, αυτή η διεργασία) "))+ram+" · CPU "+cpu;
    }

    private boolean usageAllowed(){
        android.app.AppOpsManager ops=getSystemService(android.app.AppOpsManager.class);
        return ops!=null&&ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),getPackageName())==android.app.AppOpsManager.MODE_ALLOWED;
    }
    private void showInstalledApps(){
        if(!usageAllowed()){
            new AlertDialog.Builder(this).setTitle(t("Usage access","Πρόσβαση χρήσης"))
                .setMessage(t("Android only provides recent foreground usage, not reliable running-process state, CPU or RAM for other apps. Grant optional Usage Access to view the last 24 hours locally. Nothing is uploaded.","Το Android παρέχει πρόσφατη χρήση προσκηνίου, όχι αξιόπιστη κατάσταση διεργασίας, CPU ή RAM άλλων εφαρμογών. Προαιρετική πρόσβαση για το τελευταίο 24ωρο τοπικά. Δεν αποστέλλονται δεδομένα."))
                .setPositiveButton(t("Open settings","Άνοιγμα ρυθμίσεων"),(d,w)->{
                    try{startActivity(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));}
                    catch(RuntimeException ex){Toast.makeText(this,t("Settings unavailable","Μη διαθέσιμες ρυθμίσεις"),Toast.LENGTH_SHORT).show();}
                }).setNegativeButton(android.R.string.cancel,null).show();return;
        }
        inventoryAt=0;refresh();
    }
    private void openAppInfo(String pkg){
        try{startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+pkg)));}
        catch(RuntimeException ex){Toast.makeText(this,t("App settings unavailable","Μη διαθέσιμες ρυθμίσεις"),Toast.LENGTH_SHORT).show();}
    }
    private List<Row> collectInstalledApps(){
        android.content.pm.PackageManager pm=getPackageManager();
        long now=System.currentTimeMillis();
        Map<String,android.app.usage.UsageStats> stats=Collections.emptyMap();
        boolean granted=usageAllowed();
        if(granted)try{
            android.app.usage.UsageStatsManager usage=getSystemService(android.app.usage.UsageStatsManager.class);
            if(usage!=null){Map<String,android.app.usage.UsageStats> available=usage.queryAndAggregateUsageStats(now-86400000L,now);if(available!=null)stats=available;}
        }catch(RuntimeException ignored){}
        ArrayList<Row> found=new ArrayList<>();
        java.util.Set<String> listed=new java.util.HashSet<>();
        for(android.content.pm.ApplicationInfo app:pm.getInstalledApplications(0)){
            String pkg=app.packageName;listed.add(pkg);
            android.app.usage.UsageStats stat=stats.get(pkg);
            String detail=!granted?t("Installed • usage access not granted","Εγκατεστημένη • χωρίς πρόσβαση χρήσης"):
                stat==null||stat.getLastTimeUsed()<now-86400000L?t("Installed • no recent use recorded","Εγκατεστημένη • χωρίς πρόσφατη χρήση"):
                t("24h foreground: ","24ωρη χρήση: ")+stat.getTotalTimeInForeground()/60000+t(" min • last: "," λεπτά • τελευταία: ")+android.text.format.DateUtils.getRelativeTimeSpanString(stat.getLastTimeUsed(),now,60000);
            if((app.flags&android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0)detail+=t(" • system"," • σύστημα");
            found.add(new Row(pkg,String.valueOf(app.loadLabel(pm)),detail,app.uid,systemApp(app)));
        }
        final Map<String,android.app.usage.UsageStats> recent=stats;
        for(android.app.usage.UsageStats usage:recent.values())if(!listed.contains(usage.getPackageName())&&usage.getLastTimeUsed()>=now-86400000L)
            found.add(new Row(usage.getPackageName(),usage.getPackageName(),t("Last used ","Τελευταία χρήση ")+android.text.format.DateUtils.getRelativeTimeSpanString(usage.getLastTimeUsed(),now,60000),-1));
        found.sort(java.util.Comparator.<Row>comparingLong(row->{
            android.app.usage.UsageStats usage=recent.get(row.pkg);
            return usage==null?0:usage.getLastTimeUsed();
        }).reversed().thenComparing(row->row.label,String.CASE_INSENSITIVE_ORDER));
        return found;
    }
    private boolean canOfferStop(Row row){
        return row.uid>=0&&row.uid%100000>=10000&&row.uid/100000==android.os.Process.myUid()/100000&&!getPackageName().equals(row.pkg)&&!row.system;
    }

    private void confirmStopApp(Row row){
        new AlertDialog.Builder(this).setTitle(row.label)
            .setMessage(t("Force stop this app? Unsaved work may be lost.",
                "Αναγκαστική διακοπή; Μπορεί να χαθεί μη αποθηκευμένη εργασία."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Stop","Διακοπή"),(dialog,which)->{
                if(!rootSampleAvailable||!canOfferStop(row)||!live.containsKey(row.resourceKey()))return;
                new Thread(()->{
                    boolean stopped=false;
                    try{
                        android.content.pm.ApplicationInfo app=getPackageManager().getApplicationInfo(row.pkg,0);
                        if(app.uid==row.uid&&!systemApp(app)){
                            AppMonitorCommands.stop(row.pkg,android.os.Process.myUid()/100000);
                            stopped=true;
                        }
                    }catch(Exception ignored){}
                    final boolean success=stopped;
                    handler.post(()->{
                        if(isDestroyed())return;
                        Toast.makeText(this,success?t("App stopped","Η εφαρμογή διακόπηκε"):
                            t("Could not stop app","Αδυναμία διακοπής εφαρμογής"),Toast.LENGTH_SHORT).show();
                        refresh();
                    });
                },"monitor-stop").start();
            }).show();
    }

    private static boolean systemApp(android.content.pm.ApplicationInfo app){
        return (app.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM
            |android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
    }

    private void confirmStop(DedSecCatalog.Item item){
        String note=t("Close this module and its supported background service? Unsaved work can be lost.","Κλείσιμο της εφαρμογής και της υποστηριζόμενης υπηρεσίας; Μη αποθηκευμένες αλλαγές μπορεί να χαθούν.");
        if("com.dedsec.deadmansswitch".equals(item.packageName))note+=t("\nStopping may interrupt an active safety check-in.","\nΗ διακοπή μπορεί να διακόψει ενεργό έλεγχο ασφαλείας.");
        if("com.dedsec.ghostmode".equals(item.packageName))note+=t("\nAndroid privacy settings already changed by Ghost Mode are not automatically restored. Use its own controls to restore them.","\nΟι αλλαγές απορρήτου Android δεν αναιρούνται αυτόματα. Χρησιμοποίησε τις ρυθμίσεις Ghost Mode.");
        new AlertDialog.Builder(this).setTitle(item.name).setMessage(note).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Stop","Διακοπή"),(d,w)->{
                try{ModuleApplication.stop(this,item.packageName);Toast.makeText(this,t("Stop requested","Ζητήθηκε διακοπή"),Toast.LENGTH_SHORT).show();}
                catch(RuntimeException e){Toast.makeText(this,t("Unable to stop service","Αδυναμία διακοπής υπηρεσίας"),Toast.LENGTH_LONG).show();}
                handler.removeCallbacks(tick);handler.postDelayed(tick,700);
            }).show();
    }
    private void refresh(){
        handler.removeCallbacks(tick);
        if(!visible||measuring)return;
        measuring=true;
        final boolean refreshInventory=inventoryAt==0||android.os.SystemClock.elapsedRealtime()-inventoryAt>=30000;
        final boolean requestRoot=rootEnabled;
        final boolean refreshBattery=requestRoot&&(batteryAt==0||android.os.SystemClock.elapsedRealtime()-batteryAt>=60000);
        final AppResourceSampler.Sample baseline=previousRoot;
        final long ownCpu=previousCpu,ownAt=previousCpuAt;
        new Thread(()->{
            long at=android.os.SystemClock.elapsedRealtime(),cpu=android.os.Process.getElapsedCpuTime();
            AppResourceSampler.Usage own=new AppResourceSampler.Usage();
            own.add(android.os.Debug.getPss(), ownAt==0||at<=ownAt ? Double.NaN
                : 100.0*(cpu-ownCpu)/(at-ownAt)/Runtime.getRuntime().availableProcessors());
            Map<String,AppResourceSampler.Usage> ownOnly=Collections.singletonMap(
                android.os.Process.myUid()+":"+getPackageName(),own);
            AppResourceSampler.Sample captured=null;
            Map<String,AppResourceSampler.Usage> readings=ownOnly;
            if(requestRoot)try{
                AppResourceSampler.Sample frame=AppResourceSampler.readRoot(baseline==null);
                readings=frame.usageSince(baseline,android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE));
                captured=frame;
            }catch(Exception ignored){}
            Map<Integer,Double> estimate=null;
            if(captured!=null&&refreshBattery){
                try{estimate=AppMonitorCommands.battery();}catch(Exception ignored){estimate=Collections.emptyMap();}
            }
            final Map<Integer,Double> nextBattery=estimate;
            final AppResourceSampler.Sample nextRoot=captured;
            final Map<String,AppResourceSampler.Usage> nextReadings=readings;
            Map<String,ModuleApplication.Status> result;
            try{result=ModuleApplication.snapshot(getApplicationContext());}
            catch(RuntimeException e){result=Collections.emptyMap();}
            final Map<String,ModuleApplication.Status> snapshot=result;
            List<Row> loaded=null;
            if(refreshInventory)try{loaded=collectInstalledApps();}catch(RuntimeException ignored){}
            final List<Row> fresh=loaded;
            handler.post(()->{
                measuring=false;
                if(!visible||isDestroyed())return;
                previousCpu=cpu;previousCpuAt=at;
                rootSampleAvailable=rootEnabled&&requestRoot&&nextRoot!=null;
                previousRoot=rootSampleAvailable?nextRoot:null;
                live=rootSampleAvailable?nextReadings:ownOnly;
                if(!rootSampleAvailable){battery=Collections.emptyMap();batteryAt=0;}
                else if(nextBattery!=null){battery=nextBattery;batteryAt=android.os.SystemClock.elapsedRealtime();}
                if(requestRoot&&rootEnabled&&!rootSampleAvailable){
                    rootEnabled=false;
                    rootControl.setText(t("Enable live apps (root)","Ενεργές εφαρμογές (root)"));
                    Toast.makeText(this,t("Root sampling was unavailable or denied","Η μέτρηση root δεν ήταν διαθέσιμη ή απορρίφθηκε"),Toast.LENGTH_LONG).show();
                }
                ArrayList<Row> next=new ArrayList<>(),runningRows=new ArrayList<>(),otherRows=new ArrayList<>();
                int active=0;
                StringBuilder identity=new StringBuilder();
                for(DedSecCatalog.Item item:DedSecCatalog.APPS){
                    ModuleApplication.Status state=snapshot.get(item.packageName);
                    if(state==null)continue;
                    if(state.active()){active++;runningRows.add(new Row(item,state));}
                    else if(showInactive&&!runningOnly)otherRows.add(new Row(item,state));
                    identity.append(item.packageName).append(state.visible).append(state.retained).append(state.service);
                }
                if(fresh!=null){inventory=fresh;inventoryAt=android.os.SystemClock.elapsedRealtime();}
                ArrayList<Row> measured=new ArrayList<>();
                for(Row row:inventory){
                    if(live.containsKey(row.resourceKey()))measured.add(row);
                    else if(!runningOnly)otherRows.add(row);
                    identity.append(row.pkg).append(row.label).append(row.detail).append(resourceText(row)).append(battery.get(row.uid));
                }
                measured.sort(Comparator.comparingLong((Row row)->live.get(row.resourceKey()).kib).reversed());
                runningRows.addAll(measured);
                if(!runningRows.isEmpty()){
                    next.add(new Row("@running",t("Currently running","Εκτελούνται τώρα"),"",-2));
                    next.addAll(runningRows);
                }
                if(!otherRows.isEmpty()){
                    next.add(new Row("@other",t("Other apps","Άλλες εφαρμογές"),"",-2));
                    next.addAll(otherRows);
                }
                for(Row row:next)identity.append(row.pkg).append('|');
                identity.append(rootSampleAvailable);
                String label=active+t(" active modules"," ενεργές εφαρμογές");
                summary.setText(label+" • "+inventory.size()+t(" installed apps"," εγκατεστημένες εφαρμογές")+"\n"+
                    (rootSampleAvailable?t("Live app resources • root","Ζωντανοί πόροι εφαρμογών • root")
                        :t("Without root: this launcher process only","Χωρίς root: μόνο η διεργασία του launcher"))+"\n"+
                    (battery.isEmpty()?t("Battery estimate unavailable","Μη διαθέσιμη εκτίμηση μπαταρίας")
                        :t("Battery estimate since charge • shared UIDs share a reading",
                            "Εκτίμηση μπαταρίας από τη φόρτιση • κοινό UID, κοινή μέτρηση")));
                if(!previous.equals(identity.toString())){previous=identity.toString();rows.clear();rows.addAll(next);adapter.notifyDataSetChanged();}
                handler.postDelayed(tick,3000);
            });
        },"dedsec-module-monitor").start();
    }
    @Override protected void onResume(){super.onResume();visible=true;inventoryAt=0;refresh();}
    @Override protected void onPause(){visible=false;handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){visible=false;handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
