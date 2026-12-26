package com.dedsec.applauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Tracks only this APK's own built-in activities, in every private process.
 * No polling, Usage Access, accessibility inspection, or third-party process killing. */
public final class ModuleApplication extends Application implements Application.ActivityLifecycleCallbacks {
    static final String STOP="com.dedsec.applauncher.STOP_MODULE";
    static final String CONTROL_PERMISSION="com.dedsec.applauncher.permission.MODULE_CONTROL";
    private final IdentityHashMap<Activity,Boolean> sessions=new IdentityHashMap<>();
    private AtomicFile state;
    private boolean listening;
    private final BroadcastReceiver stopReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){
            String key=intent.getStringExtra("module");
            if(DedSecCatalog.byPackage(key)==null)return;
            for(Activity a:new ArrayList<>(sessions.keySet()))
                if(key.equals(module(a))&&!a.isFinishing())a.finish();
        }
    };
    @Override public void onCreate(){
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }
    static File directory(Context context){return new File(context.getNoBackupFilesDir(),"module-sessions");}
    static String module(Activity a){
        // Lifecycle tracking for HOME must not resolve or verify unrelated heavy activity classes.
        String name=a.getClass().getName();
        if("com.dedsec.applauncher.HomeActivity".equals(name))return null;
        String key=null;
        if("com.dedsec.applauncher.OriginalScriptActivity".equals(name))key="script."+a.getIntent().getStringExtra("script");
        else if("com.dedsec.applauncher.SmartNotesActivity".equals(name))key="script.smartnotes";
        else if(name.equals("com.dedsec.terminal.TerminalActivity"))key="com.dedsec.terminal";
        else if(name.equals("com.dedsec.antivirus.AntiVirusActivity"))key="com.dedsec.antivirus";
        else if(name.equals("com.dedsec.androidsavior.SaviorActivity"))key="com.dedsec.androidsavior";
        else if("com.dedsec.applauncher.OfflineContentActivity".equals(name))key="survival".equals(a.getIntent().getStringExtra("mode"))?"com.dedsec.offlinesurvival":"com.dedsec.projectwebsite";
        else if("com.dedsec.applauncher.LinuxVirtualMachineActivity".equals(name)||"com.dedsec.applauncher.LinuxEnvironmentActivity".equals(name)||"com.dedsec.applauncher.LocalTerminalActivity".equals(name))key="com.dedsec.linuxenvironment";
        else if("com.dedsec.applauncher.GhostModeActivity".equals(name))key="com.dedsec.ghostmode";
        else if("com.dedsec.applauncher.PhoneSpecsActivity".equals(name))key="com.dedsec.phonespecs";
        else if("com.dedsec.applauncher.FKAssistantActivity".equals(name))key="com.dedsec.fk";
        else if("com.dedsec.applauncher.DedSecTransferActivity".equals(name))key="com.dedsec.transfer";
        else if("com.dedsec.applauncher.PreservationArchiveActivity".equals(name))key="com.dedsec.archive";
        else if(name.equals("com.dedsec.fileexplorer.ExplorerActivity"))key="com.dedsec.fileexplorer";
        else if(name.endsWith(".MainActivity"))key=name.substring(0,name.length()-13);
        return key!=null&&DedSecCatalog.byPackage(key)!=null?key:null;
    }
    private void publish(){
        try{
            if(sessions.isEmpty()){if(state!=null)state.delete();return;}
            if(state==null){
                File dir=directory(this);
                if(!dir.isDirectory()&&!dir.mkdirs())return;
                state=new AtomicFile(new File(dir,Process.myPid()+".json"));
            }
            JSONObject payload=new JSONObject();
            for(Map.Entry<Activity,Boolean> row:sessions.entrySet()){
                String key=module(row.getKey());if(key==null)continue;
                payload.put(key,row.getValue()||payload.optBoolean(key));
            }
            FileOutputStream out=state.startWrite();
            try{out.write(payload.toString().getBytes(StandardCharsets.UTF_8));state.finishWrite(out);}
            catch(Exception error){state.failWrite(out);}
        }catch(Exception ignored){}
    }
    private void track(Activity a,boolean visible){
        if(module(a)==null)return;
        if(!listening){
            IntentFilter f=new IntentFilter(STOP);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(stopReceiver,f,CONTROL_PERMISSION,null,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(stopReceiver,f,CONTROL_PERMISSION,null);
            listening=true;
        }
        sessions.put(a,visible);publish();
    }
    @Override public void onActivityCreated(Activity a,Bundle b){track(a,false);}
    @Override public void onActivityStarted(Activity a){track(a,true);}
    // Task identity is separate from monitor registration. In particular, the
    // monitor must never list itself as a stoppable module.
    private static String taskKey(Activity a){
        switch(a.getClass().getName()){
            case "com.dedsec.applauncher.AppMonitorActivity": return "com.dedsec.monitor";
            case "com.dedsec.scriptsreader.ReaderActivity": return "com.dedsec.scriptsreader";
            case "com.dedsec.fileexplorer.RootToolsActivity": return "com.dedsec.fileexplorer";
            case "com.dedsec.applauncher.FKPlanActivity": return "com.dedsec.fk";
            default: return module(a);
        }
    }

    private final IdentityHashMap<Activity,String> taskKeys=new IdentityHashMap<>();
    @SuppressWarnings("deprecation") // Bitmap task icons also work on Android 8.
    private void updateTask(Activity a){
        String key=taskKey(a);
        if(key==null||key.equals(taskKeys.get(a))||!a.isTaskRoot())return;
        DedSecCatalog.Item item=DedSecCatalog.byPackage(key);
        if(item==null)return;
        try{
            ActivityManager manager=a.getSystemService(ActivityManager.class);
            int side=manager==null?96:Math.max(48,Math.min(144,manager.getLauncherLargeIconSize()));
            android.graphics.Bitmap icon=android.graphics.Bitmap.createBitmap(
                side,side,android.graphics.Bitmap.Config.ARGB_8888);
            DedSecIconView tile=new DedSecIconView(a,item.iconId,item.accent);
            int spec=android.view.View.MeasureSpec.makeMeasureSpec(side,android.view.View.MeasureSpec.EXACTLY);
            tile.measure(spec,spec);
            tile.layout(0,0,side,side);
            tile.draw(new android.graphics.Canvas(icon));
            a.setTaskDescription(new ActivityManager.TaskDescription(item.name,icon,0xFF16121C));
            taskKeys.put(a,key);
            // Only inspect our own task records when explicitly enabled by device QA.
            if(manager!=null&&android.util.Log.isLoggable("DedSecRecents",android.util.Log.DEBUG)){
                for(ActivityManager.AppTask task:manager.getAppTasks()){
                    ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                    if(info!=null&&info.id==a.getTaskId()&&info.taskDescription!=null){
                        android.util.Log.d("DedSecRecents","Task label="+info.taskDescription.getLabel()
                            +" icon="+item.iconId+" size="+side);
                        break;
                    }
                }
            }
        }catch(RuntimeException error){
            android.util.Log.w("DedSecRecents","Could not set module task description",error);
        }
    }
    @Override public void onActivityResumed(Activity a){
        updateTask(a);
        if(sessions.containsKey(a)&&!Boolean.TRUE.equals(sessions.get(a)))track(a,true);
    }
    @Override public void onActivityPaused(Activity a){}
    @Override public void onActivityStopped(Activity a){if(sessions.containsKey(a))track(a,false);}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){
        taskKeys.remove(a);
        if(sessions.remove(a)!=null){
            publish();
            if(sessions.isEmpty()&&listening){unregisterReceiver(stopReceiver);listening=false;}
        }
    }

    static final class Status {
        boolean visible, retained, service;
        final HashSet<Integer> pids=new HashSet<>();
        boolean active(){return visible||retained||service;}
    }
    static String serviceModule(String name){
        switch(name){
            case "com.dedsec.butsystem.ServerService":return "com.dedsec.butsystem";
            case "com.dedsec.deadmansswitch.EmergencyService":return "com.dedsec.deadmansswitch";
            case "com.dedsec.applauncher.FKBackgroundWakeService":return "com.dedsec.fk";
            case "com.dedsec.applauncher.GhostCameraReservationService":return "com.dedsec.ghostmode";
            default:return null;
        }
    }
    static Map<String,Status> snapshot(Context context){
        LinkedHashMap<String,Status> result=new LinkedHashMap<>();
        for(DedSecCatalog.Item item:DedSecCatalog.APPS)if(!"com.dedsec.monitor".equals(item.packageName))result.put(item.packageName,new Status());
        ActivityManager am=context.getSystemService(ActivityManager.class);
        if(am==null)return result;
        HashSet<Integer> live=new HashSet<>();
        List<ActivityManager.RunningAppProcessInfo> processes=am.getRunningAppProcesses();
        if(processes!=null)for(ActivityManager.RunningAppProcessInfo p:processes)
            if(p.uid==Process.myUid()&&(p.processName.equals(context.getPackageName())||p.processName.startsWith(context.getPackageName()+":")))live.add(p.pid);
        live.add(Process.myPid());
        File[] files=directory(context).listFiles();
        if(files!=null)for(File file:files){
            if(!file.getName().matches("[0-9]+\\.json"))continue;
            try{
                int pid=Integer.parseInt(file.getName().replace(".json",""));
                if(!live.contains(pid)){if(processes!=null)new AtomicFile(file).delete();continue;}
                if(file.length()>32768)continue;
                byte[] bytes=new AtomicFile(file).readFully();
                if(bytes.length>32768)continue;
                JSONObject state=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
                Iterator<String> keys=state.keys();
                while(keys.hasNext()){
                    String key=keys.next();Status s=result.get(key);if(s==null)continue;
                    boolean visible=state.optBoolean(key);s.visible|=visible;s.retained|=!visible;s.pids.add(pid);
                }
            }catch(Exception ignored){}
        }
        // Android 8+ exposes services belonging to this application's own UID.
        try{for(ActivityManager.RunningServiceInfo service:am.getRunningServices(100)){
            if(service.uid!=Process.myUid()||service.service==null||!context.getPackageName().equals(service.service.getPackageName()))continue;
            Status s=result.get(serviceModule(service.service.getClassName()));
            if(s!=null&&service.started&&service.pid>0){s.service=true;s.pids.add(service.pid);}
        }}catch(Exception ignored){}
        return result;
    }
    static void stop(Context context,String key){
        if(DedSecCatalog.byPackage(key)==null||"com.dedsec.monitor".equals(key))return;
        context.sendBroadcast(new Intent(STOP).setPackage(context.getPackageName()).putExtra("module",key),CONTROL_PERMISSION);
        String service=null;
        if("com.dedsec.butsystem".equals(key))service="com.dedsec.butsystem.ServerService";
        else if("com.dedsec.deadmansswitch".equals(key))service="com.dedsec.deadmansswitch.EmergencyService";
        else if("com.dedsec.fk".equals(key))service=FKBackgroundWakeService.class.getName();
        else if("com.dedsec.ghostmode".equals(key))service=GhostCameraReservationService.class.getName();
        if(service!=null)context.stopService(new Intent().setClassName(context.getPackageName(),service));
    }
}
