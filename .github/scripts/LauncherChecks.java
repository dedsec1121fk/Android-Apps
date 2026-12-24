package com.dedsec.checks;

import android.app.Instrumentation;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.lang.reflect.*;
import java.time.*;
import java.time.temporal.TemporalAdjusters;

/** Isolated instrumentation package. Run on a disposable Android 13 AVD only. */
public final class LauncherChecks extends Instrumentation {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private Class<?> target(String name)throws Exception{
        return getTargetContext().getClassLoader().loadClass("com.dedsec.applauncher."+name);
    }
    private void invoke(String method)throws Exception{
        Method m=target("LauncherUpdateJobs").getDeclaredMethod(method,Context.class);
        m.setAccessible(true);m.invoke(null,getTargetContext());
    }
    private void schedule()throws Exception{
        Context c=getTargetContext();
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        SharedPreferences p=c.getSharedPreferences("launcher_updates",0);
        p.edit().putBoolean("enabled",true).putBoolean("wifi_only",true).commit();
        try{
            invoke("cancelChecks");
            invoke("scheduleWeekly");
            JobInfo j=scheduler.getPendingJob(9241);
            check(j!=null&&j.isPersisted()&&j.getExtras().getBoolean("weekly"),"weekly job missing");
            long now=System.currentTimeMillis();
            long sunday=LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.SUNDAY)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            check(Math.abs(now+j.getMinLatencyMillis()-sunday)<10000,"not scheduled at Sunday midnight");
            Method week=target("WeeklyUpdates").getDeclaredMethod("week");week.setAccessible(true);
            check(LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).toString().equals(week.invoke(null)),"wrong week");
            invoke("checkSoon");invoke("checkSoon");
            j=scheduler.getPendingJob(9241);
            check(j!=null&&j.getExtras().getBoolean("catch_up")&&j.isRequireDeviceIdle()&&scheduler.getPendingJob(9243)==null,"missed check");
            invoke("cancelChecks");
            p.edit().putBoolean("enabled",false).commit();
            invoke("scheduleWeekly");invoke("checkSoon");
            check(scheduler.getPendingJob(9241)==null,"disabled checks");
        }finally{invoke("cancelChecks");}
    }
    private void drag(View v,int end){
        long t=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,end}){
            float pos=action==MotionEvent.ACTION_DOWN?5:205;
            MotionEvent event=MotionEvent.obtain(t,t+10,action,pos,pos,0);
            v.dispatchTouchEvent(event);event.recycle();
        }
    }
    private void walletReset()throws Exception{
        Context c=getTargetContext();
        SharedPreferences prefs=c.getSharedPreferences("launcher",0);
        String module="bundle.io.horizontalsystems.bankwallet",key="embedded:"+module;
        Method reset=target("LauncherFolders").getDeclaredMethod("stageWalletReset",Context.class,SharedPreferences.Editor.class,boolean.class);
        reset.setAccessible(true);
        prefs.edit().putString("pinned","old.app").putString("hidden","other.app|"+key)
            .putBoolean("auto_builtin_favorites",false).putBoolean("removed_module_"+module,true)
            .putBoolean("removed_module_script.tree",true).putString("folders","{\"Custom\":[\"old.app\"]}").apply();
        for(int i=0;i<2;i++){
            SharedPreferences.Editor e=prefs.edit();
            reset.invoke(null,c,e,false);e.apply();
            check(!prefs.getBoolean("removed_module_"+module,false),"removed wallet");
            check(prefs.getString("pinned","").equals("old.app|"+key),"wallet pin");
            check(prefs.getString("hidden","").equals("other.app"),"wallet visibility");
            org.json.JSONObject groups=new org.json.JSONObject(prefs.getString("folders",""));
            check(groups.getJSONArray("Custom").getString(0).equals("old.app"),"custom folder lost");
            org.json.JSONArray apps=groups.getJSONArray("F-Droid Apps");
            check(apps.length()==1&&apps.getString(0).equals(key),"wallet grouping");
        }
        prefs.edit().putBoolean("removed_module_"+module,true).apply();
        SharedPreferences.Editor e=prefs.edit();
        reset.invoke(null,c,e,true);e.apply();
        check(!prefs.getBoolean("removed_module_"+module,false)&&prefs.getBoolean("removed_module_script.tree",false),"full reset");
    }
    private void widgets()throws Exception{
        Context c=getTargetContext();
        SharedPreferences p=c.getSharedPreferences("launcher",0);
        p.edit().putBoolean("lock_layout",false).apply();
        FrameLayout area=new FrameLayout(c);area.layout(0,0,1000,1000);
        Class<?> type=target("WidgetTile");
        Constructor<?> ctor=type.getDeclaredConstructor(Context.class,int.class,int.class,int.class,Runnable.class);
        ctor.setAccessible(true);
        FrameLayout tile=(FrameLayout)ctor.newInstance(c,987654,5,5,(Runnable)()->{});
        area.addView(tile,new FrameLayout.LayoutParams(300,300));tile.layout(0,0,300,300);
        tile.addView(new View(c));
        Method select=type.getDeclaredMethod("select");select.setAccessible(true);
        Method bind=type.getDeclaredMethod("bind",View.class,int.class);bind.setAccessible(true);
        View v=new View(c);tile.addView(v);select.invoke(tile);
        drag(tile,MotionEvent.ACTION_UP);
        String prefix="widget_grid_987654_";
        check(p.getInt(prefix+"x",-1)==2&&p.getInt(prefix+"y",-1)==2,"move");
        tile.layout(200,200,500,500);bind.invoke(tile,v,2);
        drag(v,MotionEvent.ACTION_CANCEL);
        check(p.getInt(prefix+"w",-1)==3,"cancelled resize");
        drag(v,MotionEvent.ACTION_UP);
        check(p.getInt(prefix+"w",-1)==5&&p.getInt(prefix+"h",-1)==3,"right edge");
        tile.layout(200,200,700,500);bind.invoke(tile,v,8);drag(v,MotionEvent.ACTION_UP);
        check(p.getInt(prefix+"h",-1)==5,"bottom edge");
        tile.layout(200,200,700,700);bind.invoke(tile,v,1);drag(v,MotionEvent.ACTION_UP);
        check(p.getInt(prefix+"x",-1)==4&&p.getInt(prefix+"w",-1)==3,"left anchor");
        tile.layout(400,200,700,700);bind.invoke(tile,v,4);drag(v,MotionEvent.ACTION_UP);
        check(p.getInt(prefix+"y",-1)==4&&p.getInt(prefix+"h",-1)==3,"top anchor");
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            schedule();
            Throwable[] error={null};
            runOnMainSync(()->{try{widgets();walletReset();}catch(Throwable e){error[0]=e;}});
            if(error[0]!=null)throw error[0];
            result.putString("wallet","PASS_WALLET_RESET");
            result.putString("result","PASS_WIDGETS_AND_SUNDAY");
            finish(-1,result);
        }catch(Throwable e){result.putString("failure",android.util.Log.getStackTraceString(e));finish(0,result);}
    }
}