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

/** Local, interactive line-mode shell. Never consume a command from a launch intent. */
public final class TerminalActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final StringBuilder pending = new StringBuilder();
    private final Object lock = new Object();
    private volatile Process shell;
    private volatile int generation;
    private volatile boolean closed;
    private boolean scheduled, greek, compact;
    private TextView output;
    private EditText input;
    private ScrollView scroll;
    private LinearLayout panel;
    private SharedPreferences prefs;
    private int pictureRevision;
    private String t(String en,String el){return greek?el:en;}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void action(LinearLayout row,String label,Runnable task){
        Button b=new Button(this);
        b.setText(label); b.setAllCaps(false); b.setMinWidth(0); b.setMinimumWidth(dp(46));
        b.setOnClickListener(v->task.run()); row.addView(b);
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        prefs=getSharedPreferences("terminal_ui",MODE_PRIVATE);
        panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xff171022);
        panel.setPadding(dp(10),dp(6),dp(10),dp(6));
        if(Build.VERSION.SDK_INT>=35)panel.setOnApplyWindowInsetsListener((v,i)->{
            Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            v.setPadding(a.left+dp(10),a.top+dp(6),a.right+dp(10),a.bottom+dp(6));
            return WindowInsets.CONSUMED;
        });
        LinearLayout row=new LinearLayout(this);
        HorizontalScrollView bar=new HorizontalScrollView(this);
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
            if(e!=null && e.getAction()!=KeyEvent.ACTION_DOWN)return true;
            submit();return true;
        });
        LinearLayout footer=new LinearLayout(this);
        footer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        action(footer,t("Send","Αποστολή"),this::submit); panel.addView(footer);
        action(row,t("History","Ιστορικό"),()->{
            String[] lines=history.toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle(t("Session history","Ιστορικό συνεδρίας"))
                .setItems(lines,(d,i)->{input.setText(lines[i]);input.setSelection(lines[i].length());}).show();
        });
        action(row,t("Clear","Καθαρισμός"),()->{output.setText("");history.clear();});
        action(row,t("Restart","Επανεκκίνηση"),this::startSession);
        action(row,"API",this::deviceReport);
        action(row,t("Image","Εικόνα"),()->{
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),71);}
            catch(ActivityNotFoundException e){Toast.makeText(this,t("No file picker","Δεν υπάρχει επιλογέας αρχείων"),Toast.LENGTH_SHORT).show();}
        });
        action(row,t("Reset image","Χωρίς εικόνα"),()->setPicture(null));
        action(row,"A−",()->scale(-1)); action(row,"A+",()->scale(1));
        action(row,t("Float","Παράθυρο"),this::resize);
        setContentView(panel);
        String photo=prefs.getString("photo","");
        if(!photo.isEmpty())loadPicture(Uri.parse(photo));
        output.setText("DedSec Terminal 0.1\n"+t("Local Android shell · commands use this app’s permissions. Input is visible.","Τοπικό κέλυφος Android · ισχύουν τα δικαιώματα της εφαρμογής. Η εισαγωγή είναι ορατή.")+"\n");
        startSession();
    }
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
        append("Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+"\n"+String.join(", ",Build.SUPPORTED_ABIS)
            +"\n"+t("Battery","Μπαταρία")+" "+(level>=0&&level<=100?level+"%":"—")+" · "+
            t("Free space","Ελεύθερος χώρος")+" "+getFilesDir().getUsableSpace()/1048576+" MiB\n");
    }
    private void scale(int delta){
        int size=Math.min(28,Math.max(10,prefs.getInt("size",14)+delta));
        output.setTextSize(size); prefs.edit().putInt("size",size).apply();
    }
    private void startSession(){
        final int ticket;
        Process old;
        synchronized(lock){ticket=++generation;old=shell;shell=null;}
        if(old!=null)old.destroyForcibly();
        history.clear(); input.setText(""); input.setEnabled(false);
        synchronized(lock){pending.setLength(0);}
        new Thread(()->{
            Process child=null;
            try{
                File home=new File(getFilesDir(),"dedsec-os/workspace");
                if(!home.isDirectory()&&!home.mkdirs()&&!home.isDirectory())throw new IOException("HOME");
                ProcessBuilder builder=new ProcessBuilder("/system/bin/sh").directory(home).redirectErrorStream(true);
                builder.environment().put("HOME",home.getAbsolutePath());
                builder.environment().put("TMPDIR",getCacheDir().getAbsolutePath());
                child=builder.start();
                synchronized(lock){
                    if(closed||ticket!=generation)return;
                    shell=child;
                }
                ui.post(()->{if(!closed&&ticket==generation){input.setEnabled(true);input.requestFocus();}});
                try(Reader reader=new InputStreamReader(child.getInputStream(),StandardCharsets.UTF_8)){
                    char[] buf=new char[2048]; int count;
                    while(ticket==generation && (count=reader.read(buf))!=-1)queue(ticket,buf,count);
                }
                child.waitFor();
            }catch(Exception e){if(ticket==generation)queue(ticket,e.toString().toCharArray(),e.toString().length());}
            finally{
                if(child!=null&&child.isAlive())child.destroyForcibly();
                ui.post(()->{if(!closed&&ticket==generation){shell=null;input.setEnabled(false);append(t("\nSession ended. Tap Restart.\n","\nΗ συνεδρία έληξε. Πάτησε Επανεκκίνηση.\n"));}});
            }
        },"dedsec-shell").start();
    }
    private void submit(){
        Process current=shell; if(current==null||!input.isEnabled())return;
        String line=input.getText().toString();
        if(line.length()>8192){input.setError(t("Line too long","Πολύ μεγάλη γραμμή"));return;}
        input.setText(""); append("$ "+line+"\n");
        if(!line.isEmpty()&&!line.startsWith(" ")){history.addFirst(line);if(history.size()>40)history.removeLast();}
        input.setEnabled(false);
        writer.execute(()->{
            try{current.getOutputStream().write((line+"\n").getBytes(StandardCharsets.UTF_8));current.getOutputStream().flush();}
            catch(IOException ignored){}
            ui.post(()->{if(!closed&&shell==current){input.setEnabled(true);input.requestFocus();}});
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
                if(!closed)append(text);
            },48);
        }
    }
    private void append(String text){
        if(closed)return;
        CharSequence prior=output.getText();
        if(prior.length()+text.length()>65536)output.setText(prior.subSequence(Math.max(0,prior.length()-24576),prior.length()));
        output.append(text);scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==71&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException ignored){}
            setPicture(uri);
        }
    }
    private void setPicture(Uri uri){
        String old=prefs.getString("photo","");
        if(!old.isEmpty()&&!old.equals(String.valueOf(uri)))try{
            getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }catch(SecurityException ignored){}
        prefs.edit().putString("photo",uri==null?"":uri.toString()).apply();
        pictureRevision++;
        panel.setBackgroundColor(0xff171022);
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
        writer.shutdownNow();ui.removeCallbacksAndMessages(null);super.onDestroy();
    }
}
