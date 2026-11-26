package com.dedsec.applauncher;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Angular hardware frame, drawn with one cached path. No textures or image allocation. */
final class LauncherHardwareSkin {
    static final int LAVENDER=0xFFC99EF1, BLACK=0xFF29292B, PANEL=0xFF29292B, FRAME=0xFF252525;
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
            final Path outline=new Path(),inner=new Path(),accents=new Path();
            int alpha=255;float cut;Shader bevel;
            private void octagon(Path p,float l,float t,float x,float b,float d){
                p.reset();p.moveTo(l+d,t);p.lineTo(x-d,t);p.lineTo(x,t+d);
                p.lineTo(x,b-d);p.lineTo(x-d,b);p.lineTo(l+d,b);
                p.lineTo(l,b-d);p.lineTo(l,t+d);p.close();
            }
            @Override protected void onBoundsChange(Rect r){
                super.onBoundsChange(r);
                cut=Math.min(14f,Math.min(r.width(),r.height())*.15f);
                float l=r.left+1,t=r.top+1,b=r.bottom-1,x=r.right-1;
                octagon(outline,l,t,x,b,cut);
                float inset=Math.max(1f,Math.min(4f,cut*.28f));
                octagon(inner,l+inset,t+inset,x-inset,b-inset,Math.max(1f,cut-inset));
                accents.reset();
                if(!stripes){
                    accents.moveTo(l+cut,t);accents.lineTo(l+2*cut,t);accents.lineTo(l,t+2*cut);accents.lineTo(l,t+cut);accents.close();
                    accents.moveTo(x-cut,b);accents.lineTo(x-2*cut,b);accents.lineTo(x,b-2*cut);accents.lineTo(x,b-cut);accents.close();
                }else{
                    float y=t+cut+2,xx=x-cut-4,unit=Math.max(2f,cut*.28f);
                    for(int i=0;i<3;i++){
                        float px=xx-i*unit*2.6f;
                        accents.moveTo(px,y);accents.lineTo(px-unit,y);accents.lineTo(px-unit*2,y+unit*2);accents.lineTo(px-unit,y+unit*2);accents.close();
                    }
                }
                int[] colors=android.graphics.Color.luminance(color)>.6f?new int[]{0xFFAAAAAA,0xFFE6E6E6,0xFF999999}:new int[]{0xFF77777B,0xFF252525,0xFF535357};
                bevel=new LinearGradient(l,t,x,b,colors,null,Shader.TileMode.CLAMP);
            }
            @Override public void draw(Canvas c){
                Rect r=getBounds();if(r.isEmpty())return;
                paint.setStyle(Paint.Style.FILL);paint.setShader(bevel);paint.setAlpha(alpha);c.drawPath(outline,paint);paint.setShader(null);
                paint.setColor(color);paint.setAlpha(alpha);c.drawPath(inner,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setColor(line);paint.setAlpha(alpha);
                paint.setStrokeWidth(Math.max(1f,Math.min(r.width(),r.height())*.018f));c.drawPath(inner,paint);
                paint.setStyle(Paint.Style.FILL);paint.setColor(line);paint.setAlpha(alpha);c.drawPath(accents,paint);
            }
            @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
}
