package com.dedsec.applauncher;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** User-operated native Android shell. No WebView bridge, remote execution, root, or Termux. */
public final class LocalTerminalActivity extends Activity{
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private TextView output;private EditText input;private ScrollView scroll;private Button run;
    private volatile Process process;private volatile boolean disposed;
    private boolean greek,bannerActive;
    private final android.os.Handler bannerHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private String t(String en,String el){return greek?el:en;}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(12),dp(12),dp(12));root.setBackgroundColor(LauncherHardwareSkin.BLACK);
        TextView title=new TextView(this);title.setText("DEDSEC OS / LOCAL TERMINAL");title.setTextColor(0xffc99ef1);title.setGravity(Gravity.CENTER);title.setTextSize(18);root.addView(title);
        TextView note=new TextView(this);note.setText(t("Native Android shell. Commands run with this application's permissions, in the private OS workspace. Not a GNU/Linux distribution. Run only commands you trust.","Κέλυφος Android. Οι εντολές εκτελούνται με τα δικαιώματα της εφαρμογής στον ιδιωτικό χώρο OS. Δεν είναι διανομή GNU/Linux. Εκτέλεσε μόνο έμπιστες εντολές."));note.setTextColor(Color.WHITE);root.addView(note);
        output=new TextView(this);output.setTextColor(Color.WHITE);output.setTypeface(Typeface.MONOSPACE);output.setTextSize(13);output.setTextIsSelectable(true);
        scroll=new ScrollView(this);scroll.addView(output);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        input=new EditText(this);input.setSingleLine(true);input.setTextColor(Color.WHITE);input.setHint("uname -a");input.setHintTextColor(0xffcccccc);input.setTypeface(Typeface.MONOSPACE);root.addView(input,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);run=new Button(this);run.setText(t("Run","Εκτέλεση"));run.setOnClickListener(v->execute());actions.addView(run,new LinearLayout.LayoutParams(0,-2,1));
        Button stop=new Button(this);stop.setText(t("Stop","Διακοπή"));stop.setOnClickListener(v->{if(bannerActive){finishBanner();return;}Process p=process;if(p!=null)p.destroyForcibly();});actions.addView(stop,new LinearLayout.LayoutParams(0,-2,1));
        Button clear=new Button(this);clear.setText(t("Clear","Καθαρισμός"));clear.setOnClickListener(v->output.setText(""));actions.addView(clear,new LinearLayout.LayoutParams(0,-2,1));root.addView(actions);
        LauncherSafeInsets.apply(root);setContentView(root);
        TerminalLoadingScreen.Config banner=TerminalLoadingScreen.read(this);
        if(banner!=null&&banner.delay>0){
            bannerActive=true;run.setEnabled(false);input.setEnabled(false);
            output.setText(banner.art+"\n\n"+t("Stop to skip loading screen","Διακοπή για παράκαμψη"));
            bannerHandler.postDelayed(this::finishBanner,banner.delay*1000L);
        }else append("Android Linux kernel / toybox shell\n$ ");
    }
    private void finishBanner(){
        if(disposed||!bannerActive)return;
        bannerActive=false;bannerHandler.removeCallbacksAndMessages(null);output.setText("");input.setEnabled(true);run.setEnabled(true);append("Android Linux kernel / toybox shell\n$ ");
    }
    private void append(String text){if(disposed)return;CharSequence old=output.getText();if(old.length()+text.length()>100000){int trim=Math.min(old.length(),Math.max(0,old.length()+text.length()-80000));output.setText(old.subSequence(trim,old.length()));}output.append(text);scroll.post(()->scroll.fullScroll(ScrollView.FOCUS_DOWN));}
    private void execute(){
        if(process!=null||!run.isEnabled())return;
        String command=input.getText().toString().trim();if(command.isEmpty())return;input.setText("");run.setEnabled(false);append(command+"\n");
        new Thread(()->{
            Process local=null;
            try{
                File workspace=new File(getFilesDir(),"dedsec-os/workspace");if(!workspace.isDirectory()&&!workspace.mkdirs())throw new IOException("Workspace unavailable");
                ProcessBuilder builder=new ProcessBuilder("/system/bin/sh","-c",command);builder.directory(workspace);builder.redirectErrorStream(true);builder.environment().put("HOME",workspace.getAbsolutePath());
                local=builder.start();process=local;if(disposed){local.destroyForcibly();return;}
                final Process running=local;Thread timeout=new Thread(()->{try{if(!running.waitFor(45,TimeUnit.SECONDS))running.destroyForcibly();}catch(Exception ignored){}});timeout.start();
                local.getOutputStream().close();
                byte[] buffer=new byte[2048];int n,total=0;try(InputStream reader=local.getInputStream()){
                    while((n=reader.read(buffer))!=-1){total+=n;if(total>65536){local.destroyForcibly();break;}String part=new String(buffer,0,n,java.nio.charset.StandardCharsets.UTF_8);runOnUiThread(()->append(part));}
                }
                int code=local.waitFor();runOnUiThread(()->append("\n[exit "+code+"]\n$ "));
            }catch(Exception e){runOnUiThread(()->append("\n"+e.getMessage()+"\n$ "));}
            finally{if(local!=null&&local.isAlive())local.destroyForcibly();process=null;runOnUiThread(()->{if(!disposed)run.setEnabled(true);});}
        },"dedsec-local-terminal").start();
    }
    @Override protected void onDestroy(){disposed=true;bannerHandler.removeCallbacksAndMessages(null);Process p=process;if(p!=null)p.destroyForcibly();super.onDestroy();}
}
