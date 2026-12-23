package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import static com.dedsec.applauncher.LauncherUpdateManager.*;

public final class WeeklyUpdates extends Activity {
    private static final String CHANNEL="weekly_updates";
    private static final int NOTICE=9750;
    static String week(){return LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).toString();}
    static String title(Context c,int i){
        return i==0?"DedSec Launcher":i==1?(isGreek(c)?"Ιστότοπος εκτός σύνδεσης":"Offline website"):"Save DedSec Project";
    }
    static void offer(Context c,int i,String token,boolean manual){
        SharedPreferences p=prefs(c);
        if(!manual&&token.equals(p.getString("skip"+i,"")))return;
        if(!token.equals(p.getString("offer"+i,""))||manual){
            p.edit().putString("offer"+i,token).remove("later"+i).remove("skip"+i).apply();
        }
        if(p.getLong("later"+i,0)<=System.currentTimeMillis()&&p.getString("approved"+i,"").isEmpty())notice(c,i,false);
    }
    static void notice(Context c,int i,boolean failed){
        try{
            NotificationManager nm=c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,isGreek(c)?"Ενημερώσεις":"Updates",NotificationManager.IMPORTANCE_HIGH));
            Intent intent=new Intent(c,WeeklyUpdates.class).putExtra("kind",i);
            PendingIntent tap=PendingIntent.getActivity(c,NOTICE+i,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            String msg=failed?(isGreek(c)?"Αποτυχία λήψης. Πάτησε για επανάληψη.":"Download failed. Tap to retry."):
                (isGreek(c)?"Διαθέσιμη ενημέρωση. Λήψη, Όχι ή Αργότερα;":"Update available. Download, No or Later?");
            nm.notify(NOTICE+i,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title(c,i)).setContentText(msg).setContentIntent(tap).setAutoCancel(true).build());
        }catch(RuntimeException ignored){}
    }
    static synchronized void checkContent(Context c,boolean manual){
        SharedPreferences p=prefs(c);
        String week=week(),site=null;
        for(int i=1;i<=2;i++){
            if(!manual&&week.equals(p.getString("checked"+i,"")))continue;
            try{
                if(site==null)site=WeeklyArchive.head(1);
                String token=i==1?site:WeeklyArchive.head(0)+","+site+","+WeeklyArchive.head(2)+","+WeeklyArchive.head(3);
                String saved=i==1?WeeklyArchive.websiteRevision(c):WeeklyArchive.saved(c);
                if(!token.equals(saved))offer(c,i,token,manual);
                else clear(c,i);
                p.edit().putString("checked"+i,week).apply();
            }catch(Exception e){android.util.Log.w("DedSecUpdates","Content check "+i,e);}
        }
    }
    static boolean checkWeek(Context c){
        if(!enabled(c))return true;
        String week=week();
        SharedPreferences p=prefs(c);
        if(!week.equals(p.getString("checked0",""))){
            checkOnce(c,false);
            if(enabled(c)&&!"failed".equals(p.getString("state","failed")))p.edit().putString("checked0",week).apply();
        }
        checkContent(c,false);
        for(int i=0;i<3;i++)if(!week.equals(p.getString("checked"+i,"")))return false;
        p.edit().putString("complete_week",week).apply();
        return true;
    }
    static void clear(Context c,int i){
        prefs(c).edit().remove("offer"+i).remove("later"+i).apply();
        c.getSystemService(NotificationManager.class).cancel(NOTICE+i);
    }
    static void download(Context c,int i){
        SharedPreferences p=prefs(c);
        String token=p.getString("approved"+i,"");
        if(token.isEmpty())return;
        boolean failed=false;
        try{
            if(i==0){checkOnce(c,true,token);failed="failed".equals(p.getString("state","failed"));}
            else if(i==1)OfflineContentUpdates.downloadWebsite(c,token);
            else WeeklyArchive.update(c,token);
        }catch(Exception e){
            if(Thread.currentThread().isInterrupted())return;
            failed=true;
            android.util.Log.w("DedSecUpdates","Download failed",e);
        }
        p.edit().remove("approved"+i).apply();
        if(failed)notice(c,i,true);
        else if(token.equals(p.getString("offer"+i,"")))clear(c,i);
        else if(!p.getString("offer"+i,"").isEmpty())notice(c,i,false);
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        SharedPreferences p=prefs(this);
        int i=getIntent().getIntExtra("kind",-1);
        boolean el=isGreek(this);
        if(i<0||i>2){
            ArrayList<Integer> ids=new ArrayList<>();
            ArrayList<String> names=new ArrayList<>();
            for(int j=0;j<3;j++)if(!p.getString("offer"+j,"").isEmpty()){
                ids.add(j);names.add(title(this,j));
            }
            AlertDialog.Builder list=new AlertDialog.Builder(this).setTitle(el?"Ενημερώσεις":"Updates");
            if(names.isEmpty())list.setMessage(el?"Δεν υπάρχουν εκκρεμότητες.":"No pending downloads.");
            else list.setItems(names.toArray(new String[0]),(d,n)->startActivity(new Intent(this,WeeklyUpdates.class).putExtra("kind",ids.get(n))));
            list.setNegativeButton(android.R.string.cancel,null).setOnDismissListener(d->finish()).show();
            return;
        }
        String token=p.getString("offer"+i,"");
        if(token.isEmpty()){finish();return;}
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(title(this,i)).setOnDismissListener(d->finish());
        if(!p.getString("approved"+i,"").isEmpty()){
            dialog.setMessage(el?"Η λήψη είναι στην ουρά.":"Download queued or running.").setPositiveButton(android.R.string.ok,null).show();return;
        }
        dialog.setMessage(el?"Λήψη ενημέρωσης; Μπορεί να χρειαστούν εκατοντάδες MB. Η εγκατάσταση APK απαιτεί έγκριση.":"Download the update? It may use hundreds of MB. APK installation needs separate approval.")
            .setPositiveButton(el?"Λήψη":"Download",(d,w)->{
                if(!token.equals(p.getString("offer"+i,"")))return;
                getSystemService(NotificationManager.class).cancel(NOTICE+i);
                p.edit().putString("approved"+i,token).remove("later"+i).apply();
                if(!LauncherUpdateJobs.queue(this,i,false)){
                    p.edit().remove("approved"+i).apply();notice(this,i,true);
                }
            }).setNegativeButton(el?"Όχι":"No",(d,w)->{
                if(token.equals(p.getString("offer"+i,""))){p.edit().putString("skip"+i,token).apply();clear(this,i);}
            }).setNeutralButton(el?"Αργότερα":"Later",(d,w)->{
                if(!token.equals(p.getString("offer"+i,"")))return;
                getSystemService(NotificationManager.class).cancel(NOTICE+i);
                p.edit().putLong("later"+i,System.currentTimeMillis()+86400000L).apply();
                LauncherUpdateJobs.queue(this,i,true);
            }).show();
    }
}
