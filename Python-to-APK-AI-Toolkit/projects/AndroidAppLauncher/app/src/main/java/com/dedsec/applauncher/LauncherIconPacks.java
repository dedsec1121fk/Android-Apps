package com.dedsec.applauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Log;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Loads ORIGINAL installed icon-pack resources; never redistributes their assets.
 * Also supports ordinary external launcher applications, not just DedSec modules.
 */
final class LauncherIconPacks {
    private static final String TAG="DedSecIconPacks";
    private static final int MAX_ENTRIES=30000;
    static final class Pack {
        final String label,pkg;
        Pack(String label,String pkg){this.label=label;this.pkg=pkg;}
    }
    static List<Pack> installed(Context context){
        PackageManager pm=context.getPackageManager();
        HashSet<String> seen=new HashSet<>();
        ArrayList<Pack> packs=new ArrayList<>();
        // Some packs advertise a CATEGORY and others a dedicated ACTION.
        String[] formats={"com.novalauncher.THEME","com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme","org.adw.launcher.THEMES",
            "com.teslacoilsw.launcher.THEME","com.fede.launcher.THEME_ICONPACK",
            "org.adw.ActivityStarter.THEMES","app.lawnchair.icons.THEMED_ICON"};
        for(String format:formats){
            Intent byAction=new Intent(format);
            Intent byCategory=new Intent(Intent.ACTION_MAIN).addCategory(format);
            for(Intent lookup:new Intent[]{byAction,byCategory}){
                try{
                    for(ResolveInfo info:pm.queryIntentActivities(lookup,0)){
                        if(info.activityInfo==null)continue;
                        String name=info.activityInfo.packageName;
                        if(!seen.add(name))continue;
                        CharSequence label=info.loadLabel(pm);
                        packs.add(new Pack(label==null?name:label.toString(),name));
                    }
                }catch(RuntimeException error){
                    Log.w(TAG,"Pack discovery unavailable for one intent",error);
                }
            }
        }
        // Discover visible packs even when their developer did not declare
        // a launcher-theme ACTION. This method is called from a worker thread.
        HashSet<String> inspected=new HashSet<>();
        Intent launcher=new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        try{
            for(ResolveInfo info:pm.queryIntentActivities(launcher,0)){
                if(info.activityInfo==null)continue;
                String name=info.activityInfo.packageName;
                if(name==null || name.equals(context.getPackageName()) ||
                    seen.contains(name) || !inspected.add(name))continue;
                try{
                    Resources resources=pm.getResourcesForApplication(name);
                    boolean hasFilter=resources.getIdentifier("appfilter","xml",name)!=0 ||
                        resources.getIdentifier("appfilter","raw",name)!=0;
                    if(!hasFilter){
                        for(String filename:new String[]{"appfilter.xml","appfilter.xml.gz"}){
                            try(InputStream stream=resources.getAssets().open(filename)){
                                hasFilter=true;
                                break;
                            }catch(java.io.IOException ignored){}
                        }
                    }
                    if(hasFilter){
                        CharSequence label=info.loadLabel(pm);
                        packs.add(new Pack(label==null?name:label.toString(),name));
                        seen.add(name);
                    }
                }catch(Exception unavailable){
                    // Most installed applications are not icon packs.
                }
            }
        }catch(RuntimeException error){
            Log.w(TAG,"Unable to inspect installed launcher apps for icon packs",error);
        }
        Collections.sort(packs,(a,b)->a.label.compareToIgnoreCase(b.label));
        return packs;
    }

    private final String pack;
    private final boolean debuggable;
    private final LruCache<String,Drawable.ConstantState> icons=new LruCache<>(32);
    void trimIcons(){synchronized(icons){icons.evictAll();missing.clear();}}
    private final HashSet<String> missing=new HashSet<>();
    private volatile Map<String,String> byComponent=Collections.emptyMap();
    private volatile Map<String,String> byPackage=Collections.emptyMap();
    private volatile Resources resources;
    private volatile FallbackConfig fallback=FallbackConfig.NONE;

    /** Standard ADW iconback/iconupon/scale fallback for apps without an explicit map. */
    private static final class FallbackConfig {
        static final FallbackConfig NONE=new FallbackConfig(null,null,0.78f);
        String background, overlay;
        float scale;
        FallbackConfig(String back,String top,float factor){
            background=back;overlay=top;scale=factor;
        }
        boolean available(){return background!=null || overlay!=null;}
    }
    private static final class FallbackBuilder {
        String background,overlay;
        float scale=0.78f;
        FallbackConfig freeze(){return new FallbackConfig(background,overlay,scale);}
    }

