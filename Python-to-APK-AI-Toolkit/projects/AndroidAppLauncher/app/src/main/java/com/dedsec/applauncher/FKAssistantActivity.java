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
            execute(command.getText().toString()));
        button(root,t("Tap to speak","Πάτησε για ομιλία"),this::requestVoice);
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
                        execute(matches.get(0));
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
        String query=FKLocalIntents.normalize(target);
        if(query.isEmpty())return false;
        Intent lookup=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm=getPackageManager();
        for(ResolveInfo info:pm.queryIntentActivities(lookup,0)){
            if(info.activityInfo==null)continue;
            String name=FKLocalIntents.normalize(String.valueOf(info.loadLabel(pm)));
            if(name.equals(query) || name.contains(query)){
                Intent open=new Intent(Intent.ACTION_MAIN);
                open.addCategory(Intent.CATEGORY_LAUNCHER);
                open.setClassName(info.activityInfo.packageName,info.activityInfo.name);
                launch(open);return true;
            }
        }
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            if(FKLocalIntents.normalize(item.name).contains(query)){
                Intent home=new Intent(this,HomeActivity.class);
                home.putExtra("fk_open_embedded",item.packageName);
                launch(home);return true;
            }
        }
        return false;
    }
    private boolean handleNaturalCommand(FKLocalIntents.Match match){
        if(match==null)return false;
        switch(match.action){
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
                for(DedSecCatalog.Item item:DedSecCatalog.APPS)names.add(item.name);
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
                try {
                    int minutes=Integer.parseInt(match.value);
                    Intent timer=new Intent(AlarmClock.ACTION_SET_TIMER);
                    timer.putExtra(AlarmClock.EXTRA_LENGTH,minutes*60);
                    timer.putExtra(AlarmClock.EXTRA_MESSAGE,"FK timer");
                    timer.putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                    launch(timer);
                }catch(NumberFormatException err){
                    say(t("Invalid timer length.","Μη έγκυρο χρονόμετρο."));
                }
                return true;
            case "timer_invalid":
                say(t("Specify a time between 1 and 1,440 minutes.",
                    "Πες διάρκεια από 1 έως 1.440 λεπτά."));return true;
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
    private void wakeHint(){answer.setText(t("Start each request with Hey FK or Γεια FK.","Ξεκίνα κάθε εντολή με Γεια FK ή Hey FK."));}
    private void execute(String raw){
        String input=FKLocalIntents.wakeCommand(raw);
        if(input==null||input.isEmpty()){wakeHint();return;}
        addConversation(true,raw);
        if(localAI!=null&&localAI.isChecked()&&(input.endsWith("?")||input.endsWith(";")||input.toLowerCase(Locale.ROOT).matches("^(how|why|what|explain|write|generate|create|πώς|πως|γιατί|γιατι|τι|γράψε|γραψε|εξήγησε)\\b.*"))){askOffline(input);return;}
        if(handleNaturalCommand(FKLocalIntents.parse(input)))return;
        if(localAI!=null&&localAI.isChecked()){askOffline(input);return;}
        if(useAI!=null && useAI.isChecked()){askConversationalAI(input);return;}
        String v=input.toLowerCase(Locale.ROOT);
        if(v.equals("time")||v.contains("what time")||v.equals("ώρα")||v.contains("τι ώρα")){
            say(DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date()));return;
        }
        if(v.equals("date")||v.contains("today")||v.equals("ημερομηνία")||v.contains("σήμερα")){
            say(DateFormat.getDateInstance(DateFormat.FULL).format(new Date()));return;
        }
        if(v.contains("battery")||v.contains("μπαταρ")){
            BatteryManager battery=(BatteryManager)getSystemService(BATTERY_SERVICE);
            int percent=battery==null?-1:battery.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CAPACITY);
            say(percent<0?t("Battery unavailable.","Δεν υπάρχουν στοιχεία μπαταρίας."):
                t("Battery: ","Μπαταρία: ")+percent+"%");return;
        }
        if(v.equals("transfer")||v.contains("μεταφορά")||v.contains("μεταφερε")||
                v.contains("transfer phone")){
            launch(new Intent(this,DedSecTransferActivity.class));return;
        }
        if(v.contains("wi-fi")||v.contains("wifi")||v.contains("γουάι φάι")){
            launch(new Intent(Settings.ACTION_WIFI_SETTINGS));return;
        }
        if(v.equals("settings")||v.equals("ρυθμίσεις")||v.contains("open settings")){
            launch(new Intent(Settings.ACTION_SETTINGS));return;
        }
        if(v.contains("camera")||v.contains("κάμερα")){
            launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));return;
        }
        if(v.startsWith("call ")||v.startsWith("dial ")||v.startsWith("κάλεσε ")){
            String number=input.substring(input.indexOf(' ')+1).replaceAll("[^0-9+]","");
            if(number.isEmpty()){say(t("Say a phone number.","Πες έναν αριθμό."));return;}
            launch(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+number)));
            say(t("Dialer opened; confirm the call yourself.","Άνοιξε ο τηλεφωνητής· επιβεβαίωσε την κλήση."));return;
        }
        if(v.startsWith("timer ")||v.startsWith("χρονόμετρο ")){
            String number=v.replaceAll("[^0-9]","");
            if(number.isEmpty()){say(t("Try timer 5 for five minutes.","Δοκίμασε χρονόμετρο 5."));return;}
            try{
                int minutes=Integer.parseInt(number);
                if(minutes<1||minutes>1440)throw new NumberFormatException();
                Intent timer=new Intent(AlarmClock.ACTION_SET_TIMER);
                timer.putExtra(AlarmClock.EXTRA_LENGTH,minutes*60);
                timer.putExtra(AlarmClock.EXTRA_MESSAGE,"FK timer");
                timer.putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                launch(timer);return;
            }catch(NumberFormatException bad){
                say(t("Use a number from 1 to 1440.","Χρησιμοποίησε αριθμό 1–1440."));return;
            }
        }
        if(v.startsWith("alarm ")||v.startsWith("ξυπνητήρι ")){
            String tail=v.substring(v.indexOf(' ')+1).trim();
            String[] parts=tail.split("[:.]");
            try{
                int h=Integer.parseInt(parts[0]),m=parts.length>1?Integer.parseInt(parts[1]):0;
                if(h<0||h>23||m<0||m>59)throw new NumberFormatException();
                Intent alarm=new Intent(AlarmClock.ACTION_SET_ALARM);
                alarm.putExtra(AlarmClock.EXTRA_HOUR,h);
                alarm.putExtra(AlarmClock.EXTRA_MINUTES,m);
                alarm.putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                launch(alarm);return;
            }catch(NumberFormatException bad){
                say(t("Use alarm HH:MM, e.g. alarm 07:30.",
                    "Δώσε ώρα ΩΩ:ΛΛ, π.χ. ξυπνητήρι 07:30."));return;
            }
        }
        for(String prefix:new String[]{"open ","launch ","άνοιξε ","ανοιξε "})
            if(v.startsWith(prefix)){
                String target=input.substring(prefix.length());
                if(!openApp(target))
                    say(t("App not found. Check the app's name.",
                        "Δεν βρέθηκε εφαρμογή. Έλεγξε την ονομασία."));
                return;
            }
        for(String prefix:new String[]{"search ","αναζήτησε ","ψάξε "})
            if(v.startsWith(prefix)){
                String target=input.substring(prefix.length()).trim();
                if(!target.isEmpty()){
                    launch(new Intent(Intent.ACTION_VIEW,Uri.parse(
                        "https://www.google.com/search?q="+Uri.encode(target))));
                    return;
                }
            }
        for(String prefix:new String[]{"navigate ","directions ","πλοήγηση "})
            if(v.startsWith(prefix)){
                String target=input.substring(prefix.length()).trim();
                if(!target.isEmpty()){
                    launch(new Intent(Intent.ACTION_VIEW,Uri.parse(
                        "geo:0,0?q="+Uri.encode(target))));
                    return;
                }
            }

        if(useAI!=null && useAI.isChecked()){
            askConversationalAI(input);
            return;
        }
        say(t("FK currently handles app launching, clock, date, battery, camera, "
            +"Wi-Fi, Android settings, transfer, alarms, timers, dialer, search and navigation. "
            +"Use a supported command; no hidden AI service is running.",
            "Το FK υποστηρίζει εκκίνηση εφαρμογών, ώρα, ημερομηνία, μπαταρία, "
            +"κάμερα, Wi-Fi, ρυθμίσεις, μεταφορά, ξυπνητήρι, χρονόμετρο, κλήσεις "
            +"μέσω τηλεφωνητή, αναζήτηση και πλοήγηση. Δεν εκτελείται κρυφή υπηρεσία AI."));
    }
    @Override protected void onResume(){super.onResume();FKBackgroundWakeService.suspendForAssistant(this,true);}
    @Override protected void onPause(){
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
        listening=false;
        FKBackgroundWakeService.suspendForAssistant(this,false);
        super.onPause();
    }
    @Override protected void onDestroy(){
        if(recognizer!=null){recognizer.cancel();recognizer.destroy();recognizer=null;}
        if(speech!=null){speech.stop();speech.shutdown();speech=null;}
        super.onDestroy();
    }
}
