package com.dedsec.applauncher;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Compact native, truthful system dashboard; no simulated telemetry or background polling. */
final class LauncherStatusStrip extends View{
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink;
    private String battery="--",network="OFFLINE";
    LauncherStatusStrip(Context c,int ink){super(c);this.ink=ink;paint.setTypeface(Typeface.MONOSPACE);}
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();refresh();
    }
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)refresh();}
    private void refresh(){
        try{
            Intent i=getContext().registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if(i!=null){int n=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),d=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);
                if(n>=0&&d>0)battery=(n*100/d)+"%";}
            ConnectivityManager cm=(ConnectivityManager)getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities cap=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
            network=cap==null?"OFFLINE":cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"CELL":"LINK";
        }catch(Exception ignored){}
        setContentDescription("Battery "+battery+", network "+network);invalidate();
    }
    @Override protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight(),scale=getResources().getDisplayMetrics().density;
        paint.setColor(ink);paint.setTextSize(11*scale);paint.setStyle(Paint.Style.FILL);
        c.drawText("PWR "+battery,0,h*.68f,paint);
        paint.setTextAlign(Paint.Align.RIGHT);c.drawText("NET "+network,w,h*.68f,paint);paint.setTextAlign(Paint.Align.LEFT);
        paint.setStrokeWidth(scale);paint.setAlpha(75);c.drawLine(0,h-1,w,h-1,paint);paint.setAlpha(255);
    }
}