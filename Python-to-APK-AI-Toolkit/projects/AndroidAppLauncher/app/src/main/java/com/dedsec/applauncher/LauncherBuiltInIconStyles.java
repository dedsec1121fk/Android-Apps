package com.dedsec.applauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** Original, procedurally drawn offline icon themes; no redistributed pack assets.
 * External appfilter.xml packs are still handled by LauncherIconPacks.
 */
final class LauncherBuiltInIconStyles {
    static final int COUNT=24;
    private static final String PREFIX="builtin:";
    private static final String[] EN={"Neon Purple","Obsidian","Mono White","Neo Tokyo","Electric Blue","Cyan Circuit","Terminal Green","Lava Red","Rose Gold","Solar Amber","Arctic Ice","Deep Ocean","Forest Moss","Lavender","Graphite","Copper","Shadow","Retro CRT","Sakura Pink","Nightfall","Emerald","Desert","Royal Gold","Pixel Violet"};
    private static final String[] EL={"Μωβ Νέον","Οψιδιανός","Λευκό Μονόχρωμο","Νέο Τόκιο","Ηλεκτρικό Μπλε","Κυανό Κύκλωμα","Πράσινο Τερματικού","Κόκκινη Λάβα","Ροζ Χρυσό","Κεχριμπάρι","Αρκτικός Πάγος","Βαθύς Ωκεανός","Πράσινο Δάσος","Λεβάντα","Γραφίτης","Χαλκός","Σκιά","Ρετρό CRT","Ροζ Σακούρα","Nightfall","Σμαραγδί","Έρημος","Βασιλικό Χρυσό","Μωβ Pixel"};
    private static final int[] COLORS={0xFF7C3AED,0xFF11121A,0xFFEAEAEA,0xFFE12C91,0xFF2563EB,0xFF0891B2,0xFF15803D,0xFFB91C1C,0xFFC56887,0xFFB45309,0xFF74BEE7,0xFF075985,0xFF3F6847,0xFF9D76CA,0xFF525B66,0xFF965D3A,0xFF202036,0xFF42662F,0xFFCB7197,0xFF302156,0xFF047857,0xFF987042,0xFFC8A947,0xFF7244D3};
    private LauncherBuiltInIconStyles(){}
    static int style(String id){
        if(id==null || !id.startsWith(PREFIX))return 0;
        try{
            int n=Integer.parseInt(id.substring(PREFIX.length()));
            return n>=1 && n<=COUNT?n:0;
        }catch(NumberFormatException ignored){return 0;}
    }
    static String key(int n){return PREFIX+n;}
    static String[] names(Context context){
        boolean greek="el".equals(context.getResources()
            .getConfiguration().getLocales().get(0).getLanguage());
        String[] names=greek?EL:EN;
        String[] out=new String[COUNT];
        String prefix=greek?"DedSec · ":"DedSec · ";
        for(int i=0;i<COUNT;i++)out[i]=prefix+names[i];
        return out;
    }
    static Drawable wrap(String pack,String packageName,Drawable source){
        int style=style(pack);
        if(style==0 || source==null)return null;
        Drawable.ConstantState state=source.getConstantState();
        Drawable safe=state==null?source:state.newDrawable().mutate();
        return new StyledIcon(safe,style,packageName==null?"":packageName);
    }
    static void decorate(View view,int size,String pack,String packageName){
        int style=style(pack);
        if(style==0 || view==null)return;
        int dp=(int)(view.getResources().getDisplayMetrics().density*4+0.5f);
        int color=shade(style,packageName==null?"":packageName);
        GradientDrawable background=new GradientDrawable();
        if(style%5==1){
            background.setShape(GradientDrawable.OVAL);
        }else{
            background.setShape(GradientDrawable.RECTANGLE);
            background.setCornerRadius(style%5==0?dp*2:
                style%5==2?dp*5:dp);
        }
        background.setColor(color);
        if(style%5==3 || style%5==4)background.setStroke(
            Math.max(1,dp/2),0x99FFFFFF);
        view.setBackground(background);
        int pad=Math.max(1,size/7);
        view.setPadding(pad,pad,pad,pad);
    }
    static int shade(int style,String pkg){
        int base=COLORS[(style-1)%COUNT];
        int hash=pkg.hashCode();
        int shift=((hash>>>3)&7)-3;
        int r=Math.max(0,Math.min(255,((base>>>16)&255)+shift*3));
        int g=Math.max(0,Math.min(255,((base>>>8)&255)+shift*3));
        int b=Math.max(0,Math.min(255,(base&255)+shift*3));
        return 0xFF000000|(r<<16)|(g<<8)|b;
    }
    private static final class StyledIcon extends Drawable{
        private final Drawable original;
        private final int style;
        private final String pkg;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private android.graphics.Bitmap artwork;
        private boolean artworkAttempted;
        StyledIcon(Drawable original,int style,String pkg){
            this.original=original;this.style=style;this.pkg=pkg;
        }
        @Override public void draw(Canvas c){
            Rect bounds=getBounds();
            if(bounds.isEmpty())return;
            float size=Math.min(bounds.width(),bounds.height());
            float cx=bounds.exactCenterX(), cy=bounds.exactCenterY();
            float half=size*0.49f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(shade(style,pkg));
            int shape=style%5;
            if(shape==1)c.drawCircle(cx,cy,half,paint);
            else if(shape==2){
                Path path=new Path();
                for(int i=0;i<6;i++){
                    double angle=Math.PI*i/3-Math.PI/2;
                    float x=cx+(float)Math.cos(angle)*half;
                    float y=cy+(float)Math.sin(angle)*half;
                    if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                path.close();c.drawPath(path,paint);
            }else{
                float radius=shape==0?size*.13f:shape==3?size*.28f:size*.06f;
                c.drawRoundRect(cx-half,cy-half,cx+half,cy+half,radius,radius,paint);
            }
            if(shape==3 || shape==4){
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f,size*.025f));
                paint.setColor(0xBBFFFFFF);
                c.drawRoundRect(cx-half,cy-half,cx+half,cy+half,
                    size*.16f,size*.16f,paint);
                paint.setStyle(Paint.Style.FILL);
            }
            int pad=(int)(size*.16f);
            Rect target=new Rect(bounds.left+pad,bounds.top+pad,
                bounds.right-pad,bounds.bottom-pad);
            if(!artworkAttempted){
                artworkAttempted=true;
                int background=shade(style,pkg);
                int luminance=(android.graphics.Color.red(background)*299+
                    android.graphics.Color.green(background)*587+
                    android.graphics.Color.blue(background)*114)/1000;
                artwork=LauncherThemeIconGenerator.makeMonochrome(original,
                    luminance>150?0xFF18111F:0xFFF8F2FF,pkg+"-style-"+style);
            }
            if(artwork!=null){
                paint.setColor(android.graphics.Color.WHITE);
                paint.setStyle(Paint.Style.FILL);
                c.drawBitmap(artwork,null,target,paint);
            }else{
                original.setBounds(target);
                original.draw(c);
            }
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);original.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){original.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){return original.getIntrinsicWidth();}
        @Override public int getIntrinsicHeight(){return original.getIntrinsicHeight();}
    }
}
