package com.dedsec.applauncher;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import java.util.Locale;

/** Locally generates themed icons for any visible installed app, without
 * altering its package. The app's own logo remains visible when present.
 * Customized icons, selected packs, and built-in styles take precedence. */
final class LauncherThemeIconGenerator {
    static final String ENABLED="theme_icons_enabled";
    private static final String TAG="DedSecThemeIcons";
    // Stage expensive icon rendering over successive UI frames, never all
    // synchronously in GridView's first layout/draw pass.
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private LauncherThemeIconGenerator(){}
    static boolean enabled(SharedPreferences p){
        return p!=null && p.getBoolean(ENABLED,false);
    }
    static int mix(int a,int b,float weight){
        float w=Math.max(0f,Math.min(1f,weight)),u=1f-w;
        return Color.rgb(Math.round(Color.red(a)*u+Color.red(b)*w),
            Math.round(Color.green(a)*u+Color.green(b)*w),
            Math.round(Color.blue(a)*u+Color.blue(b)*w));
    }
    private static int fill(int bg,int accent,String pkg,boolean light){
        int hash=pkg==null?0:pkg.hashCode();
        return mix(bg,accent,(light?0.21f:0.36f)+((hash>>>7)&7)*0.02f);
    }
    static Drawable generate(Context context,SharedPreferences p,String pkg,
            String label,Drawable source){
        if(!enabled(p))return null;
        Drawable safe=null;
        if(source!=null){
            Drawable.ConstantState state=source.getConstantState();
            safe=state==null?source.mutate():
                state.newDrawable(context.getResources()).mutate();
        }
        boolean debugging=(context.getApplicationInfo().flags &
            ApplicationInfo.FLAG_DEBUGGABLE)!=0;
        return new ThemedIcon(safe,pkg==null?"":pkg,label==null?"":label,
            p.getInt("theme_mode",0),LauncherPersonalization.background(context,p),
            LauncherPersonalization.accent(context,p),
            LauncherPersonalization.foreground(context,p),
            LauncherPersonalization.isLight(context,p),debugging,
            p.getInt("generated_icon_shape",LauncherHardwareSkin.enabled(p)?4:-1),p.getInt("icon_artwork_style",LauncherHardwareSkin.enabled(p)?2:0));
    }
    static void decorate(Context c,SharedPreferences p,View view,int size,String pkg){
        if(!enabled(p) || view==null || LauncherHardwareSkin.enabled(p)&&view instanceof DedSecIconView)return;
        int theme=p.getInt("theme_mode",0),accent=LauncherPersonalization.accent(c,p);
        int fg=LauncherPersonalization.foreground(c,p);
        int bg=LauncherPersonalization.background(c,p);
        GradientDrawable plate=new GradientDrawable();
        int override=p.getInt("generated_icon_shape",-1);
        int shape=override>=0?Math.floorMod(override,5):Math.floorMod(theme,5);
        if(shape==1)plate.setShape(GradientDrawable.OVAL);
        else{
            plate.setShape(GradientDrawable.RECTANGLE);
            plate.setCornerRadius(shape==4?size*0.08f:size*0.26f);
        }
        plate.setColor(fill(bg,accent,pkg,LauncherPersonalization.isLight(c,p)));
        plate.setStroke(Math.max(1,size/32),mix(accent,fg,0.29f));
        view.setBackground(plate);
        int pad=Math.max(1,size/7);
        view.setPadding(pad,pad,pad,pad);
    }

    /** Build a genuinely monochrome icon silhouette from any installed app drawable.
     * Remove an opaque, nearly uniform launcher-icon plate (normally white or
     * black) before tinting the recognizable logo. No bitmap is saved to disk. */
    // Adaptive icons expose separate artwork and background on Android 8+.
    // Never turn an opaque full-bleed app icon into a blank solid square.
    private static final android.util.LruCache<String,Bitmap> silhouettes=
        new android.util.LruCache<String,Bitmap>(2*1024*1024){
            @Override protected int sizeOf(String key,Bitmap bmp){
                return bmp.getByteCount();
            }
        };
    private static final java.util.concurrent.ThreadPoolExecutor ARTWORK_WORKER=
        new java.util.concurrent.ThreadPoolExecutor(1,1,15,java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.ArrayBlockingQueue<Runnable>(16),r->{
                Thread t=new Thread(r,"dedsec-icon-artwork");t.setDaemon(true);return t;
            },new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());
    static { ARTWORK_WORKER.allowCoreThreadTimeOut(true); }
    static void clearArtworkCache(){ARTWORK_WORKER.getQueue().clear();silhouettes.evictAll();}

