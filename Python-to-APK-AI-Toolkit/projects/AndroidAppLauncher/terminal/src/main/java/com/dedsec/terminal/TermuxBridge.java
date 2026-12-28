package com.dedsec.terminal;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import java.util.UUID;
import java.lang.ref.WeakReference;
import java.util.HashMap;

/** The official Termux intent protocol. Only local UI may submit a reviewed command. */
final class TermuxBridge {
    private static final String PKG="com.termux", PERMISSION=PKG+".permission.RUN_COMMAND";
    private static final String PREFIX=PKG+".RUN_COMMAND";
    private static final String[] PACKAGES={PKG,PKG+".api",PKG+".window",PKG+".widget",PKG+".styling",PKG+".boot",PKG+".tasker"};
    private static final String[] LABELS={"Termux","Termux:API","Termux:Float","Termux:Widget","Termux:Styling","Termux:Boot","Termux:Tasker"};
    private final TerminalActivity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final HashMap<String,WeakReference<TermuxBridge>> requests=new HashMap<>();
    private PendingIntent pending;
    private String token;
    TermuxBridge(TerminalActivity a){activity=a;}
    private String t(String en,String el){return activity.t(en,el);}
    private boolean installed(String pkg){
        try{return activity.getPackageManager().getApplicationInfo(pkg,0).enabled;}
        catch(PackageManager.NameNotFoundException e){return false;}
    }
    private void open(String pkg){
        Intent i=activity.getPackageManager().getLaunchIntentForPackage(pkg);
        if(i==null)i=installed(pkg)?new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg)):
            new Intent(Intent.ACTION_VIEW,Uri.parse("https://f-droid.org/packages/"+pkg+"/"));
        try{activity.startActivity(i);}catch(RuntimeException e){message(t("Cannot open this app","Αδυναμία ανοίγματος"));}
    }
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    void show(){
        String[] items={t("Open Termux","Άνοιγμα Termux"),t("Packages · pkg","Πακέτα · pkg"),
            t("Run a command","Εκτέλεση εντολής"),t("Companion apps","Πρόσθετα"),t("Connection settings","Ρυθμίσεις σύνδεσης"),t("Live Termux session","Ζωντανή συνεδρία Termux"),
            t("Attach in Termux","Συνέχεια στο Termux")};
        new AlertDialog.Builder(activity).setTitle("Termux").setItems(items,(d,i)->{
            switch(i){
                case 0:open(PKG);break;
                case 1:packages();break;
                case 2:review("");break;
                case 3:companions();break;
                case 5:live();break;
                case 6:new AlertDialog.Builder(activity).setTitle(items[6]).setItems(slots(),(dialog,index)->attach(index+1)).show();break;
                default:setup();
            }
        }).show();
    }
    void attach(int slot){
        review("tmux -L dedsec attach -t ="+TermuxSession.name(slot));
    }
    private String[] slots(){
        String[] result=new String[4];
        for(int i=1;i<=4;i++)result[i-1]=(activity.hasTermuxTab(i)?"● ":"")+"Termux "+i+" · "+TermuxSession.name(i);
        return result;
    }
    void live(){live(1);}
    void live(int preferred){
        if(!installed(PKG)||activity.checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED){
            setup();return;
        }
        if(!"com.dedsec.terminal".equals(activity.getPackageName())){
            review("tmux -L dedsec new-session -A -s terminal");return;
        }
        LinearLayout form=new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int inset=(int)(22*activity.getResources().getDisplayMetrics().density);
        form.setPadding(inset,0,inset,0);
        Spinner selector=new Spinner(activity);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,slots());
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        selector.setAdapter(adapter);
        selector.setSelection(preferred-1);
        selector.setContentDescription(t("Termux session","Συνεδρία Termux"));
        form.addView(selector,new LinearLayout.LayoutParams(-1,-2));
        new AlertDialog.Builder(activity).setView(form).setTitle(t("Open a Termux session?","Άνοιγμα συνεδρίας Termux;"))
            .setMessage(t("This opens or resumes a tmux shell with your Termux files, packages and permissions. Keys go to Termux. Closing the tab detaches it. Type exit to stop the shell. Requires tmux in Termux.",
                "Άνοιγμα ή συνέχιση κελύφους tmux με αρχεία, πακέτα και άδειες Termux. Το κείμενο στέλνεται στο Termux. Το κλείσιμο της καρτέλας αποσυνδέει την προβολή. Γράψε exit για τερματισμό. Απαιτείται tmux στο Termux."))
            .setPositiveButton(t("Start session","Έναρξη συνεδρίας"),(d,w)->activity.startTermuxTab(selector.getSelectedItemPosition()+1))
            .setNeutralButton(t("Install tmux","Εγκατάσταση tmux"),(d,w)->review("pkg install tmux"))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    void unavailable(String issue){
        new AlertDialog.Builder(activity).setTitle(t("Termux did not connect","Αποτυχία σύνδεσης Termux"))
            .setMessage(issue+"\n\n"+t("Open Termux and check tmux -V. Install tmux in Termux if needed. Check Run commands and allow-external-apps, then start a new session. No input was sent to a different shell.",
                "Άνοιξε το Termux και έλεγξε το tmux -V. Εγκατάστησε το tmux εκεί αν χρειάζεται. Έλεγξε την άδεια εκτέλεσης και το allow-external-apps και ξεκίνησε νέα συνεδρία. Δεν στάλθηκε κείμενο σε άλλο κέλυφος."))
            .setNeutralButton(t("Install tmux","Εγκατάσταση tmux"),(d,w)->review("pkg install tmux"))
            .setPositiveButton(t("Settings","Ρυθμίσεις"),(d,w)->setup())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void companions(){
        String[] entries=new String[PACKAGES.length];
        PackageManager pm=activity.getPackageManager();
        for(int i=0;i<entries.length;i++){
            String pkg=PACKAGES[i];
            entries[i]=LABELS[i]+" · "+(!installed(pkg)?t("Get","Λήψη"):
                !installed(PKG)?t("Needs Termux","Χρειάζεται Termux"):
                pm.checkSignatures(PKG,pkg)==PackageManager.SIGNATURE_MATCH?
                    t("Installed","Εγκατεστημένο"):t("Signature mismatch","Διαφορετική υπογραφή"));
        }
        new AlertDialog.Builder(activity).setTitle(t("Use one source for all plugins","Μία πηγή για όλα τα πρόσθετα"))
            .setItems(entries,(d,i)->open(PACKAGES[i])).show();
    }
    private void setup(){
        new AlertDialog.Builder(activity).setTitle("Termux · RUN_COMMAND")
            .setMessage(t("Open Termux once. Only if you trust this app, grant Run commands and set allow-external-apps=true in ~/.termux/termux.properties, then run termux-reload-settings. This permits approved apps to use your Termux files and packages. Disable it when finished.",
                "Άνοιξε πρώτα το Termux. Μόνο αν εμπιστεύεσαι την εφαρμογή, δώσε άδεια εκτέλεσης και γράψε allow-external-apps=true στο ~/.termux/termux.properties. Εκτέλεσε termux-reload-settings. Οι εξουσιοδοτημένες εφαρμογές αποκτούν πρόσβαση στα αρχεία και πακέτα Termux. Απενεργοποίησέ το όταν τελειώσεις."))
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton("Termux",(d,w)->open(PKG))
            .setPositiveButton(t("Permission","Άδεια"),(d,w)->{
                if(!installed(PKG)){open(PKG);return;}
                if(activity.checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED)
                    activity.requestPermissions(new String[]{PERMISSION},743);
                else activity.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+activity.getPackageName())));
            }).show();
    }
    private void packages(){
        String[] actions={"pkg list-installed","pkg search ","pkg show ","pkg install ","pkg uninstall ","pkg update","pkg upgrade","pkg install tmux","pkg install termux-api","termux-info","termux-battery-status","termux-setup-storage"};
        new AlertDialog.Builder(activity).setTitle("Termux · pkg").setItems(actions,(d,i)->review(actions[i])).show();
    }
    private void review(String initial){
        if(!installed(PKG)||activity.checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED){setup();return;}
        EditText command=new EditText(activity);
        command.setSingleLine();command.setSaveEnabled(false);
        command.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        command.setText(initial);command.setSelection(initial.length());
        command.setHint("pkg list-installed");
        boolean standalone="com.dedsec.terminal".equals(activity.getPackageName());
        AlertDialog.Builder prompt=new AlertDialog.Builder(activity).setTitle(t("Run inside Termux","Εκτέλεση στο Termux"))
            .setMessage(!standalone?t("The command opens in Termux and uses its files and permissions.","Η εντολή ανοίγει στο Termux και χρησιμοποιεί τα αρχεία και τις άδειές του."):t("Uses Termux permissions and files. Choose Interactive for installs and prompts. Capture runs once without input and sends output back here.",
                "Χρήση αρχείων και αδειών Termux. Για εγκαταστάσεις επίλεξε Διαδραστικά. Η Επιστροφή εξόδου εκτελεί μία φορά χωρίς εισαγωγή."))
            .setView(command).setNegativeButton(android.R.string.cancel,null)

            .setPositiveButton(t("Interactive","Διαδραστικά"),(d,w)->confirm(command.getText().toString(),false));
        if(standalone)prompt.setNeutralButton(t("Capture","Επιστροφή εξόδου"),(d,w)->confirm(command.getText().toString(),true));
        prompt.show();
    }
    private void confirm(String text,boolean capture){
        if(text.trim().isEmpty()||text.length()>4096||text.matches("(?s).*[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069].*")){
            message(t("Enter one command","Γράψε μία εντολή"));return;
        }
        new AlertDialog.Builder(activity).setTitle(t("Confirm Termux command","Επιβεβαίωση εντολής Termux"))
            .setMessage(text).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Run","Εκτέλεση"),(d,w)->run(text,capture)).show();
    }
    private void run(String text,boolean capture){
        if(pending!=null){message(t("Waiting for Termux","Αναμονή Termux"));return;}
        Intent intent=new Intent(PREFIX).setClassName(PKG,PKG+".app.RunCommandService")
            .putExtra(PREFIX+"_PATH","/data/data/com.termux/files/usr/bin/bash")
            .putExtra(PREFIX+"_ARGUMENTS",new String[]{"-lc",text})
            .putExtra(PREFIX+"_WORKDIR","/data/data/com.termux/files/home")
            .putExtra(PREFIX+"_BACKGROUND",capture).putExtra(PREFIX+"_SESSION_ACTION","0");
        if(capture){
            token=UUID.randomUUID().toString();
            requests.put(token,new WeakReference<>(this));
            Intent result=new Intent(activity,Result.class).setAction(token);
            pending=PendingIntent.getBroadcast(activity,0,result,PendingIntent.FLAG_ONE_SHOT|
                (Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
            intent.putExtra(PREFIX+"_PENDING_INTENT",pending);
            ui.postDelayed(()->{
                dispose();
                activity.report(t("No result after 120 seconds. Check Termux before retrying. The command may still be running.",
                    "Χωρίς αποτέλεσμα για 120 δευτερόλεπτα. Έλεγξε το Termux πριν ξαναδοκιμάσεις. Η εντολή ίσως εκτελείται ακόμη."));
            },120000);
        }
        try{
            if(activity.startService(intent)==null)throw new IllegalStateException();
            if(capture)activity.report(t("Waiting for Termux…","Αναμονή Termux…"));
        }catch(RuntimeException error){dispose();setup();}
    }
    void dispose(){
        ui.removeCallbacksAndMessages(null);
        if(token!=null)requests.remove(token);
        if(pending!=null)pending.cancel();
        token=null;pending=null;
    }
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent i){
            if(TermuxSession.result(i))return;
            WeakReference<TermuxBridge> ref=requests.get(i.getAction());
            TermuxBridge b=ref==null?null:ref.get();
            if(b==null)return;
            b.dispose();
            try{
                Bundle r=i.getBundleExtra("result");
                if(r==null)throw new IllegalArgumentException();
                String output=r.getString("stdout","")+"\n"+r.getString("stderr","")+"\n"+r.getString("errmsg","");
                String truncated=output.length()>32768?"\n…":"";
                b.activity.report("Termux · exit "+r.getInt("exitCode",-1)+"\n"+output.substring(0,Math.min(32768,output.length()))+truncated);
            }catch(RuntimeException e){b.activity.report(b.t("Invalid Termux result","Μη έγκυρο αποτέλεσμα Termux"));}
        }
    }
}
