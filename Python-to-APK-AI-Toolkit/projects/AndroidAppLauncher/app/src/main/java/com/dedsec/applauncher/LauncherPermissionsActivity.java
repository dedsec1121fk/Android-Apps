package com.dedsec.applauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.ArrayList;

/** First-run permissions setup for the Launcher and embedded apps.
 * Each Android grant is optional and requested only after an explicit tap.
 * Never attempts to override restricted Accessibility or special app access.
 */
public final class LauncherPermissionsActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private LinearLayout body;
    @Override public void onBackPressed(){if(getIntent().getBooleanExtra("first_run_review",false)&&!getSharedPreferences("ui",MODE_PRIVATE).getBoolean("permission_review_v2_complete",false)){Toast.makeText(this,t("Review permissions and confirm below","Ελέγξτε τις άδειες και επιβεβαιώστε"),Toast.LENGTH_SHORT).show();return;}super.onBackPressed();}
    private boolean greek;
    private static final int NOTIFY=7201,MIC=7202,LOCATION=7203,
        CAMERA=7204,WIFI=7205,SMS=7206,COMMON=7207;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private String t(String en,String el){return greek?el:en;}
    private TextView text(String contents,int sp,int color){
        TextView view=new TextView(this);
        view.setText(contents);
        view.setTextColor(color);
        view.setTextSize(sp);
        return view;
    }
    private boolean granted(String permission){
        return Build.VERSION.SDK_INT<23 ||
            checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;
    }
    private boolean notificationAccess(){
        try{
            if(Build.VERSION.SDK_INT>=27){
                NotificationManager notifications=(NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
                if(notifications!=null){
                    return notifications.isNotificationListenerAccessGranted(
                        new ComponentName(this,LauncherNotificationDots.class));
                }
            }
            String listeners=Settings.Secure.getString(getContentResolver(),
                "enabled_notification_listeners");
            return listeners!=null &&
                listeners.contains(getPackageName()+"/");
        }catch(Exception error){return false;}
    }
    private boolean homeActive(){
        try{
            if(Build.VERSION.SDK_INT>=29){
                RoleManager roles=getSystemService(RoleManager.class);
                if(roles!=null && roles.isRoleHeld(RoleManager.ROLE_HOME))return true;
            }
            Intent home=new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo info=getPackageManager().resolveActivity(
                home,PackageManager.MATCH_DEFAULT_ONLY);
            return info!=null && info.activityInfo!=null &&
                getPackageName().equals(info.activityInfo.packageName);
        }catch(Exception ignored){return false;}
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        String configured=getSharedPreferences("ui",MODE_PRIVATE)
            .getString("language","");
        greek="el".equals(configured) ||
            (!"en".equals(configured) && "el".equals(
                getResources().getConfiguration().getLocales().get(0).getLanguage()));
        getWindow().setStatusBarColor(LauncherHardwareSkin.BLACK);
        getWindow().setNavigationBarColor(LauncherHardwareSkin.BLACK);
        ScrollView scroll=new ScrollView(this);
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),dp(22),dp(18),dp(38));
        body.setBackgroundColor(LauncherHardwareSkin.BLACK);
        scroll.addView(body);
        LauncherSafeInsets.apply(scroll);
        setContentView(scroll);
        render();
    }
    private Button action(String label,Runnable callback){
        Button btn=new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(14);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundTintList(ColorStateList.valueOf(0xFF7648D0));
        btn.setOnClickListener(v->callback.run());
        return btn;
    }
    private void addCard(String title,String why,boolean enabled,
                         String buttonLabel,Runnable callback){
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15),dp(13),dp(15),dp(13));
        GradientDrawable background=new GradientDrawable();
        background.setColor(LauncherHardwareSkin.PANEL);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1),0xFF554068);
        card.setBackground(background);
        card.addView(text(title,17,Color.WHITE));
        TextView status=text(enabled?t("Available / configured","Ενεργό / έτοιμο"):
            t("Optional — setup needed","Προαιρετικό — χρειάζεται ρύθμιση"),
            12,enabled?0xFF77E2AF:0xFFD3BDFF);
        status.setPadding(0,dp(4),0,dp(5));
        card.addView(status);
        TextView description=text(why,13,0xFFD9CFDF);
        card.addView(description);
        Button button=action(buttonLabel,callback);
        LinearLayout.LayoutParams buttonParams=new LinearLayout.LayoutParams(-1,dp(49));
        buttonParams.topMargin=dp(8);
        card.addView(button,buttonParams);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(11);
        body.addView(card,params);
    }
    private void openSetting(String activity){
        try{startActivity(new Intent(activity));}
        catch(Exception problem){startActivity(new Intent(Settings.ACTION_SETTINGS));}
    }
    private void permission(int code,String... permissions){
        if(Build.VERSION.SDK_INT>=23)requestPermissions(permissions,code);
    }
    /** Explicit opt-in for common features. Never batch sensitive SMS,
     * Accessibility, background location, or silent install privileges. */
    private void requestCommon(){
        if(Build.VERSION.SDK_INT<23)return;
        ArrayList<String> pending=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=33 &&
            !granted(Manifest.permission.POST_NOTIFICATIONS))
            pending.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!granted(Manifest.permission.RECORD_AUDIO))
            pending.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33 &&
            !granted(Manifest.permission.NEARBY_WIFI_DEVICES))
            pending.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        if(!granted(Manifest.permission.ACCESS_FINE_LOCATION)){
            pending.add(Manifest.permission.ACCESS_FINE_LOCATION);
            pending.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if(!granted(Manifest.permission.CAMERA))
            pending.add(Manifest.permission.CAMERA);
        if(pending.isEmpty()){
            Toast.makeText(this,t("All common grants are configured",
                "Τα βασικά δικαιώματα έχουν ήδη ρυθμιστεί"),
                Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle(t("Choose optional common permissions",
                "Προαιρετικά βασικά δικαιώματα"))
            .setMessage(t("Android may ask separately for microphone (FK), "
                +"camera (emergency tools), location and nearby Wi-Fi "
                +"(device discovery), and notifications. You may deny any of them. "
                +"SMS and Ghost-Mode Accessibility are NOT included.",
                "Το Android μπορεί να ζητήσει χωριστά μικρόφωνο (FK), "
                +"κάμερα (εργαλεία ανάγκης), τοποθεσία και κοντινό Wi-Fi "
                +"(συσκευές) και ειδοποιήσεις. Μπορείς να αρνηθείς "
                +"οποιαδήποτε άδεια. SMS και Προσβασιμότητα Ghost-Mode "
                +"ΔΕΝ περιλαμβάνονται."))
            .setPositiveButton(t("Ask Android","Αίτημα στο Android"),
                (dialog,which)->requestPermissions(
                    pending.toArray(new String[0]),COMMON))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private boolean batteryUnrestricted(){
        if(Build.VERSION.SDK_INT<23)return true;
        PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
        return power!=null && power.isIgnoringBatteryOptimizations(getPackageName());
    }
    private void appInfo(){
        Intent app=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:"+getPackageName()));
        try{startActivity(app);}
        catch(Exception problem){openSetting(Settings.ACTION_APPLICATION_SETTINGS);}
    }
    /**
     * Android 13+ deliberately blocks special Notification Listener and
     * Accessibility access for certain locally-installed APKs. No public
     * permission request can override this system restriction.
     */
    private void notificationRestrictedGuide(){
        new AlertDialog.Builder(this)
            .setTitle(t("Notification access — Android restricted settings",
                "Πρόσβαση ειδοποιήσεων — περιορισμένες ρυθμίσεις Android"))
            .setMessage(t(
                "If Android shows 'App was denied access', the normal notification "
                +"permission is not enough. For a locally installed TEST APK, "
                +"Android may require an additional manual approval. Only if you "
                +"trust the APK and want notification dots:\n\n"
                +"1. Open DedSec Launcher App info.\n"
                +"2. On supported phones tap the top-right ⋮ menu, then "
                +"'Allow restricted settings' and confirm on the phone.\n"
                +"3. Return here and open Notification access.\n"
                +"4. Select DedSec Launcher and enable access yourself.\n\n"
                +"Notification access can expose notification content. "
                +"It is optional; the Launcher works without it. "
                +"Some manufacturers omit the restricted-settings option.",
                "Αν το Android γράφει «App was denied access», δεν αρκεί η "
                +"συνηθισμένη άδεια ειδοποιήσεων. Σε APK εγκατεστημένο εκτός "
                +"καταστήματος ίσως απαιτείται πρόσθετη χειροκίνητη έγκριση. "
                +"Μόνο αν εμπιστεύεσαι το APK και θέλεις ενδείξεις ειδοποιήσεων:\n\n"
                +"1. Άνοιξε Πληροφορίες εφαρμογής DedSec Launcher.\n"
                +"2. Σε συμβατές συσκευές, μενού ⋮ > «Να επιτρέπονται "
                +"περιορισμένες ρυθμίσεις» και επιβεβαίωση.\n"
                +"3. Επέστρεψε και άνοιξε Πρόσβαση στις ειδοποιήσεις.\n"
                +"4. Επίλεξε DedSec Launcher και ενεργοποίησε εσύ την πρόσβαση.\n\n"
                +"Η πρόσβαση μπορεί να εμφανίζει περιεχόμενο ειδοποιήσεων. "
                +"Είναι προαιρετική και ο Launcher λειτουργεί χωρίς αυτή. "
                +"Σε ορισμένες συσκευές η επιλογή δεν υπάρχει."))
            .setPositiveButton(t("DedSec app info — step 1",
                "Πληροφορίες DedSec — βήμα 1"),(d,w)->appInfo())
            .setNeutralButton(t("Notification access — step 3",
                "Πρόσβαση ειδοποιήσεων — βήμα 3"),
                (d,w)->openSetting(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void restrictedGuide(){
        new AlertDialog.Builder(this)
            .setTitle(t("Android restricted Accessibility settings",
                "Περιορισμένες ρυθμίσεις Προσβασιμότητας Android"))
            .setMessage(t("Some sideloaded APKs show 'Controlled by restricted setting'. "
                +"If you trust this app and intentionally want Ghost-Mode's optional "
                +"Accessibility gestures, open Android App info for DedSec Launcher. "
                +"On supported devices, open the ⋮ menu and choose 'Allow restricted "
                +"settings'. Android will require your confirmation. Then return "
                +"to Settings > Accessibility > Downloaded apps and enable "
                +"Ghost-Mode manually. Menu names vary by manufacturer. "
                +"Accessibility can observe screen content and interact with "
                +"other applications, so do not enable it unless needed.",
                "Σε APK εκτός Play Store μπορεί να εμφανίζεται «Ελεγχόμενο από "
                +"περιορισμένη ρύθμιση». ΜΟΝΟ αν εμπιστεύεσαι την εφαρμογή και "
                +"θέλεις χειρονομίες Ghost-Mode: άνοιξε Πληροφορίες εφαρμογής "
                +"DedSec Launcher > μενού ⋮ > «Να επιτρέπονται περιορισμένες "
                +"ρυθμίσεις» (όπου υπάρχει). Επιβεβαίωσε στο Android και μετά "
                +"πήγαινε Ρυθμίσεις > Προσβασιμότητα > Εγκατεστημένες εφαρμογές "
                +"> Ghost-Mode. Οι ονομασίες διαφέρουν ανά συσκευή. "
                +"Η Προσβασιμότητα μπορεί να διαβάζει περιεχόμενο οθόνης και "
                +"να αλληλεπιδρά με εφαρμογές."))
            .setPositiveButton(t("Open DedSec app info","Πληροφορίες DedSec"),
                (d,w)->appInfo())
            .setNeutralButton(t("Open Accessibility","Άνοιγμα Προσβασιμότητας"),
                (d,w)->openSetting(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void render(){
        if(body==null)return;
        body.removeAllViews();
        TextView heading=text(t("DedSec permissions & setup","Δικαιώματα και αρχική ρύθμιση DedSec"),
            24,Color.WHITE);
        body.addView(heading);
        String installed="unknown";
        try{installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException ignored){}
        boolean is64=android.os.Process.is64Bit();
        TextView runtime=text("DedSec "+installed+" · Android "+Build.VERSION.RELEASE+
            " · SDK "+getApplicationInfo().targetSdkVersion+" · "+(is64?"64-bit":"32-bit"),
            12,0xFFBBAACF);
        runtime.setPadding(0,dp(4),0,dp(4));
        body.addView(runtime);

        if(!is64 && Build.SUPPORTED_64_BIT_ABIS.length>0){
            TextView abiWarning=text(t("This is a 32-bit build on a 64-bit device. Install the arm64-v8a build on ARM64 phones (or x86_64 on compatible emulators).",
                "Έχει εγκατασταθεί έκδοση 32-bit σε συσκευή 64-bit. Εγκατέστησε την έκδοση arm64-v8a για κινητά ARM64 (ή x86_64 για συμβατούς εξομοιωτές)."),13,0xFFFFDCB3);
            body.addView(abiWarning);
        }
        TextView intro=text(t("Choose only the features you use. Android asks for "
            +"each sensitive permission separately. The Launcher can run without "
            +"camera, microphone, location, SMS, or Accessibility permissions.",
            "Επέλεξε μόνο τις λειτουργίες που χρησιμοποιείς. Το Android ζητά "
            +"χωριστά κάθε ευαίσθητη άδεια. Ο Launcher λειτουργεί και χωρίς "
            +"κάμερα, μικρόφωνο, τοποθεσία, SMS ή Προσβασιμότητα."),
            13,0xFFE2D5EF);
        intro.setPadding(0,dp(8),0,dp(16));
        body.addView(intro);
        addCard(t("Root access (Magisk)","Πρόσβαση root (Magisk)"),
            t("Optional superuser access for the entire launcher UID. Approval is managed by Magisk, not Android runtime permissions.",
              "Προαιρετική πρόσβαση root για το UID του launcher. Η έγκριση γίνεται από το Magisk."),
            false,t("Request root access","Αίτημα πρόσβασης root"),
            ()->{getSharedPreferences("launcher",MODE_PRIVATE).edit().putBoolean("root_review_v386",true).apply();com.dedsec.fileexplorer.RootEntry.request(this,greek);});
        // Sideloaded Android 13+ installs cannot directly enable
        // Notification Listener or Accessibility. Put the *manual*
        // app-information step before either sensitive setting, and let users
        // explicitly opt out. Do not show a false permission-granted status.
        if(Build.VERSION.SDK_INT>=33 &&
            (!notificationAccess() || !GhostAssistService.isConnected())){
            TextView restriction=text(t(
                "Android 13+ restricted settings: notification access and " +
                "Ghost-Mode Accessibility may show \"App was denied access\". " +
                "These are optional. If you trust this APK and need either " +
                "feature, review Android App info → ⋮ → Allow restricted " +
                "settings (when available), then approve the individual " +
                "service in Android Settings. The app cannot enable it for you.",
                "Περιορισμένες ρυθμίσεις Android 13+: η πρόσβαση ειδοποιήσεων " +
                "και η Προσβασιμότητα Ghost-Mode μπορεί να εμφανίζουν " +
                "«App was denied access». Είναι προαιρετικές. Μόνο αν " +
                "εμπιστεύεσαι το APK και χρειάζεσαι τη λειτουργία, άνοιξε " +
                "Πληροφορίες εφαρμογής → ⋮ → Να επιτρέπονται περιορισμένες " +
                "ρυθμίσεις (όπου υπάρχει) και μετά επίλεξε την αντίστοιχη " +
                "υπηρεσία στο Android. Η εφαρμογή δεν μπορεί να τις εγκρίνει."
                ),13,0xFFFFDCB3);
            restriction.setPadding(dp(12),dp(12),dp(12),dp(12));
            GradientDrawable restrictedBackground=new GradientDrawable();
            restrictedBackground.setColor(0xFF30223E);
            restrictedBackground.setCornerRadius(dp(12));
            restriction.setBackground(restrictedBackground);
            body.addView(restriction);
            Button appDetails=action(t("Open Android App info — review first",
                "Πληροφορίες εφαρμογής Android — έλεγχος πρώτα"),
                this::appInfo);
            LinearLayout.LayoutParams detailsParams=
                new LinearLayout.LayoutParams(-1,dp(50));
            detailsParams.topMargin=dp(7);
            detailsParams.bottomMargin=dp(16);
            body.addView(appDetails,detailsParams);
        }
        Button common=action(t("Review / request common permissions",
            "Έλεγχος / αίτημα βασικών δικαιωμάτων"),this::requestCommon);
        LinearLayout.LayoutParams commonParams=new LinearLayout.LayoutParams(-1,dp(52));
        commonParams.bottomMargin=dp(17);
        body.addView(common,commonParams);
        addCard(t("Default Home launcher","Προεπιλεγμένη αρχική οθόνη"),
            t("Allows DedSec to open when Home is pressed.",
              "Το DedSec ανοίγει με το κουμπί Αρχικής."),
            homeActive(),t("Choose default Home","Επιλογή προεπιλεγμένης"),
            ()->openSetting(Settings.ACTION_HOME_SETTINGS));
        addCard(t("Notification badges (restricted on some APKs)",
                     "Ενδείξεις ειδοποιήσεων (πιθανός περιορισμός Android)"),
            t("If Android denies access, use the manual App info guide first. "
                +"Optional: the home screen still works without notification access.",
              "Αν το Android αρνηθεί την πρόσβαση, ακολούθησε πρώτα τον "
                +"οδηγό Πληροφοριών εφαρμογής. Η αρχική λειτουργεί και χωρίς αυτή."),
            notificationAccess(),t("Notification access guide",
                "Οδηγός πρόσβασης ειδοποιήσεων"),
            ()->{
                if(notificationAccess()){
                    Toast.makeText(this,t("Notification listener is already enabled",
                        "Η πρόσβαση ειδοποιήσεων είναι ήδη ενεργή"),
                        Toast.LENGTH_SHORT).show();
                }else notificationRestrictedGuide();
            });
        if(Build.VERSION.SDK_INT>=33)
            addCard(t("App notifications","Ειδοποιήσεις εφαρμογής"),
                t("For reminders, background job status and supported integrated tools.",
                  "Για υπενθυμίσεις και ενημερώσεις εργασιών των εργαλείων."),
                granted(Manifest.permission.POST_NOTIFICATIONS),
                t("Ask notification permission","Αίτημα άδειας ειδοποιήσεων"),
                ()->permission(NOTIFY,Manifest.permission.POST_NOTIFICATIONS));
        addCard(t("FK voice assistant","Φωνητικός βοηθός FK"),
            t("Microphone for tap-to-speak or an explicitly enabled local wake session. FK stops listening when you leave the home screen.",
              "Μικρόφωνο για ομιλία ή ενεργοποιημένη τοπική ακρόαση. Το FK σταματά όταν φύγεις από την αρχική οθόνη."),
            granted(Manifest.permission.RECORD_AUDIO),
            t("Ask microphone permission","Αίτημα άδειας μικροφώνου"),
            ()->permission(MIC,Manifest.permission.RECORD_AUDIO));
        addCard(t("Location for nearby devices","Τοποθεσία για κοντινές συσκευές"),
            t("Needed only for supported device discovery or an emergency feature.",
              "Μόνο για εντοπισμό συσκευών ή λειτουργία ανάγκης."),
            granted(Manifest.permission.ACCESS_FINE_LOCATION),
            t("Ask location permission","Αίτημα άδειας τοποθεσίας"),
            ()->permission(LOCATION,Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION));
        if(Build.VERSION.SDK_INT>=33){
            addCard(t("Nearby Wi-Fi devices","Κοντινές συσκευές Wi-Fi"),
                t("Optional for Device Finder and LAN tools.",
                  "Προαιρετικό για Device Finder και εργαλεία LAN."),
                granted(Manifest.permission.NEARBY_WIFI_DEVICES),
                t("Ask nearby Wi-Fi access","Αίτημα πρόσβασης Wi-Fi"),
                ()->permission(WIFI,Manifest.permission.NEARBY_WIFI_DEVICES));
        }
        addCard(t("Camera for emergency tools","Κάμερα εργαλείων ανάγκης"),
            t("Optional. Ghost-Mode's privacy toggles do not require camera access.",
              "Προαιρετικό. Οι διακόπτες απορρήτου Ghost-Mode δεν χρειάζονται κάμερα."),
            granted(Manifest.permission.CAMERA),
            t("Ask camera permission","Αίτημα άδειας κάμερας"),
            ()->permission(CAMERA,Manifest.permission.CAMERA));
        addCard(t("Emergency SMS","SMS έκτακτης ανάγκης"),
            t("Highly sensitive. Use only for an emergency workflow you configure "
                +"and test with consenting contacts. No silent messages are sent.",
                "Ευαίσθητη άδεια. Μόνο για ενέργεια ανάγκης που ρυθμίζεις και "
                +"δοκιμάζεις με συναινούντες παραλήπτες. Δεν στέλνονται κρυφά SMS."),
            granted(Manifest.permission.SEND_SMS),
            t("Review SMS permission","Έλεγχος άδειας SMS"),()->
                new AlertDialog.Builder(this)
                    .setTitle(t("Emergency SMS permission","Άδεια SMS ανάγκης"))
                    .setMessage(t("Only enable this if you intend to configure "
                        +"and test DedSec's emergency messaging with consenting contacts.",
                        "Ενεργοποίησέ το μόνο αν πρόκειται να ρυθμίσεις και να "
                        +"δοκιμάσεις μηνύματα ανάγκης με συναινούντες παραλήπτες."))
                    .setPositiveButton(t("Request SMS","Αίτημα SMS"),
                        (d,w)->permission(SMS,Manifest.permission.SEND_SMS))
                    .setNegativeButton(android.R.string.cancel,null).show());
        addCard(t("Ghost-Mode Accessibility (optional)",
                    "Προσβασιμότητα Ghost-Mode (προαιρετική)"),
            t("Cannot be granted by an app. On sideloaded APKs Android may "
                +"restrict it; manual verification is required.",
                "Δεν δίνεται αυτόματα. Στα APK εκτός καταστήματος το Android "
                +"μπορεί να την περιορίζει και απαιτείται χειροκίνητη έγκριση."),
            GhostAssistService.isConnected(),
            t("Ghost-Mode Accessibility guide",
                "Οδηγός Προσβασιμότητας Ghost-Mode"),
            ()->{
                if(GhostAssistService.isConnected()){
                    Toast.makeText(this,t("Ghost-Mode Accessibility is enabled",
                        "Η Προσβασιμότητα Ghost-Mode είναι ενεργή"),
                        Toast.LENGTH_SHORT).show();
                }else restrictedGuide();
            });
        if(Build.VERSION.SDK_INT>=26){
            addCard(t("Installing verified APK updates","Εγκατάσταση ελεγμένων ενημερώσεων APK"),
                t("Only needed when you choose to install a downloaded update. "
                    +"Android must approve DedSec as an APK installation source. "
                    +"You still confirm each installation.",
                    "Μόνο όταν επιλέγεις εγκατάσταση ενημέρωσης. "
                    +"Το Android πρέπει να εγκρίνει το DedSec ως πηγή APK "
                    +"και επιβεβαιώνεις κάθε εγκατάσταση."),
                getPackageManager().canRequestPackageInstalls(),
                t("Open install source settings","Ρυθμίσεις εγκατάστασης APK"),
                ()->{
                    try{
                        Intent source=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:"+getPackageName()));
                        startActivity(source);
                    }catch(Exception problem){appInfo();}
                });
        }
        if(Build.VERSION.SDK_INT>=23){
            addCard(t("Battery optimization (optional)","Βελτιστοποίηση μπαταρίας (προαιρετική)"),
                t("Only useful for supported long-running DedSec operations. "
                    +"Disabling optimization may increase battery drain. "
                    +"Android must approve it through Settings.",
                    "Χρήσιμο μόνο για παρατεταμένες εργασίες DedSec. "
                    +"Η εξαίρεση μπορεί να αυξήσει την κατανάλωση μπαταρίας. "
                    +"Η έγκριση γίνεται μόνο από τις Ρυθμίσεις Android."),
                batteryUnrestricted(),
                t("Open battery settings","Ρυθμίσεις μπαταρίας"),
                ()->openSetting(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
        addCard(t("Photos & files for Transfer","Φωτογραφίες και αρχεία Transfer"),
            t("No blanket storage permission. Android's file picker grants only "
                +"the photos or documents you select.",
                "Δεν απαιτείται γενική άδεια αποθήκευσης. Ο επιλογέας Android "
                +"επιτρέπει πρόσβαση μόνο στα αρχεία που διαλέγεις."),
            true,t("Open Transfer","Άνοιγμα Transfer"),
            ()->startActivity(new Intent(this,DedSecTransferActivity.class)));
        Button done=action(t("Done / return to Launcher","Τέλος / επιστροφή στον Launcher"),
            ()->{getSharedPreferences("ui",MODE_PRIVATE).edit().putBoolean("permission_review_v2_complete",true).commit();if(getIntent().getBooleanExtra("first_run_review",false)){startActivity(new Intent(this,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));}finish();});
        body.addView(done,new LinearLayout.LayoutParams(-1,dp(54)));
    }
    @Override protected void onResume(){super.onResume();render();}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        render();
        boolean allowed=results.length>0;
        for(int result:results)if(result!=PackageManager.PERMISSION_GRANTED)allowed=false;
        Toast.makeText(this,allowed?t("Permission granted","Η άδεια δόθηκε"):
            t("Permission not granted — feature remains optional",
                "Η άδεια δεν δόθηκε — η λειτουργία παραμένει προαιρετική"),
            Toast.LENGTH_SHORT).show();
    }
}