    static Bitmap makeMonochrome(Drawable original,int ink){
        return makeMonochrome(original,ink,"");
    }

    static Bitmap makeMonochrome(Drawable original,int ink,String cacheKey){
        if(original==null)return null;
        final int side=96,count=side*side;
        String id=(cacheKey==null?"":cacheKey)+":"+(ink&0xFFFFFF);
        if(cacheKey!=null && !cacheKey.isEmpty()){
            synchronized(silhouettes){
                Bitmap previous=silhouettes.get(id);
                if(previous!=null && !previous.isRecycled())return previous;
            }
        }
        Bitmap raw=null;
        try{
            Drawable foreground=original;
            boolean nativeMonochrome=false;
            boolean adaptive=original instanceof android.graphics.drawable.AdaptiveIconDrawable;
            if(adaptive){
                android.graphics.drawable.AdaptiveIconDrawable icon=
                    (android.graphics.drawable.AdaptiveIconDrawable)original;
                // Android 13+ apps may provide a detailed monochrome layer.
                if(android.os.Build.VERSION.SDK_INT>=33){
                    Drawable nativeArt=icon.getMonochrome();
                    if(nativeArt!=null){
                        foreground=nativeArt;
                        nativeMonochrome=true;
                    }
                }
                if(!nativeMonochrome){
                    Drawable candidate=icon.getForeground();
                    if(candidate!=null)foreground=candidate;
                }
            }
            raw=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            Canvas work=new Canvas(raw);
            Rect old=foreground.copyBounds();
            try{
                foreground.setBounds(0,0,side,side);
                foreground.draw(work);
            }finally{foreground.setBounds(old);}
            int[] pixels=new int[count];
            raw.getPixels(pixels,0,side,0,0,side,side);
            // Preserve internal Chrome/Calendar-style detail rather than
            // tinting their entire multi-color foreground as a single shape.
            int lowDetail=255,highDetail=0,detailPixels=0;
            for(int pixel:pixels){
                if(Color.alpha(pixel)<48)continue;
                int gray=(Color.red(pixel)*299+Color.green(pixel)*587+
                    Color.blue(pixel)*114)/1000;
                lowDetail=Math.min(lowDetail,gray);
                highDetail=Math.max(highDetail,gray);
                detailPixels++;
            }
            if(!nativeMonochrome && detailPixels>count/75 &&
                    highDetail-lowDetail>=38){
                Bitmap detailed=makeDuotone(original,ink,side);
                if(detailed!=null && hasRecognizableDetail(detailed)){
                    if(cacheKey!=null&&!cacheKey.isEmpty()){
                        synchronized(silhouettes){silhouettes.put(id,detailed);}
                    }
                    return detailed;
                }
            }
            int[] corners={
                pixels[3*side+3],pixels[3*side+side-4],
                pixels[(side-4)*side+3],pixels[(side-4)*side+side-4]
            };
            int red=0,green=0,blue=0,variation=0;
            for(int pixel:corners){
                red+=Color.red(pixel);green+=Color.green(pixel);
                blue+=Color.blue(pixel);
            }
            red/=4;green/=4;blue/=4;
            for(int pixel:corners){
                int delta=Math.max(Math.abs(Color.red(pixel)-red),
                    Math.max(Math.abs(Color.green(pixel)-green),
                        Math.abs(Color.blue(pixel)-blue)));
                variation=Math.max(variation,delta);
            }
            boolean matte=variation<19;
            for(int pixel:corners)if(Color.alpha(pixel)<230)matte=false;
            int visible=0,hardVisible=0;
            for(int i=0;i<count;i++){
                int pixel=pixels[i],alpha=Color.alpha(pixel);
                if(matte){
                    int d=Math.max(Math.abs(Color.red(pixel)-red),
                        Math.max(Math.abs(Color.green(pixel)-green),
                            Math.abs(Color.blue(pixel)-blue)));
                    // Smoothly discard only the near-uniform plate/background.
                    int contrast=Math.min(255,Math.max(0,(d-15)*7));
                    alpha=alpha*contrast/255;
                }
                if(alpha>=24)visible++;
                if(alpha>=110)hardVisible++;
                pixels[i]=(alpha<<24)|(ink&0xFFFFFF);
            }
            float coverage=hardVisible/(float)count;
            // In particular, 100% opaque fallback logos are *not* a
            // recognizable silhouette. Keep their original colored artwork.
            // Reject masks that cover almost the entire icon: these become
            // the blank purple squares reported on Chrome, Assistant, etc.
            // Fall back to a genuinely *two-tone* copy of the source artwork,
            // preserving internal light/dark details instead of painting a slab.
            if(coverage<.035f || coverage>.56f || visible<count/35 ||
                    edgeCoverage(pixels,side)>.32f){
                Bitmap alternate=makeDuotone(original,ink,side);
                if(alternate!=null && hasRecognizableDetail(alternate)){
                    if(cacheKey!=null && !cacheKey.isEmpty()){
                        synchronized(silhouettes){silhouettes.put(id,alternate);}
                    }
                    return alternate;
                }
                return null;  // Preserve the recognizable original if necessary.
            }
            Bitmap artwork=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            artwork.setPixels(pixels,0,side,0,0,side,side);
            if(!hasRecognizableDetail(artwork))return null;
            if(cacheKey!=null && !cacheKey.isEmpty()){
                synchronized(silhouettes){silhouettes.put(id,artwork);}
            }
            return artwork;
        }catch(RuntimeException | OutOfMemoryError error){
            Log.w(TAG,"Icon mask rejected; preserving original app logo",error);
            return null;
        }finally{
            if(raw!=null && !raw.isRecycled())raw.recycle();
        }
    }

