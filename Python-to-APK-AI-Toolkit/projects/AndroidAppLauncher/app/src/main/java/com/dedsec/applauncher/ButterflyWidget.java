package com.dedsec.applauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

final class ButterflyWidget extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path leftWing = new Path();
    private final Path body = new Path();
    private static final long PREVIEW_DURATION_MS = 6000;
    private long started;
    private long animationUntil;
    private final boolean continuous;
    private final int frameDelay;
    private boolean frameScheduled;
    private final Runnable nextFrame=()->{
        frameScheduled=false;
        if(canAnimate())invalidate();
    };

    ButterflyWidget(Context context, int color, boolean economy, boolean continuous) {
        super(context);
        this.continuous=continuous;
        android.app.ActivityManager manager=context.getSystemService(android.app.ActivityManager.class);
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        if(manager!=null)manager.getMemoryInfo(memory);
        frameDelay=(economy|| (manager!=null&&(manager.isLowRamDevice()||memory.totalMem<5L*1024*1024*1024)))?100:50;
        ink.setColor(color);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(4.5f);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);

        // Trace the DedSec logo around the body axis at x=0.
        leftWing.moveTo(-11, -37);
        leftWing.lineTo(-103, -97);
        leftWing.lineTo(-77, -9);
        leftWing.quadTo(-47, -4, -7, 8);
        leftWing.quadTo(-51, 26, -86, 46);
        leftWing.lineTo(-61, 95);
        leftWing.lineTo(-5, 26);
        body.moveTo(-11, -37);
        body.quadTo(-9, -1, -4, 34);
        body.quadTo(0, 52, 4, 34);
        body.quadTo(9, -1, 11, -37);
        body.close();
        body.moveTo(-4, -38);
        body.quadTo(-15, -64, -28, -83);
        body.moveTo(4, -38);
        body.quadTo(15, -64, 30, -83);
        setContentDescription("DedSec butterfly");
        setOnClickListener(v->playPreview());
    }

    @Override protected void onDraw(Canvas canvas) {
        long now=SystemClock.uptimeMillis();
        boolean animate=canAnimate()&&(continuous||now<animationUntil);
        float time=animate?(now-started)/1000f:0f;
        float size = Math.min(getHeight() * .76f, getWidth() * .65f);
        float travel = (getWidth() - size) * .28f;
        float drift = (float)Math.sin(time * .83f);
        float phase = time * 17 + .24f * (float)Math.sin(time * 4);
        float flap = .6f + .4f * (float)Math.cos(phase);
        canvas.save();
        canvas.translate(getWidth() * .5f + travel * drift,
                         getHeight() * .51f + getHeight() * .060f * (float)Math.sin(time * 3.5f));
        canvas.rotate(11 * (float)Math.cos(time * .83f));
        canvas.scale(size / 210, size / 210);
        drawWing(canvas, flap, -10 * (1 - flap));
        drawWing(canvas, -flap, -10 * (1 - flap));
        canvas.drawPath(body, ink);
        canvas.restore();
        if(animate&&!frameScheduled){
            frameScheduled=true;
            postDelayed(nextFrame,continuous?frameDelay:Math.min(frameDelay,animationUntil-now));
        }
    }

    private void drawWing(Canvas canvas, float fold, float lift) {
        canvas.save();
        float side = Math.signum(fold);
        canvas.translate(-7 * side * (1 - Math.abs(fold)), 0);
        canvas.skew(0, -side * lift / 100);
        canvas.scale(fold, 1);
        canvas.drawPath(leftWing, ink);
        canvas.restore();
    }

    private boolean canAnimate(){
        return isAttachedToWindow()&&isShown()&&hasWindowFocus()&&getWindowVisibility()==VISIBLE;
    }
    private void playPreview(){
        stopFrames();
        if(!canAnimate())return;
        started=SystemClock.uptimeMillis();
        animationUntil=started+PREVIEW_DURATION_MS;
        invalidate();
    }
    private void stopFrames(){
        removeCallbacks(nextFrame);
        frameScheduled=false;
        animationUntil=0;
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        playPreview();
    }
    @Override protected void onDetachedFromWindow(){
        stopFrames();
        super.onDetachedFromWindow();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)playPreview();else stopFrames();
    }
    @Override public void onVisibilityAggregated(boolean visible){
        super.onVisibilityAggregated(visible);
        if(nextFrame==null)return;
        if(visible)playPreview();else stopFrames();
    }
}
