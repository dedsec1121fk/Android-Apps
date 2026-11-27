package com.dedsec.applauncher;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/** Transparent geometric mascot with independently mirrored, flapping wings. */
final class ButterflyWidget extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wing=new Path();
    private final Path veins=new Path();
    private final long epoch=SystemClock.uptimeMillis();
    ButterflyWidget(Context context,int ink){
        super(context);
        paint.setColor(ink);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.85f);
        paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
        wing.moveTo(0,-2);wing.lineTo(-19,-17);wing.lineTo(-14,1);wing.lineTo(-5,5);wing.lineTo(-15,15);wing.lineTo(-9,20);wing.lineTo(0,7);wing.close();
        veins.moveTo(-19,-17);veins.lineTo(-7,-2);veins.lineTo(0,-2);
        veins.moveTo(-14,1);veins.lineTo(-7,-2);veins.lineTo(-5,5);veins.lineTo(0,7);
        veins.moveTo(-15,15);veins.lineTo(-5,5);
        setContentDescription("DedSec butterfly");
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float t=(SystemClock.uptimeMillis()-epoch)/1000f;
        float d=getResources().getDisplayMetrics().density;
        float x=getWidth()*.5f+(float)Math.sin(t*.83)*getWidth()*.16f;
        float y=getHeight()*.5f+(float)Math.cos(t*1.35)*getHeight()*.13f;
        float flap=.35f+.65f*(float)Math.abs(Math.sin(t*7.2));
        canvas.save();canvas.translate(x,y);canvas.rotate((float)Math.sin(t)*9);canvas.scale(d*.82618f,d*.82618f);
        canvas.save();canvas.scale(flap,1);canvas.drawPath(wing,paint);canvas.drawPath(veins,paint);canvas.restore();
        canvas.save();canvas.scale(-flap,1);canvas.drawPath(wing,paint);canvas.drawPath(veins,paint);canvas.restore();
        canvas.drawLine(0,-7,0,9,paint);canvas.drawLine(0,-7,-4,-12,paint);canvas.drawLine(0,-7,4,-12,paint);
        canvas.restore();
        if(isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(40);
    }
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)invalidate();}
}
