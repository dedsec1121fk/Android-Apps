package com.dedsec.applauncher;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.provider.Settings;
import android.widget.Toast;
import java.time.*;
import java.util.*;
import java.util.concurrent.Executors;

/** Voluntary launch limits. Does not monitor the screen or stop other processes. */
final class ScreenTime {
    private final Activity host;
    private final SharedPreferences prefs;
    private final boolean greek;
    private final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    private int request;
    ScreenTime(Activity host,boolean greek){
        this.host=host;this.greek=greek;
        prefs=host.getSharedPreferences("launch_limits",Context.MODE_PRIVATE);
    }
    void cancel(){request++;}
    void close(){request++;worker.shutdownNow();}
    private String t(String en,String el){return greek?el:en;}
    private String name(){return t("Screen time","Χρόνος οθόνης");}
    private boolean alive(){return !host.isFinishing()&&!host.isDestroyed();}
    private boolean allowed(){
        AppOpsManager manager=host.getSystemService(AppOpsManager.class);
        try{return manager!=null && manager.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),host.getPackageName())==AppOpsManager.MODE_ALLOWED;}
        catch(RuntimeException denied){return false;}
    }
    private void access(){
        try{host.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}
        catch(RuntimeException missing){Toast.makeText(host,t("Usage access unavailable","Χωρίς πρόσβαση χρήσης"),Toast.LENGTH_LONG).show();}
    }
    private long today(String pkg){
        if(!allowed())return -1;
        try{
            long now=System.currentTimeMillis();
            long midnight=LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            UsageEvents stream=host.getSystemService(UsageStatsManager.class).queryEvents(midnight-86400000L,now);
            if(stream==null)return -1;
            TimeRules.Usage usage=new TimeRules.Usage(midnight,now);
            UsageEvents.Event event=new UsageEvents.Event();
            while(stream.hasNextEvent()){
                if(Thread.currentThread().isInterrupted())return -1;
                stream.getNextEvent(event);
                int type=event.getEventType();
                if(type==UsageEvents.Event.SCREEN_NON_INTERACTIVE || type==UsageEvents.Event.DEVICE_SHUTDOWN)
                    usage.event(event.getTimeStamp(),false);
                else if(pkg.equals(event.getPackageName()) && (type==UsageEvents.Event.MOVE_TO_FOREGROUND||type==UsageEvents.Event.MOVE_TO_BACKGROUND))
                    usage.event(event.getTimeStamp(),type==UsageEvents.Event.MOVE_TO_FOREGROUND);
            }
            return usage.millis();
        }catch(RuntimeException e){return -1;}
    }
    private void read(String key,java.util.function.LongConsumer done){
        int id=++request;
        worker.execute(()->{
            long used=today(key);
            host.runOnUiThread(()->{if(alive()&&id==request)done.accept(used);});
        });
    }
    private long remaining(String key){return TimeRules.remaining(prefs.getLong("pause."+key,0),System.currentTimeMillis());}
    private int limit(String key){return prefs.getInt("limit."+key,0);}
    private void blocked(String key,String message){
        new AlertDialog.Builder(host).setTitle(name()).setMessage(message)
            .setPositiveButton(android.R.string.ok,null)
            .setNeutralButton(t("Manage","Διαχείριση"),(d,w)->edit(key,key)).show();
    }
    void check(String raw,Runnable open){
        request++;
        String key=TimeRules.key(raw);
        long left=remaining(key);
        if(left>0){blocked(key,t("Paused for another ","Σε παύση για ακόμη ")+left+t(" min"," λεπτά"));return;}
        int minutes=limit(key);
        if(minutes<=0||key.startsWith("embedded:")){open.run();return;}
        read(key,used->{
            if(used<0)new AlertDialog.Builder(host).setTitle(name())
                .setMessage(t("Usage unavailable. Allow usage access to check today's limit.","Δεν υπάρχουν στοιχεία χρήσης. Επίτρεψε πρόσβαση για έλεγχο του ημερήσιου ορίου."))
                .setPositiveButton(t("Usage access","Πρόσβαση χρήσης"),(d,w)->access())
                .setNeutralButton(t("Open once","Άνοιγμα μία φορά"),(d,w)->open.run())
                .setNegativeButton(android.R.string.cancel,null).show();
            else if(TimeRules.overLimit(used,minutes))blocked(key,t("Daily limit reached. Resets at midnight.","Έφτασες το ημερήσιο όριο. Μηδενίζεται τα μεσάνυχτα."));
            else open.run();
        });
    }
    void show(List<HomeActivity.LaunchEntry> entries){
        Map<String,String> labels=new LinkedHashMap<>();
        for(HomeActivity.LaunchEntry e:entries){
            String key=TimeRules.key(e.pkg);
            if(key.startsWith("folder:")||key.startsWith("result:")||key.equals(host.getPackageName())
                ||key.equals("com.android.settings")||key.equals("com.android.systemui"))continue;
            labels.put(key,e.label);
        }
        ArrayList<String> keys=new ArrayList<>(labels.keySet());
        keys.sort(Comparator.comparing((String k)->remaining(k)==0&&limit(k)==0)
                .thenComparing(labels::get,String.CASE_INSENSITIVE_ORDER));
        String[] rows=new String[keys.size()];
        for(int i=0;i<rows.length;i++){
            String k=keys.get(i);
            rows[i]=labels.get(k)+(k.startsWith("embedded:")?t(" (built-in)"," (ενσωματωμένη)"):"")
                +(remaining(k)>0?" · ⏸ "+remaining(k)+"′":"")+(limit(k)>0?" · "+limit(k)+t(" min/day"," λεπτά/ημέρα"):"");
        }
        new AlertDialog.Builder(host).setTitle(name()).setItems(rows,(d,i)->edit(keys.get(i),labels.get(keys.get(i))))
            .setNeutralButton(t("Usage access","Πρόσβαση χρήσης"),(d,w)->access())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void edit(String key,String label){
        boolean builtin=key.startsWith("embedded:");
        String[] options={t("Pause for 15 minutes","Παύση για 15 λεπτά"),t("Pause for 30 minutes","Παύση για 30 λεπτά"),
            t("Pause for an hour","Παύση για μία ώρα"),t("Pause until midnight","Παύση μέχρι τα μεσάνυχτα"),
            t("Resume now","Συνέχεια τώρα"),t("Today's usage and daily limit","Σημερινή χρήση και ημερήσιο όριο")};
        new AlertDialog.Builder(host).setTitle(label).setItems(Arrays.copyOf(options,builtin?5:6),(d,i)->{
            if(i==5){read(key,used->daily(key,label,used));return;}
            long until=i==4?0:i==3?LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli():
                System.currentTimeMillis()+new int[]{15,30,60}[i]*60000L;
            prefs.edit().putLong("pause."+key,until).apply();
            Toast.makeText(host,options[i],Toast.LENGTH_SHORT).show();
        }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void daily(String key,String label,long used){
        int[] values={0,15,30,45,60,90,120,180};
        String[] options=new String[values.length];int chosen=0;
        for(int i=0;i<values.length;i++){
            options[i]=i==0?t("No daily limit","Χωρίς όριο"):values[i]+t(" min/day"," λεπτά/ημέρα");
            if(values[i]==limit(key))chosen=i;
        }
        String report=used<0?t("Usage access needed","Απαιτείται πρόσβαση χρήσης"):
            t("Today, about ","Σήμερα, περίπου ")+used/60000+t(" min"," λεπτά");
        new AlertDialog.Builder(host).setTitle(label+"\n"+report)
            .setSingleChoiceItems(options,chosen,(d,i)->{
                d.dismiss();
                if(i!=0&&used<0){access();return;}
                prefs.edit().putInt("limit."+key,values[i]).apply();
                Toast.makeText(host,options[i],Toast.LENGTH_SHORT).show();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
}
