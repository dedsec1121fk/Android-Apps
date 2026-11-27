package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.provider.Settings;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** A transparent privacy-controls guide, not a privileged hardware kill switch. */
public final class GhostModeActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private static final int BG=0xFF0A0911, PURPLE=0xFF8B5CF6;
    private int phase=0;
    private boolean enabling=true;
    private boolean waitingForAccessibility=false;
    private boolean quickSettingsOffered=false;
    private boolean returningFromSettings=false;
    private TextView status;
    private boolean greek(){
        String chosen=getSharedPreferences("ui",MODE_PRIVATE).getString("language","");
        if("el".equals(chosen))return true;
        if("en".equals(chosen))return false;
        return java.util.Locale.getDefault().getLanguage().equals("el");
    }
    private String t(String en,String el){return greek()?el:en;}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(28,36,28,36);
        layout.setBackgroundColor(BG);
        TextView name=new TextView(this);
        name.setText("GHOST-MODE");
        name.setTextSize(29);
        name.setGravity(Gravity.CENTER);
        name.setTextColor(Color.WHITE);
        layout.addView(name,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView info=new TextView(this);
        info.setText(t(
            "Android requires your confirmation for airplane mode, camera, microphone and location. This app does not secretly change system settings.",
            "Το Android απαιτεί δική σου επιβεβαίωση για λειτουργία πτήσης, κάμερα, μικρόφωνο και τοποθεσία. Η εφαρμογή δεν αλλάζει κρυφά τις ρυθμίσεις."));
        info.setTextSize(15);
        info.setTextColor(0xFFDDCCEE);
        info.setGravity(Gravity.CENTER);
        layout.addView(info,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        status=new TextView(this);
        status.setTextColor(0xFFDCCBFF);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(8,12,8,12);
        layout.addView(status,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        updateVerifiedState();
        Button on=new Button(this);
        on.setText("ON");
        on.setTextColor(Color.WHITE);
        on.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        on.setOnClickListener(v->begin(true));
        layout.addView(on,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        Button off=new Button(this);
        off.setText("OFF");
        off.setTextColor(Color.WHITE);
        off.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF48315E));
        off.setOnClickListener(v->begin(false));
        layout.addView(off,new LinearLayout.LayoutParams(-1,LinearLayout.LayoutParams.WRAP_CONTENT));
        scroll.addView(layout);
        LauncherSafeInsets.apply(scroll);
        setContentView(scroll);
    }
    private void begin(boolean turnOn){
        enabling=turnOn;
        phase=0;
        quickSettingsOffered=false;
        if(!GhostAssistService.isConnected()){
            new AlertDialog.Builder(this)
                .setTitle(R.string.ghost_accessibility_label)
                .setMessage(t(
                    "Accessibility is optional. Android may show 'App was denied "
                    +"access' for locally installed APKs. If you trust DedSec "
                    +"Launcher and want Ghost-Mode's assistive controls, first "
                    +"open DedSec Launcher App info > ⋮ > Allow restricted "
                    +"settings (if available), then return to Accessibility "
                    +"and enable Ghost-Mode yourself. This access can observe "
                    +"the screen and act on other apps. Android cannot be bypassed.",
                    "Η Προσβασιμότητα είναι προαιρετική. Σε APK εκτός καταστήματος "
                    +"το Android μπορεί να εμφανίσει «App was denied access». "
                    +"Μόνο αν εμπιστεύεσαι τον DedSec Launcher και χρειάζεσαι "
                    +"τη λειτουργία: Πληροφορίες εφαρμογής DedSec Launcher > "
                    +"⋮ > «Να επιτρέπονται περιορισμένες ρυθμίσεις» (αν υπάρχει). "
                    +"Έπειτα ενεργοποίησε εσύ το Ghost-Mode στην Προσβασιμότητα. "
                    +"Η πρόσβαση μπορεί να παρατηρεί την οθόνη και να χειρίζεται "
                    +"άλλες εφαρμογές. Δεν γίνεται παράκαμψη των ελέγχων Android."))
                .setPositiveButton(t("Open Launcher app info",
                    "Πληροφορίες Launcher"),(dialog,which)->{
                    waitingForAccessibility=true;
                    try{
                        Intent info=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:"+getPackageName()));
                        startActivity(info);
                    }catch(Exception error){
                        Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
                        waitingForAccessibility=false;
                    }
                })
                .setNeutralButton(t("Open Accessibility",
                    "Άνοιγμα Προσβασιμότητας"),(dialog,which)->{
                    waitingForAccessibility=true;
                    try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                    catch(Exception error){
                        Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
                        waitingForAccessibility=false;
                    }
                })
                .setNegativeButton(t("Continue manually","Χειροκίνητη συνέχεια"),(dialog,which)->{
                    waitingForAccessibility=false;
                    next();
                })
                .show();
            return;
        }
        next();
    }
    private void next(){
        if(!quickSettingsOffered && GhostAssistService.isConnected()){
            quickSettingsOffered=true;
            // Quick Settings is displayed by the explicitly enabled service.
            // System camera/microphone, airplane and location switches remain
            // controlled by Android and the user, not by the Accessibility API.
            if(GhostAssistService.showQuickSettings()){
                // A notification shade does not reliably pause/resume an
                // Activity on every Android release. Prepare the next manual
                // step even if onResume is never called after it closes.
                android.view.View root=findViewById(android.R.id.content);
                if(root!=null)root.post(this::next);
                return;
            }
        }
        String[] titles=greek()?
            new String[]{"Λειτουργία πτήσης","Απόρρητο κάμερας και μικροφώνου","Τοποθεσία"}:
            new String[]{"Airplane mode","Camera and microphone privacy","Location"};
        if(phase>=titles.length){
            new AlertDialog.Builder(this).setTitle("Ghost-Mode")
                .setMessage(t(
                    "Review the system switches yourself. Ghost-Mode cannot verify or force all device-wide states. No privacy mode has been silently enabled.",
                    "Έλεγξε εσύ τους διακόπτες του Android. Το Ghost-Mode δεν μπορεί να επαληθεύσει ή να επιβάλει όλες τις ρυθμίσεις της συσκευής. Καμία αλλαγή δεν έγινε σιωπηλά."))
                .setPositiveButton(android.R.string.ok,null).show();
            return;
        }
        final int step=phase++;
        String[] action= enabling?
            (greek()?
                new String[]{"Ενεργοποίησε τη λειτουργία πτήσης","Απενεργοποίησε την πρόσβαση κάμερας και μικροφώνου","Απενεργοποίησε την τοποθεσία"}:
                new String[]{"Enable airplane mode","Block camera and microphone access","Turn off location access"}):
            (greek()?
                new String[]{"Επαναρύθμισε τη λειτουργία πτήσης","Επανέφερε την πρόσβαση κάμερας και μικροφώνου","Επανέφερε την πρόσβαση τοποθεσίας"}:
                new String[]{"Restore airplane mode to your preference","Restore camera and microphone access","Restore location access"});
        new AlertDialog.Builder(this).setTitle(titles[step])
            .setMessage(action[step]+t(" in Android Settings, then return here to continue."," στις ρυθμίσεις Android και επέστρεψε εδώ για συνέχεια."))
            .setPositiveButton(t("Open settings","Άνοιγμα ρυθμίσεων"),(d,w)->{
                String intent=step==0?Settings.ACTION_AIRPLANE_MODE_SETTINGS:
                    step==1?"android.settings.PRIVACY_SETTINGS":Settings.ACTION_LOCATION_SOURCE_SETTINGS;
                returningFromSettings=true;
                try{startActivity(new Intent(intent));}
                catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
            })
            .setNeutralButton(t("Next","Επόμενο"),(d,w)->next())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void updateVerifiedState(){
        if(status==null)return;
        boolean airplane=false,location=false;
        try{airplane=Settings.Global.getInt(getContentResolver(),
            Settings.Global.AIRPLANE_MODE_ON,0)!=0;}catch(Exception ignored){}
        try{
            android.location.LocationManager manager=
                (android.location.LocationManager)getSystemService(LOCATION_SERVICE);
            location=manager!=null && (android.os.Build.VERSION.SDK_INT>=28?
                manager.isLocationEnabled():
                Settings.Secure.getInt(getContentResolver(),Settings.Secure.LOCATION_MODE,0)!=0);
        }catch(Exception ignored){}
        status.setText(getString(GhostAssistService.isConnected()?
                R.string.ghost_assist_status_on:R.string.ghost_assist_status_off)
            +"\n"+t("Verified airplane mode: ","Λειτουργία πτήσης: ")+
            (airplane?t("ON","Ενεργή"):t("OFF","Ανενεργή"))+
            "\n"+t("Verified location: ","Τοποθεσία: ")+
            (location?t("ON","Ενεργή"):t("OFF","Ανενεργή"))+
            "\n"+t("Camera / microphone: check Android privacy controls",
                      "Κάμερα / μικρόφωνο: έλεγξε τους διακόπτες απορρήτου Android"));
    }

    @Override protected void onResume(){
        super.onResume();
        updateVerifiedState();
        if(waitingForAccessibility){
            waitingForAccessibility=false;
            android.view.View root=findViewById(android.R.id.content);
            if(root!=null)root.postDelayed(()->{
                updateVerifiedState();
                if(GhostAssistService.isConnected()){
                    // Resume the explicitly requested flow after the user
                    // enabled our service; no additional ON tap is needed.
                    next();
                }else{
                    new AlertDialog.Builder(this)
                        .setMessage(t(
                            "Accessibility is not enabled. You can enable the optional service or continue using Android settings manually.",
                            "Η Προσβασιμότητα δεν ενεργοποιήθηκε. Μπορείς να ενεργοποιήσεις την προαιρετική υπηρεσία ή να συνεχίσεις χειροκίνητα από τις ρυθμίσεις Android."))
                        .setPositiveButton(t("Continue manually","Συνέχεια χειροκίνητα"),
                            (dialog,which)->next())
                        .setNegativeButton(android.R.string.cancel,null).show();
                }
            },400);
        }
        if(returningFromSettings){
            returningFromSettings=false;
            android.view.View root=findViewById(android.R.id.content);
            if(root!=null)root.postDelayed(this::next,300);
        }
    }
}
