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

/** On-demand own-module monitoring; other apps expose only consented Android usage statistics. */
public final class AppMonitorActivity extends Activity {
    private boolean greek,visible,measuring,showInactive;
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
        Row(DedSecCatalog.Item i,ModuleApplication.Status s){item=i;status=s;}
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
        Button refresh=action(t("Refresh","Ανανέωση"));refresh.setOnClickListener(v->refresh());header.addView(refresh);root.addView(header);
        summary=text(t("Checking built-in apps…","Έλεγχος ενσωματωμένων εφαρμογών…"),14);root.addView(summary);
        TextView info=text(t("Only embedded modules are shown. A retained session may be paused, not using CPU. Stop closes the module and its supported service, not the launcher. Save your work first.","Εμφανίζονται μόνο ενσωματωμένες εφαρμογές. Μια συνεδρία μπορεί να είναι σε παύση. Η διακοπή κλείνει την εφαρμογή και την υποστηριζόμενη υπηρεσία, όχι τον launcher. Αποθήκευσε πρώτα."),12);root.addView(info);
        CheckBox all=new CheckBox(this);all.setText(t("Show inactive modules","Εμφάνιση ανενεργών εφαρμογών"));all.setTextColor(fg);all.setOnCheckedChangeListener((v,on)->{showInactive=on;previous="";refresh();});root.addView(all);
        Button installed=action(t("Installed apps / usage","Εγκατεστημένες εφαρμογές / χρήση"));
        installed.setOnClickListener(v->showInstalledApps());root.addView(installed);
        list=new ListView(this);list.setDividerHeight(dp(1));list.setItemsCanFocus(true);
        adapter=new BaseAdapter(){
            @Override public int getCount(){return rows.size();}
            @Override public Object getItem(int position){return rows.get(position);}
            @Override public long getItemId(int position){return rows.get(position).item.iconId;}
            @Override public boolean hasStableIds(){return true;}
            @Override public View getView(int position,View old,ViewGroup parent){
                Row row=rows.get(position);ModuleApplication.Status s=row.status;
                LinearLayout line=new LinearLayout(AppMonitorActivity.this);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(dp(4),dp(7),dp(4),dp(7));
                line.addView(new DedSecIconView(AppMonitorActivity.this,row.item.iconId,accent,true,false,true),new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout details=new LinearLayout(AppMonitorActivity.this);details.setOrientation(LinearLayout.VERTICAL);details.setPadding(dp(8),0,dp(4),0);
                TextView name=text(row.item.name,15);details.addView(name);
                String state=s.visible?t("Visible session","Ορατή συνεδρία"):s.retained?t("Background session","Συνεδρία στο παρασκήνιο"):s.service?t("Service running","Ενεργή υπηρεσία"):t("Inactive","Ανενεργή");
                if(s.service&&(s.visible||s.retained))state+=t(" + service"," + υπηρεσία");
                details.addView(text(state,12));line.addView(details,new LinearLayout.LayoutParams(0,-2,1));
                Button stop=action(t("Stop","Διακοπή"));stop.setEnabled(s.active());stop.setOnClickListener(v->confirmStop(row.item));line.addView(stop);
                return line;
            }
        };
        list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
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
        new Thread(()->{
            ArrayList<String> labels=new ArrayList<>(),packages=new ArrayList<>();
            try{
                android.content.pm.PackageManager pm=getPackageManager();
                long now=System.currentTimeMillis();
                android.app.usage.UsageStatsManager usage=getSystemService(android.app.usage.UsageStatsManager.class);
                Map<String,android.app.usage.UsageStats> stats=usage==null?Collections.emptyMap():usage.queryAndAggregateUsageStats(now-86400000L,now);
                ArrayList<android.content.pm.ResolveInfo> apps=new ArrayList<>(pm.queryIntentActivities(new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER),0));
                apps.sort((a,b)->{
                    android.app.usage.UsageStats x=stats.get(a.activityInfo.packageName),y=stats.get(b.activityInfo.packageName);
                    return Long.compare(y==null?0:y.getLastTimeUsed(),x==null?0:x.getLastTimeUsed());
                });
                HashSet<String> seen=new HashSet<>();
                for(android.content.pm.ResolveInfo app:apps){
                    String pkg=app.activityInfo.packageName;
                    if(pkg.equals(getPackageName())||!seen.add(pkg))continue;
                    android.app.usage.UsageStats stat=stats.get(pkg);
                    String detail=stat==null||stat.getLastTimeUsed()<now-86400000L?t("No recorded recent use","Χωρίς πρόσφατη χρήση"):
                        t("Foreground minutes: ","Λεπτά προσκηνίου: ")+stat.getTotalTimeInForeground()/60000+" • "+t("Last used: ","Τελευταία χρήση: ")+android.text.format.DateUtils.getRelativeTimeSpanString(stat.getLastTimeUsed(),now,60000);
                    labels.add(app.loadLabel(pm)+"\n"+detail);packages.add(pkg);
                }
            }catch(RuntimeException ex){handler.post(()->Toast.makeText(this,t("Usage data unavailable","Μη διαθέσιμα στοιχεία χρήσης"),Toast.LENGTH_SHORT).show());return;}
            handler.post(()->{
                if(!visible||isFinishing()||isDestroyed())return;
                new AlertDialog.Builder(this).setTitle(t("Installed apps • last 24 hours","Εφαρμογές • τελευταίο 24ωρο"))
                    .setItems(labels.toArray(new String[0]),(d,w)->{
                        try{startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packages.get(w))));}
                        catch(RuntimeException ex){Toast.makeText(this,t("App settings unavailable","Μη διαθέσιμες ρυθμίσεις"),Toast.LENGTH_SHORT).show();}
                    }).setMessage(labels.isEmpty()?t("No visible installed apps","Δεν βρέθηκαν εφαρμογές"):null)
                    .setNegativeButton(android.R.string.cancel,null).show();
            });
        },"dedsec-installed-usage").start();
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
        new Thread(()->{
            Map<String,ModuleApplication.Status> result;
            try{result=ModuleApplication.snapshot(getApplicationContext());}
            catch(RuntimeException e){result=Collections.emptyMap();}
            final Map<String,ModuleApplication.Status> snapshot=result;
            handler.post(()->{
                measuring=false;
                if(!visible||isDestroyed())return;
                ArrayList<Row> next=new ArrayList<>();int active=0;
                StringBuilder identity=new StringBuilder();
                for(DedSecCatalog.Item item:DedSecCatalog.APPS){
                    ModuleApplication.Status s=snapshot.get(item.packageName);if(s==null)continue;
                    if(s.active())active++;
                    if(!s.active()&&!showInactive)continue;
                    next.add(new Row(item,s));identity.append(item.packageName).append(s.visible).append(s.retained).append(s.service);
                }
                next.sort((a,b)->Boolean.compare(b.status.active(),a.status.active()));
                String label= snapshot.isEmpty()?t("Status unavailable","Μη διαθέσιμη κατάσταση"):active==0?t("No other active modules","Καμία άλλη ενεργή εφαρμογή"):active+t(" active modules"," ενεργές εφαρμογές");
                summary.setText(label);
                if(!previous.equals(identity.toString())){previous=identity.toString();rows.clear();rows.addAll(next);adapter.notifyDataSetChanged();}
                handler.postDelayed(tick,3000);
            });
        },"dedsec-module-monitor").start();
    }
    @Override protected void onResume(){super.onResume();visible=true;refresh();}
    @Override protected void onPause(){visible=false;handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){visible=false;handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
