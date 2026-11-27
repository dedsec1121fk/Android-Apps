package com.dedsec.applauncher;
import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** One persistent launcher language; never silently selects the device language on first run. */
public final class LauncherLanguage {
    private LauncherLanguage(){}
    static boolean chosen(Context c){String l=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("language","");return "en".equals(l)||"el".equals(l);}
    static boolean save(Context c,String l){if(!"en".equals(l)&&!"el".equals(l))return false;return c.getSharedPreferences("ui",Context.MODE_PRIVATE).edit().putString("language",l).commit();}
    public static Context wrap(Context c){if(!chosen(c))return c;String l=c.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("language","");Configuration config=new Configuration(c.getResources().getConfiguration());config.setLocale(new Locale(l));return c.createConfigurationContext(config);}
}
