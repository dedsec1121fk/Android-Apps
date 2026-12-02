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
    private SharedPreferences options;
    private final android.os.Handler radioHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean radiosBusy;
    private Button onButton,offButton;
    private static final int BT_PERMISSION=710;
    private static final int CAMERA_PERMISSION=711;
    private static final int PAIR_NOTIFICATION_PERMISSION=712;
    private static final int MOCK_PERMISSION=713;
    private boolean pendingCameraEnable;
    private boolean ghostRequested;
    private Button guidedButton;
    private GhostLocalPrivacy localPrivacy;
    private String lastAdvanced="";
    private boolean workingAdvanced;
    private boolean enableAfterSetup,restoreAfterSetup;
    private boolean sensorBlockVerified;
    private boolean workingQuick;
    private Boolean pendingQuickAuthorization,pendingBluetoothAction;
    private boolean returnedFromAuthorization;
    private String lastQuickResult="";
    private android.widget.CheckBox locationChoice,mockChoice;
    private SharedPreferences mockState;
    private TextView mockStatus;
    private final SharedPreferences.OnSharedPreferenceChangeListener mockListener=(prefs,key)->refreshMock();
    private boolean selected(String key){return options.getBoolean(key,true);}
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
        options=getSharedPreferences("ghost_selected_controls",MODE_PRIVATE);
        localPrivacy=new GhostLocalPrivacy(this);
        mockState=getSharedPreferences(GhostMockLocationService.PREF,MODE_PRIVATE);
        mockState.edit().remove("active").remove("coordinates").remove("error").apply();
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(14),dp(12),dp(14),dp(20));
        layout.setBackgroundColor(0xFF0A0911);
        scroll.addView(layout);
        label("GHOST-MODE",28);
        label(t("Choose protections, then tap ON. Android may restrict some controls. OFF restores saved changes.","Επίλεξε προστασίες και πάτησε ON. Το Android περιορίζει ορισμένους ελέγχους. Το OFF επαναφέρει τις αποθηκευμένες αλλαγές."),14);
        onButton=button(t("Ghost ON","Ghost ΕΝΕΡΓΟ"),()->apply(true));
        offButton=button(t("Ghost OFF — restore","Ghost OFF — επαναφορά"),()->apply(false));
        guidedButton=button(t("Complete remaining protections","Ολοκλήρωση υπόλοιπων προστασιών"),this::showRemainingControls);
        status=label("",13);
        if(Build.VERSION.SDK_INT>=31)button(t("Open Android camera and microphone switches","Διακόπτες κάμερας και μικροφώνου Android"),()->showSystemSensorControls(true));
        button(t("Enable Ghost accessibility assistance","Ενεργοποίηση βοήθειας προσβασιμότητας Ghost"),()->openQuickAuthorization(null));
        label(t("Ghost searches the available Quick Settings pages. ON applies the selected switches and OFF restores the saved states.","Το Ghost αναζητά τους διαθέσιμους διακόπτες στις σελίδες γρήγορων ρυθμίσεων. Το ON εφαρμόζει τις επιλογές και το OFF επαναφέρει τις αρχικές ρυθμίσεις."),12);
        button(t("Cancel current Ghost operation","Ακύρωση τρέχουσας λειτουργίας Ghost"),GhostAssistService::cancelQuick);
        label(t("Choose protections for Ghost ON","Επίλεξε προστασίες για το Ghost ON"),17);
        if(Build.VERSION.SDK_INT>=31){
            choice("camera",t("Camera access","Πρόσβαση κάμερας"));
            choice("mic",t("Microphone access","Πρόσβαση μικροφώνου"));
        }else label(t("Device-wide sensor switches require Android 12 or later.","Οι καθολικοί διακόπτες αισθητήρων απαιτούν Android 12 ή νεότερο."),12);
        locationChoice=choice("location",t("Location","Τοποθεσία"));
        choice("wifi",t("Wi-Fi","Wi-Fi"));
        choice("bluetooth",t("Bluetooth","Bluetooth"));
        choice("airplane",t("Enable airplane mode (interrupts calls and mobile data)",
            "Λειτουργία πτήσης (διακόπτει κλήσεις και δεδομένα κινητής)"));

        button(t("Customize switch targets","Προσαρμογή διακοπτών"),this::editSwitches);
        label(t("App Lock","Κλείδωμα Εφαρμογών"),17);
        label(t("Require a PIN for selected apps opened through DedSec. Android notifications, Recents and other launchers can bypass this launcher-only gate.","Απαιτείται PIN για επιλεγμένες εφαρμογές μέσω DedSec. Ειδοποιήσεις, Πρόσφατα και άλλοι launcher δεν καλύπτονται."),12);
        button(t("Set PIN and Choose Apps","Ορισμός PIN και Επιλογή Εφαρμογών"),()->GhostAppLock.settings(this));
        label(t("Mock GPS — developer testing","Εικονικό GPS — δοκιμές προγραμματιστή"),17);
        label(t("Simulate a random GPS coordinate for testing. Android identifies mock fixes; other location sources can still reveal real location. Location must be ON.","Τυχαίες συντεταγμένες για δοκιμές. Το Android αναγνωρίζει την εικονική θέση· άλλες πηγές μπορεί να δείχνουν την πραγματική. Η τοποθεσία πρέπει να είναι ON."),12);
        mockChoice=choice("mock",t("Start Mock GPS with Ghost ON","Έναρξη εικονικού GPS με το Ghost ON"));
        mockStatus=label("",13);
        button(t("How to Enable Developer Options","Ενεργοποίηση Επιλογών Προγραμματιστή"),this::mockGuide);
        button(t("Choose test coordinates","Επιλογή συντεταγμένων δοκιμής"),this::chooseCoordinates);
        button(t("Start mock GPS","Έναρξη εικονικού GPS"),this::startMock);
        button(t("Stop Mock GPS","Διακοπή Εικονικού GPS"),this::stopMock);
        button(t("Device administrator settings","Ρυθμίσεις διαχειριστή συσκευής"),this::requestAdmin);
        label(t("System controls — use where automatic policy is unavailable","Έλεγχοι συστήματος — όπου δεν διατίθεται αυτόματη πολιτική"),16);
        button(t("Airplane mode","Λειτουργία πτήσης"),()->open(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        button(t("Camera / microphone privacy","Απόρρητο κάμερας / μικροφώνου"),()->open("android.settings.PRIVACY_SETTINGS"));
        button(t("Location","Τοποθεσία"),()->open(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        button(t("Wi-Fi","Wi-Fi"),()->open(Settings.ACTION_WIFI_SETTINGS));
        button(t("Bluetooth","Bluetooth"),()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        if(Build.VERSION.SDK_INT>=31)button(t("Allow Bluetooth access (optional)","Να επιτρέπεται το Bluetooth (προαιρετικό)"),()->{
            if(!bluetoothGranted())requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},BT_PERMISSION);
            else refresh(t("Bluetooth permission already granted","Η άδεια Bluetooth έχει ήδη δοθεί"));
        });
        button(t("Mobile data / SIM","Δεδομένα κινητής / SIM"),()->open(Settings.ACTION_WIRELESS_SETTINGS));
        button(t("App permissions","Δικαιώματα εφαρμογών"),this::chooseApp);
        button(t("Select apps to protect (managed devices)","Επιλογή εφαρμογών για προστασία (διαχειριζόμενες συσκευές)"),this::chooseProtectedApps);
        button(t("Select permissions to block","Επιλογή δικαιωμάτων για αποκλεισμό"),this::choosePermissionTypes);
        button(t("Review permission restoration","Έλεγχος επαναφοράς δικαιωμάτων"),this::reviewPermissionRestoration);
        button(t("Open Quick Settings","Άνοιγμα γρήγορων ρυθμίσεων"),()->{
            if(!GhostAssistService.showQuickSettings())open(Settings.ACTION_SETTINGS);
        });
        LauncherSafeInsets.apply(scroll);
        setContentView(scroll);
        refresh("");
    }
    private void editSwitches(){
        java.util.ArrayList<String> keys=new java.util.ArrayList<>(java.util.Arrays.asList("camera","mic","location","airplane","wifi","bluetooth"));
        keys.addAll(new java.util.TreeSet<>(options.getStringSet("custom_tiles",java.util.Collections.emptySet())));
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        for(String key:keys){
            String state=!selected(key)?t("Skip","Παράλειψη"):options.getBoolean("target:"+key,"airplane".equals(key))?"ON":"OFF";
            labels.add(quickControlName(key)+" · "+state);
        }
        labels.add(t("Add a Quick Settings tile…","Προσθήκη διακόπτη…"));
        new android.app.AlertDialog.Builder(this).setTitle(t("Ghost ON targets","Καταστάσεις για Ghost ON"))
            .setItems(labels.toArray(new String[0]),(dialog,index)->{
                if(index==keys.size()){
                    android.widget.EditText name=new android.widget.EditText(this);
                    name.setSingleLine();name.setHint(t("Exact tile label","Ακριβές όνομα διακόπτη"));
                    new android.app.AlertDialog.Builder(this).setTitle(t("Add visible on/off tile","Προσθήκη ορατού διακόπτη on/off")).setView(name)
                        .setPositiveButton(android.R.string.ok,(box,which)->{
                            String value=name.getText().toString().trim();
                            if(value.isEmpty()||value.length()>64||value.contains(","))return;
                            for(String existing:keys)if(GhostQuickPrivacy.labelMatches(existing,value)){editSwitches();return;}
                            String key="tile:"+value;
                            java.util.Set<String> tiles=new java.util.HashSet<>(options.getStringSet("custom_tiles",java.util.Collections.emptySet()));
                            tiles.add(key);options.edit().putStringSet("custom_tiles",tiles).putBoolean(key,true).apply();editSwitches();
                        }).setNegativeButton(android.R.string.cancel,null).show();return;
                }
                String key=keys.get(index);
                String[] choices=key.startsWith("tile:")?new String[]{"ON","OFF",t("Skip","Παράλειψη"),t("Remove","Αφαίρεση")}:new String[]{"ON","OFF",t("Skip","Παράλειψη")};
                new android.app.AlertDialog.Builder(this).setTitle(quickControlName(key)).setItems(choices,(box,which)->{
                    SharedPreferences.Editor change=options.edit();
                    if(which==3){
                        java.util.Set<String> tiles=new java.util.HashSet<>(options.getStringSet("custom_tiles",java.util.Collections.emptySet()));
                        tiles.remove(key);change.putStringSet("custom_tiles",tiles).remove(key).remove("target:"+key);
                    }else{
                        change.putBoolean(key,which!=2).putBoolean("target:"+key,which==0);
                        if("location".equals(key)&&which==1)change.putBoolean("mock",false);
                    }
                    change.apply();recreate();
                }).show();
            }).show();
    }
    private void chooseCoordinates(){
        android.widget.EditText field=new android.widget.EditText(this);
        field.setSingleLine();field.setHint("37.98, 23.73");
        if(mockState.contains("latitude"))field.setText(mockState.getString("latitude","")+", "+mockState.getString("longitude",""));
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
            .setTitle(t("Latitude, longitude","Γεωγραφικό πλάτος, μήκος")).setView(field)
            .setNeutralButton(t("Random","Τυχαίες"),(box,which)->{stopMock();mockState.edit().remove("latitude").remove("longitude").apply();})
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(-1).setOnClickListener(v->{
            try{
                String[] parts=field.getText().toString().trim().split(",",-1);
                if(parts.length!=2)throw new NumberFormatException();
                double lat=Double.parseDouble(parts[0]),lon=Double.parseDouble(parts[1]);
                if(!Double.isFinite(lat)||Math.abs(lat)>90||!Double.isFinite(lon)||Math.abs(lon)>180)throw new NumberFormatException();
                stopMock();mockState.edit().putString("latitude",Double.toString(lat)).putString("longitude",Double.toString(lon)).apply();dialog.dismiss();
            }catch(NumberFormatException e){field.setError(t("Use latitude −90…90 and longitude −180…180, separated by a comma.","Πλάτος −90…90 και μήκος −180…180, χωρισμένα με κόμμα."));}
        }));dialog.show();
    }
    private void mockGuide(){
        new android.app.AlertDialog.Builder(this).setTitle(t("Developer Options","Επιλογές Προγραμματιστή"))
            .setMessage(t("1. Settings → About phone → Software information (Samsung).\n2. Tap Build number seven times and confirm your device PIN.\n3. Open Developer options → Select mock location app → DedSec Launcher.\n4. Enable Location and grant the launcher location permission. Return here and start the mock GPS test.\nStop the test and set the mock location app to None when finished. USB debugging is not needed.",
                "1. Ρυθμίσεις → Πληροφορίες τηλεφώνου → Πληροφορίες λογισμικού (Samsung).\n2. Πάτησε Αριθμός κατασκευής επτά φορές και επιβεβαίωσε το PIN συσκευής.\n3. Επιλογές προγραμματιστή → Επιλογή εφαρμογής εικονικής τοποθεσίας → DedSec Launcher.\n4. Ενεργοποίησε τοποθεσία και δώσε άδεια. Επέστρεψε για τη δοκιμή.\nΣτο τέλος σταμάτησε τη δοκιμή και επίλεξε Καμία. Δεν απαιτείται USB debugging."))
            .setPositiveButton(t("Developer Options","Επιλογές Προγραμματιστή"),(d,w)->open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            .setNeutralButton(t("About Phone","Πληροφορίες Τηλεφώνου"),(d,w)->open(Settings.ACTION_DEVICE_INFO_SETTINGS)).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void startMock(){
        startMock(true);
    }
    private void startMock(boolean setup){
        if(!locationEnabled()){
            showMockState(GhostMockLocationService.LOCATION_OFF);
            if(setup)open(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            return;
        }
        if(!GhostMockLocationService.mockAllowed(this)){
            showMockState(GhostMockLocationService.NEEDS_MOCK_APP);
            if(setup)mockGuide();
            return;
        }
        if(checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            showMockState(GhostMockLocationService.NEEDS_PERMISSION);
            if(setup)requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},MOCK_PERMISSION);
            return;
        }
        if(GhostMockLocationService.activeCoordinates()!=null)return;
        try{
            showMockState("");
            startForegroundService(new Intent(this,GhostMockLocationService.class));
        }catch(RuntimeException error){showMockState(GhostMockLocationService.FAILED);}
    }
    private void stopMock(){
        stopService(new Intent(this,GhostMockLocationService.class));
        showMockState("");
    }
    private void showMockState(String state){
        mockState.edit().putString(GhostMockLocationService.STATUS,state).apply();
        refreshMock();
    }
    private void refreshMock(){
        String coordinates=GhostMockLocationService.activeCoordinates();
        String message;
        switch(mockState.getString(GhostMockLocationService.STATUS,"")){
            case GhostMockLocationService.STARTING:
                message=GhostMockLocationService.isStarting()?t("Waiting for Android GPS readback…","Αναμονή επιβεβαίωσης GPS από το Android…"):t("Off","Ανενεργό");
                break;
            case GhostMockLocationService.ACTIVE:
                message=coordinates==null?t("Off","Ανενεργό"):t("Simulated GPS: ","Εικονικό GPS: ")+coordinates;
                break;
            case GhostMockLocationService.LOCATION_OFF:
                message=t("Turn Android Location on for the GPS test.","Ενεργοποίησε την τοποθεσία Android για τη δοκιμή GPS.");
                break;
            case GhostMockLocationService.NEEDS_PERMISSION:
                message=t("Allow precise location for DedSec Launcher.","Δώσε άδεια ακριβούς τοποθεσίας στο DedSec Launcher.");
                break;
            case GhostMockLocationService.NEEDS_MOCK_APP:
                message=t("Select DedSec Launcher as the mock location app in Developer options.","Επίλεξε το DedSec Launcher ως εφαρμογή εικονικής τοποθεσίας στις Επιλογές προγραμματιστή.");
                break;
            case GhostMockLocationService.FAILED:
                message=t("Android could not start or continue the GPS test.","Το Android δεν μπόρεσε να ξεκινήσει ή να συνεχίσει τη δοκιμή GPS.");
                break;
            default:
                message=t("Off","Ανενεργό");
        }
        mockStatus.setText(message);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        TextView view=new TextView(this);view.setText(text);view.setTextSize(size);
        view.setTextColor(0xFFE4D9F5);view.setPadding(0,dp(5),0,dp(5));
        layout.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private Button button(String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF6442A5));
        b.setOnClickListener(v->action.run());layout.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private android.widget.CheckBox choice(String key,String text){
        android.widget.CheckBox box=new android.widget.CheckBox(this);
        box.setText("mock".equals(key)?text:text+" · "+(options.getBoolean("target:"+key,"airplane".equals(key))?"ON":"OFF"));box.setTextColor(0xFFE4D9F5);box.setChecked("mock".equals(key)?options.getBoolean(key,false):selected(key));
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFFC4B5FD));
        box.setOnCheckedChangeListener((v,checked)->{
            options.edit().putBoolean(key,checked).apply();
            if(checked&&"mock".equals(key)&&locationChoice!=null)locationChoice.setChecked(false);
            if(checked&&"location".equals(key)&&!options.getBoolean("target:location",false)&&mockChoice!=null)mockChoice.setChecked(false);
        });
        layout.addView(box,new LinearLayout.LayoutParams(-1,-2));
        return box;
    }
    private void chooseApp(){
        android.content.pm.PackageManager pm=getPackageManager();
        java.util.List<android.content.pm.ResolveInfo> apps=pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
        java.util.TreeMap<String,String> names=new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(android.content.pm.ResolveInfo app:apps){
            if(app.activityInfo==null)continue;
            String pkg=app.activityInfo.packageName;
            names.put(app.loadLabel(pm)+" ("+pkg+")",pkg);
        }
        String[] labels=names.keySet().toArray(new String[0]);
        new android.app.AlertDialog.Builder(this)
            .setTitle(t("Choose app — Android permission settings","Επιλογή εφαρμογής — δικαιώματα Android"))
            .setItems(labels,(d,i)->{
                try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:"+names.get(labels[i]))));}
                catch(RuntimeException ex){open(Settings.ACTION_APPLICATION_SETTINGS);}
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    // Only explicitly selected, non-system applications; never alter the launcher or emergency/system packages.
    private static final String[] PERMISSIONS={
        "android.permission.CAMERA","android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION","android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION","android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS","android.permission.READ_CALENDAR","android.permission.WRITE_CALENDAR",
        "android.permission.READ_MEDIA_IMAGES","android.permission.READ_MEDIA_VIDEO","android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_EXTERNAL_STORAGE","android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.BLUETOOTH_CONNECT","android.permission.BLUETOOTH_SCAN","android.permission.BLUETOOTH_ADVERTISE",
        "android.permission.NEARBY_WIFI_DEVICES","android.permission.BODY_SENSORS","android.permission.ACTIVITY_RECOGNITION",
        "android.permission.POST_NOTIFICATIONS"
    };
    private static final String APP_POLICY_PREFIX="app-policy:";
    private java.util.TreeMap<String,String> manageableApps(){
        android.content.pm.PackageManager pm=getPackageManager();
        java.util.TreeMap<String,String> out=new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(android.content.pm.ResolveInfo entry:pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(entry.activityInfo==null)continue;
            android.content.pm.ApplicationInfo app=entry.activityInfo.applicationInfo;
            if(app==null||getPackageName().equals(app.packageName)||(app.flags&
                (android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)continue;
            out.put(app.loadLabel(pm)+" ("+app.packageName+")",app.packageName);
        }
        return out;
    }
    private void chooseProtectedApps(){
        if(!owner()){
            new android.app.AlertDialog.Builder(this).setMessage(t(
                "Android requires Device Owner enrollment for automatic permission policies. Use App permissions on an ordinary phone.",
                "Το Android απαιτεί κάτοχο συσκευής για αυτόματες πολιτικές δικαιωμάτων. Σε κοινό κινητό χρησιμοποίησε τα δικαιώματα εφαρμογών."))
                .setPositiveButton(android.R.string.ok,null).show();return;
        }
        java.util.TreeMap<String,String> apps=manageableApps();
        String[] labels=apps.keySet().toArray(new String[0]);
        java.util.Set<String> current=new java.util.HashSet<>(options.getStringSet("protected_apps",java.util.Collections.emptySet()));
        boolean[] checked=new boolean[labels.length];
        for(int i=0;i<labels.length;i++)checked[i]=current.contains(apps.get(labels[i]));
        new android.app.AlertDialog.Builder(this).setTitle(t("Choose apps to restrict","Επίλεξε εφαρμογές για περιορισμό"))
            .setMultiChoiceItems(labels,checked,(d,i,enabled)->checked[i]=enabled)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                java.util.Set<String> chosen=new java.util.HashSet<>();
                for(int i=0;i<labels.length;i++)if(checked[i])chosen.add(apps.get(labels[i]));
                options.edit().putStringSet("protected_apps",chosen).apply();refresh("");
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void choosePermissionTypes(){
        boolean[] checks=new boolean[PERMISSIONS.length];String[] labels=new String[PERMISSIONS.length];
        java.util.Set<String> current=options.getStringSet("protected_permissions",java.util.Collections.emptySet());
        for(int i=0;i<PERMISSIONS.length;i++){checks[i]=current.contains(PERMISSIONS[i]);labels[i]=PERMISSIONS[i].substring("android.permission.".length()).replace('_',' ');}
        new android.app.AlertDialog.Builder(this).setTitle(t("Permissions to deny in selected apps","Δικαιώματα προς αποκλεισμό"))
            .setMultiChoiceItems(labels,checks,(d,i,enabled)->checks[i]=enabled)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                java.util.Set<String> chosen=new java.util.HashSet<>();
                for(int i=0;i<PERMISSIONS.length;i++)if(checks[i])chosen.add(PERMISSIONS[i]);
                options.edit().putStringSet("protected_permissions",chosen).apply();refresh("");
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private boolean manageablePermission(String pkg,String permission){
        try{
            android.content.pm.PackageManager pm=getPackageManager();
            android.content.pm.PackageInfo app=pm.getPackageInfo(pkg,android.content.pm.PackageManager.GET_PERMISSIONS);
            if(app.applicationInfo==null||getPackageName().equals(pkg)||(app.applicationInfo.flags&
                (android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)return false;
            if(app.requestedPermissions==null||!java.util.Arrays.asList(app.requestedPermissions).contains(permission))return false;
            return (pm.getPermissionInfo(permission,0).protectionLevel&android.content.pm.PermissionInfo.PROTECTION_MASK_BASE)
                ==android.content.pm.PermissionInfo.PROTECTION_DANGEROUS;
        }catch(android.content.pm.PackageManager.NameNotFoundException|RuntimeException ex){return false;}
    }
    private String applyAppPolicies(boolean on){
        if(!owner())return t("App permissions: system control required","Δικαιώματα εφαρμογών: απαιτείται ρύθμιση συστήματος");
        int changed=0,failed=0;
        java.util.Map<String,?> snapshots=saved.getAll();
        if(on){
            for(String pkg:options.getStringSet("protected_apps",java.util.Collections.emptySet()))
                for(String permission:options.getStringSet("protected_permissions",java.util.Collections.emptySet())){
                    if(!manageablePermission(pkg,permission))continue;
                    String key=APP_POLICY_PREFIX+pkg+":"+permission;
                    try{
                        int previous=policy.getPermissionGrantState(admin,pkg,permission);
                        if(previous==DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED&&!saved.contains(key))continue;
                        if(!saved.contains(key)&&!saved.edit().putInt(key,previous).commit())throw new IllegalStateException();
                        if(!policy.setPermissionGrantState(admin,pkg,permission,DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)||
                            policy.getPermissionGrantState(admin,pkg,permission)!=DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)throw new IllegalStateException();
                        changed++;
                    }catch(RuntimeException ex){failed++;}
                }
        }else{
            for(java.util.Map.Entry<String,?> entry:snapshots.entrySet()){
                if(!entry.getKey().startsWith(APP_POLICY_PREFIX)||!(entry.getValue() instanceof Integer))continue;
                String[] parts=entry.getKey().substring(APP_POLICY_PREFIX.length()).split(":",2);
                if(parts.length!=2||!manageablePermission(parts[0],parts[1])){failed++;continue;}
                try{
                    // Release the policy lock; do not silently grant permissions. Android may require the app to ask again.
                    int prior=(Integer)entry.getValue();
                    int restore=prior==DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED?prior:DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
                    if(!policy.setPermissionGrantState(admin,parts[0],parts[1],restore)||
                        policy.getPermissionGrantState(admin,parts[0],parts[1])!=restore)throw new IllegalStateException();
                    clear(entry.getKey());changed++;
                    if(prior!=DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)
                        options.edit().putBoolean("review:"+parts[0],true).apply();
                }catch(RuntimeException ex){failed++;}
            }
        }
        return t("App permission policies: ","Πολιτικές δικαιωμάτων: ")+changed+t(" applied; "," εφαρμοσμένες· ")+failed+t(" failed"," αποτυχίες")+
            (on?"":t(". Review app permissions to re-enable access if needed.",". Έλεγξε τα δικαιώματα για επαναφορά πρόσβασης αν χρειάζεται."));
    }
    private void reviewPermissionRestoration(){
        java.util.ArrayList<String> apps=new java.util.ArrayList<>();
        for(String key:options.getAll().keySet())if(key.startsWith("review:"))apps.add(key.substring(7));
        java.util.Collections.sort(apps);
        if(apps.isEmpty()){chooseApp();return;}
        new android.app.AlertDialog.Builder(this).setTitle(t("Review restored app policies","Έλεγξε τις πολιτικές που επανήλθαν"))
            .setItems(apps.toArray(new String[0]),(d,i)->{
                try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+apps.get(i))));}
                catch(RuntimeException ex){open(Settings.ACTION_APPLICATION_SETTINGS);}
            }).setNegativeButton(android.R.string.cancel,null).show();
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
    private void showRemainingControls(){
        String[] labels={t("Camera and microphone privacy","Απόρρητο κάμερας και μικροφώνου"),
            t("Location","Τοποθεσία"),"Wi-Fi","Bluetooth",t("Airplane mode","Λειτουργία πτήσης"),
            t("Mobile data / SIM","Δεδομένα κινητής / SIM"),t("Application permissions","Δικαιώματα εφαρμογών")};
        String[] actions={"android.settings.PRIVACY_SETTINGS",Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_BLUETOOTH_SETTINGS,Settings.ACTION_AIRPLANE_MODE_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,Settings.ACTION_APPLICATION_SETTINGS};
        new android.app.AlertDialog.Builder(this)
            .setTitle(t("Complete protections in Android","Ολοκλήρωση προστασιών στο Android"))
            .setItems(labels,(d,i)->{if(i==6)chooseApp();else open(actions[i]);})
            .setNeutralButton(t("Quick Settings","Γρήγορες ρυθμίσεις"),(d,w)->{
                if(!GhostAssistService.showQuickSettings())open(Settings.ACTION_SETTINGS);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private String applyCamera(boolean on){
        if(!on){pendingCameraEnable=false;stopService(new Intent(this,GhostCameraReservationService.class));}
        if(!cameraSupported()){
            if(!on)return t("Camera reservation released; system privacy unchanged","Η δέσμευση κάμερας διακόπηκε· το απόρρητο συστήματος δεν άλλαξε");
            if(!options.getBoolean("reserve_camera",false))return t("Camera: choose Android privacy or optional reservation","Κάμερα: επίλεξε απόρρητο Android ή προαιρετική δέσμευση");
            if(checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                pendingCameraEnable=true;
                requestPermissions(new String[]{android.Manifest.permission.CAMERA},CAMERA_PERMISSION);
                return t("Camera reservation: permission requested","Δέσμευση κάμερας: ζητήθηκε άδεια");
            }
            return startCameraReservation();
        }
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
    private String startCameraReservation(){
        try{
            startForegroundService(new Intent(this,GhostCameraReservationService.class).setAction("reserve"));
            radioHandler.postDelayed(()->{if(!radiosBusy&&!isDestroyed())refresh("");},1500);
            return t("Camera reservation requested; see status","Ζητήθηκε δέσμευση κάμερας· έλεγξε κατάσταση");
        }catch(RuntimeException ex){return t("Camera reservation rejected by Android","Το Android απέρριψε τη δέσμευση κάμερας");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==BT_PERMISSION&&pendingBluetoothAction!=null){
            boolean action=pendingBluetoothAction;pendingBluetoothAction=null;apply(action);return;
        }
        if(request==MOCK_PERMISSION){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startMock();return;}
        if(request==PAIR_NOTIFICATION_PERMISSION){
            if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startPairNotification();
            else configureLocalPrivacy();
            return;
        }
        if(request==CAMERA_PERMISSION){
            boolean requested=pendingCameraEnable;pendingCameraEnable=false;
            if(requested&&ghostRequested&&results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED
                &&options.getBoolean("reserve_camera",false)&&!isFinishing())refresh(startCameraReservation());
            else refresh(t("Camera reservation not enabled; use Android camera privacy","Δεν ενεργοποιήθηκε δέσμευση κάμερας· χρησιμοποίησε το απόρρητο Android"));
        }
    }
    private String applyMic(boolean on){
        if(!owner())return applyAudioMute(on);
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
    /** AudioManager is the same public mute API observed in the reference APK.
     * It is not the Android 12+ microphone privacy switch and may be overridden by Android. */
    private String applyAudioMute(boolean on){
        if(!on&&!saved.contains("audio_mute"))return t("Microphone mute: unchanged","Σίγαση μικροφώνου: χωρίς αλλαγή");
        try{
            android.media.AudioManager audio=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio==null)throw new IllegalStateException();
            if(on)snapshot("audio_mute",audio.isMicrophoneMute());
            boolean desired=on||saved.getBoolean("audio_mute",false);
            audio.setMicrophoneMute(desired);
            if(audio.isMicrophoneMute()!=desired)
                return t("Microphone mute not verified; use system privacy","Μη επαληθευμένη σίγαση· χρησιμοποίησε το απόρρητο συστήματος");
            if(!on)clear("audio_mute");
            return desired?t("AudioManager microphone mute ON (not a sensor block)","Σίγαση μικροφώνου ON (όχι αποκλεισμός αισθητήρα)"):
                t("AudioManager microphone mute OFF","Σίγαση μικροφώνου OFF");
        }catch(RuntimeException ex){return t("Microphone: system control required","Μικρόφωνο: απαιτείται ρύθμιση συστήματος");}
    }
    private String applyLocation(boolean on){
        if(!owner()||Build.VERSION.SDK_INT<30){
            if(on&&!locationEnabled())return t("Location: already OFF","Τοποθεσία: ήδη OFF");
            return t("Location: system control required","Τοποθεσία: απαιτείται ρύθμιση συστήματος");
        }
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
    private boolean wifiSupported(){return Build.VERSION.SDK_INT<29||owner();}
    private boolean bluetoothSupported(){return Build.VERSION.SDK_INT<33||owner();}
    private boolean bluetoothGranted(){return Build.VERSION.SDK_INT<31||
        checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    private android.net.wifi.WifiManager wifi(){
        return (android.net.wifi.WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
    }
    private android.bluetooth.BluetoothAdapter bluetooth(){
        android.bluetooth.BluetoothManager manager=(android.bluetooth.BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        return manager==null?null:manager.getAdapter();
    }
    private Boolean radioState(String key){
        try{
            if("wifi".equals(key)){
                android.net.wifi.WifiManager w=wifi();if(w==null)return null;
                int s=w.getWifiState();
                return s==android.net.wifi.WifiManager.WIFI_STATE_ENABLED?Boolean.TRUE:
                    s==android.net.wifi.WifiManager.WIFI_STATE_DISABLED?Boolean.FALSE:null;
            }
            if(!bluetoothGranted())return null;
            android.bluetooth.BluetoothAdapter b=bluetooth();if(b==null)return null;
            int s=b.getState();
            return s==android.bluetooth.BluetoothAdapter.STATE_ON?Boolean.TRUE:
                s==android.bluetooth.BluetoothAdapter.STATE_OFF?Boolean.FALSE:null;
        }catch(RuntimeException ex){return null;}
    }
    private boolean requestRadio(String key,boolean enabled){
        if("wifi".equals(key)){android.net.wifi.WifiManager w=wifi();return w!=null&&w.setWifiEnabled(enabled);}
        android.bluetooth.BluetoothAdapter b=bluetooth();return b!=null&&(enabled?b.enable():b.disable());
    }
    private String stateText(String key){
        Boolean state=radioState(key);
        return state==null?t("unknown / transitioning","άγνωστο / μετάβαση"):state?"ON":"OFF";
    }
    private void applyRadio(String key,boolean on,java.util.function.Consumer<String> done){
        String label="wifi".equals(key)?"Wi-Fi":"Bluetooth";
        if((on&&!selected(key))||(!on&&!saved.contains(key))){done.accept(label+": "+t("unchanged","χωρίς αλλαγή"));return;}
        if(on&&Boolean.FALSE.equals(radioState(key))){done.accept(label+": "+t("already OFF","ήδη OFF"));return;}
        if(("wifi".equals(key)&&!wifiSupported())||("bluetooth".equals(key)&&!bluetoothSupported())){
            done.accept(label+": "+t("system control required","απαιτείται ρύθμιση συστήματος"));return;
        }
        if("bluetooth".equals(key)&&!bluetoothGranted()){
            done.accept(label+": "+t("Bluetooth permission not granted","δεν έχει δοθεί άδεια Bluetooth"));return;
        }
        try{
            Boolean previous=radioState(key);
            if(previous==null){done.accept(label+": "+t("state unavailable; use settings","μη διαθέσιμη κατάσταση· χρησιμοποίησε τις ρυθμίσεις"));return;}
            if(on)snapshot(key,previous);
            boolean desired=!on&&saved.getBoolean(key,false);
            if(previous==desired){if(!on)clear(key);done.accept(label+": "+(desired?"ON":"OFF"));return;}
            if(!requestRadio(key,desired)){done.accept(label+": "+t("Android rejected change","το Android απέρριψε την αλλαγή"));return;}
            verifyRadio(key,desired,on,20,done);
        }catch(RuntimeException ex){done.accept(label+": "+t("system control required","απαιτείται ρύθμιση συστήματος"));}
    }
    private void verifyRadio(String key,boolean desired,boolean on,int attempts,java.util.function.Consumer<String> done){
        String label="wifi".equals(key)?"Wi-Fi":"Bluetooth";
        Boolean actual=radioState(key);
        if(actual!=null&&actual==desired){if(!on)clear(key);done.accept(label+": "+(desired?"ON":"OFF"));return;}
        if(attempts==0){done.accept(label+": "+t("change not verified; snapshot retained","μη επαληθευμένη αλλαγή· διατηρείται η προηγούμενη κατάσταση"));return;}
        radioHandler.postDelayed(()->verifyRadio(key,desired,on,attempts-1,done),250);
    }
    private void showSystemSensorControls(boolean block){
        sensorBlockVerified=false;
        String message=block?t("Turn OFF Camera access and Microphone access in Android Quick Settings or Settings > Security and privacy > Privacy. A camera app may prompt you to turn them back on; decline. Ghost cannot verify a manual change without an authorized connection.","Απενεργοποίησε Πρόσβαση κάμερας και Πρόσβαση μικροφώνου στις γρήγορες ρυθμίσεις ή Ρυθμίσεις > Ασφάλεια και απόρρητο > Απόρρητο. Μην αποδεχτείς αίτημα επανενεργοποίησης. Χωρίς εξουσιοδότηση το Ghost δεν επαληθεύει χειροκίνητη αλλαγή."):
            t("Restore only the camera and microphone access switches you changed manually. Ghost does not know their previous manual states.","Επανέφερε μόνο τους διακόπτες που άλλαξες χειροκίνητα. Το Ghost δεν γνωρίζει την προηγούμενη χειροκίνητη κατάστασή τους.");
        new android.app.AlertDialog.Builder(this).setTitle(t("Android system privacy","Απόρρητο συστήματος Android")).setMessage(message)
            .setPositiveButton(t("Open privacy settings","Άνοιγμα απορρήτου"),(d,w)->{
                try{startActivity(new Intent("android.settings.PRIVACY_CONTROLS"));}
                catch(RuntimeException unavailable){open("android.settings.PRIVACY_SETTINGS");}
            })
            .setNeutralButton(t("Quick Settings","Γρήγορες ρυθμίσεις"),(d,w)->{
                if(!GhostAssistService.showQuickSettings())open("android.settings.PRIVACY_SETTINGS");
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void verifySensors(){
        if(workingAdvanced||radiosBusy)return;
        if(!localPrivacy.configured()){
            refresh(t("NOT VERIFIED: advanced authorization not configured.","ΜΗ ΕΠΑΛΗΘΕΥΜΕΝΟ: δεν έχει γίνει εξουσιοδότηση."));
            showSystemSensorControls(true);return;
        }
        setAdvancedBusy(true);
        localPrivacy.submitVerify(raw->runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            setAdvancedBusy(false);
            sensorBlockVerified=raw.contains("camera:PROTECTED")&&raw.contains("microphone:PROTECTED");
            lastAdvanced=localResult(raw);refresh(lastAdvanced);
        }));
    }
    private void startPairNotification(){
        if(workingAdvanced||radiosBusy)return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},PAIR_NOTIFICATION_PERMISSION);return;
        }
        if(!GhostPairingNotification.start(this)){configureLocalPrivacy();return;}
        new android.app.AlertDialog.Builder(this).setTitle(t("Pair through notification","Σύζευξη μέσω ειδοποίησης"))
            .setMessage(t("Open Developer options > Wireless debugging > Pair device with pairing code. Keep the code dialog open. Pull down the notification shade and reply to Ghost Mode with the six-digit code. Return to Ghost Mode and press ON after pairing.","Άνοιξε Επιλογές προγραμματιστή > Ασύρματος εντοπισμός σφαλμάτων > Σύζευξη με κωδικό. Διατήρησε ανοιχτό το παράθυρο, άνοιξε τις ειδοποιήσεις και απάντησε με τον εξαψήφιο κωδικό. Επέστρεψε στο Ghost Mode και πάτησε ON."))
            .setPositiveButton(t("Open Developer options","Άνοιγμα επιλογών προγραμματιστή"),(d,w)->open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void configureLocalPrivacy(){
        if(radiosBusy||workingAdvanced||Build.VERSION.SDK_INT<30)return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20),dp(12),dp(20),0);
        TextView info=new TextView(this);info.setText(t(
            "Open Android Developer options > Wireless debugging > Pair device with pairing code. Use split screen. Keep the system pairing dialog open in split screen. Enter its six-digit code. Both ports are optional; enter the pairing port manually if discovery fails. Only this phone is supported. Keep Wi-Fi enabled for restoration.",
            "Άνοιξε Επιλογές προγραμματιστή > Ασύρματος εντοπισμός σφαλμάτων > Σύζευξη με κωδικό. Χρησιμοποίησε διαιρεμένη οθόνη. Διατήρησε ανοιχτό το παράθυρο σύζευξης σε διαιρεμένη οθόνη. Εισήγαγε τον εξαψήφιο κωδικό. Οι θύρες είναι προαιρετικές· εισήγαγε χειροκίνητα τη θύρα σύζευξης αν αποτύχει ο εντοπισμός. Μόνο αυτή η συσκευή υποστηρίζεται. Διατήρησε το Wi-Fi για επαναφορά."));
        panel.addView(info);
        if(localPrivacy.pairedBefore()){TextView paired=new TextView(this);paired.setText(t("Previously paired? Enter the current connection port and choose Connect only. Pair again only if Android forgot the device.","Έχει γίνει σύζευξη; Εισήγαγε την τρέχουσα θύρα σύνδεσης και επίλεξε Μόνο σύνδεση. Νέα σύζευξη μόνο αν το Android ξέχασε τη συσκευή."));panel.addView(paired);}
        Button settingsLink=new Button(this);settingsLink.setText(t("Open Developer options","Άνοιγμα επιλογών προγραμματιστή"));settingsLink.setOnClickListener(v->open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));panel.addView(settingsLink);
        android.widget.EditText pairingPort=new android.widget.EditText(this),code=new android.widget.EditText(this),connectionPort=new android.widget.EditText(this);
        pairingPort.setHint(t("Pairing port (optional)","Θύρα σύζευξης (προαιρετική)"));pairingPort.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        code.setHint(t("Six-digit pairing code","Εξαψήφιος κωδικός"));code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        connectionPort.setHint(t("Connection port (optional)","Θύρα σύνδεσης (προαιρετική)"));connectionPort.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        // An empty port uses local service discovery; stale ports are not prefilled.
        for(android.widget.EditText field:new android.widget.EditText[]{pairingPort,code,connectionPort})panel.addView(field);
        ScrollView scroller=new ScrollView(this);scroller.addView(panel);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
            .setTitle(t("Built-in advanced privacy","Ενσωματωμένη προηγμένη προστασία")).setView(scroller)
            .setPositiveButton(t("Pair and connect","Σύζευξη και σύνδεση"),null)
            .setNeutralButton(t("Connect only","Μόνο σύνδεση"),null)
            .setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                try{
                    String pairText=pairingPort.getText().toString().trim();
                    int pair=pairText.isEmpty()?0:Integer.parseInt(pairText);
                    String portText=connectionPort.getText().toString().trim();
                    int port=portText.isEmpty()?0:Integer.parseInt(portText);
                    String pin=code.getText().toString();
                    if((pair!=0&&(pair<1024||pair>65535))||(port!=0&&(port<1024||port>65535))||!pin.matches("[0-9]{6}"))throw new IllegalArgumentException();
                    code.setText("");dialog.dismiss();setAdvancedBusy(true);
                    localPrivacy.submitPair(pair,pin,port,result->runOnUiThread(()->finishSetup(result)));
                }catch(RuntimeException ex){Toast.makeText(this,t("Enter valid ports and pairing code","Εισήγαγε έγκυρες θύρες και κωδικό"),Toast.LENGTH_LONG).show();}
            });
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                try{
                    String portText=connectionPort.getText().toString().trim();
                    int port=portText.isEmpty()?0:Integer.parseInt(portText);
                    if(port!=0&&(port<1024||port>65535))throw new IllegalArgumentException();
                    code.setText("");dialog.dismiss();setAdvancedBusy(true);
                    localPrivacy.submitConnect(port,result->runOnUiThread(()->finishSetup(result)));
                }catch(RuntimeException ex){Toast.makeText(this,t("Enter a valid connection port","Εισήγαγε έγκυρη θύρα σύνδεσης"),Toast.LENGTH_LONG).show();}
            });
        });
        dialog.show();
    }
    private void setAdvancedBusy(boolean busy){
        workingAdvanced=busy;onButton.setEnabled(!busy);offButton.setEnabled(!busy);
        if(busy)refresh(t("Checking authorized local connection…","Έλεγχος εξουσιοδοτημένης τοπικής σύνδεσης…"));
    }
    private void finishSetup(String result){
        if(isDestroyed()||isFinishing())return;
        setAdvancedBusy(false);
        lastAdvanced="PAIRED".equals(result)?
            t("Advanced privacy authorized. Tap Ghost ON.","Εξουσιοδοτήθηκε προηγμένη προστασία. Πάτησε Ghost ON."):
            "PAIR_PORT_NOT_FOUND".equals(result)?t("Pairing dialog not discovered. Keep it open in split screen, then enter the displayed port and code manually.","Δεν εντοπίστηκε το παράθυρο σύζευξης. Διατήρησέ το ανοιχτό σε διαιρεμένη οθόνη και εισήγαγε χειροκίνητα τη θύρα και τον κωδικό."):
            "PAIRED_CONNECT_FAILED".equals(result)?t("Pairing succeeded; connection failed. Use Connect only with the current connection port.","Η σύζευξη πέτυχε· η σύνδεση απέτυχε. Επίλεξε Μόνο σύνδεση με την τρέχουσα θύρα."):
            t("Pairing/connection failed. Check both ports and Wireless debugging.","Αποτυχία σύζευξης/σύνδεσης. Έλεγξε τις θύρες και τον εντοπισμό σφαλμάτων.");
        refresh(lastAdvanced);
        if("PAIRED".equals(result)&&(enableAfterSetup||restoreAfterSetup)){boolean on=enableAfterSetup;enableAfterSetup=false;restoreAfterSetup=false;applyLocal(on);}
        else if(!"PAIRED".equals(result)){
            new android.app.AlertDialog.Builder(this).setTitle(t("Not protected","Χωρίς προστασία")).setMessage(lastAdvanced)
                .setPositiveButton(t("Retry connection","Επανάληψη σύνδεσης"),(d,w)->configureLocalPrivacy())
                .setNegativeButton(t("System privacy switches","Διακόπτες απορρήτου"),(d,w)->{enableAfterSetup=false;restoreAfterSetup=false;showSystemSensorControls(!localPrivacy.hasChanges());})
                .setNeutralButton(android.R.string.cancel,(d,w)->{enableAfterSetup=false;restoreAfterSetup=false;}).show();
        }
    }
    private String localResult(String raw){
        StringBuilder display=new StringBuilder();
        for(String line:raw.split("\n")){
            String[] p=line.split(":",2);
            String label=p.length==2?("camera".equals(p[0])?t("Camera","Κάμερα"):"microphone".equals(p[0])?t("Microphone","Μικρόφωνο"):t("Location","Τοποθεσία")):"";
            String state=p.length==2?p[1]:p[0],phrase;
            switch(state){
                case "PROTECTED":phrase=t("system privacy verified","επαληθεύτηκε απόρρητο συστήματος");break;
                case "RESTORED":phrase=t("previous state restored","επανήλθε η προηγούμενη κατάσταση");break;
                case "UNCHANGED":phrase=t("already protected; unchanged","ήδη προστατευμένο· χωρίς αλλαγή");break;
                case "CONNECTION_FAILED":phrase=t("Connection failed. Update the connection port. Saved states retained.","Αποτυχία σύνδεσης. Ενημέρωσε τη θύρα. Διατηρούνται οι αποθηκευμένες καταστάσεις.");break;
                case "DEVICE_LOCKED":case "LOCKED":phrase=t("Unlock the phone and retry; Android ignores sensor changes while locked","Ξεκλείδωσε τη συσκευή και δοκίμασε ξανά· το Android αγνοεί αλλαγές αισθητήρων όταν είναι κλειδωμένο");break;
                case "ACCESS_ALLOWED":phrase=t("ACCESS STILL ALLOWED — not protected","Η ΠΡΟΣΒΑΣΗ ΕΠΙΤΡΕΠΕΤΑΙ — χωρίς προστασία");break;
                case "NO_CHANGES":phrase=t("No saved changes to restore","Δεν υπάρχουν αλλαγές για επαναφορά");break;
                default:phrase=t("Not verified — use Android settings","Μη επαληθευμένο — χρησιμοποίησε τις ρυθμίσεις Android");break;
            }
            if(display.length()>0)display.append('\n');
            if(!label.isEmpty())display.append(label).append(": ");
            display.append(phrase);
        }
        return display.toString();
    }
    private void applyLocal(boolean on){
        ghostRequested=on;sensorBlockVerified=false;setAdvancedBusy(true);
        if(on)stopService(new Intent(this,GhostCameraReservationService.class));
        localPrivacy.submitApply(on,selected("camera"),selected("mic"),selected("location"),raw->runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            setAdvancedBusy(false);lastAdvanced=localResult(raw);
            sensorBlockVerified=on&&(raw.contains("camera:PROTECTED")||raw.contains("camera:UNCHANGED"))&&(raw.contains("microphone:PROTECTED")||raw.contains("microphone:UNCHANGED"));
            if(!on&&!localPrivacy.hasChanges()&&!saved.getAll().isEmpty()){
                applyLegacy(false);
            }else refresh(lastAdvanced+"\n"+t("Wi-Fi, airplane mode and other app permissions: system controls.","Wi-Fi, λειτουργία πτήσης και δικαιώματα άλλων εφαρμογών: ρυθμίσεις συστήματος."));
            if(raw.contains("CONNECTION_FAILED")){
                new android.app.AlertDialog.Builder(this).setTitle(t("System connection unavailable","Μη διαθέσιμη σύνδεση συστήματος")).setMessage(lastAdvanced)
                    .setPositiveButton(t("Reconnect","Επανασύνδεση"),(d,w)->{enableAfterSetup=on;restoreAfterSetup=!on;configureLocalPrivacy();})
                    .setNegativeButton(t("Android privacy switches","Διακόπτες απορρήτου Android"),(d,w)->showSystemSensorControls(on)).show();
            }else if(on&&((selected("camera")&&!raw.contains("camera:PROTECTED")&&!raw.contains("camera:UNCHANGED"))||(selected("mic")&&!raw.contains("microphone:PROTECTED")&&!raw.contains("microphone:UNCHANGED"))))showSystemSensorControls(true);
        }));
    }
    private void openQuickAuthorization(Boolean resumeAction){
        new android.app.AlertDialog.Builder(this)
            .setTitle(t("Ghost accessibility assistance","Βοήθεια προσβασιμότητας Ghost"))
            .setMessage(t("After you press Ghost ON or OFF, the service reads only visible Android Quick Settings switches and clicks the selected controls. It stops after the operation, never approves Android permission dialogs, and does not record camera or microphone data. Enable the service yourself in Android Accessibility, then return here.","Μετά το πάτημα Ghost ON ή OFF, η υπηρεσία διαβάζει μόνο ορατούς διακόπτες γρήγορων ρυθμίσεων Android και αλλάζει τους επιλεγμένους. Σταματά μετά τη διαδικασία, δεν εγκρίνει δικαιώματα και δεν καταγράφει κάμερα ή μικρόφωνο. Ενεργοποίησε την υπηρεσία στις Ρυθμίσεις προσβασιμότητας και επέστρεψε."))
            .setPositiveButton(t("Open Accessibility settings","Άνοιγμα προσβασιμότητας"),(d,w)->{
                pendingQuickAuthorization=resumeAction;
                returnedFromAuthorization=false;
                open(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void apply(boolean on){
        if(radiosBusy||workingAdvanced||workingQuick)return;
        if(on&&Build.VERSION.SDK_INT>=31&&(selected("bluetooth")||selected("airplane"))&&!bluetoothGranted()&&!options.getBoolean("asked_bt",false)){
            options.edit().putBoolean("asked_bt",true).apply();
            pendingBluetoothAction=true;requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},BT_PERMISSION);return;
        }
        if(!on)stopMock();
        java.util.Set<String> keys=new java.util.HashSet<>();
        for(String key:new String[]{"camera","mic","location","wifi","bluetooth","airplane"})
            if(selected(key)&&(Build.VERSION.SDK_INT>=31||(!"camera".equals(key)&&!"mic".equals(key))))keys.add(key);
        for(String key:options.getStringSet("custom_tiles",java.util.Collections.emptySet()))if(selected(key))keys.add(key);
        boolean mock=on&&options.getBoolean("mock",false);
        if(mock&&!locationEnabled())keys.add("location");
        if(on&&keys.isEmpty()&&!mock){refresh(t("Select at least one control.","Επίλεξε τουλάχιστον έναν διακόπτη."));return;}
        boolean useQuick=on?!keys.isEmpty():GhostQuickPrivacy.hasSnapshot(this);
        if(!useQuick){
            if(mock)startMock(true);
            else {lastQuickResult=t("No saved Quick Settings changes.","Δεν υπάρχουν αποθηκευμένες αλλαγές γρήγορων ρυθμίσεων.");refresh("");}
            return;
        }
        if(!GhostAssistService.isConnected()){openQuickAuthorization(on);return;}
        runQuick(on,keys,mock);
    }
    private void runQuick(boolean on,java.util.Set<String> keys,boolean mock){
        if(radiosBusy||workingAdvanced||workingQuick)return;
        if(on&&keys.contains("location")&&!mock)stopMock();

        stopService(new Intent(this,GhostCameraReservationService.class));
        options.edit().putBoolean("reserve_camera",false).apply();
        workingQuick=true;sensorBlockVerified=false;
        onButton.setEnabled(false);offButton.setEnabled(false);
        lastQuickResult=t("Reading Android Quick Settings…","Ανάγνωση γρήγορων ρυθμίσεων Android…");refresh("");
        boolean started=GhostAssistService.runQuick(on,keys,raw->runOnUiThread(()->{
            workingQuick=false;
            if(isFinishing()||isDestroyed())return;
            onButton.setEnabled(true);offButton.setEnabled(true);
            if(mock&&locationEnabled())startMock(true);
            if("ON_READBACK".equals(raw)){
                ghostRequested=true;
                sensorBlockVerified=keys.contains("camera")&&keys.contains("mic");
                lastQuickResult=t("Selected system switch states confirmed at last check.","Οι επιλεγμένες καταστάσεις διακοπτών επιβεβαιώθηκαν στον τελευταίο έλεγχο.");
            }else if("OFF_READBACK".equals(raw)){
                ghostRequested=false;
                lastQuickResult=t("Saved switch states restored and checked.","Οι αποθηκευμένες καταστάσεις επανήλθαν και ελέγχθηκαν.");
            }else if("NO_CHANGES".equals(raw)){
                ghostRequested=false;
                lastQuickResult=t("No saved Quick Settings changes.","Δεν υπάρχουν αποθηκευμένες αλλαγές γρήγορων ρυθμίσεων.");
            }else if(raw.startsWith("PARTIAL:")){
                java.util.List<String> controls=new java.util.ArrayList<>();
                for(String key:raw.substring("PARTIAL:".length()).split(","))controls.add(quickControlName(key));
                lastQuickResult=t("Could not verify: ","Δεν επαληθεύτηκαν: ")+android.text.TextUtils.join(", ",controls)+
                    t(". Check those tiles in Android Quick Settings. Pending settings can be retried.",". Έλεγξε αυτούς τους διακόπτες στις γρήγορες ρυθμίσεις Android. Μπορείς να επαναλάβεις τις αλλαγές που εκκρεμούν.");
            }else{
                String key=raw.contains(":")?raw.substring(raw.indexOf(':')+1):"";
                String control=quickControlName(key);
                lastQuickResult=t("NOT CONFIRMED — operation stopped. Unlock phone, check the selected tiles in Quick Settings, and retry or finish manually. Original states retained if saved.","ΜΗ ΕΠΙΒΕΒΑΙΩΜΕΝΟ — η διαδικασία σταμάτησε. Ξεκλείδωσε τη συσκευή, έλεγξε τους διακόπτες στις γρήγορες ρυθμίσεις, δοκίμασε ξανά ή ολοκλήρωσε χειροκίνητα. Διατηρούνται οι αποθηκευμένες αρχικές καταστάσεις.")+(control.isEmpty()?"":" ("+control+")");
            }
            refresh("");Toast.makeText(this,lastQuickResult,Toast.LENGTH_LONG).show();
        }));
        if(!started){workingQuick=false;onButton.setEnabled(true);offButton.setEnabled(true);openQuickAuthorization(on);}
    }
    private String quickControlName(String key){
        switch(key){
            case "mic":return t("microphone","μικρόφωνο");
            case "camera":return t("camera","κάμερα");
            case "location":return t("location","τοποθεσία");
            case "airplane":return t("airplane mode","λειτουργία πτήσης");
            case "wifi":return "Wi-Fi";
            case "bluetooth":return "Bluetooth";
            default:return key.startsWith("tile:")?key.substring(5):key;
        }
    }
    private void applyLegacy(boolean on){
        if(radiosBusy||workingAdvanced)return;
        ghostRequested=on;
        // On ordinary Android, ask at the moment the user enables Ghost, not in a hidden settings submenu.
        if(on&&selected("camera")&&!cameraSupported()&&!options.getBoolean("reserve_camera",false)
                &&!options.getBoolean("camera_choice_explained",false)){
            new android.app.AlertDialog.Builder(this)
                .setTitle(t("Camera protection","Προστασία κάμερας"))
                .setMessage(t("Android's camera privacy switch is the reliable device-wide control. Optional camera reservation can hold one camera without recording, but other cameras may remain available and Android may interrupt it.",
                    "Ο διακόπτης απορρήτου κάμερας του Android είναι ο αξιόπιστος καθολικός έλεγχος. Η προαιρετική δέσμευση κρατά μία κάμερα χωρίς καταγραφή, αλλά άλλες κάμερες μπορεί να παραμείνουν διαθέσιμες."))
                .setPositiveButton(t("Use reservation","Χρήση δέσμευσης"),(d,w)->{
                    options.edit().putBoolean("reserve_camera",true).putBoolean("camera_choice_explained",true).apply();
                    apply(true);
                })
                .setNegativeButton(t("Use system privacy","Απόρρητο συστήματος"),(d,w)->{
                    options.edit().putBoolean("camera_choice_explained",true).apply();apply(true);
                })
                .setNeutralButton(android.R.string.cancel,null).show();
            return;
        }
        String result=(!on||selected("camera")?applyCamera(on):t("Camera: unchanged","Κάμερα: χωρίς αλλαγή"))+"\n"+
            (!on||selected("mic")?applyMic(on):t("Microphone: unchanged","Μικρόφωνο: χωρίς αλλαγή"))+"\n"+
            (!on||selected("location")?applyLocation(on):t("Location: unchanged","Τοποθεσία: χωρίς αλλαγή"))+"\n"+applyAppPolicies(on);
        radiosBusy=true;onButton.setEnabled(false);offButton.setEnabled(false);
        refresh(result+"\n"+t("Checking radios…","Έλεγχος ασύρματων συνδέσεων…"));
        applyRadio("wifi",on,w->applyRadio("bluetooth",on,b->{
            radiosBusy=false;onButton.setEnabled(true);offButton.setEnabled(true);
            boolean airplane=Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)!=0;
            String flight=on&&selected("airplane")&&airplane?t("Airplane mode: already ON","Λειτουργία πτήσης: ήδη ON"):
                on&&selected("airplane")?t("Airplane mode: complete in Android","Λειτουργία πτήσης: ολοκλήρωσε στο Android"):
                t("Airplane mode: unchanged","Λειτουργία πτήσης: χωρίς αλλαγή");
            refresh(result+"\n"+w+"\n"+b+"\n"+flight);
            if(on&&!owner())guidedButton.setText(t("Complete remaining protections in Android","Ολοκλήρωση υπόλοιπων προστασιών στο Android"));
        }));
    }
    private void refresh(String result){
        if(status==null)return;
        boolean airplane=Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)!=0;
        String camera=t("not verified","μη επαληθευμένη");
        try{if(policy!=null)camera=policy.getCameraDisabled(null)?t("blocked by admin","αποκλεισμένη από διαχειριστή"):t("no admin block","χωρίς αποκλεισμό διαχειριστή");}catch(RuntimeException ignored){}
        String mic=t("check system privacy","έλεγξε το απόρρητο συστήματος");
        try{
            android.media.AudioManager audio=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio!=null&&audio.isMicrophoneMute())mic=t("audio mute ON; sensor state separate","σίγαση ON· ξεχωριστή κατάσταση αισθητήρα");
        }catch(RuntimeException ignored){}
        try{if(owner()&&policy.getUserRestrictions(admin).getBoolean(UserManager.DISALLOW_UNMUTE_MICROPHONE))mic=t("mute policy active","ενεργή πολιτική σίγασης");}catch(RuntimeException ignored){}
        status.setText((lastQuickResult.isEmpty()?t("ADB-free Quick Settings mode — sensor states not checked yet","Λειτουργία γρήγορων ρυθμίσεων χωρίς ADB — οι αισθητήρες δεν έχουν ελεγχθεί"):lastQuickResult)+"\n"+t("Device management: ","Διαχείριση συσκευής: ")+(owner()?"Device Owner":active()?t("Device Admin","Διαχειριστής"):t("not enabled","ανενεργή"))
            +"\n"+t("Airplane mode: ","Λειτουργία πτήσης: ")+(airplane?"ON":"OFF")
            +"\n"+t("Location: ","Τοποθεσία: ")+(locationEnabled()?"ON":"OFF")
            +"\n"+t("Camera: ","Κάμερα: ")+(sensorBlockVerified?t("system switch blocked at last check","αποκλεισμένη στον τελευταίο έλεγχο"):camera)
            +"\n"+t("Camera reservation: ","Δέσμευση κάμερας: ")+GhostCameraReservationService.state()
            +"\n"+t("Microphone: ","Μικρόφωνο: ")+(sensorBlockVerified?t("system switch blocked at last check","αποκλεισμένο στον τελευταίο έλεγχο"):mic)
            +"\nWi-Fi: "+stateText("wifi")+"\nBluetooth: "+stateText("bluetooth")
            +"\n"+t("Selected apps: ","Επιλεγμένες εφαρμογές: ")+options.getStringSet("protected_apps",java.util.Collections.emptySet()).size()
            +"\n"+t("Saved policy changes: ","Αποθηκευμένες αλλαγές πολιτικής: ")+saved.getAll().size()
            +"\n"+t("Accessibility: ","Προσβασιμότητα: ")+(GhostAssistService.isConnected()?t("authorized","εξουσιοδοτημένη"):t("not authorized","χωρίς εξουσιοδότηση"))
            +"\n"+t("Saved Quick Settings session: ","Αποθηκευμένη συνεδρία γρήγορων ρυθμίσεων: ")+(GhostQuickPrivacy.hasSnapshot(this)?t("restorable","με δυνατότητα επαναφοράς"):t("none","καμία"))
            +(localPrivacy.hasChanges()? "\n"+t("Older ADB session has saved changes. Restore those manually in system settings; this mode never connects to ADB.","Παλιά συνεδρία ADB έχει αποθηκευμένες αλλαγές. Επανέφερε χειροκίνητα από τις ρυθμίσεις· η λειτουργία αυτή δεν συνδέεται με ADB."):"")
            +(result.isEmpty()?"":"\n\n"+result));
    }
    @Override protected void onStart(){
        super.onStart();
        mockState.registerOnSharedPreferenceChangeListener(mockListener);
        refreshMock();
    }
    @Override protected void onStop(){
        mockState.unregisterOnSharedPreferenceChangeListener(mockListener);
        super.onStop();
    }
    @Override protected void onPause(){
        if(pendingQuickAuthorization!=null)returnedFromAuthorization=true;
        super.onPause();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused||!returnedFromAuthorization||pendingQuickAuthorization==null)return;
        awaitGhostConnection(10);
    }
    private void awaitGhostConnection(int remaining){
        if(!hasWindowFocus()||pendingQuickAuthorization==null||isFinishing()||isDestroyed())return;
        if(!GhostAssistService.isConnected()&&remaining>0){
            radioHandler.postDelayed(()->awaitGhostConnection(remaining-1),250);
            return;
        }
        boolean on=pendingQuickAuthorization;
        pendingQuickAuthorization=null;
        returnedFromAuthorization=false;
        if(GhostAssistService.isConnected())apply(on);
        else refresh(t("Enable Ghost accessibility assistance in Android first.",
            "Ενεργοποίησε πρώτα τη βοήθεια προσβασιμότητας Ghost στο Android."));
    }
    @Override protected void onResume(){super.onResume();if(saved!=null&&!radiosBusy&&!workingAdvanced&&!workingQuick)refresh("");}
    @Override protected void onDestroy(){if(workingQuick)GhostAssistService.cancelQuick();radioHandler.removeCallbacksAndMessages(null);super.onDestroy();}
}
