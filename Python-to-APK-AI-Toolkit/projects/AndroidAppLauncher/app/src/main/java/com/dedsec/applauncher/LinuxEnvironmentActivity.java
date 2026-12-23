package com.dedsec.applauncher;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.io.*;

public final class LinuxEnvironmentActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private static final String TERMUX="com.termux",API="com.termux.api",STYLE="com.termux.styling",STORE="org.fdroid.fdroid";
    private static final String PERMISSION="com.termux.permission.RUN_COMMAND";
    private static final String HOME="/data/data/com.termux/files/home";
    private static final String COMMAND="python3 \"$HOME/DedSec/Scripts/Settings.py\" --menu dedsec_os";
    private LinearLayout body;
    private boolean greek;
    static boolean isCompanion(String p){return TERMUX.equals(p)||API.equals(p)||STYLE.equals(p)||STORE.equals(p);}
    private String t(String en,String el){return greek?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle s){
        super.onCreate(s);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xFF101921);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(12),dp(16),dp(20));
        scroll.addView(body);LauncherSafeInsets.apply(scroll);setContentView(scroll);
    }
    @Override protected void onResume(){super.onResume();if(body!=null)render();}
    private void text(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextColor(Color.WHITE);v.setTextSize(size);v.setPadding(0,dp(8),0,dp(6));body.addView(v);}
    private void button(String s,Runnable action){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setOnClickListener(v->action.run());body.addView(b,new LinearLayout.LayoutParams(-1,-2));}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private String version(String p){try{return getPackageManager().getPackageInfo(p,0).versionName;}catch(Exception e){return null;}}
    private void copy(String s){((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("DedSec Linux",s));toast(t("Copied. Review before pasting in Termux.","Αντιγράφηκε. Έλεγξε πριν την εκτέλεση."));}
    private void browse(String s){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(s)));}catch(Exception e){toast(t("No browser available","Δεν υπάρχει browser"));}}
    private void open(String p){Intent i=getPackageManager().getLaunchIntentForPackage(p);if(i!=null)startActivity(i);else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+p)));}
    private void companion(String name,String p){
        String v=version(p);text(name+" · "+(v==null?t("Not installed","Δεν εγκαταστάθηκε"):v),17);
        if(v!=null)button(t("Open / app info","Άνοιγμα / πληροφορίες"),()->open(p));
        button(t("Official installation / update","Επίσημη εγκατάσταση / ενημέρωση"),()->{
            if(STORE.equals(p)){browse("https://f-droid.org/");return;}
            if(version(STORE)!=null)try{Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+p));i.setPackage(STORE);startActivity(i);return;}catch(Exception ignored){}
            browse("https://f-droid.org/packages/"+p+"/");
        });
    }
    private void render(){
        body.removeAllViews();text("DEDSEC / LINUX",26);
        text(t("Android shell · Android kernel and system tools.","Κέλυφος Android · πυρήνας και εργαλεία συστήματος Android."),14);
        button(t("Open graphical Linux desktop","Άνοιγμα γραφικού Linux"),()->startActivity(new Intent(this,LinuxVirtualMachineActivity.class).putExtra("auto_desktop",true)));
        button(t("Linux VM settings / terminal profiles","Ρυθμίσεις VM / προφίλ τερματικού"),()->startActivity(new Intent(this,LinuxVirtualMachineActivity.class).putExtra("auto_desktop",false)));
        button(t("Open built-in terminal","Άνοιγμα ενσωματωμένου τερματικού"),()->startActivity(new Intent(this,LocalTerminalActivity.class)));
        text(t("Real rootless Linux via Termux. Use the same F-Droid source for all Termux components. Android confirms each installation. Existing apps are never removed automatically.","Linux χωρίς root μέσω Termux. Χρησιμοποίησε την ίδια πηγή F-Droid για τα πρόσθετα. Κάθε εγκατάσταση απαιτεί έγκριση Android."),15);
        companion("F-Droid",STORE);companion("Termux",TERMUX);companion("Termux:API",API);companion("Termux:Styling",STYLE);
        text(t("Original DedSec OS · Linux mode","Αρχικό DedSec OS · Linux"),21);
        text(t("Use the complete Settings.py in the original project. Install prerequisites, clone only if you do not already have the project, then launch. Review commands before running.","Χρησιμοποίησε το πλήρες Settings.py. Εγκατάστησε προαπαιτούμενα, κλωνοποίησε μόνο αν δεν υπάρχει ήδη το έργο και έλεγξε τις εντολές."),15);
        button(t("Copy prerequisites","Αντιγραφή προαπαιτούμενων"),()->copy("pkg update && pkg install python python-requests git termux-api proot-distro"));
        button(t("Copy project setup (new installation only)","Αντιγραφή εγκατάστασης (μόνο νέα)"),()->copy("git clone https://github.com/dedsec1121fk/DedSec-Project.git \"$HOME/DedSec\""));
        button(t("Copy original desktop command","Αντιγραφή εντολής desktop"),()->copy(COMMAND));
        if(version(TERMUX)!=null)button(t("Open Termux terminal","Άνοιγμα Termux"),()->open(TERMUX));
        button(t("Export original pinned Settings.py","Εξαγωγή αρχικού Settings.py"),()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"DedSec-Settings.py"),8211));
        text(t("Optional direct launch requires the broad Termux RUN_COMMAND permission and allow-external-apps=true. Manual launch needs neither. Only enable if you trust the launcher. Keep the desktop local and enable login.","Η προαιρετική άμεση εκκίνηση απαιτεί ευρεία άδεια RUN_COMMAND και allow-external-apps=true. Η χειροκίνητη εκκίνηση δεν τα χρειάζεται. Κράτησε το desktop τοπικό με σύνδεση."),14);
        button(t("Official Termux permission guide","Επίσημος οδηγός αδειών"),()->browse("https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent"));
        button(t("Launch original DedSec OS in Termux","Εκκίνηση αρχικού DedSec OS στο Termux"),this::confirmLaunch);
        button(t("Back","Πίσω"),this::finish);
    }
    private void confirmLaunch(){
        if(version(TERMUX)==null){toast(t("Install Termux first.","Εγκατάστησε πρώτα Termux."));return;}
        new AlertDialog.Builder(this).setTitle(t("Launch original desktop?","Εκκίνηση desktop;"))
            .setMessage(COMMAND+"\n\n"+t("Runs your existing project in a visible terminal session. The original script may perform normal project maintenance. No output is collected.","Εκτελεί το υπάρχον έργο σε ορατό τερματικό. Το script μπορεί να κάνει συντήρηση. Δεν συλλέγεται έξοδος."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Launch","Εκκίνηση"),(d,w)->{
                if(checkSelfPermission(PERMISSION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{PERMISSION},8212);return;}
                Intent i=new Intent("com.termux.RUN_COMMAND").setClassName(TERMUX,"com.termux.app.RunCommandService");
                i.putExtra("com.termux.RUN_COMMAND_PATH","/data/data/com.termux/files/usr/bin/python3");
                i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",new String[]{HOME+"/DedSec/Scripts/Settings.py","--menu","dedsec_os"});
                i.putExtra("com.termux.RUN_COMMAND_WORKDIR",HOME);
                i.putExtra("com.termux.RUN_COMMAND_BACKGROUND",false);
                i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION","0");
                try{startService(i);}catch(Exception e){toast(t("Direct launch denied; use the manual command.","Η εκκίνηση απορρίφθηκε. Χρησιμοποίησε την εντολή."));}
            }).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){super.onRequestPermissionsResult(code,p,grants);if(code==8212)toast(t("Review Termux external-app setting, then tap Launch again. Manual launch is available.","Έλεγξε τη ρύθμιση εξωτερικών εφαρμογών Termux και πάτησε Εκκίνηση ξανά."));}
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(code!=8211||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();new Thread(()->{
            try(InputStream in=getAssets().open("dedsec_os/Settings.py");OutputStream out=getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new IOException("Missing output stream");
                byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                runOnUiThread(()->toast(t("Source exported","Ο κώδικας εξήχθη")));
            }catch(Exception e){runOnUiThread(()->toast(t("Export failed","Αποτυχία εξαγωγής")));}
        },"dedsec-source-export").start();
    }
}