    /** A mask may have a perfectly good alpha outline but still erase all
     * identifying pixels, making every app look like the same purple square.
     * Require visible internal contrast among opaque pixels, ignoring the
     * transparent rounded mask corners. */
    static boolean hasRecognizableDetail(Bitmap bitmap){
        if(bitmap==null||bitmap.isRecycled())return false;
        int[] histogram=new int[16];
        int opaque=0;
        int sample=Math.max(1,bitmap.getWidth()/48);
        for(int y=0;y<bitmap.getHeight();y+=sample){
            for(int x=0;x<bitmap.getWidth();x+=sample){
                int pixel=bitmap.getPixel(x,y);
                if(Color.alpha(pixel)<130)continue;
                int lum=(Color.red(pixel)*299+Color.green(pixel)*587+
                    Color.blue(pixel)*114)/1000;
                histogram[Math.min(15,lum/16)]++;
                opaque++;
            }
        }
        if(opaque<16)return false;
        int largest=0;
        for(int count:histogram)largest=Math.max(largest,count);
        return largest<opaque*0.975f;
    }

    private static float edgeCoverage(int[] pixels,int side){
        int opaque=0,total=0;
        for(int y=0;y<side;y++){
            for(int x=0;x<side;x++){
                if(x>3&&x<side-4&&y>3&&y<side-4)continue;
                if((pixels[y*side+x]>>>24)>100)opaque++;
                total++;
            }
        }
        return total==0?0f:opaque/(float)total;
    }

