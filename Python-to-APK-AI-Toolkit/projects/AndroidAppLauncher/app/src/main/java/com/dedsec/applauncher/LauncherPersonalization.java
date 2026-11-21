package com.dedsec.applauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import java.util.Arrays;

/** Source-independent launcher appearance and explicit gesture choices. */
final class LauncherPersonalization {
    static final int NONE=0, DRAWER=1, SEARCH=2, SETTINGS=3,
        NOTIFICATIONS=4, QUICK_SETTINGS=5, LOCK=6,
        FIRST_PAGE=7, NEXT_PAGE=8, PREVIOUS_PAGE=9, INSPECTOR=10;
    static final int COUNT=11;
    static final int DEFAULT_ACCENT=0xFF8B5CF6;
    private LauncherPersonalization(){}

    static String[] gestureActions(Context c){
        return new String[]{
            c.getString(R.string.gesture_none),
            c.getString(R.string.open_drawer),
            c.getString(R.string.search),
            c.getString(R.string.launcher_settings),
            c.getString(R.string.gesture_notifications),
            c.getString(R.string.gesture_quick_settings),
            c.getString(R.string.gesture_lock_screen),
            c.getString(R.string.gesture_first_page),
            c.getString(R.string.gesture_next_page),
            c.getString(R.string.gesture_previous_page),
            c.getString(R.string.inspector)
        };
    }
    static boolean isLight(Context c,SharedPreferences p){
        int mode=p.getInt("theme_mode",0);
        if(mode==1)return true;
        if(mode==2){
            int current=c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
            return current!=Configuration.UI_MODE_NIGHT_YES;
        }
        return false;
    }
    static int accent(Context c,SharedPreferences p){
        int index=p.getInt("accent_preset",0);
        int[] palette={
            DEFAULT_ACCENT,0xFF2563EB,0xFF0891B2,0xFF047857,
            0xFFBE185D,0xFFB45309
        };
        if(index>=0 && index<palette.length)return palette[index];
        if(index==6 && Build.VERSION.SDK_INT>=31){
            try{
                int id=c.getResources().getIdentifier("system_accent1_500","color","android");
                if(id!=0)return c.getResources().getColor(id,c.getTheme());
            }catch(Exception ignored){}
        }
        return DEFAULT_ACCENT;
    }
    static String[] accents(Context c){
        return new String[]{
            c.getString(R.string.accent_purple),
            c.getString(R.string.accent_blue),
            c.getString(R.string.accent_cyan),
            c.getString(R.string.accent_green),
            c.getString(R.string.accent_pink),
            c.getString(R.string.accent_amber),
            c.getString(R.string.accent_material_you)
        };
    }
    static String[] themes(Context c){
        return new String[]{
            c.getString(R.string.theme_dark),
            c.getString(R.string.theme_light),
            c.getString(R.string.theme_system)
        };
    }
    static String[] badgeStyles(Context c){
        return new String[]{
            c.getString(R.string.badge_dot),
            c.getString(R.string.badge_number)
        };
    }
    static String[] drawerScrollModes(Context c){
        return new String[]{
            c.getString(R.string.drawer_vertical),
            c.getString(R.string.drawer_horizontal)
        };
    }
}
