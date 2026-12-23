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
final class LauncherStatusStrip extends android.view.ViewGroup {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink;
    private String[] lines={"BATTERY --","NETWORK --","RAM --","STORAGE --","ROOT --","UI --","PROCESSOR --","CPU --","ANDROID --","UPTIME --","DISPLAY --","RADIOS --"};
    private boolean measuring;
    private long previousRx=-1,previousTx=-1,previousTime;
    private static String rate(long delta,long elapsed){
        double bytes=1000.0*delta/elapsed;
        if(bytes>=1000000)return String.format(Locale.US,"%.1fM",bytes/1000000);
        if(bytes>=1000)return Math.round(bytes/1000)+"K";
        return Long.toString(Math.round(bytes));
    }
    private final Runnable traffic=new Runnable(){
        public void run(){
            if(!isShown()||!hasWindowFocus()||getWindowVisibility()!=VISIBLE)return;
            try{
                ConnectivityManager cm=(ConnectivityManager)getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkCapabilities cap=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
                if(cap==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)||cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)){
                    previousRx=previousTx=-1;
                    if(lines[1].startsWith("NETWORK CELL"))refresh();
                    return;
                }
                long rx=android.net.TrafficStats.getMobileRxBytes(),tx=android.net.TrafficStats.getMobileTxBytes(),now=android.os.SystemClock.elapsedRealtime();
                long elapsed=now-previousTime;
                String value="NETWORK CELL …";
                if(rx<0||tx<0)value="NETWORK CELL —";
                else if(previousRx>=0&&previousTx>=0&&elapsed>0&&rx>=previousRx&&tx>=previousTx)
                    value="NETWORK CELL ↓"+rate(rx-previousRx,elapsed)+" ↑"+rate(tx-previousTx,elapsed)+" B/s";
                previousRx=rx;previousTx=tx;previousTime=now;
                if(!value.equals(lines[1])){
                    lines[1]=value;getChildAt(1).invalidate();setContentDescription(String.join(", ",lines));
                }
                postDelayed(this,2000);
            }catch(RuntimeException ignored){previousRx=previousTx=-1;}
        }
    };
    private final Runnable tick=new Runnable(){public void run(){if(isShown()&&hasWindowFocus()&&getWindowVisibility()==VISIBLE){refresh();postDelayed(this,15000);}}};
    LauncherStatusStrip(Context c,int ink){super(c);this.ink=ink;paint.setTypeface(Typeface.MONOSPACE);
        for(int i=0;i<lines.length;i++)addView(new MetricCell(c,i));
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();restart();}
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);removeCallbacks(traffic);super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int v){super.onWindowVisibilityChanged(v);restart();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);restart();}
    private void restart(){removeCallbacks(tick);removeCallbacks(traffic);previousRx=previousTx=-1;if(isAttachedToWindow()&&hasWindowFocus()&&getWindowVisibility()==VISIBLE)postDelayed(tick,800);}
    private void refresh(){if(measuring)return;measuring=true;final Context context=getContext();new Thread(()->{String[] result=measure(context);post(()->{measuring=false;if(!isAttachedToWindow()||!hasWindowFocus())return;
        if(result[1].startsWith("NETWORK CELL")){
            if(lines[1].startsWith("NETWORK CELL")&&previousRx>=0)result[1]=lines[1];
            else{removeCallbacks(traffic);post(traffic);}
        }else{removeCallbacks(traffic);previousRx=previousTx=-1;}
        if(java.util.Arrays.equals(lines,result))return;
        String[] previous=lines;
        lines=result;
        setContentDescription(String.join(", ",lines));
        for(int i=0;i<lines.length;i++){
            if(!lines[i].equals(previous[i]))getChildAt(i).invalidate();
        }
    });},"launcher-telemetry").start();}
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
        String uptime="--",display="--",radios="--";
        long minutes=android.os.SystemClock.elapsedRealtime()/60000L;
        uptime=String.format(Locale.US,"%dd %02dh %02dm",minutes/1440,(minutes/60)%24,minutes%60);
        android.util.DisplayMetrics dm=c.getResources().getDisplayMetrics();
        display=dm.widthPixels+" × "+dm.heightPixels+" • "+dm.densityDpi+"dpi";
        try{boolean flight=android.provider.Settings.Global.getInt(c.getContentResolver(),android.provider.Settings.Global.AIRPLANE_MODE_ON,0)!=0;radios=flight?"FLIGHT ON":"FLIGHT OFF";}catch(Exception ignored){}
        return new String[]{"BATTERY "+battery,"NETWORK "+network+wifiSpeed,"RAM "+ram,"STORAGE "+disk,"ROOT "+com.dedsec.fileexplorer.RootEntry.rootStatus(false),"UI "+SystemUiIdentity.measure(),"PROCESSOR "+processor,"CPU "+cpu,"ANDROID "+Build.VERSION.RELEASE+" • API "+Build.VERSION.SDK_INT,"UPTIME "+uptime,"DISPLAY "+display,"RADIOS "+radios};
    }
    private static int visibleCount(float height,int total){
        return Math.min(total,height>=190?12:height>=125?8:6);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        super.onMeasure(widthSpec,heightSpec);
        float density=getResources().getDisplayMetrics().density;
        int count=visibleCount(getMeasuredHeight()/density,lines.length);
        int gap=Math.round(6*density);
        int rows=count/2;
        int width=Math.max(0,(getMeasuredWidth()-gap)/2);
        int height=Math.max(0,(getMeasuredHeight()-(rows-1)*gap)/rows);
        for(int i=0;i<lines.length;i++){
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(i<count?width:0,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(i<count?height:0,MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int gap=Math.round(6*getResources().getDisplayMetrics().density);
        for(int i=0;i<lines.length;i++){
            View child=getChildAt(i);
            int width=child.getMeasuredWidth(),height=child.getMeasuredHeight();
            int x=(i%2)*(width+gap),y=(i/2)*(height+gap);
            child.layout(x,y,x+width,y+height);
        }
    }
    private final class MetricCell extends View {
        private final int i;
        MetricCell(Context context,int index){
            super(context);
            i=index;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c){
            float d=getResources().getDisplayMetrics().density;
            float left=0,top=0,cellW=getWidth(),cellH=getHeight(),right=cellW,bottom=cellH;
            paint.setColor(ink);paint.setAlpha(65);paint.setStrokeWidth(d);
            c.drawLine(left+6*d,top,right,top,paint);c.drawLine(left,top+6*d,left,bottom,paint);
            c.drawLine(left,top+6*d,left+6*d,top,paint);c.drawLine(left,bottom,right-6*d,bottom,paint);
            c.drawLine(right-6*d,bottom,right,bottom-6*d,paint);c.drawLine(right,bottom-6*d,right,top,paint);
            paint.setAlpha(255);paint.setTextAlign(Paint.Align.CENTER);
            int split=lines[i].indexOf(' ');String label=split<0?lines[i]:lines[i].substring(0,split),value=split<0?"--":lines[i].substring(split+1);
            paint.setTextSize(Math.min(9*d,cellH*.34f));c.drawText(label,left+cellW*.5f,top+cellH*.36f,paint);
            paint.setColor(0xffeeeeee);if(android.graphics.Color.red(ink)<110)paint.setColor(0xff222222);
            float valueSize=Math.min(11*d,cellH*.41f);paint.setTextSize(valueSize);float width=paint.measureText(value);if(width>cellW-9*d)paint.setTextSize(valueSize*Math.max(1,cellW-9*d)/width);
            c.drawText(value,left+cellW*.5f,top+cellH*.76f,paint);
        }

    }
}
