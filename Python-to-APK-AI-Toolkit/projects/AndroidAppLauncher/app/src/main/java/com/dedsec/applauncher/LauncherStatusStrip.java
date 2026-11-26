package com.dedsec.applauncher;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.util.Locale;

/** Real, permission-tolerant device metrics. Refresh only while visible. */
final class LauncherStatusStrip extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink;
    private String[] lines={"BATTERY --","NETWORK --","RAM --","STORAGE --","PROCESSOR --","CPU --"};
    private final Runnable tick=new Runnable(){public void run(){if(isShown()&&getWindowVisibility()==VISIBLE){refresh();postDelayed(this,5000);}}};
    LauncherStatusStrip(Context c,int ink){super(c);this.ink=ink;paint.setTypeface(Typeface.MONOSPACE);}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();restart();}
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int v){super.onWindowVisibilityChanged(v);restart();}
    private void restart(){removeCallbacks(tick);if(isAttachedToWindow()&&getWindowVisibility()==VISIBLE)post(tick);}
    private void refresh(){lines=measure(getContext());setContentDescription(String.join(", ",lines));invalidate();}
    static String summary(Context c,boolean greek){return (greek?"Στοιχεία συσκευής: ":"Device status: ")+String.join(". ",measure(c));}
    private static String gb(long n){return String.format(Locale.US,"%.1fG",n/1073741824.0);}
    private static String[] measure(Context c){
        String battery="--",network="OFFLINE",ram="--",disk="--",cpu="--",processor="--",wifiSpeed="";
        try{Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i!=null){int n=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),d=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);if(n>=0&&d>0)battery=n*100/d+"%";int temp=i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);if(temp>=0)battery+=" • "+String.format(Locale.US,"%.1f°C",temp/10.0);int status=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);if(status==BatteryManager.BATTERY_STATUS_CHARGING)battery+=" • CHG";}}catch(Exception ignored){}
        try{ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities cap=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());if(cap!=null){
            network=cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"CELL":"LINK";
            if(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))try{WifiManager wm=(WifiManager)c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);if(wm!=null&&wm.getConnectionInfo()!=null){int rssi=wm.getConnectionInfo().getRssi();if(rssi>-127&&rssi<0)network+=" "+rssi+" dBm";int speed=wm.getConnectionInfo().getLinkSpeed();if(speed>0)wifiSpeed=" • "+speed+" Mbps";}}catch(Exception ignored){}
        }}catch(Exception ignored){}
        try{ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();am.getMemoryInfo(m);ram=gb(m.totalMem-m.availMem)+" / "+gb(m.totalMem)+" USED";}catch(Exception ignored){}
        try{StatFs fs=new StatFs(Environment.getDataDirectory().getPath());disk=gb(fs.getAvailableBytes())+" / "+gb(fs.getTotalBytes())+" FREE";}catch(Exception ignored){}
        try{String chip=Build.VERSION.SDK_INT>=31?Build.SOC_MODEL:Build.HARDWARE;if(chip==null||chip.isEmpty()||chip.equals("unknown"))chip=Build.HARDWARE;processor=chip;cpu=Runtime.getRuntime().availableProcessors()+" CORES • "+(Build.SUPPORTED_ABIS.length>0?Build.SUPPORTED_ABIS[0]:"unknown");}catch(Exception ignored){}
        return new String[]{"BATTERY "+battery,"NETWORK "+network+wifiSpeed,"RAM "+ram,"STORAGE "+disk,"PROCESSOR "+processor,"CPU "+cpu};
    }
    @Override protected void onDraw(Canvas c){
        float scale=getResources().getDisplayMetrics().density,w=getWidth(),h=getHeight();
        paint.setColor(ink);paint.setStyle(Paint.Style.FILL);paint.setTextAlign(Paint.Align.CENTER);
        for(int i=0;i<lines.length;i++){
            paint.setTextSize(11*scale);float measured=paint.measureText(lines[i]);
            if(measured>w-8*scale&&w>8*scale)paint.setTextSize(11*scale*(w-8*scale)/measured);
            Paint.FontMetrics f=paint.getFontMetrics();float center=h*(i+.5f)/lines.length;
            c.drawText(lines[i],w*.5f,center-(f.ascent+f.descent)*.5f,paint);
        }
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
