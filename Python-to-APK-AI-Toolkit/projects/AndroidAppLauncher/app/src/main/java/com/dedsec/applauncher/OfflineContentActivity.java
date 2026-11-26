package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.net.Uri;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.Log;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.Gravity;
import android.view.View;
import com.chaquo.python.Python;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.FileInputStream;
import java.io.ByteArrayInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Offline website and original Offline Survival assets included in the launcher. */
public final class OfflineContentActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private WebView browser;
    private TextView loading;
    private boolean survival;
    private volatile ZipFile snapshot;
    private volatile boolean closing=false;
    private volatile boolean websiteLoaded=false;
    private static final String LOG="DedSecOffline";
    private static final int PORT=18811;
    private static final String HOST="dedsec.offline";
    private static final String PUBLIC_SITE="ded-sec.space";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        survival="survival".equals(getIntent().getStringExtra("mode"));
        getWindow().setStatusBarColor(Color.BLACK);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0913);
        loading=new TextView(this);
        loading.setText(survival?"Preparing Offline Survival Project…":"Preparing the offline DedSec Project website…");
        loading.setTextColor(Color.WHITE);
        loading.setGravity(Gravity.CENTER);
        loading.setTextSize(16);
        loading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        root.addView(loading,new LinearLayout.LayoutParams(-1,76));
        browser=new WebView(this);
        browser.setBackgroundColor(0xFF080812);
        WebSettings web=browser.getSettings();
        web.setJavaScriptEnabled(true);
        web.setDomStorageEnabled(true);
        web.setAllowFileAccess(false);
        web.setAllowContentAccess(false);
        web.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        browser.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request) {
                Uri uri=request.getUrl();
                if(!survival &&
                    (HOST.equals(uri.getHost()) || PUBLIC_SITE.equalsIgnoreCase(uri.getHost())))
                    return localAsset(uri.getPath());
                // Do not fetch online accounts, APIs or analytics from the offline copy.
                if(!survival && !"127.0.0.1".equals(uri.getHost()))
                    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
                return super.shouldInterceptRequest(view,request);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                Uri uri=request.getUrl();
                String host=uri.getHost();
                if(HOST.equals(host) || (survival && "127.0.0.1".equals(host)))return false;
                if(!survival && PUBLIC_SITE.equalsIgnoreCase(host)
                    && hasPackagedPath(uri.getPath())) {
                    Uri local=uri.buildUpon().scheme("https").authority(HOST).build();
                    view.loadUrl(local.toString());
                    return true;
                }
                if(!request.isForMainFrame())return true;
                new AlertDialog.Builder(OfflineContentActivity.this)
                    .setTitle("Online link")
                    .setMessage("This link needs Internet access. Open it in your browser?")
                    .setPositiveButton("Open",(d,w)-> {
                        try {startActivity(new Intent(Intent.ACTION_VIEW,uri));}
                        catch(Exception error){showError(error);}
                    })
                    .setNegativeButton(android.R.string.cancel,null).show();
                return true;
            }
            @Override public void onPageFinished(WebView view,String url) {
                if(closing)return;
                if(!survival && url!=null && url.startsWith("https://"+HOST+"/")){
                    websiteLoaded=true;
                    Log.i(LOG,"WEBSITE_PAGE_READY "+url);
                    loading.setVisibility(View.GONE);
                }else if(survival && url!=null && url.startsWith("http://127.0.0.1:")){
                    Log.i(LOG,"SURVIVAL_PAGE_READY "+url);
                    loading.setVisibility(View.GONE);
                }
            }
        });
        root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        new Thread(this::prepare,"dedsec-offline-content").start();
    }

    private boolean hasPackagedPath(String requestPath){
        ZipFile archive=snapshot;
        if(archive==null || requestPath==null || requestPath.contains("..")
            || requestPath.contains("\\"))return false;
        String path=requestPath.replaceFirst("^/+","");
        if(path.isEmpty())path="index.html";
        return archive.getEntry(path)!=null
            || (path.endsWith("/") && archive.getEntry(path+"index.html")!=null);
    }

    private File copyArchive(String name)throws Exception {
        File output=new File(getCacheDir(),name);
        if(output.length()>1024)return output;
        File partial=new File(getCacheDir(),name+".partial");
        try(InputStream input=getAssets().open(name);
            FileOutputStream stream=new FileOutputStream(partial)) {
            byte[] data=new byte[65536];int read;
            while((read=input.read(data))!=-1)stream.write(data,0,read);
        }
        if(!partial.renameTo(output))throw new IllegalStateException("Cannot prepare offline snapshot");
        return output;
    }

    private void unpack(File archive,File root)throws Exception {
        File marker=new File(root,".dedsec-ready");
        if(marker.exists())return;
        root.mkdirs();
        long total=0;
        try(ZipInputStream zip=new ZipInputStream(new FileInputStream(archive))) {
            ZipEntry entry;byte[] bytes=new byte[65536];
            while((entry=zip.getNextEntry())!=null) {
                File file=new File(root,entry.getName());
                String prefix=root.getCanonicalPath()+File.separator;
                if(!file.getCanonicalPath().startsWith(prefix))throw new SecurityException("Unsafe archive entry");
                if(entry.isDirectory()){file.mkdirs();continue;}
                file.getParentFile().mkdirs();
                try(FileOutputStream out=new FileOutputStream(file)) {
                    int read;
                    while((read=zip.read(bytes))!=-1) {
                        total+=read;
                        if(total>950000000L)throw new SecurityException("Offline package exceeds safety limit");
                        out.write(bytes,0,read);
                    }
                }
            }
        }
        if(!new File(root,"Offline Survival.py").isFile()
           || !new File(root,"Offline Survival Database.json").isFile()
           || !new File(root,"Offline Survival Reader.html").isFile())
            throw new IllegalStateException("Offline Survival package is incomplete");
        marker.createNewFile();
    }

    private void prepare() {
        try {
            File archive=copyArchive(survival?"dedsec_survival_snapshot.zip":"dedsec_website_snapshot.zip");
            if(!survival) {
                ZipFile opened=new ZipFile(archive);
                if(opened.getEntry("index.html")==null){
                    opened.close();
                    throw new IllegalStateException("Website homepage missing");
                }
                if(closing){opened.close();return;}
                snapshot=opened;
                runOnUiThread(()->{
                    if(closing || browser==null)return;
                    loading.setText("Loading the offline DedSec Project website…");
                    browser.loadUrl("https://"+HOST+"/index.html");
                });
                return;
            }
            File data=new File(getFilesDir(),"embedded_survival");
            unpack(archive,data);
            EmbeddedPythonRuntime.start(this);
            Python.getInstance().getModule("offline_survival_android")
                .callAttr("start",data.getAbsolutePath(),PORT);
            boolean ready=false;
            for(int attempt=0;attempt<65;attempt++) {
                try{
                    HttpURLConnection connection=(HttpURLConnection)
                        new URL("http://127.0.0.1:"+PORT+"/").openConnection();
                    connection.setConnectTimeout(900);
                    connection.setReadTimeout(900);
                    int status=connection.getResponseCode();
                    connection.disconnect();
                    if(status>0 && status<500){ready=true;break;}
                }catch(Exception ignored){}
                Thread.sleep(450);
            }
            if(!ready)throw new IllegalStateException("Local Survival Command Center did not start");
            runOnUiThread(()->{
                if(closing || browser==null)return;
                loading.setText("Loading Offline Survival Command Center…");
                browser.loadUrl("http://127.0.0.1:"+PORT+"/");
            });
        }catch(Exception error){
            Log.e(LOG,"OFFLINE_PREPARATION_FAILED",error);
            runOnUiThread(()->{if(!closing)showError(error);});
        }
    }

    private WebResourceResponse localAsset(String requestPath) {
        try{
            if(closing || snapshot==null)return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            String path=requestPath==null?"":requestPath.replaceFirst("^/+", "");
            if(path.isEmpty())path="index.html";
            if(path.contains("..") || path.contains("\\") || path.indexOf('\0')>=0)
                throw new SecurityException("Invalid path");
            ZipEntry file=snapshot.getEntry(path);
            if(file==null && path.endsWith("/"))file=snapshot.getEntry(path+"index.html");
            if(file==null)return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            String extension=MimeTypeMap.getFileExtensionFromUrl(path).toLowerCase(Locale.ROOT);
            String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if("js".equals(extension) || "mjs".equals(extension))mime="application/javascript";
            if("svg".equals(extension))mime="image/svg+xml";
            if("woff2".equals(extension))mime="font/woff2";
            if("json".equals(extension))mime="application/json";
            if("wasm".equals(extension))mime="application/wasm";
            if(mime==null)mime="application/octet-stream";
            return new WebResourceResponse(mime,"UTF-8",snapshot.getInputStream(file));
        }catch(Exception error){
            return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
        }
    }

    private void showError(Exception error){
        loading.setText("Offline content unavailable: "+error.getMessage());
        new AlertDialog.Builder(this).setTitle("Offline content error")
            .setMessage(error.getMessage()).setPositiveButton(android.R.string.ok,null).show();
    }

    @Override public void onBackPressed(){
        if(browser!=null && browser.canGoBack())browser.goBack();
        else super.onBackPressed();
    }
    @Override protected void onDestroy(){
        closing=true;
        if(browser!=null){
            browser.stopLoading();
            browser.destroy();
            browser=null;
        }
        ZipFile used=snapshot;
        snapshot=null;
        if(used!=null)try{used.close();}catch(Exception ignored){}
        super.onDestroy();
    }
}
