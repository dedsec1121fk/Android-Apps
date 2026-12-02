package com.dedsec.applauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

/** Low-cost, offline and bilingual launcher appearance presets. */
final class LauncherPersonalization {
    static final int NONE=0, DRAWER=1, SEARCH=2, SETTINGS=3,
        NOTIFICATIONS=4, QUICK_SETTINGS=5, LOCK=6,
        FIRST_PAGE=7, NEXT_PAGE=8, PREVIOUS_PAGE=9, INSPECTOR=10, RECENT_APPS=11;
    static final int COUNT=12;
    static final int DEFAULT_ACCENT=LauncherHardwareSkin.LAVENDER;
    private LauncherPersonalization(){}

    private static final String[] THEME_EN={"DedSec Charcoal","Cyberpunk Neon","Midnight Blue","Terminal Green","Crimson Circuit","Rose Quartz","Sunset Amber","Arctic Ice","Ocean Depths","Forest Night","Desert Sand","Retro CRT","Graphite","Sakura","Vaporwave","Solarized Dark","Solarized Light","Copper","Monochrome","Royal Gold","Lavender Mist","Matrix","Mint Frost","Cherry Blossom"};
    private static final String[] THEME_EL={"DedSec Ανθρακί","Cyberpunk Νέον","Μπλε Μεσάνυχτα","Πράσινο Τερματικού","Κόκκινο Κύκλωμα","Ροζ Χαλαζίας","Κεχριμπαρένιο Ηλιοβασίλεμα","Αρκτικός Πάγος","Βάθη Ωκεανού","Νυχτερινό Δάσος","Άμμος Ερήμου","Ρετρό CRT","Γραφίτης","Σακούρα","Vaporwave","Solarized Σκοτεινό","Solarized Φωτεινό","Χαλκός","Μονόχρωμο","Βασιλικό Χρυσό","Λεβάντα","Matrix","Παγωμένη Μέντα","Άνθη Κερασιάς"};
    // Each row: background, foreground, muted text, theme accent.
    private static final int[][] THEME_COLORS={
        {LauncherHardwareSkin.BLACK,0xFFFFFFFF,0xFFD4D4D4,0xFFC99EF1},
        {0xFF170321,0xFFFCEDFF,0xFFD7B1DA,0xFFFF27C3},
        {0xFF08142A,0xFFE7F0FF,0xFF9CAFD1,0xFF408BFF},
        {0xFF06150D,0xFFE5FFED,0xFF9FCFB3,0xFF31D77B},
        {0xFF220B11,0xFFFFECEF,0xFFD8A7B0,0xFFED405C},
        {0xFFFFEDF4,0xFF422437,0xFF775D70,0xFFE16399},
        {0xFF25150C,0xFFFFF1DF,0xFFD8B496,0xFFFF9E3D},
        {0xFFF0F8FF,0xFF20344A,0xFF536D80,0xFF2699CF},
        {0xFF061C2D,0xFFE0F5FF,0xFF9BBFD4,0xFF1AB4E8},
        {0xFF0B1A14,0xFFE7F4EB,0xFFABC4B3,0xFF71BD6F},
        {0xFFFFF1D7,0xFF50371D,0xFF896A4E,0xFFC27C37},
        {0xFF07100B,0xFFE8F9D8,0xFF9EB78D,0xFFACF45C},
        {0xFF202126,0xFFEAEAF0,0xFFADB0C2,0xFF828EAA},
        {0xFFFFEEF5,0xFF543344,0xFF866375,0xFFE994B9},
        {0xFF210E39,0xFFFFE9FF,0xFFCAA8DD,0xFFCE6EFF},
        {0xFF002B36,0xFFEEE8D5,0xFF93A1A1,0xFF2AA198},
        {0xFFFDF6E3,0xFF273E42,0xFF657B83,0xFF268BD2},
        {0xFF20120D,0xFFFFECE1,0xFFD1AF9D,0xFFCF7649},
        {0xFF080808,0xFFF2F2F2,0xFFB7B7B7,0xFFFFFFFF},
        {0xFF1C1709,0xFFFFF9E9,0xFFD8C89D,0xFFEAC65E},
        {0xFFF1EAFF,0xFF3C305B,0xFF74688C,0xFF9564CC},
        {0xFF000E05,0xFFD3FFE0,0xFF86C89A,0xFF00DD55},
        {0xFFE9FFF7,0xFF213F37,0xFF5F8679,0xFF16A787},
        {0xFFFFF0F0,0xFF503036,0xFF92616A,0xFFD6647D}
    };
    static int themeCount(){ return THEME_COLORS.length+3; }
    private static int preset(SharedPreferences p) {
        int i=p.getInt("theme_mode",0);
        return i>=0 && i<themeCount()?i:0;
    }
    private static boolean greek(Context c){
        return "el".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }
    private static boolean systemLight(Context c) {
        return (c.getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES;
    }
    private static int[] colors(Context c,SharedPreferences p){
        int mode=preset(p);
        if(mode>=3)return THEME_COLORS[mode-3];
        boolean light=mode==1 || (mode==2 && systemLight(c));
        return light?new int[]{0xFFFFFFFF,0xFF080808,0xFF444444,DEFAULT_ACCENT}:
            new int[]{LauncherHardwareSkin.BLACK,Color.WHITE,0xFFD4D4D4,DEFAULT_ACCENT};
    }
    static boolean isLight(Context c,SharedPreferences p){
        int fg=colors(c,p)[1];
        int brightness=(Color.red(fg)*299+Color.green(fg)*587+
            Color.blue(fg)*114)/1000;
        return brightness<128;
    }
    static int background(Context c,SharedPreferences p){return colors(c,p)[0];}
    static int foreground(Context c,SharedPreferences p){return colors(c,p)[1];}
    static int muted(Context c,SharedPreferences p){return colors(c,p)[2];}
    static int accent(Context c,SharedPreferences p){
        int index=p.getInt("accent_preset",0);
        if(index==7)return colors(c,p)[3];
        int[] palette={DEFAULT_ACCENT,0xFF2563EB,0xFF0891B2,
            0xFF047857,0xFFBE185D,0xFFB45309};
        if(index>=0 && index<palette.length)return palette[index];
        if(index==6 && Build.VERSION.SDK_INT>=31){
            try{
                int id=c.getResources().getIdentifier("system_accent1_500","color","android");
                if(id!=0)return c.getResources().getColor(id,c.getTheme());
            }catch(Exception ignored){}
        }
        return colors(c,p)[3];
    }
    static String[] themes(Context c){
        String[] result=new String[themeCount()];
        result[0]=c.getString(R.string.theme_dark);
        result[1]=c.getString(R.string.theme_light);
        result[2]=c.getString(R.string.theme_system);
        String[] names=greek(c)?THEME_EL:THEME_EN;
        System.arraycopy(names,0,result,3,names.length);
        return result;
    }
    static String[] accents(Context c){
        return new String[]{
            c.getString(R.string.accent_purple),
            c.getString(R.string.accent_blue),
            c.getString(R.string.accent_cyan),
            c.getString(R.string.accent_green),
            c.getString(R.string.accent_pink),
            c.getString(R.string.accent_amber),
            c.getString(R.string.accent_material_you),
            greek(c)?"Χρώμα επιλεγμένου θέματος":"Selected theme accent"
        };
    }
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
            c.getString(R.string.inspector),
            c.getString(R.string.local_recent_apps)
        };
    }
    static String[] badgeStyles(Context c){
        return new String[]{c.getString(R.string.badge_dot),
            c.getString(R.string.badge_number)};
    }
    static String[] drawerScrollModes(Context c){
        return new String[]{c.getString(R.string.drawer_vertical),
            c.getString(R.string.drawer_horizontal)};
    }
}