    /** Two-tone rendering preserves each external app's distinctive artwork.
     * It never turns every opaque adaptive-icon plate into the same solid tile. */
    private static Bitmap makeDuotone(Drawable original,int ink,int side){
        Bitmap source=null;
        try{
            source=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(source);
            Rect old=original.copyBounds();
            try{
                original.setBounds(0,0,side,side);
                original.draw(canvas);
            }finally{original.setBounds(old);}
            int count=side*side;
            int[] pixels=new int[count];
            source.getPixels(pixels,0,side,0,0,side,side);
            int low=255,high=0,opaque=0;
            for(int px:pixels){
                if(Color.alpha(px)<24)continue;
                int gray=(Color.red(px)*299+Color.green(px)*587+
                    Color.blue(px)*114)/1000;
                low=Math.min(low,gray);high=Math.max(high,gray);
                opaque++;
            }
            // A flat image has no recognizable detail: retain its original
            // drawable rather than falsely claiming a generated icon.
            if(opaque<count/50 || high-low<22)return null;
            int dark=mix(ink,0xFF160B28,.72f);
            int bright=mix(ink,0xFFF2E6FF,.28f);
            for(int i=0;i<count;i++){
                int px=pixels[i];
                int gray=(Color.red(px)*299+Color.green(px)*587+
                    Color.blue(px)*114)/1000;
                float t=Math.max(0f,Math.min(1f,(gray-low)/(float)(high-low)));
                // Distinctive midtone differences survive rather than disappearing
                // into the single-alpha mask of an opaque adaptive foreground.
                pixels[i]=(Color.alpha(px)<<24)|
                    (mix(dark,bright,t)&0x00FFFFFF);
            }
            Bitmap out=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
            out.setPixels(pixels,0,side,0,0,side,side);
            return out;
        }catch(RuntimeException | OutOfMemoryError failure){
            Log.w(TAG,"Cannot generate duotone; keeping original",failure);
            return null;
        }finally{
            if(source!=null&&!source.isRecycled())source.recycle();
        }
    }

