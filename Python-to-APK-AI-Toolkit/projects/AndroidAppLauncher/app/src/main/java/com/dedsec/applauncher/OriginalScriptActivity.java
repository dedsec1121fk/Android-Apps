package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import com.chaquo.python.Python;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Original scripts run in a separate app-owned process, never in the launcher UI interpreter. */
public class OriginalScriptActivity extends Activity {
    private static final Set<String> KEYS=new HashSet<>(Arrays.asList(
        "ctfgod","detective","tamagotchi","buzz","qr","linkshield","tree","filetype","password","smartnotes","fileconverter","petfriends","terminalarcade","loadingscreen"));
    private static final int IMPORT=814,EXPORT=815;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<String> inputs=new LinkedBlockingQueue<>(1);
    private final Object outputLock=new Object();
    private final StringBuilder pending=new StringBuilder();
    private final java.util.regex.Pattern ansi=java.util.regex.Pattern.compile("\\u001b\\[[0-?]*[ -/]*[@-~]");
    private TextView output,status;
    private android.media.MediaPlayer gameMusic,gameEffect;
    private String gameFrame;
    private boolean frameScheduled;
    private EditText input;
    private Button send,importButton,exportButton,stop;
    private ScrollView scroll;
    private HorizontalScrollView terminalHorizontal;
    private float terminalSize;
    private boolean wrapTerminal,autoFollow,fitTerminal;
    private volatile int terminalColumns=60,terminalRows=36;
    private android.content.SharedPreferences terminalPrefs;
    private TextView zoomLabel;
    private String key,language="en";
    private File home,exportFile;
    private volatile boolean running,waiting,closed,cancelled;
    private volatile long inputGeneration;
    private volatile Thread worker;
    private boolean drainScheduled;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private String t(String en,String el){return "el".equals(language)?el:en;}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        key=pythonSession()?"python":getIntent().getStringExtra("script");
        if(!pythonSession()&&(key==null||!KEYS.contains(key))){finish();return;}
        if("password".equals(key))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        language=LauncherLanguage.current(this);
        if(!"el".equals(language))language="en";
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff100e18);root.setPadding(dp(10),dp(6),dp(10),dp(8));
        TextView title=new TextView(this);title.setText(pythonSession()?"Python 3":DedSecCatalog.byPackage("script."+key).name);
        title.setTextColor(0xffe9ddff);title.setTextSize(20);root.addView(title);
        status=new TextView(this);status.setTextColor(0xffc4b5fd);root.addView(status);
        LinearLayout files=new LinearLayout(this);
        importButton=button(files,t("Import file","Εισαγωγή αρχείου"),this::pickImport);
        exportButton=button(files,t("Export file","Εξαγωγή αρχείου"),this::pickExport);
        stop=button(files,t("Stop","Διακοπή"),this::requestStop);root.addView(files);
        terminalPrefs=getSharedPreferences("terminal_display",MODE_PRIVATE);
        terminalSize=Math.max(4,Math.min(30,terminalPrefs.getFloat(key+"_size",isTimedGame()?11:13)));
        fitTerminal=terminalPrefs.getBoolean(key+"_fit",isTimedGame());
        wrapTerminal=terminalPrefs.getBoolean(key+"_wrap",false);
        autoFollow=terminalPrefs.getBoolean(key+"_follow",!isTimedGame());
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        button(toolbar,"A−",()->resizeTerminal(-1)).setContentDescription(t("Decrease Terminal Size","Μείωση μεγέθους τερματικού"));
        zoomLabel=new TextView(this);zoomLabel.setGravity(android.view.Gravity.CENTER);zoomLabel.setTextColor(Color.WHITE);
        toolbar.addView(zoomLabel,new LinearLayout.LayoutParams(0,-2,1));
        button(toolbar,"A+",()->resizeTerminal(1)).setContentDescription(t("Increase Terminal Size","Αύξηση μεγέθους τερματικού"));
        button(toolbar,t("Display","Οθόνη"),this::terminalSettings);
        root.addView(toolbar);
        scroll=new ScrollView(this);scroll.setFillViewport(true);
        terminalHorizontal=new HorizontalScrollView(this);terminalHorizontal.setFillViewport(true);
        output=new TextView(this);output.setTypeface(Typeface.MONOSPACE);output.setTextSize(terminalSize);
        output.setTextColor(Color.WHITE);output.setTextIsSelectable(!"password".equals(key));output.setPadding(dp(4),dp(8),dp(4),dp(8));
        terminalHorizontal.addView(output,new FrameLayout.LayoutParams(-2,-2));
        scroll.addView(terminalHorizontal,new ScrollView.LayoutParams(-1,-2));
        applyTerminalDisplay();
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol||b-t!=ob-ot)updateTerminalGeometry();
        });
        android.view.ScaleGestureDetector zoom=new android.view.ScaleGestureDetector(this,new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(android.view.ScaleGestureDetector detector){
                fitTerminal=false;terminalSize=Math.max(4,Math.min(30,terminalSize*detector.getScaleFactor()));
                applyTerminalDisplay();return true;
            }
            @Override public void onScaleEnd(android.view.ScaleGestureDetector detector){saveTerminalDisplay();}
        });
        output.setOnTouchListener((v,event)->{
            zoom.onTouchEvent(event);
            if(event.getPointerCount()>1||zoom.isInProgress()){
                v.getParent().requestDisallowInterceptTouchEvent(true);return true;
            }
            if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP||event.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL)v.getParent().requestDisallowInterceptTouchEvent(false);
            return false;
        });
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(this);
        input=new EditText(this);input.setSingleLine(true);input.setTextColor(Color.WHITE);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        row.addView(input,new LinearLayout.LayoutParams(0,-2,1));send=button(row,t("Send","Αποστολή"),this::sendInput);
        input.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEND||(event!=null&&event.getKeyCode()==android.view.KeyEvent.KEYCODE_ENTER)){if(event==null||(event.getAction()==android.view.KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0))sendInput();return true;}return false;});
        if(pythonSession())button(row,"Ctrl+D",()->sendCommand(END_INPUT));
        root.addView(row);
        if("smartnotes".equals(key)||"fileconverter".equals(key)||isTimedGame()){
            LinearLayout arrows=new LinearLayout(this);
            button(arrows,"←",()->sendCommand("/left"));
            button(arrows,"↑",()->sendCommand("/up"));
            button(arrows,"↓",()->sendCommand("/down"));
            button(arrows,"→",()->sendCommand("/right"));
            button(arrows,"↵",()->sendCommand("/enter"));
            root.addView(arrows);
            LinearLayout actions=new LinearLayout(this);
            button(actions,t("Save","Αποθ."),()->sendCommand("/save"));
            button(actions,"Esc",()->sendCommand("/esc"));
            button(actions,"⌫",()->sendCommand("/backspace"));
            button(actions,t("Cancel","Άκυρο"),()->sendCommand("/cancel"));
            root.addView(actions);
        }
        LauncherSafeInsets.apply(root);setContentView(root);setWaiting(false,false);
        showWorkspace();
        if (Arrays.asList("qr","fileconverter","tree","python").contains(key)
                && com.dedsec.terminal.DownloadPublisher.requestLegacy(this,817)) return;
        startConsole();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==817&&!closed)startConsole();
    }
    private void startConsole(){
        scroll.post(()->{updateTerminalGeometry();start(language);});
    }
    private void applyTerminalDisplay(){
        output.setTextSize(terminalSize);
        output.setHorizontallyScrolling(!wrapTerminal);
        output.setLayoutParams(new FrameLayout.LayoutParams(wrapTerminal?-1:-2,-2));
        terminalHorizontal.setHorizontalScrollBarEnabled(!wrapTerminal);
        if(wrapTerminal)terminalHorizontal.scrollTo(0,0);
        updateTerminalGeometry();
    }
    // A real terminal's character geometry is determined by its viewport
    // and monospace font metrics, not a fixed Python screen size.
    private void updateTerminalGeometry(){
        if(output==null||scroll==null)return;
        int width=scroll.getWidth()-output.getPaddingLeft()-output.getPaddingRight();
        int height=scroll.getHeight()-output.getPaddingTop()-output.getPaddingBottom();
        if(width>0&&height>0){
            float density=getResources().getDisplayMetrics().scaledDensity;
            if(fitTerminal){
                float charWidth=output.getPaint().measureText("M")/Math.max(1f,output.getTextSize());
                float lineHeight=output.getLineHeight()/Math.max(1f,output.getTextSize());
                // Keep the full original game canvas visible by default;
                // landscape or explicit zoom can expose a larger canvas.
                float target=Math.min(width/(60f*Math.max(.1f,charWidth)),height/(36f*Math.max(1f,lineHeight)));
                terminalSize=Math.max(4f,Math.min(30f,target/density));
                output.setTextSize(terminalSize);
            }
            float cellWidth=Math.max(1f,output.getPaint().measureText("M"));
            terminalColumns=Math.max(20,Math.min(200,(int)(width/cellWidth)));
            terminalRows=Math.max(12,Math.min(120,height/Math.max(1,output.getLineHeight())));
        }
        zoomLabel.setText(Math.round(terminalSize)+" sp");
    }
    public int terminalColumns(){return terminalColumns;}
    public int terminalRows(){return terminalRows;}
    private void saveTerminalDisplay(){
        terminalPrefs.edit().putFloat(key+"_size",terminalSize).putBoolean(key+"_wrap",wrapTerminal).putBoolean(key+"_follow",autoFollow).putBoolean(key+"_fit",fitTerminal).apply();
    }
    private void resizeTerminal(float delta){
        fitTerminal=false;terminalSize=Math.max(4,Math.min(30,terminalSize+delta));applyTerminalDisplay();saveTerminalDisplay();
    }
    private void terminalSettings(){
        String[] labels={t("Wrap long lines","Αναδίπλωση γραμμών"),t("Follow new output","Αυτόματη κύλιση"),t("Fit full terminal screen","Προσαρμογή πλήρους τερματικού")};
        new AlertDialog.Builder(this).setTitle(t("Terminal display","Οθόνη τερματικού"))
            .setMultiChoiceItems(labels,new boolean[]{wrapTerminal,autoFollow,fitTerminal},(d,index,on)->{
                if(index==0)wrapTerminal=on;else if(index==1)autoFollow=on;else fitTerminal=on;
                applyTerminalDisplay();saveTerminalDisplay();
            }).setNeutralButton(t("Reset","Επαναφορά"),(d,w)->{
                terminalSize=isTimedGame()?11:13;wrapTerminal=false;autoFollow=!isTimedGame();fitTerminal=isTimedGame();applyTerminalDisplay();saveTerminalDisplay();
            }).setPositiveButton(android.R.string.ok,null).show();
    }
    private Button button(LinearLayout parent,String label,Runnable action){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->action.run());
        parent.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
    }
    private void showWorkspace(){
        home=new File(getFilesDir(),pythonSession()?"dedsec-os/workspace":"original_scripts/"+key+"/"+language);
        new File(home,"Downloads").mkdirs();
        if("filetype".equals(key))new File(home,"Downloads/File Type Checker").mkdirs();
        importButton.setText(t("Import file","Εισαγωγή αρχείου"));exportButton.setText(t("Export file","Εξαγωγή αρχείου"));
        stop.setText(t("Stop","Διακοπή"));send.setText(t("Send","Αποστολή"));
    }
    /** Called synchronously by the script worker only after the writer closes. */
    public String publishOutput(String path) throws IOException {
        if(isCancelled())throw new InterruptedIOException();
        return com.dedsec.terminal.DownloadPublisher.publish(this,home,key,new File(path));
    }
    public String privateOutputMessage(){
        return t("Saved privately. Use Export file to copy it to Downloads.",
                 "Ιδιωτική αποθήκευση. Χρησιμοποίησε Εξαγωγή αρχείου για αντιγραφή στις Λήψεις.");
    }
    public int writeTextPdf(String text,String path) throws IOException {
        if(text.length()>262144)throw new IOException(t("Document exceeds 256K characters","Το έγγραφο ξεπερνά τους 256K χαρακτήρες"));
        File file=new File(path).getCanonicalFile();
        File permitted=new File(home,pythonSession()?"Downloads":"Downloads/File Converter/PDF");
        if(!permitted.getCanonicalFile().equals(file.getParentFile())||!file.getName().endsWith(".pdf"))throw new IOException("PDF");
        android.text.TextPaint ink=new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        ink.setTextSize(11f);ink.setColor(Color.BLACK);
        android.text.StaticLayout lines=android.text.StaticLayout.Builder.obtain(text,0,text.length(),ink,515)
            .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE).setIncludePad(false).build();
        int count=0,line=0;
        android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();
        try{
            while(line<lines.getLineCount()){
                if(cancelled||++count>128)throw new IOException(t("Cancelled or over 128 pages","Ακύρωση ή πάνω από 128 σελίδες"));
                int top=lines.getLineTop(line),end=line+1;
                while(end<lines.getLineCount()&&lines.getLineBottom(end)-top<=762)end++;
                android.graphics.pdf.PdfDocument.Page page=doc.startPage(
                    new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,count).create());
                try{
                    android.graphics.Canvas canvas=page.getCanvas();
                    canvas.translate(40,40-top);
                    canvas.clipRect(0,top,515,lines.getLineBottom(end-1));
                    lines.draw(canvas);
                }finally{doc.finishPage(page);}
                line=end;
            }
            File tmp=File.createTempFile("pdf-",".part",permitted);
            try{
                try(FileOutputStream stream=new FileOutputStream(tmp)){doc.writeTo(stream);stream.getFD().sync();}
                if(cancelled||!tmp.renameTo(file))throw new IOException("PDF");
            }finally{tmp.delete();}
        }finally{doc.close();}
        return count;
    }
    private boolean pythonSession(){return this instanceof com.dedsec.terminal.PythonActivity;}
    private boolean switching;
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(pythonSession())return;
        String requested=intent.getStringExtra("script");
        String requestedLanguage="el".equals(LauncherLanguage.current(this))?"el":"en";
        if(requested==null||!KEYS.contains(requested)||(!"en".equals(requestedLanguage)&&!"el".equals(requestedLanguage)))return;
        if(switching||closed||(requested.equals(key)&&requestedLanguage.equals(language)))return;
        Runnable change=()->{
            if(switching||closed)return;
            switching=true;
            final Thread pending=worker;
            cancelSession();
            new Thread(()->{
                if(pending!=null)try{pending.join(4000);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
                handler.post(()->{
                    switching=false;
                    if(closed||isFinishing())return;
                    if(pending!=null&&pending.isAlive()){
                        Toast.makeText(this,t("Current session is still closing. Try again.","Η συνεδρία κλείνει ακόμα. Δοκίμασε ξανά."),Toast.LENGTH_LONG).show();
                        return;
                    }
                    setIntent(intent);
                    recreate();
                });
            },"original-script-switch").start();
        };
        if(running)new AlertDialog.Builder(this)
            .setMessage(t("Switch to the requested app? Unsaved changes may be lost.","Μετάβαση στην επιλεγμένη εφαρμογή; Οι μη αποθηκευμένες αλλαγές μπορεί να χαθούν."))
            .setPositiveButton(android.R.string.ok,(d,w)->change.run()).setNegativeButton(android.R.string.cancel,null).show();
        else change.run();
    }
    public boolean isCancelled(){return cancelled||closed;}
    public boolean isTimedGame(){return "petfriends".equals(key)||"terminalarcade".equals(key);}
    private void start(String lang){
        if(running||closed||switching)return;
        language=lang;
        showWorkspace();exportButton.setEnabled(true);clearOutput();inputs.clear();cancelled=false;running=true;stop.setText(t("Stop","Διακοπή"));
        status.setText(pythonSession()?t("Local Python session","Τοπική συνεδρία Python"):"smartnotes".equals(key)?t("Reminder notifications require permission; delivery may be delayed by Android.","Οι ειδοποιήσεις υπενθυμίσεων απαιτούν άδεια· το Android μπορεί να καθυστερήσει την παράδοση."):t("Running original English edition","Εκτελείται η αρχική ελληνική έκδοση"));
        if("smartnotes".equals(key)&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},816);
        worker=new Thread(()->{
            try{
                EmbeddedPythonRuntime.start(this);
                if(pythonSession())Python.getInstance().getModule("dedsec_python").callAttr("session",lang,home.getAbsolutePath(),this);
                else Python.getInstance().getModule("dedsec_script_console").callAttr("run",key,lang,home.getAbsolutePath(),this);
            }catch(Throwable error){if(!cancelled)write("\n"+error.getClass().getSimpleName()+": "+error.getMessage()+"\n");}
            finally{
                running=false;waiting=false;++inputGeneration;worker=null;
                handler.post(()->{
                    releaseAudio(true);releaseAudio(false);
                    if(closed)return;setWaiting(false,false);
                    status.setText(t("Session ended.","Η συνεδρία έληξε."));
                    stop.setText(t("Restart","Επανεκκίνηση"));
                });
            }
        },"dedsec-original-script");worker.start();
    }
    /** Bridge called only by allowlisted in-package Python modules. */
    public void write(String text){
        synchronized(outputLock){
            pending.append(text);
            if(pending.length()>65536)pending.delete(0,pending.length()-65536);
            if(!drainScheduled){drainScheduled=true;handler.postDelayed(this::drain,60);}
        }
    }
    private void drain(){
        String text;
        synchronized(outputLock){text=pending.toString();pending.setLength(0);drainScheduled=false;}
        if(closed||output==null)return;
        text=ansi.matcher(text).replaceAll("").replace("\r","");
        String combined=output.getText().toString()+text;
        if(combined.length()>65536)combined=combined.substring(combined.length()-65536);
        output.setText(combined);
        if(autoFollow)scroll.post(()->scroll.scrollTo(0,terminalHorizontal.getBottom()));
    }
    public void clearOutput(){
        synchronized(outputLock){pending.setLength(0);}
        handler.post(()->{if(!closed&&output!=null)output.setText("");});
    }
    private boolean passwordPrompt;
    private static final String END_INPUT=new String("");
    private void setWaiting(boolean value,boolean secret){
        if(closed)return;
        // Preserve the Python input connection between ordinary prompts. Never
        // carry a draft into or out of a password prompt.
        boolean attached=pythonSession() && running && !cancelled && !secret && !passwordPrompt;
        input.setEnabled(value||attached);
        send.setEnabled(value);
        if(!attached)input.setText("");
        if(passwordPrompt!=secret){
            passwordPrompt=secret;
            input.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
            input.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        if(value&&pythonSession()&&!input.hasFocus())input.requestFocus();
        input.setHint(secret?t("Password","Κωδικός"):t("Type here","Πληκτρολόγησε εδώ"));
    }
    public String readLine(int timeout,boolean secret){
        if(cancelled||closed)return null;
        boolean continuous=isTimedGame()&&timeout>0&&!secret;
        if(!waiting){
            if(!continuous)inputs.clear();
            waiting=true;
            final long generation=++inputGeneration;
            handler.post(()->{if(waiting&&inputGeneration==generation&&!closed)setWaiting(true,secret);});
        }
        try{
            String line=timeout>0?inputs.poll(timeout,TimeUnit.MILLISECONDS):inputs.take();
            return line==END_INPUT?null:line;
        }
        catch(InterruptedException interrupted){return null;}
        finally{
            if(!continuous||cancelled||closed){
                waiting=false;
                final long generation=++inputGeneration;
                handler.post(()->{if(!waiting&&inputGeneration==generation&&!closed)setWaiting(false,false);});
            }
        }
    }
    private void sendCommand(String command){
        if(!waiting||cancelled||!send.isEnabled()||inputs.remainingCapacity()==0)return;
        // Only the worker advances waiting and inputGeneration. Invalidating
        // those after offer() can race the next read and strand its prompt.
        input.setText("");
        if(!isTimedGame())send.setEnabled(false);
        inputs.offer(command);
    }
    private void sendInput(){sendCommand(input.getText().toString());}
    public void renderFrame(String value){
        synchronized(outputLock){
            gameFrame=value;
            if(!frameScheduled){frameScheduled=true;handler.postDelayed(()->{
                String frame;
                synchronized(outputLock){frame=gameFrame;gameFrame=null;frameScheduled=false;}
                if(!closed&&frame!=null&&output!=null&&!android.text.TextUtils.equals(output.getText(),frame))output.setText(frame);
            },40);}
        }
    }
    private void releaseAudio(boolean loop){
        android.media.MediaPlayer player=loop?gameMusic:gameEffect;
        if(loop)gameMusic=null;else gameEffect=null;
        if(player!=null)try{player.release();}catch(RuntimeException ignored){}
    }
    public boolean playGameAudio(String path,boolean loop){
        if(!isTimedGame()||closed||cancelled)return false;
        final File audio=new File(path);
        try{
            if(!audio.getCanonicalPath().startsWith(new File(home,"Pet Friends/sounds").getCanonicalPath()+File.separator)||!audio.isFile()||!audio.getName().endsWith(".wav"))return false;
        }catch(IOException ex){return false;}
        handler.post(()->{
            if(closed||cancelled)return;
            releaseAudio(loop);
            android.media.MediaPlayer player=new android.media.MediaPlayer();
            if(loop)gameMusic=player;else gameEffect=player;
            try{
                player.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_GAME).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
                player.setDataSource(audio.getAbsolutePath());player.setLooping(loop);player.setVolume(loop?.24f:.62f,loop?.24f:.62f);
                player.setOnPreparedListener(p->{if(!closed&&!cancelled&&(loop?gameMusic:gameEffect)==p)p.start();});
                player.setOnErrorListener((p,w,e)->{if((loop?gameMusic:gameEffect)==p)releaseAudio(loop);return true;});
                if(!loop)player.setOnCompletionListener(p->{if(gameEffect==p)releaseAudio(false);});
                player.prepareAsync();
            }catch(Exception ex){releaseAudio(loop);}
        });
        return true;
    }
    public void stopGameAudio(boolean loop){handler.post(()->releaseAudio(loop));}
    public boolean openGameUrl(String raw){
        if(!isTimedGame()||closed)return false;
        Uri uri=Uri.parse(raw);
        if(!"https".equals(uri.getScheme())||!"ded-sec.space".equalsIgnoreCase(uri.getHost()))return false;
        handler.post(()->{
            if(closed)return;
            try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(RuntimeException ignored){}
        });
        return true;
    }
    public boolean setTerminalBanner(String art,int seconds){
        return "loadingscreen".equals(key)&&!closed&&TerminalLoadingScreen.save(this,art,seconds);
    }
    public boolean removeTerminalBanner(){
        return "loadingscreen".equals(key)&&!closed&&TerminalLoadingScreen.remove(this);
    }
    public boolean updateTerminalBannerDelay(int seconds){
        return "loadingscreen".equals(key)&&!closed&&TerminalLoadingScreen.updateDelay(this,seconds);
    }
    public boolean scheduleNoteReminder(String title,String iso,String text,long at){
        if(!"smartnotes".equals(key)||closed||at<=System.currentTimeMillis())return false;
        return SmartNotesReminderReceiver.schedule(this,language,title,iso,text,at);
    }
    public void notifyMessage(String title,String message){
        handler.post(()->{
            if(closed)return;
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm==null)return;
            ModuleNotifications.post(this,"script."+key,title,message);
        });
    }
    public String getClipboard(){
        FutureTask<String> task=new FutureTask<>(()->{
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            ClipData clip=cm==null?null:cm.getPrimaryClip();
            return clip==null||clip.getItemCount()==0?"":String.valueOf(clip.getItemAt(0).coerceToText(this));
        });
        handler.post(task);try{return task.get(3,TimeUnit.SECONDS);}catch(Exception e){return "";}
    }
    public void setClipboard(String text){
        handler.post(()->{
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            if(cm!=null){ClipData clip=ClipData.newPlainText("DedSec",text);
                if(Build.VERSION.SDK_INT>=33){PersistableBundle bundle=new PersistableBundle();bundle.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(bundle);}
                cm.setPrimaryClip(clip);}
        });
    }
    private void cancelSession(){cancelled=true;Thread w=worker;if(w!=null)w.interrupt();}
    private void requestStop(){
        if(!running){start(language);return;}
        new AlertDialog.Builder(this).setMessage(t("Stop the original script? Unsaved changes may be lost.","Να σταματήσει το script; Οι μη αποθηκευμένες αλλαγές μπορεί να χαθούν."))
            .setPositiveButton(android.R.string.ok,(d,w)->{cancelSession();if(pythonSession())finish();}).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void pickImport(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,IMPORT);
    }
    private File exportRoot(){
        return "password".equals(key) ? new File(home,"Downloads/Password Master Backup") : home;
    }
    private boolean exportable(File source)throws IOException{
        File root=exportRoot().getCanonicalFile();
        return root.toPath().startsWith(home.getCanonicalFile().toPath())
                && source.getCanonicalFile().toPath().startsWith(root.toPath())
                && !java.nio.file.Files.isSymbolicLink(source.toPath());
    }
    private void pickExport(){browseExports(exportRoot());}
    private void browseExports(File folder){
        final File workspace=home;
        final File root=exportRoot();
        exportButton.setEnabled(false);
        new Thread(()->{
            ArrayList<File> files=new ArrayList<>();
            try{
                if(!exportable(folder))throw new IOException();
                File[] children=folder.listFiles();
                if(children!=null)for(File item:children){
                    if(!java.nio.file.Files.isSymbolicLink(item.toPath())&&(item.isDirectory()||item.isFile()))files.add(item);
                }
                files.sort(Comparator.comparing((File f)->!f.isDirectory())
                    .thenComparing(Comparator.comparingLong(File::lastModified).reversed())
                    .thenComparing(File::getName,String.CASE_INSENSITIVE_ORDER));
            }catch(IOException|SecurityException error){files.clear();}
            ArrayList<String> labels=new ArrayList<>();
            if(!folder.equals(root))labels.add("↑  "+t("Up one folder","Πάνω φάκελος"));
            for(File f:files)labels.add(f.getName()+(f.isDirectory()?"/":""));
            handler.post(()->{
                if(closed||isFinishing()||workspace!=home)return;
                exportButton.setEnabled(true);
                if(labels.isEmpty()){
                    Toast.makeText(this,t("No files yet","Δεν υπάρχουν αρχεία"),Toast.LENGTH_SHORT).show();
                    return;
                }
                new AlertDialog.Builder(this).setTitle(folder.equals(root)?t("Export a file","Εξαγωγή αρχείου"):folder.getName())
                    .setItems(labels.toArray(new String[0]),(d,index)->{
                        if(!folder.equals(root)&&index==0){browseExports(folder.getParentFile());return;}
                        File source=files.get(index-(folder.equals(root)?0:1));
                        if(source.isDirectory()){browseExports(source);return;}
                        exportFile=source;
                        String name=source.getName();
                        String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
                        String mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .setType(mime==null?"application/octet-stream":mime)
                            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),EXPORT);
                    }).setNegativeButton(android.R.string.cancel,null).show();
            });
        },"browse-exports").start();
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();File current=home;
        if(req==IMPORT)new Thread(()->{
            try{
                String name="imported_file";
                try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                    if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
                }
                name=name==null?"imported_file":name.replaceAll("[/\\\\\\p{Cntrl}]","_");
                if(name.equals(".")||name.equals("..")||name.isEmpty())name="imported_file";
                String relative="filetype".equals(key)?"Downloads/File Type Checker":"Downloads";
                if("fileconverter".equals(key)){
                    int dot=name.lastIndexOf('.');
                    String ext=dot<0?"":name.substring(dot+1).toUpperCase(java.util.Locale.ROOT);
                    if("JPEG".equals(ext))ext="JPG";if("TIF".equals(ext))ext="TIFF";
                    if(!java.util.Arrays.asList("JPG","PNG","WEBP","BMP","TIFF","GIF","ICO","TGA","TXT","CSV","JSON","ZIP","TAR","GZ","BZ2").contains(ext))throw new IOException("Unsupported input format");
                    relative="Downloads/File Converter/"+ext;
                }
                File folder=new File(current,relative);folder.mkdirs();
                if(!folder.getCanonicalFile().toPath().startsWith(current.getCanonicalFile().toPath()))throw new IOException();
                File dest=new File(folder,name);int suffix=1;
                while(!dest.createNewFile())dest=new File(folder,suffix+++"_"+name);
                try(InputStream in=getContentResolver().openInputStream(uri);
                    OutputStream out=java.nio.file.Files.newOutputStream(dest.toPath(),java.nio.file.StandardOpenOption.WRITE,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                    copy(in,out);
                }catch(Exception ex){dest.delete();throw ex;}
                write("\n"+t("Imported: ","Εισαγωγή: ")+dest.getAbsolutePath()+"\n");
            }catch(Exception ex){write("\n"+t("Import failed","Αποτυχία εισαγωγής")+"\n");}
        },"original-file-import").start();
        if(req==EXPORT&&exportFile!=null){File source=exportFile;exportFile=null;new Thread(()->{
            try{
                if(!exportable(source)||!source.isFile())throw new IOException();
                try(InputStream in=java.nio.file.Files.newInputStream(source.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS);
                    OutputStream out=getContentResolver().openOutputStream(uri,"wt")){copy(in,out);}
                write("\n"+t("Export complete","Η εξαγωγή ολοκληρώθηκε")+"\n");
            }
            catch(Exception ex){write("\n"+t("Export failed","Αποτυχία εξαγωγής")+"\n");}
        },"original-file-export").start();}
    }
    private static void copy(InputStream in,OutputStream out)throws IOException{
        if(in==null||out==null)throw new IOException("File unavailable");byte[] buffer=new byte[32768];int n;
        while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
    }
    @Override public void onBackPressed(){
        if(!running){finish();return;}
        new AlertDialog.Builder(this).setMessage(t("Close the script? Unsaved changes may be lost.","Κλείσιμο του script; Οι μη αποθηκευμένες αλλαγές μπορεί να χαθούν."))
            .setPositiveButton(android.R.string.ok,(d,w)->{cancelSession();finish();}).setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override protected void onDestroy(){
        closed=true;cancelSession();releaseAudio(true);releaseAudio(false);handler.removeCallbacksAndMessages(null);super.onDestroy();
        // This activity is declared in :scriptconsole, never the main launcher process.
        if(isFinishing()){
            final Thread pending=worker;
            // Let the original game save its data and stop audio/network workers first.
            new Thread(()->{if(pending!=null)try{pending.join(1500);}catch(InterruptedException ignored){}android.os.Process.killProcess(android.os.Process.myPid());},"original-script-shutdown").start();
        }
    }
}
