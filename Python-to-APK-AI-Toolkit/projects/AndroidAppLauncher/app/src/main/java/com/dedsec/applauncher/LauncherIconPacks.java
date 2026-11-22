package com.dedsec.applauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.io.InputStream;
import java.util.Map;
import java.util.List;

/** Support common third-party icon packs by their standard appfilter.xml mapping.
 * Never copy, modify or redistribute external icon pack resources in the APK.
 */
final class LauncherIconPacks {
    static final class Pack {
        final String label,pkg;
        Pack(String label,String pkg){this.label=label;this.pkg=pkg;}
    }
    static List<Pack> installed(Context context){
        PackageManager pm=context.getPackageManager();
        HashSet<String> visited=new HashSet<>();
        ArrayList<Pack> result=new ArrayList<>();
        for(String category:new String[]{
            "com.novalauncher.THEME","com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme","org.adw.launcher.THEMES",
            "com.teslacoilsw.launcher.THEME","com.fede.launcher.THEME_ICONPACK"
        }){
            Intent intent=new Intent(Intent.ACTION_MAIN);
            intent.addCategory(category);
            for(ResolveInfo info:pm.queryIntentActivities(intent,0)){
                if(info.activityInfo==null)continue;
                String pkg=info.activityInfo.packageName;
                if(!visited.add(pkg))continue;
                CharSequence label=info.loadLabel(pm);
                result.add(new Pack(label==null?pkg:label.toString(),pkg));
            }
        }
        Collections.sort(result,(a,b)->a.label.compareToIgnoreCase(b.label));
        return result;
    }

    private final String pack;
    private final Map<String,String> imageNames=new HashMap<>();
    private final Map<String,Drawable> drawableCache=new HashMap<>();
    private Resources resources;
    LauncherIconPacks(Context context,String packageName){
        pack=packageName==null?"":packageName;
        if(pack.isEmpty())return;
        try{
            PackageManager pm=context.getPackageManager();
            resources=pm.getResourcesForApplication(pack);
            InputStream filter=null;
            try{
                filter=resources.getAssets().open("appfilter.xml");
            }catch(Exception missing){
                try{filter=resources.getAssets().open("appfilter.xml.gz");}catch(Exception ignored){}
                if(filter!=null)filter=new java.util.zip.GZIPInputStream(filter);
            }
            if(filter==null)return;
            try(InputStream input=filter){
                XmlPullParser xml=Xml.newPullParser();
                xml.setInput(input,"UTF-8");
                int event=xml.getEventType();
                int entries=0;
                while(event!=XmlPullParser.END_DOCUMENT && entries<15000){
                    if(event==XmlPullParser.START_TAG && "item".equalsIgnoreCase(xml.getName())){
                        String component=xml.getAttributeValue(null,"component");
                        String drawable=xml.getAttributeValue(null,"drawable");
                        if(component!=null && drawable!=null && component.contains("{")
                            && component.contains("/")){
                            String pkg=component.substring(component.indexOf('{')+1,
                                component.indexOf('/'));
                            if(pkg.matches("[a-zA-Z0-9._]{1,150}") &&
                                drawable.matches("[a-zA-Z0-9_]{1,150}")){
                                imageNames.putIfAbsent(pkg,drawable);
                                entries++;
                            }
                        }
                    }
                    event=xml.next();
                }
            }
        }catch(Exception ignored){
            resources=null;imageNames.clear();
        }
    }

    Drawable get(Context context,String application){
        if(resources==null || application==null)return null;
        if(drawableCache.containsKey(application))return drawableCache.get(application);
        Drawable icon=null;
        String drawable=imageNames.get(application);
        if(drawable!=null){
            try{
                int resource=resources.getIdentifier(drawable,"drawable",pack);
                if(resource!=0)icon=resources.getDrawable(resource,context.getTheme());
            }catch(Exception ignored){}
        }
        drawableCache.put(application,icon);
        return icon;
    }
}