    private static final class ThemedIcon extends Drawable {
        private final Drawable source;
        private final String pkg,label;
        private final int theme,bg,accent,fg,explicitShape;
        private final boolean light,debug;
        private final ColorFilter artworkFilter;
        private Bitmap preparedArtwork;
        private final Paint bitmapPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private int alpha=255;
        private boolean logged;
        private final Path shapeCache=new Path();
        private final Rect boundsCache=new Rect();
        private int lastShape=-1;
        private final String badgeText;
        private static final Typeface BADGE_FONT=
            Typeface.create("sans-serif-medium",Typeface.BOLD);
        ThemedIcon(Drawable source,String pkg,String label,int theme,
                int bg,int accent,int fg,boolean light,boolean debug,int shape,int artworkStyle){
            this.source=source;this.pkg=pkg;this.label=label;
            this.theme=theme;this.bg=bg;this.accent=accent;this.fg=fg;
            this.explicitShape=shape;
            int artMode=LauncherIconArtwork.mode(artworkStyle,theme);
            this.artworkFilter=LauncherIconArtwork.filter(artMode,accent,fg);
            // Generate a new glyph from a private drawable copy away from the
            // UI thread. Bounded work/cache; fall back to filtered original.
            if(source!=null && artMode==1 && source.getConstantState()!=null){
                final Drawable.ConstantState state=source.getConstantState();
                final String cacheKey=pkg+":"+source.getClass().getName();
                final int ink=light?0xFF22152F:0xFFF4EEFF;
                ARTWORK_WORKER.execute(()->{
                    try{
                        Bitmap result=LauncherThemeIconGenerator.makeMonochrome(state.newDrawable().mutate(),ink,cacheKey);
                        if(result!=null)UI.post(()->{preparedArtwork=result;invalidateSelf();});
                    }catch(RuntimeException ignored){}
                });
            }
            this.light=light;this.debug=debug;
            String name=this.label.isEmpty()?this.pkg:this.label;
            if(name.trim().isEmpty())name="?";
            String[] words=name.trim().split("\\s+");
            String letters=words.length>1?
                words[0].substring(0,words[0].offsetByCodePoints(0,1))+
                words[1].substring(0,words[1].offsetByCodePoints(0,1)):
                name.substring(0,name.offsetByCodePoints(0,Math.min(2,
                    name.codePointCount(0,name.length()))));
            this.badgeText=letters.toUpperCase(Locale.ROOT);
        }
        private void tint(int color,Paint.Style style){
            paint.setColor(color);paint.setAlpha(alpha);paint.setStyle(style);
        }
        @Override public void draw(Canvas canvas){
            Rect bounds=getBounds();if(bounds.isEmpty())return;
            float size=Math.min(bounds.width(),bounds.height()),half=size*0.48f;
            float cx=bounds.exactCenterX(),cy=bounds.exactCenterY();
            int shape=explicitShape>=0?Math.floorMod(explicitShape,5):
                Math.floorMod(theme,5);
            if(!bounds.equals(boundsCache)||shape!=lastShape){
                boundsCache.set(bounds);
                lastShape=shape;
                shapeCache.reset();
                if(shape==1)shapeCache.addCircle(cx,cy,half,Path.Direction.CW);
                else if(shape==2){
                    for(int n=0;n<8;n++){
                        double angle=Math.PI*n/4-Math.PI/8;
                        float x=cx+(float)Math.cos(angle)*half;
                        float y=cy+(float)Math.sin(angle)*half;
                        if(n==0)shapeCache.moveTo(x,y);else shapeCache.lineTo(x,y);
                    }
                    shapeCache.close();
                }else{
                    float radius=shape==4?size*.08f:shape==3?size*.25f:size*.18f;
                    shapeCache.addRoundRect(cx-half,cy-half,cx+half,cy+half,
                        radius,radius,Path.Direction.CW);
                }
            }
            tint(fill(bg,accent,pkg,light),Paint.Style.FILL);
            canvas.drawPath(shapeCache,paint);
            tint(mix(accent,fg,.29f),Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f,size*.027f));
            canvas.drawPath(shapeCache,paint);
            paint.setStyle(Paint.Style.FILL);
            int saved=canvas.save();
            canvas.clipPath(shapeCache);
            if(source!=null){
                // Keep the application's actual icon readable.  The older
                // monochrome conversion could turn adaptive icons into a
                // featureless square and scheduled dozens of bitmap scans on
                // the main thread while the drawer was opening.
                int inset=Math.round(size*.045f);
                Rect previous=source.copyBounds();
                try {
                    Rect destination=new Rect(bounds.left+inset,bounds.top+inset,
                        bounds.right-inset,bounds.bottom-inset);
                    source.setBounds(destination);
                    if(preparedArtwork!=null && !preparedArtwork.isRecycled()){
                        bitmapPaint.setAlpha(alpha);canvas.drawBitmap(preparedArtwork,null,destination,bitmapPaint);
                    }else{
                        source.setColorFilter(artworkFilter);
                        source.draw(canvas);
                    }
                }catch(RuntimeException badIcon){
                    drawMonogram(canvas,cx,cy,size);
                }finally{
                    source.clearColorFilter();
                    source.setBounds(previous);
                }
                // Package/name-specific badge gives a distinct identity even
                // when an OEM supplies a generic icon for multiple packages.
                drawIdentityMarker(canvas,bounds,size);
            }else{
                drawMonogram(canvas,cx,cy,size);
            }
            canvas.restoreToCount(saved);
            if(debug&&!logged){logged=true;Log.i(TAG,
                "THEMED_ICON_DRAW "+pkg+" theme="+theme);}
        }
        private void drawMonogram(Canvas canvas,float cx,float cy,float size){
            String name=label.isEmpty()?pkg:label;
            if(name.isEmpty())name="?";
            String letter=name.substring(0,name.offsetByCodePoints(0,1))
                .toUpperCase(Locale.ROOT);
            tint(fg,Paint.Style.FILL);
            paint.setTypeface(BADGE_FONT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(size*.43f);
            canvas.drawText(letter,cx,cy-(paint.ascent()+paint.descent())/2f,paint);
        }
        private void drawIdentityMarker(Canvas canvas,Rect bounds,float size){
            float x=bounds.right-size*.19f,y=bounds.bottom-size*.16f;
            float radius=size*.15f;
            tint(light?0xFF21142F:0xFFEBE3FF,Paint.Style.FILL);
            canvas.drawRoundRect(x-radius,y-radius,x+radius,y+radius,
                radius*.35f,radius*.35f,paint);
            tint(light?0xFFF0E3FF:0xFF21142F,Paint.Style.FILL);
            paint.setTypeface(BADGE_FONT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(size*.13f);
            canvas.drawText(badgeText,x,y-(paint.ascent()+paint.descent())/2f,paint);
        }
        @Override public void setAlpha(int value){
            alpha=Math.max(0,Math.min(255,value));
            if(source!=null)source.setAlpha(alpha);
            invalidateSelf();
        }
        @Override public void setColorFilter(ColorFilter filter){
            if(source!=null)source.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){
            return source==null?96:Math.max(48,source.getIntrinsicWidth());
        }
        @Override public int getIntrinsicHeight(){
            return source==null?96:Math.max(48,source.getIntrinsicHeight());
        }
    }
}
