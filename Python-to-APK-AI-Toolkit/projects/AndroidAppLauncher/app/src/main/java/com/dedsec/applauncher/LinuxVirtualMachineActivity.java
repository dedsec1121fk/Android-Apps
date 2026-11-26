package com.dedsec.applauncher;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Isolated user-space x86 machine with its own guest kernel. No Termux, root,
 * Android JavaScript bridge, or guest network relay. All guest assets are packaged in the APK and served locally. */
public final class LinuxVirtualMachineActivity extends Activity {
    private static final String ORIGIN="https://dedsec-vm.invalid/";
    private static final Set<String> ASSETS=new HashSet<>(Arrays.asList(
        "index.html","vm.js","vm.css","libv86.js","v86.wasm","v86-fallback.wasm",
        "seabios.bin","vgabios.bin","buildroot.bin","LICENSE.txt","SOURCES.txt","guest-manifest.json"));
    private LinearLayout body;private WebView web;
    private volatile boolean disposed;private boolean greek;
    private String t(String en,String el){return greek?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(LauncherHardwareSkin.BLACK);body.setPadding(dp(8),dp(8),dp(8),dp(8));
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back=new Button(this);back.setText(t("Back","Πίσω"));back.setOnClickListener(v->finish());bar.addView(back);
        TextView heading=new TextView(this);heading.setText("DEDSEC OS / LINUX VM");heading.setGravity(Gravity.CENTER);heading.setTextColor(0xffc99ef1);heading.setTextSize(16);bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));body.addView(bar);
        LauncherSafeInsets.apply(body);setContentView(body);
        openVm();
    }
    private WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    private void openVm(){
        if(disposed||web!=null)return;
        web=new WebView(this);web.setBackgroundColor(LauncherHardwareSkin.BLACK);
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.setWebViewClient(new WebViewClient(){
            private boolean local(Uri u){return "https".equals(u.getScheme())&&"dedsec-vm.invalid".equals(u.getHost())&&u.getPort()==-1;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !local(req.getUrl());}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri u=req.getUrl();if(!local(u)||!"GET".equals(req.getMethod()))return denied();
                String path=u.getPath();if(path==null||!path.startsWith("/"))return denied();String name=path.substring(1);
                try{
                    InputStream in;
                    if(ASSETS.contains(name))in=getAssets().open("linux-vm/"+name);
                    else return denied();
                    String mime=name.endsWith(".html")?"text/html":name.endsWith(".js")?"application/javascript":name.endsWith(".css")?"text/css":name.endsWith(".wasm")?"application/wasm":name.endsWith(".txt")?"text/plain":"application/octet-stream";
                    Map<String,String> headers=new HashMap<>();headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-store");
                    return new WebResourceResponse(mime,mime.startsWith("text/")||mime.equals("application/javascript")?"UTF-8":null,200,"OK",headers,in);
                }catch(Exception e){return denied();}
            }
        });
        body.addView(web,new LinearLayout.LayoutParams(-1,0,1));web.loadUrl(ORIGIN+"index.html?lang="+(greek?"el":"en"));
    }
    @Override protected void onPause(){if(web!=null)web.evaluateJavascript("window.dedsecPause && window.dedsecPause()",null);super.onPause();}
    @Override protected void onResume(){super.onResume();if(web!=null)web.evaluateJavascript("window.dedsecResume && window.dedsecResume()",null);}
    @Override protected void onDestroy(){disposed=true;if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
