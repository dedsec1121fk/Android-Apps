package com.dedsec.applauncher;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/** Lightweight, original geometric butterfly mascot; no bitmap allocations per frame. */
final class ButterflyWidget extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wing=new Path();
    private final int ink;
    private final Drawable logo;
    private long epoch;
    ButterflyWidget(Context context,int ink){
        super(context);this.ink=ink;epoch=SystemClock.uptimeMillis();
        logo=context.getDrawable((ink==LauncherHardwareSkin.line(true))?R.drawable.dedsec_wall_light:R.drawable.dedsec_wall_dark);
        wing.moveTo(0,0);wing.lineTo(-15,-10);wing.lineTo(-21,-7);wing.lineTo(-18,3);wing.lineTo(-7,12);wing.lineTo(0,4);wing.close();
        setContentDescription("DedSec butterfly");
    }
    @Override protected void onDraw(Canvas canvas){
        float t=(SystemClock.uptimeMillis()-epoch)/1000f;
        float d=getResources().getDisplayMetrics().density;
        float x=getWidth()*.5f+(float)Math.sin(t*.83)*getWidth()*.16f;
        float y=getHeight()*.5f+(float)Math.cos(t*1.35)*getHeight()*.13f;
        float flap=.42f+.58f*(float)Math.abs(Math.sin(t*7.2));
        canvas.save();canvas.translate(x,y);canvas.rotate((float)Math.sin(t)*9);
        int half=Math.round(21*d*.65f*1.15f);
        if(logo!=null){logo.setBounds(-half,-half,half,half);logo.draw(canvas);}
        canvas.restore();
        if(isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(65);
    }
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)invalidate();}
}
