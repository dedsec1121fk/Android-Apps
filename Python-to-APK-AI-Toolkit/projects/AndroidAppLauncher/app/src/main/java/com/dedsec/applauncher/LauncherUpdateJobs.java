package com.dedsec.applauncher;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Inexact local-midnight update check (the Android battery-optimized way).
 * JobScheduler cannot promise 00:00:00 while sleeping or offline, so we also
 * schedule a catch-up idle job on next launcher use if a local calendar date was missed.
 */
public final class LauncherUpdateJobs extends JobService {
    private static final int CHECK=9241, VERIFY=9242;
    private volatile Thread running;
    private static final String TAG="DedSecUpdateJobs";

    static void scheduleDaily(Context context) {
        if(!LauncherUpdateManager.enabled(context))return;
        JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(jobs==null || jobs.getPendingJob(CHECK)!=null)return;
        ZonedDateTime next=ZonedDateTime.now(ZoneId.systemDefault()).toLocalDate()
            .plusDays(1).atStartOfDay(ZoneId.systemDefault());
        long delay=Math.max(1000L,
            next.toInstant().toEpochMilli()-System.currentTimeMillis());
        schedule(context,CHECK,delay,true,false);
    }
    static void checkSoon(Context context) {
        if(!LauncherUpdateManager.enabled(context))return;
        JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(jobs==null)return;
        JobInfo pending=jobs.getPendingJob(CHECK);
        if(pending!=null&&pending.getExtras().getBoolean("catch_up",false))return;
        schedule(context,CHECK,1000L,true,true);
    }
    static void scheduleVerification(Context context) {
        JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(jobs!=null && jobs.getPendingJob(VERIFY)!=null)return;
        schedule(context,VERIFY,1000L,false,false);
    }
    static void cancelChecks(Context context) {
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(scheduler!=null)scheduler.cancel(CHECK);
    }
    private static void schedule(Context context,int id,long delay,boolean networkRequired,boolean catchUp) {
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(scheduler==null)return;
        JobInfo.Builder builder=new JobInfo.Builder(id,
            new ComponentName(context,LauncherUpdateJobs.class))
            .setMinimumLatency(delay)
            .setPersisted(id==CHECK);
        if(networkRequired)builder.setRequiredNetworkType(
            LauncherUpdateManager.wifiOnly(context)?
                JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY);
        if(id==CHECK){
            // Automatic TLS work belongs to device-idle maintenance, not the
            // initial HOME render or wallpaper-driven activity recreation.
            // Explicit "Check now" still runs immediately through checkManually.
            android.os.PersistableBundle extras=new android.os.PersistableBundle();
            extras.putBoolean("catch_up",catchUp);
            builder.setExtras(extras).setRequiresDeviceIdle(true);
        }
        int code=scheduler.schedule(builder.build());
        if(code!=JobScheduler.RESULT_SUCCESS)
            Log.w(TAG,"Could not schedule update job "+id);
    }

    @Override public boolean onStartJob(JobParameters params){
        int id=params.getJobId();
        running=new Thread(()->{
            try{
                if(id==CHECK){
                    LauncherUpdateManager.checkOnce(getApplicationContext(),false);
                }else if(id==VERIFY){
                    LauncherUpdateManager.verifyDownload(getApplicationContext());
                }
            }finally{
                jobFinished(params,false);
                if(id==CHECK) {
                    // Respect local timezone and daylight-saving transitions instead
                    // of running every 24 fixed UTC hours.
                    scheduleDaily(getApplicationContext());
                }
            }
        },id==CHECK?"launcher-midnight-update":"launcher-update-validation");
        running.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Thread t=running;
        if(t!=null)t.interrupt();
        return false;
    }
}
