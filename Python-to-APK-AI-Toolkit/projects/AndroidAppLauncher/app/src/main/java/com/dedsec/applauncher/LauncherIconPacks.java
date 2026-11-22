package com.dedsec.applauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;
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
        Collections.sort(packs,(a,b)->a.label.compareToIgnoreCase(b.label));
        return packs;
    }

    private final String pack;
    private final boolean debuggable;
    private final LruCache<String,Drawable.ConstantState> icons=new LruCache<>(96);
    private final HashSet<String> missing=new HashSet<>();
    private volatile Map<String,String> byComponent=Collections.emptyMap();
    private volatile Map<String,String> byPackage=Collections.emptyMap();
    private volatile Resources resources;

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
                // Android icon-pack standard permits res/xml, res/raw and assets.
                int xmlId=external.getIdentifier("appfilter","xml",pack);
                if(xmlId!=0){
                    try(XmlResourceParser xml=external.getXml(xmlId)){
                        read(xml,components,packages);
                        parsed=true;
                    }catch(Exception badXml){Log.w(TAG,"Invalid XML icon-pack map",badXml);}
                }
                if(!parsed){
                    int rawId=external.getIdentifier("appfilter","raw",pack);
                    if(rawId!=0){
                        try(InputStream in=external.openRawResource(rawId)){
                            readStream(in,components,packages);
                            parsed=true;
                        }catch(Exception badRaw){Log.w(TAG,"Invalid raw icon-pack map",badRaw);}
                    }
                }
                if(!parsed){
                    try(InputStream in=external.getAssets().open("appfilter.xml")){
                        readStream(in,components,packages);
                        parsed=true;
                    }catch(java.io.IOException missingXml){
                        try(InputStream in=new GZIPInputStream(
                            external.getAssets().open("appfilter.xml.gz"))){
                            readStream(in,components,packages);
                            parsed=true;
                        }catch(Exception ignored){}
                    }
                }
                byComponent=Collections.unmodifiableMap(components);
                byPackage=Collections.unmodifiableMap(packages);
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
            Map<String,String> byPackage) throws Exception{
        XmlPullParser xml=Xml.newPullParser();
        xml.setInput(in,"UTF-8");
        read(xml,byComponent,byPackage);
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
    private static void read(XmlPullParser xml,Map<String,String> components,
            Map<String,String> packages) throws Exception{
        int mappings=0;
        int event=xml.getEventType();
        while(event!=XmlPullParser.END_DOCUMENT && mappings<MAX_ENTRIES){
            if(event==XmlPullParser.START_TAG && "item".equalsIgnoreCase(xml.getName())){
                String key=parseComponent(xml.getAttributeValue(null,"component"));
                String drawable=xml.getAttributeValue(null,"drawable");
                if(key!=null && drawable!=null && drawable.matches("[a-zA-Z0-9_]{1,180}")){
                    components.putIfAbsent(key,drawable);
                    packages.putIfAbsent(key.substring(0,key.indexOf('/')),drawable);
                    mappings++;
                }
            }
            event=xml.next();
        }
    }
    static String normalizedComponentForTest(String value){return parseComponent(value);}
    Drawable get(Context c,String packageName,String activityClass){
        Resources res=resources;
        if(res==null || packageName==null || packageName.startsWith("embedded:"))
            return null;
        String key=packageName+"/"+(activityClass==null?"":activityClass);
        String drawable=activityClass==null?null:byComponent.get(key);
        if(drawable==null)drawable=byPackage.get(packageName);
        if(drawable==null)return null;
        String cacheKey=drawable;
        synchronized(icons){
            Drawable.ConstantState cached=icons.get(cacheKey);
            if(cached!=null)return cached.newDrawable(res).mutate();
            if(missing.contains(cacheKey))return null;
        }
        int id=res.getIdentifier(drawable,"drawable",pack);
        if(id==0)id=res.getIdentifier(drawable,"mipmap",pack);
        if(id==0){
            synchronized(icons){if(missing.size()<256)missing.add(cacheKey);}
            return null;
        }
        try{
            Drawable found=res.getDrawable(id,c.getTheme());
            if(found==null)return null;
            Drawable.ConstantState state=found.getConstantState();
            if(state!=null){
                synchronized(icons){icons.put(cacheKey,state);}
                found=state.newDrawable(res).mutate();
            }
            if(debuggable)Log.i(TAG,"EXTERNAL_MATCH "+packageName+
                " activity="+activityClass+" pack="+pack+" drawable="+drawable);
            return found;
        }catch(Exception error){
            Log.w(TAG,"Failed to load mapped icon "+drawable,error);
            return null;
        }
    }
    Drawable get(Context c,String packageName){return get(c,packageName,null);}
}
