package com.dedsec.applauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.Arrays;

/**
 * Device-information utility shipped as a first-party Launcher module.
 * Android API 26+, no sensitive identifiers, permissions, telemetry or polling.
 * Refresh only after a user presses the button or opens this screen.
 */
public final class PhoneSpecsActivity extends Activity {
    private static final int BG=0xFF100D1C, INK=0xFFEDE7FA, MUTED=0xFFBBAADB;
    private LinearLayout details;
    private String lastReport="";
    private boolean greek;
    private int refreshGeneration;

    @Override protected void attachBaseContext(Context base){
        String language=base.getSharedPreferences("ui",MODE_PRIVATE)
            .getString("language","");
        if(!"el".equals(language)&&!"en".equals(language)){
            super.attachBaseContext(base);
            return;
        }
        Configuration c=new Configuration(base.getResources().getConfiguration());
        c.setLocale(new Locale(language));
        super.attachBaseContext(base.createConfigurationContext(c));
    }
    @Override public void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        ScrollView scroller=new ScrollView(this);
        scroller.setFillViewport(true);
        scroller.setBackgroundColor(BG);
        LinearLayout root=new LinearLayout(this);
        root.setPadding(dp(18),dp(20),dp(18),dp(26));
        root.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(root);
        TextView title=text(getString(R.string.phone_specs_title),23,true);
        root.addView(title);
        TextView note=text(getString(R.string.phone_specs_privacy),13,false);
        note.setTextColor(MUTED);
        root.addView(note);
        LinearLayout buttons=new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button refresh=button(R.string.phone_specs_refresh);
        refresh.setOnClickListener(v->refresh());
        buttons.addView(refresh,new LinearLayout.LayoutParams(0,dp(50),1));
        Button copy=button(R.string.phone_specs_copy);
        copy.setOnClickListener(v->{
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null)clipboard.setPrimaryClip(
                ClipData.newPlainText("DedSec Phone Specs",lastReport));
            Toast.makeText(this,R.string.phone_specs_copied,Toast.LENGTH_SHORT).show();
        });
        buttons.addView(copy,new LinearLayout.LayoutParams(0,dp(50),1));
        Button share=button(R.string.phone_specs_share);
        share.setOnClickListener(v->{
            Intent intent=new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT,lastReport);
            startActivity(Intent.createChooser(intent,getString(R.string.phone_specs_share)));
        });
        buttons.addView(share,new LinearLayout.LayoutParams(0,dp(50),1));
        root.addView(buttons);
        details=new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        root.addView(details);
        setContentView(scroller);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView text(String text,int sp,boolean bold){
        TextView view=new TextView(this);
        view.setText(text);view.setTextColor(INK);view.setTextSize(sp);
        if(bold)view.setTypeface(android.graphics.Typeface.DEFAULT,1);
        view.setPadding(0,dp(8),0,dp(8));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private Button button(int title){
        Button b=new Button(this);
        b.setText(title);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF7340B8));
        return b;
    }
    private static String capacity(long bytes){
        if(bytes<0)return "—";
        double gb=bytes/(1024.0*1024*1024);
        return String.format(Locale.ROOT,"%.2f GiB",gb);
    }
    private static String textOrUnknown(String item){
        return item==null||item.trim().isEmpty()?"—":item;
    }
    private String yesNo(boolean yes){
        return getString(yes?R.string.phone_specs_yes:R.string.phone_specs_no);
    }
    private String capability(PackageManager pm,String feature){
        return yesNo(pm.hasSystemFeature(feature));
    }
    private String label(int id){return getString(id);}
    private void section(String title){
        TextView head=text(title,18,true);
        head.setTextColor(0xFFCCAAFF);
        head.setPadding(0,dp(19),0,dp(4));
        details.addView(head);
        lastReport+="\n"+title+"\n";
    }
    private void row(String key,String value){
        value=textOrUnknown(value);
        TextView v=text(key+"  "+value,14,false);
        v.setTextIsSelectable(true);
        details.addView(v);
        lastReport+=key+": "+value+"\n";
    }
    @Override protected void onResume(){
        super.onResume();
        if(details!=null)refresh();
    }
    private void refresh(){
        final int generation=++refreshGeneration;
        lastReport="DedSec Phone Specs\n";
        details.removeAllViews();
        ActivityManager activity=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        if(activity!=null)activity.getMemoryInfo(info);
        PackageManager pm=getPackageManager();

        section(label(R.string.phone_specs_device));
        row(label(R.string.phone_specs_brand),textOrUnknown(Build.BRAND));
        row(label(R.string.phone_specs_manufacturer),textOrUnknown(Build.MANUFACTURER));
        row(label(R.string.phone_specs_model),textOrUnknown(Build.MODEL));
        row(label(R.string.phone_specs_board),textOrUnknown(Build.BOARD));
        row(label(R.string.phone_specs_hardware),textOrUnknown(Build.HARDWARE));
        section(label(R.string.phone_specs_android));
        row(label(R.string.phone_specs_android_version),Build.VERSION.RELEASE);
        row(label(R.string.phone_specs_api),String.valueOf(Build.VERSION.SDK_INT));
        row(label(R.string.phone_specs_security_patch),Build.VERSION.SECURITY_PATCH);
        row(greek?"Κατάσταση root":"Root status",com.dedsec.fileexplorer.RootEntry.rootStatus(greek));
        String uiLabel=greek?"Περιβάλλον συστήματος":"System UI";
        String initialUi=SystemUiIdentity.current();
        row(uiLabel,initialUi);
        final TextView uiRow=(TextView)details.getChildAt(details.getChildCount()-1);
        new Thread(()->{
            String detected=SystemUiIdentity.measure();
            runOnUiThread(()->{
                if(isDestroyed()||generation!=refreshGeneration)return;
                uiRow.setText(uiLabel+"  "+detected);
                lastReport=lastReport.replace(uiLabel+": "+initialUi+"\n",uiLabel+": "+detected+"\n");
            });
        },"phone-specs-ui").start();
        row(label(R.string.phone_specs_arch),TextUtils.join(", ",Build.SUPPORTED_ABIS));
        row(label(R.string.phone_specs_cpu_cores),
            String.valueOf(Runtime.getRuntime().availableProcessors()));

        row(greek?"Προϊόν":"Product",Build.PRODUCT);
        row(greek?"Συσκευή":"Device",Build.DEVICE);
        row("SoC",Build.VERSION.SDK_INT>=31?Build.SOC_MODEL:Build.HARDWARE);
        row(greek?"Κατασκευαστής SoC":"SoC manufacturer",Build.VERSION.SDK_INT>=31?Build.SOC_MANUFACTURER:"—");
        row(greek?"Έκδοση πυρήνα":"Kernel version",System.getProperty("os.version","—"));
        long minutes=android.os.SystemClock.elapsedRealtime()/60000L;
        row(greek?"Χρόνος λειτουργίας":"Uptime",String.format(Locale.ROOT,"%dd %02dh %02dm",minutes/1440,(minutes/60)%24,minutes%60));
        section(label(R.string.phone_specs_memory));
        if(activity!=null){
            row(label(R.string.phone_specs_total_ram),capacity(info.totalMem));
            row(label(R.string.phone_specs_available_ram),capacity(info.availMem));
            row(greek?"RAM σε χρήση":"RAM used",capacity(info.totalMem-info.availMem));
            row(greek?"Όριο χαμηλής μνήμης":"Low memory threshold",capacity(info.threshold));
            row(label(R.string.phone_specs_low_ram),yesNo(activity.isLowRamDevice()));
            row(label(R.string.phone_specs_heap_limit),
                activity.getMemoryClass()+" MiB");
        }else{
            row(label(R.string.phone_specs_total_ram),"—");
        }
        try{
            StatFs store=new StatFs(Environment.getDataDirectory().getAbsolutePath());
            section(label(R.string.phone_specs_storage));
            row(label(R.string.phone_specs_total_storage),capacity(store.getTotalBytes()));
            row(label(R.string.phone_specs_free_storage),capacity(store.getAvailableBytes()));
        }catch(Exception error){
            section(label(R.string.phone_specs_storage));
            row(label(R.string.phone_specs_free_storage),"—");
        }

        section(label(R.string.phone_specs_screen));
        DisplayMetrics display=new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(display);
        row(label(R.string.phone_specs_resolution),
            display.widthPixels+" × "+display.heightPixels);
        row(label(R.string.phone_specs_density),
            String.format(Locale.ROOT,"%.2f × / %d dpi",display.density,
                display.densityDpi));

        row(greek?"Ρυθμός ανανέωσης":"Refresh rate",String.format(Locale.ROOT,"%.1f Hz",getWindowManager().getDefaultDisplay().getRefreshRate()));
        section(label(R.string.phone_specs_battery));
        Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(battery!=null){
            int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
            int scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
            row(label(R.string.phone_specs_charge),scale>0&&level>=0?
                Math.round(level*100f/scale)+"%":"—");
            int voltage=battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1);
            row(greek?"Τάση":"Voltage",voltage>0?String.format(Locale.ROOT,"%.3f V",voltage/1000.0):"—");
            row(greek?"Τεχνολογία":"Technology",battery.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY));
            int temperature=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);
            row(label(R.string.phone_specs_temperature),temperature>=0?
                String.format(Locale.ROOT,"%.1f °C",temperature/10.0):"—");
            int status=battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
            row(label(R.string.phone_specs_charging),yesNo(status==
                BatteryManager.BATTERY_STATUS_CHARGING||
                status==BatteryManager.BATTERY_STATUS_FULL));
        }else row(label(R.string.phone_specs_charge),"—");

        section(label(R.string.phone_specs_capabilities));
        row(label(R.string.phone_specs_wifi),
            capability(pm,PackageManager.FEATURE_WIFI));
        row(label(R.string.phone_specs_bluetooth),
            capability(pm,PackageManager.FEATURE_BLUETOOTH));
        row(label(R.string.phone_specs_nfc),
            capability(pm,PackageManager.FEATURE_NFC));
        row(label(R.string.phone_specs_camera),
            capability(pm,PackageManager.FEATURE_CAMERA_ANY));
        row(label(R.string.phone_specs_microphone),
            capability(pm,PackageManager.FEATURE_MICROPHONE));
        row(label(R.string.phone_specs_gps),
            capability(pm,PackageManager.FEATURE_LOCATION_GPS));
        row(label(R.string.phone_specs_fingerprint),
            capability(pm,PackageManager.FEATURE_FINGERPRINT));

        SensorManager sensors=(SensorManager)getSystemService(SENSOR_SERVICE);
        if(sensors!=null){
            row(label(R.string.phone_specs_sensors),
                String.valueOf(sensors.getSensorList(Sensor.TYPE_ALL).size()));
        }
        TextView disclaimer=text(getString(R.string.phone_specs_note),12,false);
        disclaimer.setTextColor(MUTED);
        details.addView(disclaimer);
    }
}
