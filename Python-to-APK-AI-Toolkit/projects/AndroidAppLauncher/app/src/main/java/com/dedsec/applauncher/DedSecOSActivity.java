package com.dedsec.applauncher;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.ByteArrayInputStream;
import java.io.File;
import org.json.JSONObject;

/** Original browser desktop inside a local-only Android WebView. */
public final class DedSecOSActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private WebView web;
    private TextView status;
    private String origin="";
    private volatile boolean disposed=false;
    private boolean greek;
    private String t(String en,String el){return greek?el:en;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        // Select before allocating the original Python runtime or any WebView.
        LinearLayout menu=new LinearLayout(this);menu.setOrientation(LinearLayout.VERTICAL);menu.setBackgroundColor(LauncherHardwareSkin.BLACK);menu.setPadding(24,24,24,24);LauncherSafeInsets.apply(menu);
        TextView title=new TextView(this);title.setText("DEDSEC OS");title.setTextColor(0xffc99ef1);title.setTextSize(24);menu.addView(title);
        TextView note=new TextView(this);note.setText(t("Linux Lite is recommended for 3–4 GB phones. The original DedSec workspace is also available.","Το Linux Lite προτείνεται για κινητά 3–4 GB RAM. Ο αρχικός χώρος DedSec παραμένει διαθέσιμος."));note.setTextColor(Color.WHITE);menu.addView(note);
        Button lite=new Button(this);lite.setAllCaps(false);lite.setText(t("Linux Lite · graphical desktop","Linux Lite · γραφικό περιβάλλον"));lite.setOnClickListener(v->openLinux());menu.addView(lite);
        Button original=new Button(this);original.setAllCaps(false);original.setText(t("Original DedSec desktop","Αρχική επιφάνεια DedSec"));original.setOnClickListener(v->openDesktop());menu.addView(original);setContentView(menu);
    }
    private boolean desktopStarted;
    private void openLinux(){startActivity(new android.content.Intent(this,LinuxVirtualMachineActivity.class));finish();}
    private void openDesktop(){
        if(desktopStarted)return;desktopStarted=true;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(LauncherHardwareSkin.BLACK);LauncherSafeInsets.apply(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button exit=new Button(this);exit.setText(t("Back","Πίσω"));exit.setOnClickListener(v->finish());
        header.addView(exit);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setText(t("DedSec OS · Loading desktop","DedSec OS · Φόρτωση γραφικού περιβάλλοντος"));
        header.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        Button linux=new Button(this);linux.setText(t("Terminal","Τερματικό"));linux.setOnClickListener(v->startActivity(new android.content.Intent(this,LocalTerminalActivity.class)));header.addView(linux);Button vm=new Button(this);vm.setText("Linux VM");vm.setOnClickListener(v->openLinux());header.addView(vm);root.addView(header);
        web=new WebView(this);
        web.setBackgroundColor(LauncherHardwareSkin.BLACK);
        web.getSettings().setJavaScriptEnabled(true);web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        web.getSettings().setSupportMultipleWindows(false);
        web.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            private boolean permitted(Uri uri){
                return !origin.isEmpty() && "http".equals(uri.getScheme()) &&
                    "127.0.0.1".equals(uri.getHost()) && uri.getPort()==Uri.parse(origin).getPort();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !permitted(req.getUrl());}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri uri=req.getUrl();
                if(permitted(uri)||"data".equals(uri.getScheme())||"blob".equals(uri.getScheme()))return null;
                return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView v,String url){
                if(!disposed && permitted(Uri.parse(url)))status.setText(t("DedSec OS · Private workspace","DedSec OS · Ιδιωτικός χώρος"));
            }
        });
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        new Thread(()->{
            try{
                synchronized(Python.class){if(!Python.isStarted())Python.start(new AndroidPlatform(getApplicationContext()));}
                File space=new File(getFilesDir(),"dedsec-os");
                JSONObject session=new JSONObject(Python.getInstance().getModule("dedsec_os_android")
                    .callAttr("start",space.getAbsolutePath(),greek?"el":"en").toString());
                if(disposed){Python.getInstance().getModule("dedsec_os_android").callAttr("stop");return;}
                runOnUiThread(()->{
                    if(disposed)return;
                    origin=session.optString("url");
                    String token=session.optString("token");
                    CookieManager.getInstance().setAcceptCookie(true);
                    CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
                    CookieManager.getInstance().setCookie(origin,"dedsec_launcher_session="+token+"; Path=/; HttpOnly; SameSite=Strict",ok->{
                        if(!disposed && ok)web.loadUrl(origin);
                        else if(!disposed)status.setText(t("Could not initialize private session","Αποτυχία ιδιωτικής συνεδρίας"));
                    });
                });
            }catch(Exception error){runOnUiThread(()->{if(!disposed)status.setText(t("Desktop could not start: ","Αποτυχία εκκίνησης: ")+error.getMessage());});}
        },"dedsec-os-start").start();
    }
    @Override protected void onDestroy(){
        disposed=true;
        if(web!=null){web.stopLoading();web.destroy();web=null;}
        if(!origin.isEmpty())CookieManager.getInstance().setCookie(origin,"dedsec_launcher_session=; Path=/; Max-Age=0");
        if(desktopStarted)new Thread(()->{try{if(Python.isStarted())Python.getInstance().getModule("dedsec_os_android").callAttr("stop");}catch(Exception ignored){}},"dedsec-os-stop").start();
        super.onDestroy();
    }
}
