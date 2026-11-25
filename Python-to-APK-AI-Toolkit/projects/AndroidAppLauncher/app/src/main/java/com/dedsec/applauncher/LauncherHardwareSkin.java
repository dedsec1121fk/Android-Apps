package com.dedsec.applauncher;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Angular hardware frame, drawn with one cached path. No textures or image allocation. */
final class LauncherHardwareSkin {
    static final int LAVENDER=0xFFC99EF1, BLACK=0xFF060606, PANEL=0xFF101010, FRAME=0xFF252525;
    static boolean enabled(SharedPreferences p){
        int theme=p.getInt("theme_mode",0),accent=p.getInt("accent_preset",0);
        return p.getBoolean("hardware_skin",true)&&theme<=3&&(accent==0||accent==7);
    }
    static int panel(boolean light){return light?0xFFF4F4F4:PANEL;}
    static int frame(boolean light){return light?0xFFE6E6E6:FRAME;}
    static int line(boolean light){return light?0xFF9870BA:LAVENDER;}
    static Drawable plate(int color,int line,boolean stripes){
        return new Drawable(){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path outline=new Path();int alpha=255;float cut;
            @Override protected void onBoundsChange(Rect r){
                super.onBoundsChange(r);outline.reset();
                cut=Math.min(12f,Math.min(r.width(),r.height())*.14f);
                float l=r.left+1,t=r.top+1,b=r.bottom-1,x=r.right-1;
                outline.moveTo(l+cut,t);outline.lineTo(x,t);outline.lineTo(x,b-cut);
                outline.lineTo(x-cut,b);outline.lineTo(l,b);outline.lineTo(l,t+cut);outline.close();
            }
            @Override public void draw(Canvas c){
                Rect r=getBounds();if(r.isEmpty())return;
                paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setAlpha(alpha);c.drawPath(outline,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setColor(line);paint.setAlpha(alpha);
                paint.setStrokeWidth(Math.max(1f,Math.min(r.width(),r.height())*.018f));c.drawPath(outline,paint);
                if(stripes){
                    paint.setStyle(Paint.Style.FILL);
                    float y=r.top+cut+2,x=r.right-cut-4,unit=Math.max(2f,cut*.25f);
                    for(int i=0;i<3;i++){
                        Path mark=new Path();float px=x-i*unit*2;
                        mark.moveTo(px,y);mark.lineTo(px-unit,y);mark.lineTo(px-unit*2,y+unit*2);mark.lineTo(px-unit,y+unit*2);mark.close();c.drawPath(mark,paint);
                    }
                }
            }
            @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
}
