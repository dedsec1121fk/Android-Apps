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
    private String[] lines={"PWR --   NET --","RAM --   STORAGE --","CPU --"};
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
        String battery="--",network="OFFLINE",ram="--",disk="--",cpu="--";
        try{Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i!=null){int n=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),d=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);if(n>=0&&d>0)battery=n*100/d+"%";}}catch(Exception ignored){}
        try{ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities cap=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());if(cap!=null){
            network=cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"CELL":"LINK";
            if(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))try{WifiManager wm=(WifiManager)c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);if(wm!=null&&wm.getConnectionInfo()!=null){int rssi=wm.getConnectionInfo().getRssi();if(rssi>-127&&rssi<0)network+=" "+rssi+"dBm";}}catch(Exception ignored){}
        }}catch(Exception ignored){}
        try{ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();am.getMemoryInfo(m);ram=gb(m.totalMem-m.availMem)+"/"+gb(m.totalMem);}catch(Exception ignored){}
        try{StatFs fs=new StatFs(Environment.getDataDirectory().getPath());disk=gb(fs.getAvailableBytes())+" FREE";}catch(Exception ignored){}
        try{String chip=Build.VERSION.SDK_INT>=31?Build.SOC_MODEL:Build.HARDWARE;if(chip==null||chip.isEmpty()||chip.equals("unknown"))chip=Build.HARDWARE;cpu=Runtime.getRuntime().availableProcessors()+"C "+chip;}catch(Exception ignored){}
        return new String[]{"PWR "+battery+"  NET "+network,"RAM "+ram+"  DISK "+disk,"CPU "+cpu};
    }
    @Override protected void onDraw(Canvas c){float scale=getResources().getDisplayMetrics().density,w=getWidth(),h=getHeight();paint.setColor(ink);paint.setStyle(Paint.Style.FILL);for(int i=0;i<lines.length;i++){paint.setTextSize(11*scale);float measure=paint.measureText(lines[i]);if(measure>w&&w>0)paint.setTextSize(11*scale*w/measure);c.drawText(lines[i],0,h*(i+0.8f)/3.2f,paint);}paint.setAlpha(80);paint.setStrokeWidth(scale);c.drawLine(0,h-1,w,h-1,paint);paint.setAlpha(255);}
}
