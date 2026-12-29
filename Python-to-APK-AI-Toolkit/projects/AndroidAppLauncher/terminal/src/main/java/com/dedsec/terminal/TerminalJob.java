package com.dedsec.terminal;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import org.json.*;
import static com.dedsec.terminal.DeviceApi.require;

/** Local, explicitly reviewed Bash jobs. Android owns the schedule, which ends at reboot. */
public final class TerminalJob extends JobService {
    private static final String CHANNEL="terminal.jobs";
    private static final int BASE=0x5D000000;
    private static final String COMMAND="termux-job-scheduler";
    private final Map<Integer,Task> running=new HashMap<>();
    private final Handler ui=new Handler(Looper.getMainLooper());

    private static boolean flag(String value){
        require(value.equals("true")||value.equals("false"));
        return Boolean.parseBoolean(value);
    }
    private static int network(String name){
        switch(name){
            case "none":return JobInfo.NETWORK_TYPE_NONE;
            case "any":return JobInfo.NETWORK_TYPE_ANY;
            case "not_roaming":return JobInfo.NETWORK_TYPE_NOT_ROAMING;
            case "unmetered":return JobInfo.NETWORK_TYPE_UNMETERED;
            case "cellular":require(Build.VERSION.SDK_INT>=28);return JobInfo.NETWORK_TYPE_CELLULAR;
            default:throw new IllegalArgumentException();
        }
    }
    private static File home(Context c)throws IOException{
        File dir=new File(c.getFilesDir().getCanonicalFile(),"dedsec-os/workspace");
        require(dir.equals(dir.getCanonicalFile()));
        return dir;
    }
    private static String script(Context c,String path)throws IOException{
        File f=new File(home(c),path);
        require(path.matches("[\\p{L}\\p{N}_. /-]{1,220}")&&f.equals(f.getCanonicalFile())&&
            Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS));
        byte[] buffer=new byte[4097];
        int used=0;
        try(InputStream input=Files.newInputStream(f.toPath(),LinkOption.NOFOLLOW_LINKS)){
            while(used<buffer.length){
                int n=input.read(buffer,used,buffer.length-used);
                if(n<0)break;
                used+=n;
            }
        }
        require(used>0&&used<buffer.length);
        String code=new String(buffer,0,used,StandardCharsets.UTF_8);
        require(!code.trim().isEmpty()&&!code.matches("(?s).*[\\p{Cf}\\x00-\\x08\\x0b-\\x1f\\x7f-\\x9f\\ufffd].*"));
        return code;
    }
    private static String digest(String code)throws Exception{
        return android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256")
            .digest(code.getBytes(StandardCharsets.UTF_8)),android.util.Base64.NO_WRAP);
    }
    private static boolean notifications(Context c){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL,"DedSec Terminal · Jobs",NotificationManager.IMPORTANCE_LOW));
        return m.areNotificationsEnabled()&&m.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static List<JobInfo> scheduled(Context context,JobScheduler scheduler){
        List<JobInfo> result=new ArrayList<>();
        ComponentName service=new ComponentName(context,TerminalJob.class);
        for(JobInfo info:scheduler.getAllPendingJobs())if(service.equals(info.getService()))result.add(info);
        return result;
    }
    static String run(TerminalActivity a,DeviceApi device,List<String> args)throws Exception{
        JobScheduler scheduler=a.getSystemService(JobScheduler.class);
        List<JobInfo> existing=scheduled(a,scheduler);
        if(args.size()==1&&(args.contains("--pending")||args.contains("-p"))){
            JSONArray list=new JSONArray();
            for(JobInfo job:existing)list.put(new JSONObject().put("job_id",job.getId()-BASE)
                .put("script",job.getExtras().getString("path")).put("period_ms",job.isPeriodic()?job.getIntervalMillis():0)
                .put("charging",job.isRequireCharging()).put("network",job.getExtras().getString("network")));
            return list.toString();
        }
        if(args.equals(Collections.singletonList("--cancel-all"))){
            if(!existing.isEmpty())device.confirm(COMMAND,device.t("Cancel all Terminal jobs?","Ακύρωση όλων των εργασιών Terminal;"));
            for(JobInfo job:existing)scheduler.cancel(job.getId());
            return "[]";
        }
        int id=-1;
        String file=null,net="any";
        long period=0;
        boolean charging=false,battery=true,storage=false,cancel=false,idle=false;
        Set<String> seen=new HashSet<>();
        for(int i=0;i<args.size();i++){
            String opt=args.get(i);
            if(opt.equals("-s"))opt="--script";
            require(seen.add(opt));
            if(opt.equals("--cancel")){cancel=true;continue;}
            require(++i<args.size());
            String value=args.get(i);
            switch(opt){
                case "--job-id":id=Integer.parseInt(value);require(id>=0&&id<1000000);break;
                case "--script":file=value;break;
                case "--network":net=value;break;
                case "--charging":charging=flag(value);break;
                case "--battery-not-low":battery=flag(value);break;
                case "--storage-not-low":storage=flag(value);break;
                case "--device-idle":idle=flag(value);break;
                case "--period-ms":period=Long.parseLong(value);require(period==0||period>=900000);break;
                default:throw new IllegalArgumentException();
            }
        }
        if(cancel){
            require(id>=0&&args.size()==3);
            boolean found=false;
            for(JobInfo job:existing)if(job.getId()==id+BASE)found=true;
            require(found);
            device.confirm(COMMAND,device.t("Cancel job ","Ακύρωση εργασίας ")+id+"?");
            scheduler.cancel(BASE+id);
            return "";
        }
        require(file!=null);
        if(id<0){id=1;while(scheduler.getPendingJob(BASE+id)!=null)id++;}
        JobInfo previous=scheduler.getPendingJob(BASE+id);
        ComponentName service=new ComponentName(a,TerminalJob.class);
        require(previous==null?existing.size()<20:service.equals(previous.getService()));
        File dest=device.workspaceFile(file,false);
        File root=home(a);
        require(dest.toString().startsWith(root+File.separator));
        String path=dest.toString().substring(root.toString().length()+1);
        String code=script(a,path);
        PersistableBundle extras=new PersistableBundle();
        extras.putString("path",path);
        extras.putString("network",net);
        extras.putString("digest",digest(code));
        JobInfo.Builder job=new JobInfo.Builder(BASE+id,service).setExtras(extras)
            .setRequiredNetworkType(network(net)).setRequiresCharging(charging)
            .setRequiresBatteryNotLow(battery).setRequiresStorageNotLow(storage).setRequiresDeviceIdle(idle);
        if(period>0)job.setPeriodic(period);
        else job.setMinimumLatency(1000);
        JobInfo plan=job.build();
        if(!notifications(a))throw new PackageCatalog.Problem(device.t("Enable notifications under API → Notifications first.",
            "Ενεργοποίησε τις ειδοποιήσεις από το API → Ειδοποιήσεις."));
        device.confirm(COMMAND,(previous==null?device.t("Schedule job ","Προγραμματισμός εργασίας "):device.t("Replace job ","Αντικατάσταση εργασίας "))+id+"?\n~/"+path+
            "\n"+(period==0?device.t("Once","Μία φορά"):device.t("Repeat in ms","Επανάληψη σε ms")+" "+period)+" · "+net+
            device.t("\nBash uses this app’s permissions. Schedule only scripts and dependencies you trust. Changes to this script block execution.",
            "\nΤο Bash χρησιμοποιεί τις άδειες της εφαρμογής. Επίλεξε μόνο έμπιστα σενάρια και εξαρτήσεις. Οι αλλαγές στο σενάριο εμποδίζουν την εκτέλεση.")+"\n\n"+code);
        device.foreground(()->true);
        if(scheduler.schedule(plan)!=JobScheduler.RESULT_SUCCESS)throw new IOException();
        return new JSONObject().put("job_id",id).put("script",path).put("period_ms",period).toString();
    }

    private String t(String en,String el){
        return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("el")?el:en;
    }
    private void notice(int id,String status,boolean active){
        PendingIntent open=PendingIntent.getActivity(this,id,new Intent(this,TerminalActivity.class),PendingIntent.FLAG_IMMUTABLE);
        Notification info=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("DedSec Terminal · "+(id-BASE)).setContentText(status).setOnlyAlertOnce(true)
            .setOngoing(active).setAutoCancel(!active).setContentIntent(open).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        getSystemService(NotificationManager.class).notify(CHANNEL,id,info);
    }
    private final class Task implements Runnable {
        final JobParameters job;
        volatile java.lang.Process process;
        volatile boolean stopped;
        Task(JobParameters params){job=params;}
        void stop(){
            stopped=true;
            java.lang.Process child=process;
            if(child!=null)child.destroyForcibly();
        }
        public void run(){
            int id=job.getJobId();
            String status=t("Skipped or failed","Παράλειψη ή αποτυχία");
            try{
                PersistableBundle details=job.getExtras();
                String path=details.getString("path");
                String code=script(TerminalJob.this,path);
                require(digest(code).equals(details.getString("digest"))&&notifications(TerminalJob.this));
                String dir=getSharedPreferences("terminal_packages",0).getString("directory","");
                require(dir.matches("runtime-[0-9]+"));
                File prefix=new File(getFilesDir(),"terminal-packages/"+dir);
                File bash=new File(prefix,"bin/bash");
                require(bash.getCanonicalFile().equals(new File(getApplicationInfo().nativeLibraryDir,"libdst_bash.so").getCanonicalFile()));
                File home=home(TerminalJob.this);
                ProcessBuilder builder=new ProcessBuilder(bash.toString(),"--noprofile","--norc","-c",code,new File(home,path).toString())
                    .directory(home).redirectErrorStream(true).redirectOutput(new File("/dev/null"));
                Map<String,String> env=builder.environment();
                PackageCatalog.environment(TerminalJob.this,prefix,env);
                env.put("HOME",home.toString());
                env.put("TMPDIR",getCacheDir().toString());
                env.put("LD_PRELOAD",env.get("DEDSEC_SHELL_RUNTIME"));
                env.remove("DEDSEC_SOCKET");
                if(stopped)return;
                process=builder.start();
                process.getOutputStream().close();
                if(stopped){stop();return;}
                if(process.waitFor(60,TimeUnit.SECONDS))status=t("Exited with code ","Κωδικός εξόδου ")+process.exitValue();
                else status=t("Time limit reached","Υπέρβαση χρόνου");
            }catch(Exception ignored){}
            finally{
                if(process!=null&&process.isAlive())process.destroyForcibly();
                String result=status;
                ui.post(()->{
                    if(running.get(id)!=this)return;
                    running.remove(id);
                    try{notice(id,result,false);}finally{jobFinished(job,false);}
                });
            }
        }
    }
    @Override public boolean onStartJob(JobParameters job){
        int id=job.getJobId();
        if(running.containsKey(id)||!notifications(this))return false;
        notice(id,t("Running a scheduled script","Εκτέλεση προγραμματισμένου σεναρίου"),true);
        Task task=new Task(job);
        running.put(id,task);
        new Thread(task,"terminal-job-"+id).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters job){
        int id=job.getJobId();
        Task task=running.remove(id);
        if(task!=null)task.stop();
        getSystemService(NotificationManager.class).cancel(CHANNEL,id);
        return false;
    }
}
