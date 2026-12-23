package com.dedsec.applauncher;

import android.app.job.*;
import android.content.*;
import android.os.PersistableBundle;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.ConcurrentHashMap;

public final class LauncherUpdateJobs extends JobService {
    private static final int CHECK=9241, VERIFY=9242, NEXT=9243, DOWNLOAD=9250, REMIND=9260;
    private final ConcurrentHashMap<Integer,Thread> running=new ConcurrentHashMap<>();
    private static JobScheduler jobs(Context c){return c.getSystemService(JobScheduler.class);}
    static void scheduleWeekly(Context c){
        if(!LauncherUpdateManager.enabled(c))return;
        JobInfo pending=jobs(c).getPendingJob(CHECK);
        if(pending!=null&&!pending.getExtras().getBoolean("weekly",false))jobs(c).cancel(CHECK);
        if(jobs(c).getPendingJob(CHECK)==null&&jobs(c).getPendingJob(NEXT)==null)sunday(c,CHECK);
    }
    static void sunday(Context c,int id){
        long target=LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.SUNDAY)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        schedule(c,id,Math.max(1000,target-System.currentTimeMillis()),true,false);
    }
    static void checkSoon(Context c){
        if(!LauncherUpdateManager.enabled(c))return;
        int id=jobs(c).getPendingJob(NEXT)!=null?NEXT:CHECK;
        JobInfo pending=jobs(c).getPendingJob(id);
        if(pending!=null&&pending.getExtras().getBoolean("catch_up",false))return;
        schedule(c,id,1000,true,true);
    }
    static void scheduleVerification(Context c){
        if(jobs(c).getPendingJob(VERIFY)==null)schedule(c,VERIFY,1000,false,false);
    }
    static void cancelChecks(Context c){jobs(c).cancel(CHECK);jobs(c).cancel(NEXT);}
    static boolean queue(Context c,int i,boolean later){
        jobs(c).cancel(REMIND+i);
        return schedule(c,(later?REMIND:DOWNLOAD)+i,later?86400000L:1000L,!later,false);
    }
    static boolean schedule(Context c,int id,long delay,boolean network,boolean catchUp){
        JobInfo.Builder builder=new JobInfo.Builder(id,new ComponentName(c,LauncherUpdateJobs.class))
            .setMinimumLatency(delay).setPersisted(id!=VERIFY);
        if(network)builder.setRequiredNetworkType(LauncherUpdateManager.wifiOnly(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY);
        if(id==CHECK||id==NEXT){
            PersistableBundle extras=new PersistableBundle();
            extras.putBoolean("weekly",true);extras.putBoolean("catch_up",catchUp);
            if(catchUp)builder.setExtras(extras).setRequiresDeviceIdle(true);
            else builder.setExtras(extras);
        }
        return jobs(c).schedule(builder.build())==JobScheduler.RESULT_SUCCESS;
    }
    @Override public boolean onStartJob(JobParameters params){
        int id=params.getJobId();
        Context c=getApplicationContext();
        Thread worker=new Thread(()->{
            boolean retry=false;
            try{
                if(id==CHECK||id==NEXT){
                    boolean done=WeeklyUpdates.checkWeek(c);
                    if(!Thread.currentThread().isInterrupted()&&LauncherUpdateManager.enabled(c)){
                        int other=id==CHECK?NEXT:CHECK;
                        if(done)sunday(c,other);
                        else schedule(c,other,10800000L,true,true);
                    }
                }else if(id==VERIFY)LauncherUpdateManager.verifyDownload(c);
                else if(id>=REMIND){
                    int i=id-REMIND;
                    if(!LauncherUpdateManager.prefs(c).getString("offer"+i,"").isEmpty())WeeklyUpdates.notice(c,i,false);
                }else if(id>=DOWNLOAD)WeeklyUpdates.download(c,id-DOWNLOAD);
            }catch(Exception e){retry=true;android.util.Log.w("DedSecUpdates","Job interrupted",e);}
            finally{if(running.remove(id,Thread.currentThread()))jobFinished(params,retry);}
        },"dedsec-update-"+id);
        running.put(id,worker);worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Thread t=running.remove(params.getJobId());if(t!=null)t.interrupt();return true;
    }
}
