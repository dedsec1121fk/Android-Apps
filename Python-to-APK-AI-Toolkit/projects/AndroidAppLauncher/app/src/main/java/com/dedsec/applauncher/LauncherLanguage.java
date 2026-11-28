package com.dedsec.applauncher;
import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** One persistent launcher language; never silently selects the device language on first run. */
public final class LauncherLanguage {
    private LauncherLanguage(){}
    static boolean chosen(Context c){String l=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("language","");return "en".equals(l)||"el".equals(l);}
    static boolean save(Context c,String l){if(!"en".equals(l)&&!"el".equals(l))return false;return c.getSharedPreferences("ui",Context.MODE_PRIVATE).edit().putString("language",l).commit();}
    public static String current(Context c){
        android.os.Bundle b=c.getContentResolver().call(android.net.Uri.parse("content://"+c.getPackageName()+".language"),"language",null,null);
        String l=b==null?"":b.getString("language","");return "el".equals(l)?"el":"en".equals(l)?"en":"";
    }
    public static Context wrap(Context c){String l=current(c);if(l.isEmpty())return c;Configuration config=new Configuration(c.getResources().getConfiguration());config.setLocale(new Locale(l));return c.createConfigurationContext(config);}
}
