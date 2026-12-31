package com.dedsec.terminal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import java.lang.Process;

/** Local, interactive shell. Never consume a command from a launch intent. */
public final class TerminalActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final StringBuilder pending = new StringBuilder();
    private final Object lock = new Object();
    private volatile Process shell;
    private volatile int generation;
    private volatile boolean closed;
    private boolean scheduled, greek, compact, lineMode, hasPty;
    private LinearLayout footer;
    private HorizontalScrollView bar;
    private TextView output;
    private EditText input;
    private ScrollView scroll;
    private LinearLayout panel;
    private SharedPreferences prefs;
    private int pictureRevision;
    private boolean privateInput;
    private final int[][] themes={{0xff171022,0xfff3eaff},{0xff000000,0xffb3ffbb},{0xff101828,0xffbce9ff},{0xff231b0b,0xffffda8a},{0xff000000,0xfff2f2f2}};
    private int theme;
    private void themeColors(){
        if(prefs.getString("photo","").isEmpty())panel.setBackgroundColor(themes[theme][0]);
        output.setTextColor(themes[theme][1]);
        input.setTextColor(themes[theme][1]);
        for(LiveShell s:sessions)styleLive(s);
    }
    private void togglePrivacy(){
        if(input.length()!=0){
            input.setError(t("Clear the line before switching","Καθάρισε τη γραμμή πριν την αλλαγή"));
            return;
        }
        privateInput=!privateInput;
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(privateInput?
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD:android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        input.setTypeface(Typeface.MONOSPACE);
        input.setHint(privateInput?t("Hidden input","Κρυφή εισαγωγή"):t("Enter command","Εισαγωγή εντολής"));
        append(privateInput?t("Input hidden from local history. Programs may still echo it.\n","Χωρίς τοπικό ιστορικό. Τα προγράμματα μπορεί να εμφανίζουν την είσοδο.\n"):
            t("Input visible\n","Ορατή εισαγωγή\n"));
    }
    private void extraKeys(){
        String[] names={"Esc","Tab","↑","↓","←","→","Home","End","PgUp","PgDn","Ctrl+A","Ctrl+E","Ctrl+L","Ctrl+U","Ctrl+Z","Ctrl+\\"};
        String[] codes={"\033","\t","\033[A","\033[B","\033[D","\033[C","\033[H","\033[F","\033[5~","\033[6~","\001","\005","\014","\025","\032","\034"};
        if(!hasPty){append(t("Keys require PTY mode\n","Τα πλήκτρα χρειάζονται PTY\n"));return;}
        new AlertDialog.Builder(this).setTitle(t("Send key to PTY","Αποστολή πλήκτρου στο PTY"))
            .setItems(names,(d,i)->control(codes[i])).show();
    }
        ApiServer api;
    private TermuxBridge termux;
    private FloatPanel floating;
    private android.speech.tts.TextToSpeech speech;
    private final java.util.ArrayList<LiveShell> sessions=new java.util.ArrayList<>();
    private LiveShell currentLive;
    private int nextId=1;
    private TerminalKeys liveBar;
    private boolean classicStarted;
    void refreshSessionTitle(LiveShell shell){
        if(shell==currentLive&&shell!=null){
            setTitle(shell.view.getContentDescription());
            liveBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            liveBar.setContentDescription(shell.view.getContentDescription());
        }
    }
    private boolean started;
    void updateTermuxVisibility(){
        boolean visible=started||(floating!=null&&floating.shown());
        for(LiveShell tab:sessions)tab.termuxVisible(visible&&tab==currentLive);
    }
    boolean hasTermuxTab(int slot){
        for(LiveShell tab:sessions)if(tab.slot()==slot&&!tab.ended())return true;
        return false;
    }
    void startTermuxTab(int slot){
        if(closed||isFinishing())return;
        for(LiveShell tab:new java.util.ArrayList<>(sessions)){
            if(tab.slot()!=slot)continue;
            if(!tab.ended()){selectLive(tab);return;}
            removeLive(tab);
        }
        if(sessions.size()>=4){
            Toast.makeText(this,t("Close a tab first","Κλείσε πρώτα μια καρτέλα"),Toast.LENGTH_LONG).show();
            return;
        }
        newLive(slot);
    }
    void termuxUnavailable(LiveShell target,String issue){
        if(!closed&&!isFinishing()&&sessions.contains(target)&&currentLive==target&&hasWindowFocus())termux.unavailable(issue);
    }
    private void sendLiveLine(){sendLiveLine("");}
    private void sendLiveLine(String initial){
        LiveShell target=currentLive;
        if(target==null)return;
        if(!target.connected()){vtNotRunning(target);return;}
        EditText line=new EditText(this);
        line.setSingleLine(true);line.setSaveEnabled(false);
        line.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        line.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        line.setText(initial);line.setSelection(initial.length());
        line.setHint(target.isTermux()?"pkg list-installed":"pwd");
        new AlertDialog.Builder(this).setTitle(target.isTermux()?t("Send to Termux","Αποστολή στο Termux"):t("Send to local shell","Αποστολή στο τοπικό κέλυφος"))
            .setView(line).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Send","Αποστολή"),(d,w)->{
                String value=line.getText().toString();
                if(target!=currentLive||!target.connected()||value.getBytes(StandardCharsets.UTF_8).length>4000||
                        value.matches("(?s).*[\\p{Cntrl}\\u202a-\\u202e\\u2066-\\u2069].*")){
                    Toast.makeText(this,t("Line not sent","Η γραμμή δεν στάλθηκε"),Toast.LENGTH_SHORT).show();return;
                }
                target.send(value+"\r");
            }).show();
    }

    void speak(String text,CompletableFuture<String> result){
        if(speech!=null)speech.shutdown();
        speech=new android.speech.tts.TextToSpeech(this,status->ui.post(()->{
            if(closed||result.isDone()||speech==null||status!=android.speech.tts.TextToSpeech.SUCCESS
                    ||speech.speak(text,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,"terminal")<0)
                result.cancel(false);
            else result.complete("");
        }));
    }
    void report(String text){if(!closed)append("\n"+text+"\n");}
    void busy(){Toast.makeText(this,t("Input busy or too large","Απασχολημένο ή μεγάλο κείμενο"),Toast.LENGTH_SHORT).show();}
    void unavailable(){Toast.makeText(this,t("Unavailable on this device","Μη διαθέσιμο σε αυτή τη συσκευή"),Toast.LENGTH_SHORT).show();}
    private TerminalPreferences displayPrefs;
    void reloadTerminalPreferences(){
        displayPrefs=new TerminalPreferences(this);
        for(LiveShell tab:sessions)styleLive(tab);
    }
    void styleLive(LiveShell shell){
        if(displayPrefs==null)displayPrefs=new TerminalPreferences(this);
        boolean photo=!prefs.getString("photo","").isEmpty();
        shell.view.setBackgroundColor(photo?Color.TRANSPARENT:themes[theme][0]);
        shell.style(prefs.getInt("size",14),displayPrefs.display(themes[theme],photo));
    }
    void noMatch(LiveShell shell){
        if(shell==currentLive)Toast.makeText(this,t("No match","Δεν βρέθηκε"),Toast.LENGTH_SHORT).show();
    }
    void vtNotRunning(LiveShell shell){
        if(shell==currentLive)Toast.makeText(this,shell.ended()?t("Session ended. Choose Sessions → Restart.","Η συνεδρία έληξε. Πάτησε Συνεδρίες → Επανεκκίνηση."):t("Shell is starting","Εκκίνηση κελύφους"),Toast.LENGTH_SHORT).show();
    }
    private void editSession(boolean find){
        LiveShell target=currentLive;
        if(target==null)return;
        EditText text=new EditText(this);
        text.setSingleLine();text.setSaveEnabled(false);
        text.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(find?128:32)});
        if(!find){text.setText(target.label());text.selectAll();}
        AlertDialog.Builder b=new AlertDialog.Builder(this)
            .setTitle(find?t("Find in scrollback","Αναζήτηση στο ιστορικό εξόδου"):t("Session name","Όνομα συνεδρίας"))
            .setView(text).setNegativeButton(android.R.string.cancel,null);
        if(!find){
            b.setPositiveButton(android.R.string.ok,(d,w)->{
                if(sessions.contains(target))target.rename(text.getText().toString().trim());
            }).show();
            return;
        }
        AlertDialog dialog=b.setPositiveButton(t("Previous","Προηγούμενο"),null)
            .setNeutralButton(t("Next","Επόμενο"),null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->target.post("<"+text.getText()));
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->target.post(">"+text.getText()));
        });
        dialog.show();
    }
    private void cycleLive(int direction){
        if(currentLive==null||sessions.size()<2)return;
        int n=sessions.size();
        selectLive(sessions.get((sessions.indexOf(currentLive)+direction+n)%n));
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(e.isCtrlPressed()&&e.isShiftPressed()&&!e.isAltPressed()&&!e.isMetaPressed()
                &&liveBar!=null&&floating!=null&&!floating.shown()){
            Runnable task;
            switch(e.getKeyCode()){
                case KeyEvent.KEYCODE_T:task=this::createLive;break;
                case KeyEvent.KEYCODE_TAB:task=()->cycleLive(-1);break;
                case KeyEvent.KEYCODE_PAGE_DOWN:task=()->cycleLive(1);break;
                case KeyEvent.KEYCODE_PAGE_UP:task=()->cycleLive(-1);break;
                case KeyEvent.KEYCODE_F:task=()->editSession(true);break;
                case KeyEvent.KEYCODE_W:task=this::closeLive;break;
                default:return super.dispatchKeyEvent(e);
            }
            if(currentLive==null&&e.getKeyCode()!=KeyEvent.KEYCODE_T)return super.dispatchKeyEvent(e);
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)task.run();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    private void liveControls(){
        liveBar=new TerminalKeys(this);
        panel.addView(liveBar,new LinearLayout.LayoutParams(-1,-2));
        liveBar.setVisibility(View.GONE);
        pinch=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            float span;
            @Override public boolean onScaleBegin(ScaleGestureDetector d){span=d.getCurrentSpan();return currentLive!=null;}
            @Override public boolean onScale(ScaleGestureDetector d){
                float scale=d.getCurrentSpan()/span;
                if(scale>1.10f||scale<0.91f){TerminalActivity.this.scale(scale>1?1:-1);span=d.getCurrentSpan();}
                return true;
            }
        });
    }
    private ScaleGestureDetector pinch;
    private float downX,downY;
    private boolean edge,consumed;
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(currentLive!=null&&pinch!=null&&floating!=null&&!floating.shown()){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                consumed=false;edge=e.getX()<dp(42);downX=e.getX();downY=e.getY();
            }
            pinch.onTouchEvent(e);
            if(e.getPointerCount()>1||Math.abs(e.getY()-downY)>dp(48))edge=false;
            if(!consumed&&(pinch.isInProgress()||(edge&&e.getX()-downX>dp(62)))){
                consumed=true;
                MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
                if(edge)sessionsMenu();
            }
            if(consumed)return true;
        }
        return super.dispatchTouchEvent(e);
    }
    void typeLive(String data){if(currentLive!=null)currentLive.send(liveBar.apply(data));}
    void keyboardInput(LiveShell tab,String data){
        if(tab==currentLive)typeLive(data);else tab.send(data);
    }
    void showKeyboard(LiveShell tab){
        if(tab==null||currentLive!=tab||closed||!tab.view.isShown())return;
        tab.view.requestFocus();tab.post("K");
        tab.view.postDelayed(()->{
            if(!closed&&currentLive==tab&&tab.view.hasWindowFocus())
                getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(tab.view,0);
        },140);
    }
    void toggleKeyboard(){
        if(currentLive==null)return;
        WindowInsets insets=panel.getRootWindowInsets();
        if(insets!=null&&(Build.VERSION.SDK_INT>=30?insets.isVisible(WindowInsets.Type.ime()):insets.getSystemWindowInsetBottom()>dp(100)))
            getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(panel.getWindowToken(),0);
        else showKeyboard(currentLive);
    }
    void pasteLive(){
        if(currentLive==null)return;
        ClipData clip=getSystemService(ClipboardManager.class).getPrimaryClip();
        if(clip==null||clip.getItemCount()==0||clip.getItemAt(0).getText()==null)return;
        String value=clip.getItemAt(0).getText().toString();
        if(value.getBytes(StandardCharsets.UTF_8).length>16000){busy();return;}
        LiveShell target=currentLive;
        liveBar.reset();
        new AlertDialog.Builder(this).setTitle(t("Paste into terminal?","Επικόλληση στο τερματικό;"))
            .setMessage(value).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{if(currentLive==target)target.post("P"+value);}).show();
    }
    private void functionKeys(){
        String[] codes={"\033OP","\033OQ","\033OR","\033OS","\033[15~","\033[17~","\033[18~","\033[19~","\033[20~","\033[21~","\033[23~","\033[24~","\033[2~","\033[3~"};
        new AlertDialog.Builder(this).setTitle(t("Function keys","Πλήκτρα λειτουργιών"))
            .setItems(new String[]{"F1","F2","F3","F4","F5","F6","F7","F8","F9","F10","F11","F12","Insert","Delete"},(d,i)->typeLive(codes[i])).show();
    }
    private boolean externalTermux(){
        if(!api.packages.bundled())return true;
        try{return getPackageManager().getApplicationInfo("com.termux",0).enabled;}
        catch(android.content.pm.PackageManager.NameNotFoundException e){return false;}
    }
    void sessionsMenu(){
        if(floating!=null&&floating.shown()){floating.restore(true);ui.postDelayed(()->{if(!closed)sessionsMenu();},250);return;}
        if(currentLive!=null)liveBar.reset();
        if(sessions.isEmpty()){createLive();return;}
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        java.util.ArrayList<Runnable> actions=new java.util.ArrayList<>();
        for(LiveShell s:sessions){
            labels.add((s==currentLive?"● ":"")+s.view.getContentDescription());
            actions.add(()->{if(sessions.contains(s))selectLive(s);});
        }
        if(sessions.size()<4){labels.add(t("+ New session","+ Νέα συνεδρία"));actions.add(this::createLive);}
        if(sessions.size()<4){labels.add(t("+ Termux session","+ Συνεδρία Termux"));actions.add(termux::live);}
        LiveShell selected=currentLive;
        if(selected!=null){
            if(selected.ended()){
                labels.add(t("Restart","Επανεκκίνηση"));
                actions.add(()->{
                    if(!sessions.contains(selected))return;
                    String name=selected.label();
                    removeLive(selected);
                    if(selected.isTermux()){termux.live(selected.slot());return;}
                    LiveShell fresh=newLive(0);
                    if(fresh!=null)fresh.rename(name);
                });
            }
            if(selected.isTermux()){
                labels.add(t("Attach in Termux","Συνέχεια στο Termux"));
                actions.add(()->termux.attach(selected.slot()));
            }
            labels.add(t("Rename","Μετονομασία"));actions.add(()->editSession(false));
            labels.add(t("Find","Εύρεση"));actions.add(()->editSession(true));
            labels.add(t("Close current session","Κλείσιμο τρέχουσας συνεδρίας"));actions.add(this::closeLive);
        }
        if(selected!=null){
            labels.add(t("Keyboard","Πληκτρολόγιο"));actions.add(()->showKeyboard(selected));
            labels.add(t("Paste","Επικόλληση"));actions.add(this::pasteLive);
            labels.add(t("Copy selection","Αντιγραφή επιλογής"));actions.add(()->selected.post("S"));
            if(selected.isTermux()){
                labels.add("Termux · pkg");actions.add(()->{
                    String[] commands={"pkg update","pkg upgrade","pkg install ","pkg search ","pkg uninstall ","pkg list-installed","pkg install termux-api","termux-info"};
                    new AlertDialog.Builder(this).setTitle("Termux · pkg").setItems(commands,(d,i)->{
                        if(currentLive==selected)sendLiveLine(commands[i]);
                    }).show();
                });
            }else{
                labels.add(t("Packages","Πακέτα"));actions.add(api.packages::show);
            }
            labels.add(t("Termux and plugins","Termux και πρόσθετα"));actions.add(termux::show);
            labels.add(t("Theme","Θέμα"));actions.add(this::pickTheme);
            labels.add(t("Image","Εικόνα"));actions.add(this::pickImage);
            if(!prefs.getString("photo","").isEmpty()){
                labels.add(t("Reset image","Χωρίς εικόνα"));actions.add(()->setPicture(null));
            }
            labels.add(t("Leave Terminal","Έξοδος από το Terminal"));actions.add(this::confirmLeave);
            labels.add(t("Reload settings","Επαναφόρτωση ρυθμίσεων"));actions.add(this::reloadTerminalPreferences);
            labels.add(t("Float","Παράθυρο"));actions.add(this::floatMenu);
            labels.add(t("Command editor","Επεξεργαστής εντολής"));actions.add(this::sendLiveLine);
            labels.add("F1–F12 · Insert · Delete");actions.add(this::functionKeys);
            labels.add(t("Clear scrollback","Καθαρισμός κύλισης"));actions.add(()->selected.post("C"));
            if(!selected.isTermux()){
                labels.add(t("Save to Downloads","Αποθήκευση στις Λήψεις"));actions.add(this::saveShellFile);
            }
            labels.add(t("Shortcuts","Συντομεύσεις"));actions.add(this::shortcuts);
            if(selected.isTermux()){
                labels.add("Termux:API");actions.add(termux::companions);
            }else{labels.add("API");actions.add(this::apiMenu);}
        }
        android.app.Dialog drawer=new android.app.Dialog(this,android.R.style.Theme_Material_Dialog_NoActionBar);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(0xff17171b);list.setPadding(0,dp(16),0,dp(20));
        TextView heading=new TextView(this);heading.setText(t("Sessions","Συνεδρίες"));
        heading.setTextColor(0xffcab5ff);heading.setTextSize(20);heading.setPadding(dp(20),dp(10),0,dp(14));
        list.addView(heading);
        if(selected!=null){
            int pos=sessions.size()+(sessions.size()<4?1:0);
            labels.add(pos,t("Classic console","Κλασική κονσόλα"));actions.add(pos,()->selectLive(null));
        }
        for(int i=0;i<labels.size();i++){
            int index=i;
            TextView item=new TextView(this);
            item.setText(labels.get(i));item.setTextSize(16);item.setTextColor(0xfff5f4fa);
            item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(20),0,dp(12),0);
            if(i<sessions.size()){
                LiveShell tab=sessions.get(i);
                if(tab==selected){item.setBackgroundColor(0xff393146);item.setTextColor(0xffe6d9ff);}
                item.setOnLongClickListener(v->{drawer.dismiss();selectLive(tab);editSession(false);return true;});
            }
            item.setOnClickListener(v->{drawer.dismiss();actions.get(index).run();});
            list.addView(item,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        ScrollView container=new ScrollView(this);container.addView(list);container.setFillViewport(true);
        drawer.setContentView(container);
        Window w=drawer.getWindow();w.setGravity(Gravity.START);
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xff17171b));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        drawer.setCanceledOnTouchOutside(true);drawer.show();
        w.setLayout(Math.min(dp(320),(int)(getResources().getDisplayMetrics().widthPixels*.86f)),-1);
    }
    private void closeLive(){
        LiveShell old=currentLive;
        if(old!=null)new AlertDialog.Builder(this).setTitle(old.isTermux()?t("Detach this tab? Termux keeps the shell running.","Αποσύνδεση; Το κέλυφος συνεχίζει στο Termux."):t("Close this session and its running program?","Κλείσιμο συνεδρίας και προγράμματος;"))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->removeLive(old)).show();
    }
    void liveFailure(LiveShell s){
        removeLive(s);
        report(t("Interactive display unavailable. Update Android System WebView.","Μη διαθέσιμη διαδραστική οθόνη. Ενημέρωσε το Android System WebView."));
    }
    void removeLive(LiveShell s){
        if(!sessions.remove(s))return;
        if(currentLive==s)selectLive(sessions.isEmpty()?null:sessions.get(0));
        panel.removeView(s.view);s.close();
    }
    void createLive(){
        if(sessions.size()>=4){sessionsMenu();return;}
        newLive(0);
    }
    private LiveShell newLive(int slot){
        try{
            LiveShell s=new LiveShell(this,nextId++,slot);
            sessions.add(s);panel.addView(s.view,panel.indexOfChild(liveBar),new LinearLayout.LayoutParams(-1,0,1));selectLive(s);return s;
        }catch(RuntimeException|LinkageError error){unavailable();return null;}
    }
    private void selectLive(LiveShell s){
        currentLive=s;refreshSessionTitle(s);updateTermuxVisibility();
        liveBar.setVisibility(s==null?View.GONE:View.VISIBLE);
        bar.setVisibility(s==null?View.VISIBLE:View.GONE);
        scroll.setVisibility(bar.getVisibility());footer.setVisibility(bar.getVisibility());
        for(LiveShell other:sessions)other.view.setVisibility(other==s?View.VISIBLE:View.GONE);
        liveBar.reset();
        if(s==null){
            if(!classicStarted){classicStarted=true;startSession();}
            input.requestFocus();
        }else{styleLive(s);s.view.requestFocus();if(s.connected())showKeyboard(s);}
    }
    @Override public void onBackPressed(){
        if(floating!=null&&floating.shown())floating.restore(true);
        else if(currentLive!=null)sessionsMenu();
        else if(!sessions.isEmpty()||shell!=null)confirmLeave();
        else super.onBackPressed();
    }
    private void confirmLeave(){
        new AlertDialog.Builder(this)
            .setTitle(t("Leave Terminal?","Έξοδος από το Terminal;"))
            .setMessage(t("Minimize keeps sessions until Android stops the app. End all closes local shells and disconnects external tabs.",
                "Η ελαχιστοποίηση διατηρεί τις συνεδρίες μέχρι να κλείσει η εφαρμογή. Ο τερματισμός κλείνει τα τοπικά κελύφη και αποσυνδέει τις εξωτερικές καρτέλες."))
            .setPositiveButton(t("Minimize","Ελαχιστοποίηση"),(d,w)->moveTaskToBack(true))
            .setNeutralButton(t("End all","Τερματισμός όλων"),(d,w)->finish())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    boolean canVibrate(){return checkSelfPermission("android.permission.VIBRATE")==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    private void floatMenu(){
        if(floating.shown()){floating.restore(true);return;}
        new AlertDialog.Builder(this).setTitle("DedSec Float")
            .setMessage(t("Drag the title to move and the corner to resize. Allow display over other apps, then tap Float again. Picture-in-picture is view only.",
                "Σύρε τον τίτλο για μετακίνηση και τη γωνία για μέγεθος. Δώσε άδεια επικάλυψης και πάτησε πάλι Παράθυρο. Η εικόνα μέσα σε εικόνα είναι μόνο για προβολή."))
            .setPositiveButton(t("Interactive","Διαδραστικά"),(d,w)->floating.show())
            .setNeutralButton("PiP",(d,w)->floatOutput()).setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override protected void onResume(){
        super.onResume();
        if(floating!=null&&floating.shown())floating.restore(false);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c){
        super.onConfigurationChanged(c);
        if(floating!=null)floating.constrain();
    }
    void preparePackageCommand(String command){
        if(closed)return;
        if(currentLive!=null){liveBar.reset();currentLive.post("P"+command);showKeyboard(currentLive);return;}
        if(!input.getText().toString().isEmpty()){
            new AlertDialog.Builder(this).setTitle(t("Replace the current line?","Αντικατάσταση της γραμμής;"))
                .setMessage(command).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w)->{input.setText("");preparePackageCommand(command);}).show();
            return;
        }
        input.setText(command);input.setSelection(command.length());input.requestFocus();
    }
    private void apiMenu(){
        deviceReport();
        new AlertDialog.Builder(this).setTitle("DedSec API")
            .setMessage(t("Run a command in the shell. Examples\n","Εκτέλεσε εντολή στο κέλυφος. Παραδείγματα\n")+
                "dedsec-api battery-status\ntermux-sensor -l\ntermux-keystore list -d\ntermux-job-scheduler --pending\ntermux-location -r last\ntermux-nfc -r short\ntermux-dialog -l\ntermux-saf-managedir\ntermux-audio-info\ntermux-storage-get input.txt\nprintf hello | termux-share\n"+(canVibrate()?"termux-vibrate -d 200\n":"")+"dedsec-download report.txt\n\n"+api.help())
            .setPositiveButton(android.R.string.ok,null)
            .setNeutralButton(t("Notifications","Ειδοποιήσεις"),(d,w)->{
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},744);
                else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));
            }).show();
    }
    private void shortcuts(){
        File dir=new File(getFilesDir(),"dedsec-os/workspace/.shortcuts");
        new Thread(()->{
            java.util.TreeMap<String,File> map=new java.util.TreeMap<>();
            try{
                // /data/user/0 can be an alias of /data/data. Resolve the app root
                // before testing the private path, but never follow a script symlink.
                File base=getFilesDir().getCanonicalFile();
                File expected=new File(base,"dedsec-os/workspace/.shortcuts");
                if(!expected.equals(dir.getCanonicalFile())||java.nio.file.Files.isSymbolicLink(dir.toPath()))throw new IOException();
                if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException();
                try(java.nio.file.DirectoryStream<java.nio.file.Path> files=java.nio.file.Files.newDirectoryStream(dir.toPath())){
                    for(java.nio.file.Path item:files){
                        if(map.size()>=100)break;
                        String name=item.getFileName().toString();
                        if(name.matches("[\\p{L}\\p{N}_. -]{1,100}")&&java.nio.file.Files.isRegularFile(item,java.nio.file.LinkOption.NOFOLLOW_LINKS))map.put(name,item.toFile());
                    }
                }
            }catch(Exception e){
                ui.post(()->report(t("Unable to read ~/.shortcuts","Αδυναμία ανάγνωσης ~/.shortcuts")+" ("+e.getClass().getSimpleName()+")"));return;
            }
            ui.post(()->{
                if(closed||isFinishing())return;
                AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(t("Shell shortcuts","Συντομεύσεις κελύφους"));
                if(map.isEmpty())b.setMessage(t("Save a shell script in ~/.shortcuts and open this menu again. Example\n","Αποθήκευσε σενάριο στο ~/.shortcuts και άνοιξε ξανά το μενού. Παράδειγμα\n")+
                    "echo 'date' > ~/.shortcuts/date.sh");
                else{
                    String[] names=map.keySet().toArray(new String[0]);
                    b.setItems(names,(d,i)->review(null,map.get(names[i])));
                }
                b.setNegativeButton(android.R.string.cancel,null).show();
            });
        },"shortcut-list").start();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(TerminalWidget.SHORTCUTS.equals(intent.getAction()))shortcuts();
    }

    String t(String en,String el){return greek?el:en;}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void action(LinearLayout row,String label,Runnable task){
        action(row,label,task,false);
    }
    private void action(LinearLayout row,String label,Runnable task,boolean inOverlay){
        Button b=new Button(this);
        b.setText(label); b.setAllCaps(false); b.setMinWidth(0); b.setMinimumWidth(dp(46));
        b.setOnClickListener(v->{
            if(floating!=null&&floating.shown()&&row!=footer&&!inOverlay){
                floating.restore(true);ui.postDelayed(()->{if(!closed)task.run();},250);
            }else task.run();
        }); row.addView(b);
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        api=new ApiServer(this);
        termux=new TermuxBridge(this);
        prefs=getSharedPreferences("terminal_ui",MODE_PRIVATE);
        panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xff171022);
        panel.setPadding(dp(3),dp(2),dp(3),0);
        if(Build.VERSION.SDK_INT>=35)panel.setOnApplyWindowInsetsListener((v,i)->{
            Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            v.setPadding(a.left+dp(3),a.top+dp(2),a.right+dp(3),a.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout row=new LinearLayout(this);
        bar=new HorizontalScrollView(this);
        bar.addView(row); panel.addView(bar);
        output=new TextView(this); output.setTextIsSelectable(true);
        output.setTypeface(Typeface.MONOSPACE); output.setTextColor(0xfff3eaff);
        output.setTextSize(prefs.getInt("size",14)); output.setSaveEnabled(false);
        scroll=new ScrollView(this); scroll.addView(output);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(this); input.setSingleLine(); input.setSaveEnabled(false);
        input.setTypeface(Typeface.MONOSPACE); input.setTextColor(Color.WHITE);
        input.setHint(t("Enter command","Εισαγωγή εντολής")); input.setHintTextColor(0xffcbb9df);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setOnEditorActionListener((v,id,e)->{
            if(e!=null && (e.getAction()!=KeyEvent.ACTION_DOWN || e.getRepeatCount()!=0))return true;
            if(e==null && id!=android.view.inputmethod.EditorInfo.IME_ACTION_SEND &&
                    id!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE && id!=android.view.inputmethod.EditorInfo.IME_NULL)return false;
            submit();return true;
        });
        footer=new LinearLayout(this);
        footer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        action(footer,t("Send","Αποστολή"),this::submit); panel.addView(footer);
        action(row,"Python",()->startActivity(new Intent(this,PythonActivity.class)));
        action(row,t("Tools","Εργαλεία"),()->TerminalTools.menu(this,greek));
        action(row,"VT",this::sessionsMenu);
        action(row,t("Float","Παράθυρο"),this::floatMenu);
        action(row,"API",this::apiMenu);
        if(api.packages.bundled())action(row,t("Packages","Πακέτα"),api.packages::show);
        if(externalTermux())action(row,"Termux",termux::show);
        action(row,t("Shortcuts","Συντομεύσεις"),this::shortcuts);
        action(row,"Ctrl+C",()->control("\003"),true);
        action(row,"Ctrl+D",()->control("\004"),true);
        action(row,t("Keys","Πλήκτρα"),this::extraKeys);
        action(row,t("Hide / show input","Κρυφή / ορατή εισαγωγή"),this::togglePrivacy);
        action(row,t("Theme","Θέμα"),this::pickTheme);
        action(row,t("Script","Σενάριο"),this::chooseScript);
        action(row,t("Save to Downloads","Αποθήκευση στις Λήψεις"),this::saveShellFile);
        action(row,t("History","Ιστορικό"),()->{
            String[] lines=history.toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle(t("Session history","Ιστορικό συνεδρίας"))
                .setItems(lines,(d,i)->{input.setText(lines[i]);input.setSelection(lines[i].length());}).show();
        });
        action(row,t("Clear","Καθαρισμός"),()->{output.setText("");history.clear();});
        action(row,t("Restart","Επανεκκίνηση"),()->confirmRestart(false));
        action(row,t("Image","Εικόνα"),this::pickImage);
        action(row,t("Reset image","Χωρίς εικόνα"),()->setPicture(null));
        action(row,"A−",()->scale(-1)); action(row,"A+",()->scale(1));
        action(row,t("Compact","Σμίκρυνση"),this::resize);
        action(row,t("Switch PTY / line mode","Αλλαγή PTY / γραμμής"),()->{
            confirmRestart(true);
        });
        liveControls();
        floating=new FloatPanel(this,panel);
        setContentView(panel);
        if(TerminalWidget.SHORTCUTS.equals(getIntent().getAction()))panel.post(this::shortcuts);
        theme=Math.max(0,Math.min(themes.length-1,prefs.getInt("theme",4)));themeColors();
        String photo=prefs.getString("photo","");
        if(!photo.isEmpty())loadPicture(Uri.parse(photo));
        output.setText((api.packages.bundled()?"DedSec Terminal 0.15 · Bash · pkg update\n":"DedSec Terminal 0.9\n")+t("Local Android shell · commands use this app’s permissions. Input is visible.","Τοπικό κέλυφος Android · ισχύουν τα δικαιώματα της εφαρμογής. Η εισαγωγή είναι ορατή.")+"\n");
        if(newLive(0)==null)selectLive(null);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(api!=null&&api.device.permission(code,results))return;
        if(code!=719||closed)return;
        if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)saveShellFile();
        else append(t("Storage permission denied. File kept private.\n","Χωρίς άδεια αποθήκευσης. Το αρχείο παραμένει ιδιωτικό.\n"));
    }
    private void saveShellFile(){
        if(DownloadPublisher.requestLegacy(this,719))return;
        EditText path=new EditText(this);
        path.setSingleLine();
        path.setHint("report.txt");
        path.setSaveEnabled(false);
        new AlertDialog.Builder(this).setTitle(t("Save to Downloads","Αποθήκευση στις Λήψεις"))
            .setMessage(t("File path relative to $HOME. A copy will appear in Downloads/DedSec Terminal.",
                          "Διαδρομή αρχείου ως προς το $HOME. Αντίγραφο στις Λήψεις/DedSec Terminal."))
            .setView(path).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(dialog,which)->{
                String name=path.getText().toString();
                File home=new File(getFilesDir(),"dedsec-os/workspace");
                File file=new File(home,name.startsWith("~/")?name.substring(2):name);
                new Thread(()->{
                    try{
                        String saved=DownloadPublisher.publish(this,home,"shell",file);
                        ui.post(()->{if(!closed)append(saved+"\n");});
                    }catch(Exception error){
                        ui.post(()->{if(!closed)append(t("Could not copy file. Check its path and free space.\n",
                            "Η αντιγραφή απέτυχε. Έλεγξε τη διαδρομή και τον ελεύθερο χώρο.\n"));});
                    }
                },"terminal-export").start();
            }).show();
    }
    private void floatOutput(){
        try{
            if(getPackageManager().hasSystemFeature("android.software.picture_in_picture")
                    && enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().build()))return;
        }catch(RuntimeException ignored){}
        Toast.makeText(this,t("Floating output unavailable","Η αιωρούμενη έξοδος δεν είναι διαθέσιμη"),Toast.LENGTH_SHORT).show();
    }
    @Override public void onPictureInPictureModeChanged(boolean floating,android.content.res.Configuration config){
        super.onPictureInPictureModeChanged(floating,config);
        bar.setVisibility(floating||currentLive!=null?View.GONE:View.VISIBLE);
        liveBar.setVisibility(floating||currentLive==null?View.GONE:View.VISIBLE);
        footer.setVisibility(bar.getVisibility());
        scroll.post(()->scroll.scrollTo(0,output.getBottom()));
    }
    private void chooseScript(){
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),72);}
        catch(ActivityNotFoundException e){Toast.makeText(this,t("No file picker","Δεν υπάρχει επιλογέας αρχείων"),Toast.LENGTH_SHORT).show();}
    }
    private void review(Uri uri){review(uri,null);}
    private void review(Uri uri,File local){
        int ticket=generation;
        new Thread(()->{
            try(InputStream stream=local==null?getContentResolver().openInputStream(uri):java.nio.file.Files.newInputStream(local.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                if(stream==null)throw new IOException();
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buf=new byte[4096];int n;
                while((n=stream.read(buf))!=-1){
                    if(bytes.size()+n>262144)throw new IOException();
                    bytes.write(buf,0,n);
                }
                String script=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray()))
                        .toString().replace("\r\n","\n");
                if(script.trim().isEmpty()||java.util.regex.Pattern.compile("[\\x00-\\x08\\x0b-\\x1f\\x7f\\u202a-\\u202e\\u2066-\\u2069]").matcher(script).find())throw new IOException();
                ui.post(()->{
                    if(closed||ticket!=generation||isFinishing())return;
                    new AlertDialog.Builder(this).setTitle(t("Review shell script","Έλεγχος σεναρίου"))
                        .setMessage(t("Only run trusted code. It can access this app’s data and permissions. Review all lines before pressing Send.",
                          "Εκτέλεσε μόνο έμπιστο κώδικα. Έχει πρόσβαση στα δεδομένα και τα δικαιώματα της εφαρμογής. Διάβασε όλες τις γραμμές πριν πατήσεις Αποστολή.")+"\n\n"+script)
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(t("Prepare command","Προετοιμασία εντολής"),(d,i)->stage(ticket,script)).show();
                });
            }catch(Exception e){ui.post(()->{if(!closed)append(t("Choose a plain UTF-8 shell script up to 256 KiB.\n","Επίλεξε απλό αρχείο κελύφους UTF-8 έως 256 KiB.\n"));});}
        },"review-script").start();
    }
    private void stage(int ticket,String script){
        if(closed||ticket!=generation)return;
        writer.execute(()->{
            try{
                File file=File.createTempFile("review-",".sh",getCacheDir());
                try(FileOutputStream out=new FileOutputStream(file)){out.write(script.getBytes(StandardCharsets.UTF_8));}
                ui.post(()->{
                    if(closed||ticket!=generation){file.delete();return;}
                    staged.add(file);
                    input.setText("/system/bin/sh '"+file.getAbsolutePath()+"'");
                    input.setSelection(input.length());
                });
            }catch(IOException e){ui.post(()->append(t("Script unavailable\n","Το σενάριο δεν είναι διαθέσιμο\n")));}
        });
    }
    private final ArrayDeque<File> staged=new ArrayDeque<>();
    private void resize(){
        compact=!compact;
        Window w=getWindow();
        w.setGravity(Gravity.CENTER);
        w.setLayout(compact?(int)(getResources().getDisplayMetrics().widthPixels*.9):-1,
                    compact?(int)(getResources().getDisplayMetrics().heightPixels*.64):-1);
    }
    private void deviceReport(){
        BatteryManager bm=(BatteryManager)getSystemService(BATTERY_SERVICE);
        int level=bm==null?-1:bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        append(t("Shell functions · termux-info, termux-battery-status, dedsec-hash FILE, dedsec-storage\n",
                 "Συναρτήσεις · termux-info, termux-battery-status, dedsec-hash ΑΡΧΕΙΟ, dedsec-storage\n"));
        append("Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+"\n"+String.join(", ",Build.SUPPORTED_ABIS)
            +"\n"+t("Battery","Μπαταρία")+" "+(level>=0&&level<=100?level+"%":"—")+" · "+
            t("Free space","Ελεύθερος χώρος")+" "+getFilesDir().getUsableSpace()/1048576+" MiB\n");
    }
    private void scale(int delta){
        int size=Math.min(28,Math.max(10,prefs.getInt("size",14)+delta));
        output.setTextSize(size); prefs.edit().putInt("size",size).apply();
        for(LiveShell s:sessions)styleLive(s);
    }
    private void updateBattery(File file){
        BatteryManager bm=getSystemService(BatteryManager.class);
        int level=bm==null?-1:bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        String json="{\"percentage\":"+(level>=0&&level<=100?level:"null")+"}\n";
        // Write the existing descriptor only. Never follow a replacement symlink.
        try{
            java.io.FileDescriptor fd=android.system.Os.open(file.getAbsolutePath(),
                android.system.OsConstants.O_WRONLY|android.system.OsConstants.O_NOFOLLOW|android.system.OsConstants.O_NONBLOCK,0);
            try{
                if(!android.system.OsConstants.S_ISREG(android.system.Os.fstat(fd).st_mode))return;
                byte[] bytes=json.getBytes(StandardCharsets.UTF_8);
                android.system.Os.write(fd,bytes,0,bytes.length);
                android.system.Os.ftruncate(fd,bytes.length);
            }finally{android.system.Os.close(fd);}
        }catch(Exception ignored){}
    }
    private volatile File activeBattery;
    private final BroadcastReceiver batteryEvents=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent event){
            File file=activeBattery;
            if(file!=null&&!closed)writer.execute(()->{if(file==activeBattery)updateBattery(file);});
        }
    };
    @Override protected void onStart(){
        super.onStart();started=true;updateTermuxVisibility();
        registerReceiver(batteryEvents,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }
    @Override protected void onPause(){
        if(api!=null)api.device.nearby.stop();
        super.onPause();
    }
    @Override protected void onStop(){
        if(api!=null)api.device.paused();
        started=false;updateTermuxVisibility();unregisterReceiver(batteryEvents);
        super.onStop();
    }
    private void confirmRestart(boolean switchMode){
        Runnable restart=()->{if(switchMode)lineMode=!lineMode;startSession();};
        if(shell==null){restart.run();return;}
        new AlertDialog.Builder(this).setTitle(t("Stop this shell and restart?","Διακοπή και επανεκκίνηση κελύφους;"))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->restart.run()).show();
    }
    private void startSession(){
        final int ticket;
        Process old;
        synchronized(lock){ticket=++generation;old=shell;shell=null;}
        if(old!=null)old.destroyForcibly();
        history.clear(); input.setText(""); input.setEnabled(false);
        synchronized(lock){pending.setLength(0);}
        final boolean forceLine=lineMode;
        hasPty=false;
        new Thread(()->{
            Process child=null;
            File startup=null,batteryFile=null;
            try{
                File home=new File(getFilesDir(),"dedsec-os/workspace");
                if(!home.isDirectory()&&!home.mkdirs()&&!home.isDirectory())throw new IOException("HOME");
                File bridge=new File(getApplicationInfo().nativeLibraryDir,"libdedsecpty.so");
                boolean usePty=!forceLine&&bridge.canExecute();
                ProcessBuilder builder=new ProcessBuilder(usePty?bridge.getAbsolutePath():"/system/bin/sh").directory(home).redirectErrorStream(true);
                File state=File.createTempFile("battery-",".json",getCacheDir());
                batteryFile=state;
                updateBattery(state);
                builder.environment().put("DEDSEC_BATTERY",state.getAbsolutePath());
                api.configure(builder);
                String init="unset LD_PRELOAD\n"+api.aliases()+"set +o emacs 2>/dev/null || :\n"
                    +"PS1=''\nalias termux-info=termux_info\ntermux_info() { echo 'DedSec Terminal "+(api.packages.bundled()?"0.15":"0.9")+" / Android API "+Build.VERSION.SDK_INT+"'; uname -m; }\n"
                    +"alias termux-battery-status=termux_battery_status\ntermux_battery_status() { \"$DEDSEC_API\" termux-battery-status 2>/dev/null || /system/bin/cat \"$DEDSEC_BATTERY\"; }\n"
                    +"alias dedsec-storage=dedsec_storage\ndedsec_storage() { /system/bin/df -k \"$HOME\"; }\n"
                    +"alias dedsec-hash=dedsec_hash\ndedsec_hash() { /system/bin/toybox sha256sum \"$@\"; }\n";
                startup=File.createTempFile("session-",".rc",getCacheDir());
                try(FileOutputStream file=new FileOutputStream(startup)){file.write(init.getBytes(StandardCharsets.UTF_8));}
                builder.environment().put("ENV",startup.getAbsolutePath());
                builder.environment().put("TERM","dumb");
                builder.environment().put("PS1","");
                builder.environment().put("HOME",home.getAbsolutePath());
                builder.environment().put("TMPDIR",getCacheDir().getAbsolutePath());
                try{child=builder.start();}
                catch(IOException failed){
                    if(!usePty)throw failed;
                    usePty=false;
                    child=builder.command("/system/bin/sh").start();
                }
                if(!usePty){
                    child.getOutputStream().write(init.getBytes(StandardCharsets.UTF_8));
                    child.getOutputStream().flush();
                }
                final boolean interactive=usePty;
                synchronized(lock){
                    if(closed||ticket!=generation)return;
                    activeBattery=state;
                    shell=child;
                }
                ui.post(()->{if(!closed&&ticket==generation){hasPty=interactive;
                    append(interactive?"PTY · 80×24\n":t("Line mode\n","Λειτουργία γραμμής\n"));
                    input.setEnabled(true);if(currentLive==null)input.requestFocus();}});
                try(Reader reader=new InputStreamReader(child.getInputStream(),StandardCharsets.UTF_8)){
                    char[] buf=new char[2048]; int count;
                    while(ticket==generation && (count=reader.read(buf))!=-1)queue(ticket,buf,count);
                }
                if(child.waitFor()==125&&interactive)ui.post(()->{
                    if(ticket==generation&&!closed){lineMode=true;append(t("PTY unavailable. Restart for line mode.\n","Το PTY δεν είναι διαθέσιμο. Επανεκκίνησε σε λειτουργία γραμμής.\n"));}
                });
            }catch(Exception e){if(ticket==generation)queue(ticket,e.toString().toCharArray(),e.toString().length());}
            finally{
                if(startup!=null)startup.delete();
                if(batteryFile!=null)batteryFile.delete();
                if(child!=null&&child.isAlive())child.destroyForcibly();
                ui.post(()->{if(!closed&&ticket==generation){shell=null;input.setEnabled(false);append(t("\nSession ended. Tap Restart.\n","\nΗ συνεδρία έληξε. Πάτησε Επανεκκίνηση.\n"));}});
            }
        },"dedsec-shell").start();
    }
    private void submit(){
        Process current=shell; if(current==null||!input.isEnabled())return;
        String line=input.getText().toString();
        if(line.indexOf('\n')>=0||line.indexOf('\r')>=0||line.indexOf(0)>=0){
            input.setError(t("Send one line at a time","Στείλε μία γραμμή κάθε φορά"));return;
        }
        if(line.getBytes(StandardCharsets.UTF_8).length>(hasPty?4000:8192)){input.setError(t("Line too long","Πολύ μεγάλη γραμμή"));return;}
        if(writesPending>=8){input.setError(t("Shell busy","Το κέλυφος είναι απασχολημένο"));return;}
        input.setText(""); if(!privateInput)append("$ "+line+"\n");
        if(!privateInput&&!line.isEmpty()&&!line.startsWith(" ")){history.addFirst(line);if(history.size()>40)history.removeLast();}
        transmit(current,line+"\n");
    }
    private void control(String code){
        if(!hasPty||shell==null||!input.isEnabled())return;
        transmit(shell,code);
    }
    private int writesPending;
    private void transmit(Process current,String data){
        if(writesPending>=8){input.setError(t("Shell busy","Το κέλυφος είναι απασχολημένο"));return;}
        // Keep the editor connected to its IME across submissions. Reattaching
        // after every write can duplicate the first key on older keyboards.
        writesPending++;
        writer.execute(()->{
            try{
                if(current!=shell||closed)return;
                File file=activeBattery;
                if(file!=null && data.endsWith("\n"))updateBattery(file);
                current.getOutputStream().write(data.getBytes(StandardCharsets.UTF_8));
                current.getOutputStream().flush();
            }catch(IOException error){
                ui.post(()->{if(!closed&&current==shell)append(t("Shell write failed. Check the session before retrying.\n",
                    "Η αποστολή απέτυχε. Έλεγξε τη συνεδρία πριν ξαναδοκιμάσεις.\n"));});
            }finally{ui.post(()->writesPending--);}
        });
    }
    private void queue(int ticket,char[] data,int size){
        synchronized(lock){
            if(closed||ticket!=generation)return;
            pending.append(data,0,size);
            if(pending.length()>32768)pending.delete(0,pending.length()-24576);
            if(scheduled)return;
            scheduled=true;
            ui.postDelayed(()->{
                String text;
                synchronized(lock){text=pending.toString();pending.setLength(0);scheduled=false;}
                if(!closed)append(text.replace("\r","").replaceAll("\\x1b\\[[0-9;?]*[ -/]*[@-~]",""));
            },48);
        }
    }
    private void append(String text){
        if(closed)return;
        CharSequence prior=output.getText();
        if(prior.length()+text.length()>65536)output.setText(prior.subSequence(Math.max(0,prior.length()-24576),prior.length()));
        output.append(text);scroll.post(()->scroll.scrollTo(0,output.getBottom()));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(api!=null&&api.device.picked(request,result,data))return;
        if(api!=null&&api.picked(request,result==RESULT_OK&&data!=null?data.getData():null))return;
        if(request==72&&result==RESULT_OK&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme()))review(data.getData());
        if(request==71&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException ignored){}
            setPicture(uri);
        }
    }
    private void pickImage(){
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),71);}
            catch(ActivityNotFoundException e){Toast.makeText(this,t("No file picker","Δεν υπάρχει επιλογέας αρχείων"),Toast.LENGTH_SHORT).show();}
        }
    private void pickTheme(){
        new AlertDialog.Builder(this).setTitle(t("Terminal theme","Θέμα τερματικού"))
            .setSingleChoiceItems(new String[]{t("Lavender","Λεβάντα"),t("Green on black","Πράσινο σε μαύρο"),t("Ocean","Ωκεανός"),t("Amber","Κεχριμπάρι"),t("White on black","Λευκό σε μαύρο")},theme,(d,i)->{
                theme=i;prefs.edit().putInt("theme",i).apply();themeColors();d.dismiss();
            }).show();
    }
    private void setPicture(Uri uri){
        String old=prefs.getString("photo","");
        if(!old.isEmpty()&&!old.equals(String.valueOf(uri)))try{
            getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }catch(SecurityException ignored){}
        prefs.edit().putString("photo",uri==null?"":uri.toString()).apply();
        pictureRevision++;
        for(LiveShell tab:sessions)styleLive(tab);
        panel.setBackgroundColor(themes[theme][0]);
        if(uri!=null)loadPicture(uri);
    }
    private void loadPicture(Uri uri){
        int rev=++pictureRevision;
        new Thread(()->{
            try{
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
                if(opts.outWidth<1||opts.outHeight<1)throw new IOException();
                opts.inJustDecodeBounds=false; opts.inSampleSize=1;
                while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1024)opts.inSampleSize*=2;
                Bitmap image;
                try(InputStream in=getContentResolver().openInputStream(uri)){image=BitmapFactory.decodeStream(in,null,opts);}
                if(image==null)throw new IOException();
                ui.post(()->{if(!closed&&rev==pictureRevision){
                    BitmapDrawable bg=new BitmapDrawable(getResources(),image);
                    bg.setColorFilter(0xa0130d21,PorterDuff.Mode.SRC_ATOP);panel.setBackground(bg);
                }});
            }catch(Exception ignored){ui.post(()->{if(!closed&&rev==pictureRevision)setPicture(null);});}
        },"terminal-background").start();
    }
    @Override protected void onDestroy(){
        synchronized(lock){closed=true;generation++;if(shell!=null)shell.destroyForcibly();}
        for(File file:staged)file.delete();
        if(floating!=null)floating.restore(false);
        for(LiveShell s:sessions){panel.removeView(s.view);s.close();}
        sessions.clear();
        if(api!=null)api.close();
        if(termux!=null)termux.dispose();
        if(speech!=null)speech.shutdown();
        writer.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy();
    }
}