    LauncherIconPacks(Context context,String packageName,Runnable whenReady){
        pack=packageName==null?"":packageName;
        debuggable=(context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE)!=0;
        if(pack.isEmpty() || LauncherBuiltInIconStyles.style(pack)>0)return;
        Context app=context.getApplicationContext();
        new Thread(()->{
            try{
                Resources external=app.getPackageManager().getResourcesForApplication(pack);
                HashMap<String,String> components=new HashMap<>();
                HashMap<String,String> packages=new HashMap<>();
                boolean parsed=false;
                FallbackBuilder options=new FallbackBuilder();
                // Android icon-pack standard permits res/xml, res/raw and assets.
                int xmlId=external.getIdentifier("appfilter","xml",pack);
                if(xmlId!=0){
                    try(XmlResourceParser xml=external.getXml(xmlId)){
                        read(xml,components,packages,options);
                        parsed=true;
                    }catch(Exception badXml){Log.w(TAG,"Invalid XML icon-pack map",badXml);}
                }
                if(!parsed){
                    int rawId=external.getIdentifier("appfilter","raw",pack);
                    if(rawId!=0){
                        try(InputStream in=external.openRawResource(rawId)){
                            readStream(in,components,packages,options);
                            parsed=true;
                        }catch(Exception badRaw){Log.w(TAG,"Invalid raw icon-pack map",badRaw);}
                    }
                }
                if(!parsed){
                    try(InputStream in=external.getAssets().open("appfilter.xml")){
                        readStream(in,components,packages,options);
                        parsed=true;
                    }catch(java.io.IOException missingXml){
                        try(InputStream in=new GZIPInputStream(
                            external.getAssets().open("appfilter.xml.gz"))){
                            readStream(in,components,packages,options);
                            parsed=true;
                        }catch(Exception ignored){}
                    }
                }
                byComponent=Collections.unmodifiableMap(components);
                byPackage=Collections.unmodifiableMap(packages);
                fallback=options.freeze();
                resources=external; // publish all parsed mappings before icons are requested
                if(debuggable)Log.i(TAG,"PACK_READY "+pack+" mapped="+components.size());
            }catch(Exception unavailable){
                Log.w(TAG,"Selected icon pack is unavailable",unavailable);
            }finally{
                if(whenReady!=null)
                    new Handler(Looper.getMainLooper()).post(whenReady);
            }
        },"dedsec-icon-pack-loader").start();
    }
    private static void readStream(InputStream in,Map<String,String> byComponent,
            Map<String,String> byPackage,FallbackBuilder options) throws Exception{
        XmlPullParser xml=Xml.newPullParser();
        xml.setInput(in,"UTF-8");
        read(xml,byComponent,byPackage,options);
    }
    private static String parseComponent(String value){
        if(value==null || !value.startsWith("ComponentInfo{") || !value.endsWith("}"))
            return null;
        String content=value.substring(14,value.length()-1);
        int slash=content.indexOf('/');
        if(slash<=0 || slash>=content.length()-1)return null;
        String pkg=content.substring(0,slash);
        String cls=content.substring(slash+1);
        if(!pkg.matches("[a-zA-Z0-9._]{1,160}") ||
            !cls.matches("[a-zA-Z0-9._$]{1,220}"))return null;
        if(cls.startsWith("."))cls=pkg+cls;
        return pkg+"/"+cls;
    }
    private static String validDrawable(String value){
        if(value==null || !value.matches("[a-zA-Z0-9_]{1,180}"))return null;
        return value;
    }
    private static void read(XmlPullParser xml,Map<String,String> components,
            Map<String,String> packages,FallbackBuilder options) throws Exception{
        int mappings=0;
        int event=xml.getEventType();
        while(event!=XmlPullParser.END_DOCUMENT && mappings<MAX_ENTRIES){
            if(event==XmlPullParser.START_TAG){
                String tag=xml.getName().toLowerCase(java.util.Locale.ROOT);
                if("item".equals(tag)){
                    String key=parseComponent(xml.getAttributeValue(null,"component"));
                    String drawable=validDrawable(xml.getAttributeValue(null,"drawable"));
                    if(key!=null && drawable!=null){
                        components.putIfAbsent(key,drawable);
                        packages.putIfAbsent(key.substring(0,key.indexOf('/')),drawable);
                        mappings++;
                    }
                }else if("iconback".equals(tag)){
                    String drawable=validDrawable(xml.getAttributeValue(null,"img"));
                    // Many popular packs use img1, img2 ... rather than img.
                    for(int n=1;drawable==null && n<=16;n++)
                        drawable=validDrawable(xml.getAttributeValue(null,"img"+n));
                    if(drawable!=null)options.background=drawable;
                }else if("iconupon".equals(tag)){
                    String drawable=validDrawable(xml.getAttributeValue(null,"img"));
                    if(drawable!=null)options.overlay=drawable;
                }else if("scale".equals(tag)){
                    try{
                        float factor=Float.parseFloat(xml.getAttributeValue(null,"factor"));
                        if(Float.isFinite(factor))
                            options.scale=Math.max(0.45f,Math.min(1.0f,factor));
                    }catch(Exception ignored){}
                }
            }
            event=xml.next();
        }
    }
    static String normalizedComponentForTest(String value){return parseComponent(value);}
    private Drawable packDrawable(Context context,Resources res,String drawable){
        if(drawable==null)return null;
        synchronized(icons){
            Drawable.ConstantState state=icons.get(drawable);
            if(state!=null)return state.newDrawable(res).mutate();
            if(missing.contains(drawable))return null;
        }
        int id=res.getIdentifier(drawable,"drawable",pack);
        if(id==0)id=res.getIdentifier(drawable,"mipmap",pack);
        if(id==0){
            synchronized(icons){if(missing.size()<256)missing.add(drawable);}
            return null;
        }
        try{
            Drawable image=res.getDrawable(id,context.getTheme());
            if(image!=null){
                Drawable.ConstantState state=image.getConstantState();
                if(state!=null){
                    synchronized(icons){icons.put(drawable,state);}
                    return state.newDrawable(res).mutate();
                }
            }
            return image;
        }catch(Exception error){
            Log.w(TAG,"Invalid icon drawable "+drawable,error);
            return null;
        }
    }
    private static final class FallbackDrawable extends Drawable {
        private final Drawable original,background,overlay;
        private final float scale;
        FallbackDrawable(Drawable original,Drawable bg,Drawable overlay,float scale){
            this.original=original;this.background=bg;this.overlay=overlay;this.scale=scale;
        }
        @Override public void draw(Canvas canvas){
            Rect bounds=getBounds();
            if(bounds.isEmpty())return;
            if(background!=null){background.setBounds(bounds);background.draw(canvas);}
            int inset=Math.round(Math.min(bounds.width(),bounds.height())*(1f-scale)*.5f);
            original.setBounds(bounds.left+inset,bounds.top+inset,bounds.right-inset,
                bounds.bottom-inset);
            original.draw(canvas);
            if(overlay!=null){overlay.setBounds(bounds);overlay.draw(canvas);}
        }
        @Override public void setAlpha(int value){
            original.setAlpha(value);
            if(background!=null)background.setAlpha(value);
            if(overlay!=null)overlay.setAlpha(value);
        }
        @Override public void setColorFilter(ColorFilter f){original.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){return original.getIntrinsicWidth();}
        @Override public int getIntrinsicHeight(){return original.getIntrinsicHeight();}
    }
    private Drawable fallback(Context context,Resources res,String packageName,Drawable original){
        FallbackConfig config=fallback;
        if(original==null || !config.available())return null;
        Drawable back=packDrawable(context,res,config.background);
        Drawable top=packDrawable(context,res,config.overlay);
        if(back==null && top==null)return null;
        Drawable.ConstantState originalState=original.getConstantState();
        Drawable safe=originalState==null?original:originalState.newDrawable().mutate();
        if(debuggable)Log.i(TAG,"EXTERNAL_FALLBACK "+packageName+" pack="+pack);
        return new FallbackDrawable(safe,back,top,config.scale);
    }
    Drawable get(Context c,String packageName,String activityClass,Drawable original){
        Resources res=resources;
        if(res==null || packageName==null || packageName.startsWith("embedded:"))
            return null;
        String key=packageName+"/"+(activityClass==null?"":activityClass);
        String drawable=activityClass==null?null:byComponent.get(key);
        if(drawable==null)drawable=byPackage.get(packageName);
        if(drawable==null)return fallback(c,res,packageName,original);
        Drawable found=packDrawable(c,res,drawable);
        if(found==null)return fallback(c,res,packageName,original);
        if(debuggable)Log.i(TAG,"EXTERNAL_MATCH "+packageName+
            " activity="+activityClass+" pack="+pack+" drawable="+drawable);
        return found;
    }
    Drawable get(Context c,String packageName,String activityClass){
        return get(c,packageName,activityClass,null);
    }
    Drawable get(Context c,String packageName){return get(c,packageName,null,null);}
}
