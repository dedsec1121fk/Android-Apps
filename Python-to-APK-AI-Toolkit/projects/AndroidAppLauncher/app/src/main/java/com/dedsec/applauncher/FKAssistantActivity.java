package com.dedsec.applauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.net.Uri;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.text.InputType;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** FK is an explicitly invoked, on-device command assistant; never a hot-mic service.
 * Offline recognition is preferred where Android offers it. A system recognition
 * provider can process voice online; users choose to proceed in that case.
 */
public final class FKAssistantActivity extends Activity implements TextToSpeech.OnInitListener {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private static final int MIC=4301;
    private SpeechRecognizer recognizer;
    private TextToSpeech speech;
    private TextView answer, privacy;
    private EditText command;
    private LinearLayout conversationView;
    private ScrollView conversationScroll;
    private int conversationEntries=0;
    private CheckBox readAloud, useAI;
    private FKCloudAI cloud;
    private FKOfflineAI offline;
    private CheckBox localAI;
    private static final int PICK_FK_MODEL=4302;
    private Button configureAI;
    private boolean greek;
    private boolean listening;
    private String wakeLanguage;
    private boolean pendingWakeVoice;
    private String pendingTypedPrompt;
    private String pendingWakeCommand;
    private boolean recognitionConsent=false;

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private String t(String en,String el){return greek?el:en;}
    private TextView text(String value,int size){
        TextView view=new TextView(this);
        view.setText(value);view.setTextColor(Color.WHITE);view.setTextSize(size);
        view.setPadding(dp(3),dp(8),dp(3),dp(8));
        return view;
    }
    private Button button(LinearLayout parent,String name,Runnable action){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);
        b.setTextColor(Color.WHITE);b.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(0xFF7C3AED));
        parent.addView(b,new LinearLayout.LayoutParams(-1,dp(51)));
        b.setOnClickListener(v->action.run());return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        cloud=new FKCloudAI(this);
        offline=new FKOfflineAI(this);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        getWindow().setStatusBarColor(0xFF0B0811);
        getWindow().setNavigationBarColor(0xFF0B0811);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(14),dp(18),dp(32));root.setBackgroundColor(0xFF100A1D);
        // The command editor must never steal initial focus: otherwise the
        // soft keyboard covers FK's voice, AI and permissions controls on
        // compact Android 8 phones.
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        scroll.addView(root);
        LauncherSafeInsets.apply(scroll);
        setContentView(scroll);
        getWindow().setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        root.addView(text("FK · "+t("Personal Assistant","Προσωπικός βοηθός"),26));
        root.addView(text(t("Say or type Hey FK followed by your request. Background wake listening is optional and visible.",
            "Πες ή γράψε Γεια FK και την εντολή σου. Η ακρόαση στο παρασκήνιο είναι προαιρετική και εμφανής."),14));
        command=new EditText(this);command.setSingleLine(false);
        command.setMinLines(2);command.setTextColor(Color.WHITE);
        command.setHintTextColor(0xFFBBAACF);
        command.setHint(t("e.g. Hey FK, open Camera",
            "π.χ. Γεια FK, άνοιξε κάμερα"));
        root.addView(command,new LinearLayout.LayoutParams(-1,dp(96)));
        button(root,t("Run typed command","Εκτέλεση εντολής"),()->
            execute(command.getText().toString(),true));
        button(root,t("Tap to speak","Πάτησε για ομιλία"),this::requestVoice);
        button(root,t("Stop speaking","Διακοπή εκφώνησης"),()->{if(speech!=null)speech.stop();});
        readAloud=new CheckBox(this);readAloud.setText(t("Speak FK's replies","Εκφώνηση απαντήσεων FK"));
        readAloud.setTextColor(Color.WHITE);readAloud.setChecked(true);
        root.addView(readAloud);
        localAI=new CheckBox(this);
        localAI.setText(t("Offline generative AI (small local model)","Τοπικό παραγωγικό AI (μικρό μοντέλο)"));
        localAI.setTextColor(Color.WHITE);root.addView(localAI);
        localAI.setChecked(offline.configured()&&offline.supported());
        localAI.setOnCheckedChangeListener((v,enabled)->{
            if(enabled&&!offline.configured()){localAI.setChecked(false);say(t("Import a CPU model first.","Εισήγαγε πρώτα μοντέλο CPU."));}
            else if(enabled&&useAI!=null)useAI.setChecked(false);
        });
        button(root,t("Download offline AI model","Λήψη μοντέλου AI εκτός σύνδεσης"),this::chooseOfflineModel);
        button(root,t("Import offline CPU model (.task, max 600 MiB)","Εισαγωγή μοντέλου CPU (.task, έως 600 MiB)"),()->{
            if(!offline.supported()){say(t("Offline inference requires 64-bit Android.","Απαιτείται Android 64 bit."));return;}
            if(offline.busy())return;
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try{startActivityForResult(pick,PICK_FK_MODEL);}catch(Exception e){say(e.getMessage());}
        });
        button(root,t("Ask offline AI (no commands executed)","Ερώτηση τοπικού AI (χωρίς εκτέλεση εντολών)"),()->{
            String raw=command.getText().toString().trim();String input=FKLocalIntents.wakeCommand(raw);if(input==null||input.isEmpty()){wakeHint();return;}addConversation(true,raw);askOffline(input);
        });
        button(root,t("Remove local model","Διαγραφή τοπικού μοντέλου"),()->{
            new AlertDialog.Builder(this).setTitle(t("Remove local model?","Διαγραφή μοντέλου;"))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                    if(offline.delete()){localAI.setChecked(false);say(t("Local model removed.","Το μοντέλο διαγράφηκε."));}
                    else say(t("FK is busy or removal failed.","Το FK είναι απασχολημένο ή η διαγραφή απέτυχε."));
                }).show();
        });
        root.addView(text(t("Use a trusted, small MediaPipe CPU-compatible .task model. No model is bundled; import once. Runs locally only and frees the engine after each answer. Not all phones/models are supported.","Χρησιμοποίησε μικρό αξιόπιστο μοντέλο CPU MediaPipe .task. Εισαγωγή μία φορά. Τοπική λειτουργία, αποδέσμευση μνήμης μετά την απάντηση. Δεν υποστηρίζονται όλες οι συσκευές."),12));
        useAI=new CheckBox(this);
        useAI.setText(t("Use conversational AI for questions (optional, online)",
            "Συνομιλία με AI για ερωτήσεις (προαιρετικό, online)"));
        useAI.setTextColor(Color.WHITE);
        useAI.setChecked(false);
        root.addView(useAI);
        useAI.setOnCheckedChangeListener((v,enabled)->{
            if(enabled)localAI.setChecked(false);
            if(enabled && !cloud.configured()){
                useAI.setChecked(false);
                showAISetup();
            }
        });
        button(root,t("Chat with your ChatGPT plan","Συνομιλία με τη συνδρομή ChatGPT"),()->startActivity(new Intent(this,FKPlanActivity.class)
            .putExtra("language",greek?"el":"en").putExtra("prompt",command.getText().toString())));
        button(root,t("Continue in ChatGPT","Συνέχεια στο ChatGPT"),this::continueInChatGPT);
        configureAI=button(root,t("Configure private AI key / privacy",
            "Ρύθμιση ιδιωτικού κλειδιού AI / απόρρητο"),this::showAISetup);
        button(root,t("Choose AI intelligence / cost","Επιλογή AI: ευφυΐα / κόστος"),
            this::showModelChooser);
        button(root,t("New AI conversation","Νέα συνομιλία AI"),()->{
            cloud.resetConversation();offline.clearHistory();
            if(conversationView!=null)conversationView.removeAllViews();
            conversationEntries=0;
            say(t("Conversation cleared on this device.",
                "Η συνομιλία καθαρίστηκε από τη μνήμη της συσκευής."));
        });
        root.addView(text(t("Optional AI requires your own OpenAI API key, "
            +"a separate billed API account and internet. Only the text you submit "
            +"and up to four recent questions/replies are sent to OpenAI when AI is enabled. "
            +"The key is encrypted by Android Keystore. AI can answer questions but "
            +"never performs device actions. ChatGPT subscriptions do not include API usage.",
            "Το AI απαιτεί προσωπικό κλειδί OpenAI API, ανεξάρτητη χρέωση "
            +"και διαδίκτυο. Αποστέλλεται μόνο το κείμενο που υποβάλλεις "
            +"και έως τέσσερα προηγούμενα ζεύγη ερωτήσεων/απαντήσεων, όταν ενεργοποιείται. "
            +"Το κλειδί κρυπτογραφείται στο Android Keystore. Το AI δεν εκτελεί "
            +"ενέργειες στη συσκευή. Η συνδρομή ChatGPT δεν περιλαμβάνει API."),12));
        answer=text(t("Try: Hey FK, battery / Hey FK, open Chrome",
            "Δοκίμασε: Γεια FK, μπαταρία / Γεια FK, άνοιξε Chrome"),14);
        root.addView(answer);
        root.addView(text(t("Conversation · saved only while FK is open",
            "Συνομιλία · μόνο όσο είναι ανοιχτό το FK"),15));
        conversationScroll=new ScrollView(this);
        conversationView=new LinearLayout(this);
        conversationView.setOrientation(LinearLayout.VERTICAL);
        conversationView.setPadding(dp(4),dp(4),dp(4),dp(4));
        conversationScroll.addView(conversationView);
        root.addView(conversationScroll,new LinearLayout.LayoutParams(-1,dp(200)));
        LinearLayout shortcuts=new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.HORIZONTAL);
        Button timeShortcut=new Button(this);
        timeShortcut.setText(t("Time","Ώρα"));
        timeShortcut.setAllCaps(false);
        timeShortcut.setTextColor(Color.WHITE);
        timeShortcut.setOnClickListener(v->command.setText(greek?"Γεια FK, time":"Hey FK, time"));
        shortcuts.addView(timeShortcut,new LinearLayout.LayoutParams(0,dp(52),1));
        Button batteryShortcut=new Button(this);
        batteryShortcut.setText(t("Battery","Μπαταρία"));
        batteryShortcut.setAllCaps(false);
        batteryShortcut.setTextColor(Color.WHITE);
        batteryShortcut.setOnClickListener(v->command.setText(greek?"Γεια FK, battery":"Hey FK, battery"));
        shortcuts.addView(batteryShortcut,new LinearLayout.LayoutParams(0,dp(52),1));
        Button helpShortcut=new Button(this);
        helpShortcut.setText(t("Help","Βοήθεια"));
        helpShortcut.setAllCaps(false);
        helpShortcut.setTextColor(Color.WHITE);
        helpShortcut.setOnClickListener(v->command.setText(greek?"Γεια FK, help":"Hey FK, help"));
        shortcuts.addView(helpShortcut,new LinearLayout.LayoutParams(0,dp(52),1));
        root.addView(shortcuts);
        button(root,t("Clear chat on this device","Καθαρισμός συνομιλίας"),()->{
            if(conversationView!=null)conversationView.removeAllViews();
            conversationEntries=0;
            cloud.resetConversation();offline.clearHistory();
            answer.setText(t("Chat cleared.","Η συνομιλία καθαρίστηκε."));
        });
        button(root,t("Open DedSec Transfer","Άνοιγμα DedSec Transfer"),()->
            startActivity(new Intent(this,DedSecTransferActivity.class)));
        button(root,t("Android account & device transfer settings",
            "Ρυθμίσεις μεταφοράς λογαριασμών / συσκευής"),this::openSystemBackup);
        privacy=text(t("Microphone permission is requested only when you tap to speak. "
           +"On-device speech recognition is preferred; if unavailable, the system recognizer "
           +"may send speech to its provider. Optional local background wake listening can be enabled from home; an ongoing notification allows stopping it. No audio is stored or automatically uploaded. "
           +"FK can open apps and system confirmation screens but cannot silently change protected settings.",
           "Ζητείται πρόσβαση μικροφώνου μόνο όταν πατήσεις για ομιλία. "
           +"Προτιμάται η αναγνώριση στη συσκευή· διαφορετικά η υπηρεσία του Android "
           +"ενδέχεται να στείλει ήχο στον πάροχό της. Προαιρετική τοπική ενεργοποίηση από την αρχική οθόνη, χωρίς "
           +"καταγραφή στο παρασκήνιο ή αυτόματη αποστολή δεδομένων."),12);
        root.addView(privacy);
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU){
            // No permission is requested at startup.
        }
        speech=new TextToSpeech(this,this);
        pendingTypedPrompt=getIntent().getStringExtra("fk_typed_prompt");getIntent().removeExtra("fk_typed_prompt");
        if(getIntent().getBooleanExtra("fk_wake_voice",false)){
            getIntent().removeExtra("fk_wake_voice");
            wakeLanguage=getIntent().getStringExtra("fk_wake_language");
            pendingWakeCommand=getIntent().getStringExtra("fk_wake_command");
            getIntent().removeExtra("fk_wake_command");
            pendingWakeVoice=true;
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(!hasFocus||isFinishing())return;
        if(pendingTypedPrompt!=null){String raw=pendingTypedPrompt;pendingTypedPrompt=null;command.setText(raw);execute(raw);return;}
        if(!pendingWakeVoice)return;
        pendingWakeVoice=false;
        if(pendingWakeCommand!=null && !pendingWakeCommand.isEmpty()){
            String input=pendingWakeCommand;pendingWakeCommand=null;
            command.setText(input);execute(input);return;
        }
        wakeHint();
    }
    @Override public void onInit(int status){
        if(status==TextToSpeech.SUCCESS && speech!=null){
            Locale locale=greek?new Locale("el","GR"):Locale.US;
            speech.setLanguage(locale);
            // Android has no standardized voice-gender metadata. Prefer an
            // installed voice explicitly named male, otherwise a lower pitch.
            android.speech.tts.Voice best=null;
            java.util.Set<android.speech.tts.Voice> voices=speech.getVoices();
            if(voices!=null)for(android.speech.tts.Voice v:voices){
                if(!locale.getLanguage().equals(v.getLocale().getLanguage())||v.isNetworkConnectionRequired())continue;
                String name=v.getName().toLowerCase(Locale.ROOT);
                if(name.matches(".*(?:^|[-_ ])male(?:$|[-_ ]).*")||name.contains("masculine")){best=v;break;}
            }
            if(best!=null)speech.setVoice(best);
            speech.setPitch(0.82f);speech.setSpeechRate(0.96f);
        }
    }

    private void continueInChatGPT(){
        String[] modes={t("Everyday question","Καθημερινή ερώτηση"),t("Work through a problem","Ανάλυση προβλήματος"),t("Create an image","Δημιουργία εικόνας"),t("Write a script","Δημιουργία σεναρίου")};
        new AlertDialog.Builder(this).setTitle(t("Copy prompt and open ChatGPT","Αντιγραφή ερωτήματος και άνοιγμα ChatGPT"))
            .setItems(modes,(dialog,index)->{
                String prompt=command.getText().toString().trim();
                if(!prompt.isEmpty()){
                    android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("FK",modes[index]+"\n"+prompt));
                }
                try{
                    Intent page=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://chatgpt.com/"));
                    android.os.Bundle extras=new android.os.Bundle();
                    extras.putBinder("android.support.customtabs.extra.SESSION",null);
                    page.putExtras(extras);
                    Intent probe=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.com/"));
                    android.content.ComponentName browser=probe.resolveActivity(getPackageManager());
                    if(browser!=null&&!"android".equals(browser.getPackageName()))page.setPackage(browser.getPackageName());
                    startActivity(page);
                }
                catch(android.content.ActivityNotFoundException missing){say(t("Install a browser to open ChatGPT","Χρειάζεται πρόγραμμα περιήγησης για το ChatGPT"));}
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void showModelChooser(){
        String[] labels=greek?
            new String[]{
                "Οικονομικό · GPT-6 Luna",
                "Ισορροπημένο · GPT-6.2 Sol",
                "Πιο ισχυρό · GPT-6.2 Astra (υψηλότερη χρέωση)"
            }:new String[]{
                "Economy · GPT-6 Luna",
                "Balanced · GPT-6.2 Sol",
                "More capable · GPT-6.2 Astra (higher usage cost)"
            };
        int selected=0;
        for(int i=0;i<FKCloudAI.MODELS.length;i++)
            if(FKCloudAI.MODELS[i].equals(cloud.model()))selected=i;
        new AlertDialog.Builder(this)
            .setTitle(t("AI model & API usage cost","Μοντέλο AI και κόστος API"))
            .setMessage(t("Choose the model used only when you enable AI and "
                +"submit a question. API usage is billed separately by the provider. "
                +"You can switch models or turn AI off at any time.",
                "Το μοντέλο χρησιμοποιείται μόνο όταν ενεργοποιείς το AI "
                +"και στέλνεις ερώτηση. Η χρήση χρεώνεται χωριστά από τον πάροχο. "
                +"Μπορείς να αλλάξεις μοντέλο ή να απενεργοποιήσεις το AI."))
            .setSingleChoiceItems(labels,selected,(dialog,index)->{
                cloud.setModel(FKCloudAI.MODELS[index]);
                dialog.dismiss();
                say(t("FK AI model: ","Μοντέλο FK AI: ")+labels[index]);
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private void showAISetup(){
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(8),dp(20),dp(8));
        TextView info=new TextView(this);
        info.setText(t("Use an OpenAI API key from your own billed developer account. "
            +"The key is never stored in source code or included in backup. "
            +"Only user-submitted text goes to the API, not microphone recordings. "
            +"You can delete the key at any time. Select the model separately; "
            +"stronger models cost more per request.",
            "Χρησιμοποίησε δικό σου κλειδί OpenAI API με ανεξάρτητη χρέωση. "
            +"Δεν μπαίνει στον πηγαίο κώδικα ή σε αντίγραφα. "
            +"Αποστέλλεται μόνο το κείμενο της εντολής, όχι ήχος. "
            +"Μπορείς να διαγράψεις το κλειδί όποτε θέλεις. Τα ισχυρότερα "
            +"μοντέλα ενδέχεται να κοστίζουν περισσότερο."));
        info.setTextColor(0xFFDDCFEE);info.setPadding(0,0,0,dp(12));
        body.addView(info);
        EditText key=new EditText(this);
        key.setHint(t("API key (hidden)","Κλειδί API (κρυφό)"));
        key.setInputType(InputType.TYPE_CLASS_TEXT |
            InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(key);
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle(t("FK AI settings","Ρυθμίσεις FK AI"))
            .setView(body)
            .setPositiveButton(t("Save encrypted key","Κρυπτογραφημένη αποθήκευση"),
                (d,w)->{
                    try{
                        cloud.saveKey(key.getText().toString());
                        useAI.setChecked(true);
                        say(t("AI is ready. You control when it is used.",
                            "Το AI είναι έτοιμο. Εσύ επιλέγεις πότε θα χρησιμοποιείται."));
                    }catch(Exception error){
                        useAI.setChecked(false);
                        say(t("Could not save the key. Check the value and try again.",
                            "Δεν αποθηκεύτηκε το κλειδί. Έλεγξέ το και δοκίμασε ξανά."));
                    }
                })
            .setNeutralButton(t("Delete key","Διαγραφή κλειδιού"),(d,w)->{
                cloud.clear();
                useAI.setChecked(false);
                say(t("API key and AI conversation deleted from FK.",
                    "Το κλειδί API και η συνομιλία διαγράφηκαν από το FK."));
            })
            .setNegativeButton(android.R.string.cancel,null)
            .create();
        dialog.show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_FK_MODEL||result!=RESULT_OK||data==null||data.getData()==null)return;
        answer.setText(t("Importing local model…","Εισαγωγή μοντέλου…"));
        offline.importModel(data.getData(),(value,error)->runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            if(error!=null)say(t("Model import failed: ","Αποτυχία εισαγωγής: ")+error);
            else{localAI.setChecked(true);say(t("Model imported. Ask a question to test it.","Το μοντέλο εισήχθη. Κάνε μία ερώτηση για δοκιμή."));}
        }));
    }
    private FKModelDownload activeDownload;
    private void chooseOfflineModel(){
        if(!offline.supported()||offline.busy()){say(t("Requires an idle 64-bit assistant.","Απαιτείται διαθέσιμος βοηθός 64 bit."));return;}
        new AlertDialog.Builder(this).setTitle(t("Offline AI · CPU","Τοπικό AI · CPU"))
            .setItems(FKModelDownload.CHOICES,(dialog,index)->new AlertDialog.Builder(this)
                .setTitle(FKModelDownload.CHOICES[index])
                .setMessage(t("Community model from diamondbelema on Hugging Face. Wi-Fi recommended. Keep 856 MiB free and this screen open. The verified download replaces the current model. Device compatibility varies.",
                    "Μοντέλο της κοινότητας από diamondbelema στο Hugging Face. Προτείνεται Wi-Fi. Κράτησε 856 MiB ελεύθερα και την οθόνη ανοιχτή. Μετά τον έλεγχο θα αντικατασταθεί το τρέχον μοντέλο. Η συμβατότητα διαφέρει ανά συσκευή."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(t("Download","Λήψη"),(d,w)->downloadOfflineModel(index)).show())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void downloadOfflineModel(int index){
        AlertDialog status=new AlertDialog.Builder(this).setTitle(FKModelDownload.CHOICES[index])
            .setMessage(t("Connecting…","Σύνδεση…")).setCancelable(false)
            .setNegativeButton(android.R.string.cancel,null).show();
        FKModelDownload download=new FKModelDownload(index,bytes->runOnUiThread(()->{
            if(!isDestroyed()&&status.isShowing())status.setMessage((bytes/1000000)+" MB");
        }));
        status.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{download.cancel();v.setEnabled(false);});
        activeDownload=download;
        offline.install(null,download,(value,error)->runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            activeDownload=null;
            status.dismiss();
            if(error!=null)say(t("Download failed: ","Αποτυχία λήψης: ")+error);
            else{localAI.setChecked(true);say(t("Model installed. Ask a question.","Εγκαταστάθηκε. Κάνε μια ερώτηση."));}
        }));
    }
    private void askOffline(String input){
        if(!offline.configured()||!offline.supported()){say(t("Import a compatible 64-bit CPU model first.","Εισήγαγε πρώτα συμβατό μοντέλο CPU 64 bit."));return;}
        if(offline.busy()){say(t("FK is already busy.","Το FK είναι απασχολημένο."));return;}
        answer.setText(t("FK is thinking locally…","Το FK σκέφτεται τοπικά…"));
        offline.ask(input,greek,(value,error)->runOnUiThread(()->{
            if(isDestroyed()||isFinishing())return;
            if(error!=null)say(t("Local AI error: ","Σφάλμα τοπικού AI: ")+error);
            else if(value!=null)say(value);
        }));
    }
    private void askConversationalAI(String input){
        if(!cloud.configured()){
            useAI.setChecked(false);
            showAISetup();return;
        }
        if(cloud.busy()){
            say(t("FK is already answering.","Το FK επεξεργάζεται άλλη ερώτηση."));
            return;
        }
        answer.setText(t("FK is answering online...",
            "Το FK απαντά μέσω διαδικτύου..."));
        cloud.ask(input,greek,(result,error)->runOnUiThread(()->{
            if(isFinishing() || isDestroyed())return;
            if(error!=null){
                say(t("AI connection error: ","Σφάλμα σύνδεσης AI: ")+error);
            }else if(result!=null) say(result);
        }));
    }
    private void addConversation(boolean user,String message){
        if(conversationView==null || message==null || message.isEmpty())return;
        TextView bubble=text(message,15);
        bubble.setPadding(dp(13),dp(9),dp(13),dp(9));
        bubble.setBackgroundColor(user?0xFF563391:0xFF261A38);
        bubble.setTextColor(Color.WHITE);
        LinearLayout wrapper=new LinearLayout(this);
        wrapper.setGravity(user?Gravity.END:Gravity.START);
        wrapper.addView(bubble,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,-2);
        row.topMargin=dp(6);
        conversationView.addView(wrapper,row);
        conversationEntries++;
        while(conversationEntries>24){
            conversationView.removeViewAt(0);
            conversationEntries--;
        }
        if(conversationScroll!=null)
            conversationScroll.post(()->conversationScroll.fullScroll(View.FOCUS_DOWN));
    }
    private void say(String message){
        if(answer!=null)answer.setText(message);
        addConversation(false,message);
        if(speech!=null && readAloud!=null && readAloud.isChecked())
            speech.speak(message,TextToSpeech.QUEUE_FLUSH,null,"fk-response");
    }
    private void requestVoice(){
        if(Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            !=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);
            return;
        }
        beginSpeechConsent();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==MIC){
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)beginSpeechConsent();
            else say(t("Microphone permission denied. Typed commands still work.",
                "Δεν δόθηκε άδεια μικροφώνου. Οι γραπτές εντολές λειτουργούν."));
        }
    }
    private void beginSpeechConsent(){
        if(!SpeechRecognizer.isRecognitionAvailable(this)){
            say(t("No speech recognizer installed. Type your commands.",
                "Δεν υπάρχει υπηρεσία αναγνώρισης φωνής. Γράψε την εντολή."));return;
        }
        boolean onDevice=Build.VERSION.SDK_INT>=31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        if(onDevice){startListening(true);return;}
        if(recognitionConsent){startListening(false);return;}
        new AlertDialog.Builder(this)
            .setTitle(t("System voice recognition","Αναγνώριση φωνής Android"))
            .setMessage(t("This phone does not expose an on-device recognition service. "
                +"The system speech provider may process your voice online. Continue?",
                "Δεν υπάρχει διαθέσιμη τοπική αναγνώριση. Ο πάροχος αναγνώρισης "
                +"μπορεί να επεξεργαστεί τη φωνή online. Συνέχεια;"))
            .setPositiveButton(t("Allow for this session","Ναι, για αυτή τη χρήση"),
                (d,w)->{recognitionConsent=true;startListening(false);})
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void startListening(boolean onDevice){
        if(listening)return;
        if(speech!=null)speech.stop();
        try{
            if(recognizer!=null){recognizer.destroy();recognizer=null;}
            recognizer=onDevice && Build.VERSION.SDK_INT>=31?
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this):
                SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                @Override public void onReadyForSpeech(Bundle parameters){
                    answer.setText(t("Listening...","Ακούω..."));
                }
                @Override public void onBeginningOfSpeech(){}
                @Override public void onRmsChanged(float value){}
                @Override public void onBufferReceived(byte[] bytes){}
                @Override public void onEndOfSpeech(){}
                @Override public void onError(int error){
                    listening=false;answer.setText(t("Recognition unavailable ("+error+"). Try again or type.",
                        "Η αναγνώριση δεν διατίθεται ("+error+"). Δοκίμασε ξανά ή γράψε."));
                }
                @Override public void onResults(Bundle results){
                    listening=false;
                    ArrayList<String> matches=results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION);
                    if(matches!=null && !matches.isEmpty()){
                        command.setText(matches.get(0));
                        execute(matches.get(0),true);
                    }else say(t("No speech detected.","Δεν αναγνωρίστηκε ομιλία."));
                }
                @Override public void onPartialResults(Bundle partial){}
                @Override public void onEvent(int event,Bundle params){}
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                wakeLanguage!=null?wakeLanguage:(greek?"el-GR":"en-US"));
            wakeLanguage=null;
            request.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            listening=true;recognizer.startListening(request);
        }catch(Exception error){
            listening=false;
            say(t("Voice service could not start: ","Δεν ξεκίνησε η φωνή: ")+error.getMessage());
        }
    }
    private void openSystemBackup(){
        try{startActivity(new Intent(Settings.ACTION_SETTINGS));}
        catch(Exception error){say(error.getMessage());}
    }
    private void launch(Intent intent){
        try{startActivity(intent);}
        catch(ActivityNotFoundException error){
            say(t("No app supports that action.","Δεν βρέθηκε κατάλληλη εφαρμογή."));
        }catch(SecurityException denied){
            say(t("Permission or system confirmation required.",
                "Απαιτείται άδεια ή επιβεβαίωση από το Android."));
        }
    }
    private boolean openApp(String target){
        String query=FKLocalIntents.normalize(target).replaceAll("[^\\p{L}\\p{N}]+","");
        if(query.isEmpty())return false;
        java.util.TreeMap<String,Runnable> exact=new java.util.TreeMap<>(),partial=new java.util.TreeMap<>();
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            if(LauncherAdvanced.prefs(this).getBoolean("removed_module_"+item.packageName,false))continue;
            String label=LauncherAdvanced.customLabel(this,"embedded:"+item.packageName,item.name);
            String name=FKLocalIntents.normalize(label).replaceAll("[^\\p{L}\\p{N}]+","");
            boolean alias=("offlinewebsite".equals(query)&&"com.dedsec.projectwebsite".equals(item.packageName));
            if(!alias&&!name.contains(query))continue;
            Runnable action=()->{Intent home=new Intent(this,HomeActivity.class);home.putExtra("fk_open_embedded",item.packageName);launch(home);};
            (alias||name.equals(query)?exact:partial).put(label+" (DedSec)",action);
        }
        PackageManager pm=getPackageManager();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(info.activityInfo==null||info.activityInfo.packageName.equals(getPackageName()))continue;
            String label=LauncherAdvanced.customLabel(this,info.activityInfo.packageName,String.valueOf(info.loadLabel(pm)));
            String name=FKLocalIntents.normalize(label).replaceAll("[^\\p{L}\\p{N}]+","");
            if(!name.contains(query))continue;
            Runnable action=()->{Intent open=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(info.activityInfo.packageName,info.activityInfo.name);
                if(!GhostAppLock.protect(this,info.activityInfo.packageName,()->launch(open)))launch(open);};
            (name.equals(query)?exact:partial).put(label+" ("+info.activityInfo.packageName+")",action);
        }
        java.util.TreeMap<String,Runnable> matches=exact.isEmpty()?partial:exact;
        if(matches.isEmpty())return false;
        if(matches.size()==1){matches.firstEntry().getValue().run();return true;}
        String[] labels=matches.keySet().toArray(new String[0]);
        new android.app.AlertDialog.Builder(this).setTitle(t("Which app?","Ποια εφαρμογή;")).setItems(labels,(d,i)->matches.get(labels[i]).run()).setNegativeButton(android.R.string.cancel,null).show();
        return true;
    }
    private boolean handleNaturalCommand(FKLocalIntents.Match match){
        if(match==null)return false;
        switch(match.action){
            case "calculate":
                try{say(FKCalculator.evaluate(match.value));}catch(RuntimeException e){say(t("Invalid calculation. Try (12 + 8) * 3 or 200 * 15%.","Μη έγκυρος υπολογισμός. Δοκίμασε (12 + 8) * 3 ή 200 * 15%."));}return true;
            case "stop_speaking":
                if(speech!=null)speech.stop();
                return true;
            case "convert":{
                String conversion=LauncherSearchTools.result(match.value.replace(',','.')
                    .replace(" σε "," to ").replace("κιλα","kg").replace("λιβρες","lb")
                    .replace("χιλιομετρα","km").replace("μιλια","mi").replace("λιτρα","l"));
                say(conversion!=null?conversion:t("Try convert 5 km to mi, 70 kg to lb, or 20 C to F.",
                    "Δοκίμασε μετέτρεψε 5 χιλιόμετρα σε μίλια ή 70 κιλά σε λίβρες."));
                return true;
            }
            case "copy_text":{
                if(match.value.isEmpty()||match.value.length()>2000){
                    say(t("Give me up to 2,000 characters to copy.","Δώσε έως 2.000 χαρακτήρες για αντιγραφή."));
                    return true;
                }
                android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                if(clipboard!=null){
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("FK",match.value));
                    say(t("Copied to the clipboard.","Αντιγράφηκε στο πρόχειρο."));
                }
                return true;
            }
            case "charging":{
                Intent battery=registerReceiver(null,new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int status=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
                if(status==BatteryManager.BATTERY_STATUS_CHARGING)say(t("The phone is charging.","Το κινητό φορτίζει."));
                else if(status==BatteryManager.BATTERY_STATUS_FULL)say(t("The battery is full.","Η μπαταρία είναι γεμάτη."));
                else if(status==BatteryManager.BATTERY_STATUS_DISCHARGING||status==BatteryManager.BATTERY_STATUS_NOT_CHARGING)
                    say(t("The phone is currently not charging.","Το κινητό δεν φορτίζει τώρα."));
                else say(t("Charging status is unavailable.","Η κατάσταση φόρτισης δεν είναι διαθέσιμη."));
                return true;
            }
            case "recent_apps":speakRecentApps();return true;
            case "app_info":showRequestedAppInfo(match.value);return true;
            case "bluetooth_status":{
                android.bluetooth.BluetoothManager manager=getSystemService(android.bluetooth.BluetoothManager.class);
                try{
                    android.bluetooth.BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
                    say(adapter==null?t("Bluetooth unavailable.","Το Bluetooth δεν είναι διαθέσιμο."):adapter.isEnabled()?t("Bluetooth is on.","Το Bluetooth είναι ενεργό."):t("Bluetooth is off.","Το Bluetooth είναι ανενεργό."));
                }catch(SecurityException denied){say(t("Allow Nearby devices to read Bluetooth status.","Επίτρεψε τις Κοντινές συσκευές για έλεγχο Bluetooth."));}
                return true;}
            case "location_status":{
                android.location.LocationManager manager=getSystemService(android.location.LocationManager.class);
                boolean enabled=manager!=null&&(android.os.Build.VERSION.SDK_INT>=28?manager.isLocationEnabled():
                    manager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)||manager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER));
                say(enabled?t("Location is on.","Η τοποθεσία είναι ενεργή."):t("Location is off.","Η τοποθεσία είναι ανενεργή."));return true;}
            case "network_settings":launch(new Intent(Settings.ACTION_WIRELESS_SETTINGS));return true;
            case "location_settings":launch(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));return true;
            case "notification_settings":launch(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));return true;
            case "accessibility_settings":launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return true;
            case "battery_settings":launch(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));return true;
            case "privacy_settings":launch(new Intent("android.settings.PRIVACY_SETTINGS"));return true;
            case "downloads":launch(new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS));return true;
            case "offline_help":say(t("Local commands and calculations work offline. Free-form answers require an imported compatible local model or optional online AI. I never run generated commands automatically.","Οι τοπικές εντολές και οι υπολογισμοί λειτουργούν εκτός σύνδεσης. Για ελεύθερη συνομιλία χρειάζεται συμβατό τοπικό μοντέλο ή προαιρετικό online AI."));return true;
            case "hello":
                say(t("Hello! Ask me something or try a phone command.",
                    "Γεια σου! Ρώτησέ με κάτι ή δώσε μια εντολή κινητού."));
                return true;
            case "thanks":
                say(t("You're welcome.","Παρακαλώ!"));return true;
            case "help":
                say(t("I can open installed apps, set a timer or alarm through Android, "
                    +"show the battery/time/date, open settings, camera or transfer, "
                    +"search the web and start navigation. Enable optional AI with your "
                    +"own API key for free-form conversations.",
                    "Μπορώ να ανοίγω εφαρμογές, να ρυθμίζω χρονόμετρο ή ξυπνητήρι "
                    +"μέσω Android, να λέω ώρα/ημερομηνία/μπαταρία, να ανοίγω "
                    +"κάμερα/ρυθμίσεις/μεταφορά, αναζήτηση και πλοήγηση. "
                    +"Με προαιρετικό κλειδί API μπορώ να κάνω κανονική συνομιλία."));
                return true;
            case "time":
                say(DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date()));
                return true;
            case "date":
                say(DateFormat.getDateInstance(DateFormat.FULL).format(new Date()));
                return true;
            case "battery":{
                BatteryManager battery=(BatteryManager)getSystemService(BATTERY_SERVICE);
                int percent=battery==null?-1:battery.getIntProperty(
                    BatteryManager.BATTERY_PROPERTY_CAPACITY);
                say(percent<0?t("Battery status unavailable.","Δεν υπάρχουν στοιχεία μπαταρίας."):
                    t("Your battery is at ","Η μπαταρία είναι στο ")+percent+"%.");
                return true;
            }
            case "launcher_settings":{
                Intent home=new Intent(this,HomeActivity.class);home.putExtra("fk_launcher_settings",true);launch(home);return true;}
            case "linux_vm":launch(new Intent(this,LinuxVirtualMachineActivity.class));return true;
            case "terminal":launch(new Intent(this,LocalTerminalActivity.class));return true;
            case "display":launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS));return true;
            case "permissions":launch(new Intent(this,LauncherPermissionsActivity.class));return true;
            case "phone_model":
                say(android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL+" · Android "+android.os.Build.VERSION.RELEASE+" · SDK "+android.os.Build.VERSION.SDK_INT);return true;
            case "app_inventory":{
                java.util.TreeSet<String> names=new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for(ResolveInfo info:getPackageManager().queryIntentActivities(query,0))names.add(String.valueOf(info.loadLabel(getPackageManager())));
                for(DedSecCatalog.Item item:DedSecCatalog.APPS)if(!LauncherAdvanced.prefs(this).getBoolean("removed_module_"+item.packageName,false))names.add(item.name);
                say(t("Available apps: ","Διαθέσιμες εφαρμογές: ")+String.join(", ",names));return true;}
            case "device_metrics":
                say(LauncherStatusStrip.summary(this,greek));return true;
            case "linux":
                launch(new Intent(this,LinuxVirtualMachineActivity.class));return true;
            case "desktop":
                launch(new Intent(this,LinuxVirtualMachineActivity.class));return true;
            case "transfer":
                launch(new Intent(this,DedSecTransferActivity.class));return true;
            case "wifi":
                launch(new Intent(Settings.ACTION_WIFI_SETTINGS));return true;
            case "bluetooth":
                launch(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));return true;
            case "airplane":
                launch(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS));return true;
            case "sound":
                launch(new Intent(Settings.ACTION_SOUND_SETTINGS));return true;
            case "settings":
                launch(new Intent(Settings.ACTION_SETTINGS));return true;
            case "camera":
                launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));return true;
            case "dial":
                launch(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+match.value)));
                say(t("Check the number and confirm the call in the Phone app.",
                    "Έλεγξε τον αριθμό και επιβεβαίωσε την κλήση στην εφαρμογή Τηλέφωνο."));
                return true;
            case "dial_invalid":
                say(t("Please give a phone number with 3–15 digits.",
                    "Δώσε αριθμό τηλεφώνου 3–15 ψηφίων."));return true;
            case "timer":
            case "timer_seconds":
                try {
                    int count=Integer.parseInt(match.value);
                    int seconds="timer_seconds".equals(match.action)?count:count*60;
                    Intent timer=new Intent(AlarmClock.ACTION_SET_TIMER);
                    timer.putExtra(AlarmClock.EXTRA_LENGTH,seconds);
                    timer.putExtra(AlarmClock.EXTRA_MESSAGE,"FK timer");
                    timer.putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                    launch(timer);
                }catch(NumberFormatException err){
                    say(t("Invalid timer length.","Μη έγκυρο χρονόμετρο."));
                }
                return true;
            case "timer_invalid":
                say(t("Specify a duration between one second and 24 hours.",
                    "Πες διάρκεια από ένα δευτερόλεπτο έως 24 ώρες."));return true;
            case "alarm":{
                String[] parts=match.value.split(":");
                try{
                    Intent alarm=new Intent(AlarmClock.ACTION_SET_ALARM);
                    alarm.putExtra(AlarmClock.EXTRA_HOUR,Integer.parseInt(parts[0]));
                    alarm.putExtra(AlarmClock.EXTRA_MINUTES,Integer.parseInt(parts[1]));
                    alarm.putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                    launch(alarm);
                }catch(NumberFormatException err){
                    say(t("Invalid alarm time.","Μη έγκυρη ώρα ξυπνητηριού."));
                }
                return true;
            }
            case "alarm_invalid":
                say(t("Try: set an alarm for 07:30.",
                    "Δοκίμασε: βάλε ξυπνητήρι στις 07:30."));return true;
            case "open_app":
                if(!openApp(match.value))
                    say(t("I couldn't find that installed app.",
                        "Δεν βρήκα αυτή την εγκατεστημένη εφαρμογή."));
                return true;
            case "search":
                launch(new Intent(Intent.ACTION_VIEW,Uri.parse(
                    "https://www.google.com/search?q="+Uri.encode(match.value))));
                return true;
            case "navigate":
                launch(new Intent(Intent.ACTION_VIEW,Uri.parse(
                    "geo:0,0?q="+Uri.encode(match.value))));
                return true;
            default:return false;
        }
    }
    private void speakRecentApps(){
        android.content.SharedPreferences prefs=LauncherAdvanced.prefs(this);
        java.util.TreeMap<String,String> labels=new java.util.TreeMap<>();
        java.util.Set<String> hidden=new java.util.HashSet<>(java.util.Arrays.asList(
            prefs.getString("hidden","").split("\\|")));
        PackageManager pm=getPackageManager();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(info.activityInfo!=null){
                String key=info.activityInfo.packageName;
                if(!hidden.contains(key)&&prefs.getLong("last_opened_"+key,0)>0)
                    labels.put(key,LauncherAdvanced.customLabel(this,key,String.valueOf(info.loadLabel(pm))));
            }
        }
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            if(LauncherAdvanced.prefs(this).getBoolean("removed_module_"+item.packageName,false))continue;
            String key="embedded:"+item.packageName;
            if(!hidden.contains(key)&&prefs.getLong("last_opened_"+key,0)>0)
                labels.put(key,LauncherAdvanced.customLabel(this,key,item.name));
        }
        ArrayList<String> keys=new ArrayList<>(labels.keySet());
        keys.sort((a,b)->Long.compare(prefs.getLong("last_opened_"+b,0),prefs.getLong("last_opened_"+a,0)));
        ArrayList<String> recent=new ArrayList<>();
        for(String key:keys){
            recent.add(labels.get(key));
            if(recent.size()==8)break;
        }
        say(recent.isEmpty()?t("Your launcher history is empty.","Το ιστορικό του launcher είναι κενό.")
            :t("Recently opened: ","Πρόσφατες εφαρμογές: ")+String.join(", ",recent));
    }
    private void showRequestedAppInfo(String target){
        PackageManager pm=getPackageManager();
        java.util.LinkedHashMap<String,String> matches=new java.util.LinkedHashMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(info.activityInfo==null)continue;
            String packageName=info.activityInfo.packageName;
            String label=LauncherAdvanced.customLabel(this,packageName,String.valueOf(info.loadLabel(pm)));
            if(FKLocalIntents.normalize(label).equals(target)||packageName.equals(target))matches.put(packageName,label);
        }
        if(matches.isEmpty()){
            say(t("Say the installed app’s exact name for app info.","Πες το ακριβές όνομα της εγκατεστημένης εφαρμογής."));
            return;
        }
        ArrayList<String> keys=new ArrayList<>(matches.keySet());
        if(keys.size()==1){openAppInfo(keys.get(0));return;}
        new AlertDialog.Builder(this).setTitle(t("Which app?","Ποια εφαρμογή;"))
            .setItems(keys.toArray(new String[0]),(d,n)->openAppInfo(keys.get(n)))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void openAppInfo(String packageName){
        launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+packageName)));
    }
    private void wakeHint(){answer.setText(t("Start each request with Hey FK or Γεια FK.","Ξεκίνα κάθε εντολή με Γεια FK ή Hey FK."));}
    private void execute(String raw){execute(raw,false);}
    private void execute(String raw,boolean explicitlySubmitted){
        String input=FKLocalIntents.wakeCommand(raw);
        if(input==null&&explicitlySubmitted&&raw!=null)input=raw.trim();
        if(input==null||input.isEmpty()){wakeHint();return;}
        addConversation(true,raw);
        if(handleNaturalCommand(FKLocalIntents.parse(input)))return;
        if(localAI!=null&&localAI.isChecked()){askOffline(input);return;}
        if(useAI!=null && useAI.isChecked()){askConversationalAI(input);return;}
        say(t("I couldn't match that request. Try Hey FK help, calculate 12 * 5, or open an app by name. For open-ended questions enable a local model or optional online AI.","Δεν αναγνώρισα το αίτημα. Δοκίμασε Γεια FK βοήθεια, υπολόγισε 12 * 5 ή άνοιξε μια εφαρμογή. Για ελεύθερες ερωτήσεις ενεργοποίησε τοπικό μοντέλο ή προαιρετικό online AI."));
    }
    @Override protected void onResume(){super.onResume();FKBackgroundWakeService.suspendForAssistant(this,true);}
    @Override protected void onPause(){
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
        listening=false;
        FKBackgroundWakeService.suspendForAssistant(this,false);
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(activeDownload!=null)activeDownload.cancel();
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
        if(speech!=null){speech.stop();speech.shutdown();speech=null;}
        super.onDestroy();
    }
}
