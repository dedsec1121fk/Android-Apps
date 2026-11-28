package com.dedsec.applauncher;
import android.content.Context;
import android.graphics.*;
import android.view.View;
/** Lightweight live grid preview; does not rebuild the actual launcher during a drag. */
final class LauncherGridPreview extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int columns,rows;private boolean borders;
    LauncherGridPreview(Context c,int columns,int rows,boolean borders){super(c);this.borders=borders;setGrid(columns,rows);}
    void setGrid(int c,int r){columns=Math.max(3,Math.min(7,c));rows=Math.max(3,Math.min(8,r));setContentDescription(columns+" × "+rows);invalidate();}
    void setBorders(boolean value){borders=value;invalidate();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float d=getResources().getDisplayMetrics().density,w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        float left=w*.15f,right=w*.85f,top=8*d,bottom=h-8*d;
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xff29292b);canvas.drawRoundRect(left,top,right,bottom,14*d,14*d,paint);
        paint.setColor(0xffc99ef1);paint.setTextSize(14*d);paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(columns+" × "+rows,w/2,top+19*d,paint);
        float gap=4*d,x0=left+9*d,y0=top+28*d,x1=right-9*d,y1=bottom-10*d;
        float cw=(x1-x0-(columns-1)*gap)/columns,ch=(y1-y0-(rows-1)*gap)/rows;
        float s=Math.max(1,Math.min(cw,ch)*.68f);
        for(int row=0;row<rows;row++)for(int col=0;col<columns;col++){
            float x=x0+col*(cw+gap)+cw/2,y=y0+row*(ch+gap)+ch/2;
            if(borders){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(d);paint.setColor(0xffc99ef1);canvas.drawRoundRect(x-cw/2,y-ch/2,x+cw/2,y+ch/2,3*d,3*d,paint);}
            paint.setStyle(Paint.Style.FILL);paint.setColor(0xff000000);canvas.drawRoundRect(x-s/2,y-s/2,x+s/2,y+s/2,s*.22f,s*.22f,paint);
            paint.setColor(0xffc99ef1);float glyph=s*.23f;canvas.drawRoundRect(x-glyph,y-glyph,x+glyph,y+glyph,glyph*.30f,glyph*.30f,paint);
        }
    }
}
