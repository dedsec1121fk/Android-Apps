package com.dedsec.applauncher;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** User-initiated, reversible privacy controls. Never grants other apps permissions. */
public final class GhostModeActivity extends Activity {
    private DevicePolicyManager policy;
    private ComponentName admin;
    private SharedPreferences saved;
    private TextView status;
    private LinearLayout layout;
    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLanguage.wrap(base));
    }
    private boolean greek() { return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("el"); }
    private String t(String en,String el) { return greek()?el:en; }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        policy=(DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
        admin=new ComponentName(this,GhostAdminReceiver.class);
        saved=getSharedPreferences("ghost_policy_snapshot_v1",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20),dp(20),dp(20),dp(24));
        layout.setBackgroundColor(0xFF0A0911);
        scroll.addView(layout);
        label("GHOST-MODE",28);
        label(t("Apply supported privacy policies in one tap. Ghost OFF restores only policies changed by Ghost Mode. Airplane mode and unavailable system controls require your confirmation. Blocking sensors or connectivity may affect calls, safety apps and FK.",
                "Εφάρμοσε τις υποστηριζόμενες πολιτικές απορρήτου με ένα πάτημα. Το OFF επαναφέρει μόνο τις αλλαγές του Ghost Mode. Η λειτουργία πτήσης και οι μη διαθέσιμοι έλεγχοι απαιτούν επιβεβαίωση. Οι αλλαγές ενδέχεται να επηρεάσουν κλήσεις, εφαρμογές ασφαλείας και το FK."),15);
        status=label("",15);
        button(t("Ghost ON","Ghost ΕΝΕΡΓΟ"),()->apply(true));
        button(t("Ghost OFF — restore","Ghost OFF — επαναφορά"),()->apply(false));
        button(t("Device administrator settings","Ρυθμίσεις διαχειριστή συσκευής"),this::requestAdmin);
        label(t("System controls — use where automatic policy is unavailable","Έλεγχοι συστήματος — όπου δεν διατίθεται αυτόματη πολιτική"),16);
        button(t("Airplane mode","Λειτουργία πτήσης"),()->open(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        button(t("Camera / microphone privacy","Απόρρητο κάμερας / μικροφώνου"),()->open("android.settings.PRIVACY_SETTINGS"));
        button(t("Location","Τοποθεσία"),()->open(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        button(t("Wi-Fi","Wi-Fi"),()->open(Settings.ACTION_WIFI_SETTINGS));
        button(t("Bluetooth","Bluetooth"),()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        button(t("App permissions","Δικαιώματα εφαρμογών"),()->open(Settings.ACTION_APPLICATION_SETTINGS));
        LauncherSafeInsets.apply(scroll);
        setContentView(scroll);
        refresh("");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        TextView view=new TextView(this);view.setText(text);view.setTextSize(size);
        view.setTextColor(0xFFE4D9F5);view.setPadding(0,dp(8),0,dp(8));
        layout.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private void button(String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF6442A5));
        b.setOnClickListener(v->action.run());layout.addView(b,new LinearLayout.LayoutParams(-1,-2));
    }
    private void open(String action){
        try{startActivity(new Intent(action));}catch(RuntimeException ex){
            try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(RuntimeException ignored){}
        }
    }
    private boolean owner(){return policy!=null&&policy.isDeviceOwnerApp(getPackageName());}
    private boolean active(){return policy!=null&&policy.isAdminActive(admin);}
    private boolean cameraSupported(){return active()&&(owner()||Build.VERSION.SDK_INT<29);}
    private void requestAdmin(){
        if(active()){
            open(Settings.ACTION_SECURITY_SETTINGS);return;
        }
        Intent intent=new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,admin);
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,t(
            "Only the camera privacy policy is requested. Ordinary admin cannot control the camera on Android 10+ or become Device Owner.",
            "Ζητείται μόνο πολιτική απορρήτου κάμερας. Ο απλός διαχειριστής δεν ελέγχει την κάμερα σε Android 10+ και δεν γίνεται κάτοχος συσκευής."));
        try{startActivity(intent);}catch(RuntimeException ex){open(Settings.ACTION_SECURITY_SETTINGS);}
    }
    private boolean locationEnabled(){
        LocationManager lm=(LocationManager)getSystemService(LOCATION_SERVICE);
        return Build.VERSION.SDK_INT>=28&&lm!=null?lm.isLocationEnabled():
            Settings.Secure.getInt(getContentResolver(),Settings.Secure.LOCATION_MODE,0)!=0;
    }
    // Snapshot synchronously before each policy write so process death never loses the prior value.
    private void snapshot(String key,boolean previous){
        if(!saved.contains(key)&&!saved.edit().putBoolean(key,previous).commit())
            throw new IllegalStateException("Cannot save privacy snapshot");
    }
    private void clear(String key){saved.edit().remove(key).commit();}
    private String applyCamera(boolean on){
        if(!cameraSupported())return t("Camera: system control required","Κάμερα: απαιτείται ρύθμιση συστήματος");
        if(!on&&!saved.contains("camera"))return t("Camera: unchanged","Κάμερα: χωρίς αλλαγή");
        try{
            if(on)snapshot("camera",policy.getCameraDisabled(admin));
            boolean desired=on||saved.getBoolean("camera",false);
            policy.setCameraDisabled(admin,desired);
            if(policy.getCameraDisabled(admin)!=desired)throw new IllegalStateException();
            if(!on)clear("camera");
            return t("Camera policy applied","Εφαρμόστηκε πολιτική κάμερας");
        }catch(RuntimeException ex){return t("Camera: policy failed; check settings","Κάμερα: αποτυχία πολιτικής· έλεγξε ρυθμίσεις");}
    }
    private String applyMic(boolean on){
        if(!owner())return t("Microphone: system control required","Μικρόφωνο: απαιτείται ρύθμιση συστήματος");
        if(!on&&!saved.contains("mic"))return t("Microphone: unchanged","Μικρόφωνο: χωρίς αλλαγή");
        try{
            String restriction=UserManager.DISALLOW_UNMUTE_MICROPHONE;
            if(on)snapshot("mic",policy.getUserRestrictions(admin).getBoolean(restriction));
            boolean desired=on||saved.getBoolean("mic",false);
            if(desired)policy.addUserRestriction(admin,restriction);
            else policy.clearUserRestriction(admin,restriction);
            if(policy.getUserRestrictions(admin).getBoolean(restriction)!=desired)throw new IllegalStateException();
            if(!on)clear("mic");
            return t("Microphone policy applied","Εφαρμόστηκε πολιτική μικροφώνου");
        }catch(RuntimeException ex){return t("Microphone: policy failed; check settings","Μικρόφωνο: αποτυχία πολιτικής· έλεγξε ρυθμίσεις");}
    }
    private String applyLocation(boolean on){
        if(!owner()||Build.VERSION.SDK_INT<30)return t("Location: system control required","Τοποθεσία: απαιτείται ρύθμιση συστήματος");
        if(!on&&!saved.contains("location"))return t("Location: unchanged","Τοποθεσία: χωρίς αλλαγή");
        try{
            if(on)snapshot("location",locationEnabled());
            boolean desired=!on&&saved.getBoolean("location",false);
            policy.setLocationEnabled(admin,desired);
            if(locationEnabled()!=desired)throw new IllegalStateException();
            if(!on)clear("location");
            return t("Location setting applied","Εφαρμόστηκε ρύθμιση τοποθεσίας");
        }catch(RuntimeException ex){return t("Location: policy failed or pending; check settings","Τοποθεσία: αποτυχία ή εκκρεμότητα· έλεγξε ρυθμίσεις");}
    }
    private void apply(boolean on){
        String result=applyCamera(on)+"\n"+applyMic(on)+"\n"+applyLocation(on);
        refresh(result);
        Toast.makeText(this,t("Review remaining system controls below","Έλεγξε τους υπόλοιπους ελέγχους παρακάτω"),Toast.LENGTH_LONG).show();
    }
    private void refresh(String result){
        if(status==null)return;
        boolean airplane=Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)!=0;
        String camera=t("not verified","μη επαληθευμένη");
        try{if(policy!=null)camera=policy.getCameraDisabled(null)?t("blocked by admin","αποκλεισμένη από διαχειριστή"):t("no admin block","χωρίς αποκλεισμό διαχειριστή");}catch(RuntimeException ignored){}
        String mic=t("check system privacy","έλεγξε το απόρρητο συστήματος");
        try{if(owner()&&policy.getUserRestrictions(admin).getBoolean(UserManager.DISALLOW_UNMUTE_MICROPHONE))mic=t("mute policy active","ενεργή πολιτική σίγασης");}catch(RuntimeException ignored){}
        status.setText(t("Device management: ","Διαχείριση συσκευής: ")+(owner()?"Device Owner":active()?t("Device Admin","Διαχειριστής"):t("not enabled","ανενεργή"))
            +"\n"+t("Airplane mode: ","Λειτουργία πτήσης: ")+(airplane?"ON":"OFF")
            +"\n"+t("Location: ","Τοποθεσία: ")+(locationEnabled()?"ON":"OFF")
            +"\n"+t("Camera: ","Κάμερα: ")+camera+"\n"+t("Microphone: ","Μικρόφωνο: ")+mic
            +"\n"+t("Saved policy changes: ","Αποθηκευμένες αλλαγές πολιτικής: ")+saved.getAll().size()
            +(result.isEmpty()?"":"\n\n"+result));
    }
    @Override protected void onResume(){super.onResume();if(saved!=null)refresh("");}
}
