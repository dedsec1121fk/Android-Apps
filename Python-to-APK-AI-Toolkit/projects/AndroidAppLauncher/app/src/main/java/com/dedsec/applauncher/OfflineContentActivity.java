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
    private TextView loading,updateStatus;
    private android.widget.Button updateCheck;
    private volatile File survivalRoot;
    private volatile org.json.JSONObject bundledSource;
    private boolean checkingUpdate,checkedWebsiteThisVisit;
    private boolean greek(){return "el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());}
    private String t(String en,String el){return greek()?el:en;}
    private boolean survival;
    private volatile ZipFile snapshot;
    private final java.util.ArrayList<ZipFile> retiredSnapshots=new java.util.ArrayList<>();
    private volatile boolean closing=false;
    private volatile boolean websiteLoaded=false;
    private static final String LOG="DedSecOffline";
    // A new local origin avoids stale service workers installed by older APKs.
    private static final int PORT=18813;
    private static final int PICK_SURVIVAL_FILE=8891;
    private android.webkit.ValueCallback<Uri[]> pendingFile;
    private boolean survivalPageChecked;
    private static final String HOST="dedsec.offline";
    private static final String PUBLIC_SITE="ded-sec.space";
    private boolean websiteHost(String host){return HOST.equalsIgnoreCase(host)||PUBLIC_SITE.equalsIgnoreCase(host)||"www.ded-sec.space".equalsIgnoreCase(host)||"dedsec1121fk.github.io".equalsIgnoreCase(host);}

    private boolean websiteReady;

    @Override protected void onNewIntent(android.content.Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        if(websiteReady)openRequestedLesson();
    }

    private boolean openRequestedLesson(){
        if(survival||closing||browser==null||snapshot==null)return false;
        String requested=getIntent().getStringExtra("offline_search_path");
        getIntent().removeExtra("offline_search_path");
        if(requested==null||!UniversalSearchData.safePage(requested))return false;
        android.app.KeyguardManager lock=getSystemService(android.app.KeyguardManager.class);
        if(lock==null||lock.isDeviceLocked()||GhostAppLock.isLocked(this,"embedded:com.dedsec.projectwebsite"))return false;
        ZipEntry entry=snapshot.getEntry(requested);
        if(entry==null||entry.isDirectory())return false;
        browser.loadUrl("https://"+HOST+"/"+requested);
        return true;
    }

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
        android.widget.LinearLayout updates=new android.widget.LinearLayout(this);
        updates.setGravity(Gravity.CENTER_VERTICAL);
        updateStatus=new TextView(this);updateStatus.setTextColor(Color.WHITE);updateStatus.setTextSize(12);
        updateStatus.setText(getSharedPreferences("offline_content_checks",MODE_PRIVATE).getString(survival?"survival_status":"website_status",t("Offline copy","Αντίγραφο εκτός σύνδεσης")));
        updates.addView(updateStatus,new LinearLayout.LayoutParams(0,-2,1));
        updateCheck=new android.widget.Button(this);updateCheck.setAllCaps(false);
        updateCheck.setText(t("Check Updates","Έλεγχος Ενημερώσεων"));updateCheck.setEnabled(false);
        updateCheck.setOnClickListener(v->checkContent(true));updates.addView(updateCheck);
        if(survival){
            android.widget.Button reader=new android.widget.Button(this);reader.setAllCaps(false);reader.setText(t("Reader","Αναγνώστης"));
            reader.setOnClickListener(v->{if(browser!=null&&survivalRoot!=null)browser.loadUrl("http://127.0.0.1:"+PORT+"/reader.html");});
            updates.addView(reader);
        }
        if(!survival){
            android.widget.Button live=new android.widget.Button(this);live.setAllCaps(false);live.setText(t("Live Site","Ζωντανή Σελίδα"));
            live.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://ded-sec.space/")));}catch(Exception e){showError(e);}});
            updates.addView(live);
        }
        root.addView(updates,new LinearLayout.LayoutParams(-1,-2));
        browser=new WebView(this);
        // Keep the static offline site out of the GPU compositor on constrained devices.
        android.app.ActivityManager am=getSystemService(android.app.ActivityManager.class);
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        if(am!=null)am.getMemoryInfo(memory);
        if(!survival && (memory.totalMem<=4L*1024*1024*1024 || (am!=null&&am.isLowRamDevice())))
            browser.setLayerType(View.LAYER_TYPE_SOFTWARE,null);
        browser.setBackgroundColor(0xFF080812);
        WebSettings web=browser.getSettings();
        web.setJavaScriptEnabled(true);
        web.setDomStorageEnabled(true);
        web.setAllowFileAccess(false);
        web.setAllowContentAccess(false);
        web.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setCacheMode(WebSettings.LOAD_NO_CACHE);
        browser.setWebChromeClient(new android.webkit.WebChromeClient(){
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage message){
                if(survival&&message.messageLevel()==android.webkit.ConsoleMessage.MessageLevel.ERROR)
                    Log.e(LOG,"SURVIVAL_JS_ERROR "+message.message()+" line="+message.lineNumber());
                return super.onConsoleMessage(message);
            }
            @Override public boolean onShowFileChooser(WebView view,android.webkit.ValueCallback<Uri[]> callback,FileChooserParams params){
                if(!survival||!isSurvivalOrigin(Uri.parse(view.getUrl()==null?"":view.getUrl())))return false;
                if(pendingFile!=null)pendingFile.onReceiveValue(null);
                pendingFile=callback;
                try{startActivityForResult(params.createIntent(),PICK_SURVIVAL_FILE);return true;}
                catch(Exception e){pendingFile=null;callback.onReceiveValue(null);return true;}
            }
        });
        if(!survival){
            // The embedded site's virtual HTTPS origin must not use a stale
            // browser HTTP cache. Every local request resolves against the ZIP.
            web.setCacheMode(WebSettings.LOAD_NO_CACHE);
        }
        browser.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request) {
                Uri uri=request.getUrl();
                if(!survival &&
                    websiteHost(uri.getHost()))
                    return localAsset(uri.getPath());
                // Survival also stays strictly on its own loopback origin.
                if(survival&&!isSurvivalOrigin(uri))return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
                // Do not fetch online accounts, APIs or analytics from the offline copy.
                if(!survival)
                    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
                return super.shouldInterceptRequest(view,request);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
                Uri uri=request.getUrl();
                String host=uri.getHost();
                if((!survival&&HOST.equals(host)) || (survival&&isSurvivalOrigin(uri)))return false;
                if(!survival && websiteHost(host)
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
                    contentReady();
                }else if(survival && url!=null && isSurvivalOrigin(Uri.parse(url))){
                    Log.i(LOG,"SURVIVAL_PAGE_READY "+url);
                    if("/reader.html".equals(Uri.parse(url).getPath())){loading.setVisibility(View.GONE);}
                    else if(!survivalPageChecked&&"/".equals(Uri.parse(url).getPath())){
                        survivalPageChecked=true;
                        verifySurvivalNavigation(0);
                    }else if(survivalPageChecked){loading.setVisibility(View.GONE);}
                    contentReady();
                }
            }
        });
        root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        LauncherSafeInsets.apply(root);setContentView(root);
        new Thread(this::prepare,"dedsec-offline-content").start();
    }

    private static boolean isSurvivalOrigin(Uri uri){
        return uri!=null&&"http".equalsIgnoreCase(uri.getScheme())&&"127.0.0.1".equals(uri.getHost())&&uri.getPort()==PORT;
    }
    private void verifySurvivalNavigation(int attempt){
        if(closing||browser==null||!isSurvivalOrigin(Uri.parse(browser.getUrl()==null?"":browser.getUrl())))return;
        browser.evaluateJavascript("(function(){if(!window.__dedsecSurvivalScriptsLoaded||typeof go!=='function'||typeof openRecord!=='function')return false;var target=document.querySelector('[data-go=search]');if(!target)return false;var original=document.querySelector('.section.active');target.click();var active=document.querySelector('.section.active');var ok=active&&active.id==='search';if(original&&original.id)go(original.id);return !!ok;})()",value->{
            if(closing||browser==null)return;
            if("true".equals(value)){
                Log.i(LOG,"SURVIVAL_NAVIGATION_READY actual search navigation click passed");
                loading.setVisibility(View.GONE);
                String expected=greek()?"el":"en";
                browser.evaluateJavascript("(function(){var b=document.getElementById('langBtn');"+
                    "if(!b)return;if(document.documentElement.lang!=="+org.json.JSONObject.quote(expected)+")b.click();"+
                    "b.style.setProperty('display','none','important');})()",null);
            }else if(attempt<20){
                browser.postDelayed(()->verifySurvivalNavigation(attempt+1),250);
            }else{
                Log.e(LOG,"SURVIVAL_NAVIGATION_FAILED");
                loading.setText(t("Survival navigation failed. Tap here to retry.","Αποτυχία πλοήγησης. Πάτησε εδώ για επανάληψη."));
                loading.setOnClickListener(v->{survivalPageChecked=false;loading.setOnClickListener(null);loading.setText(t("Retrying…","Επανάληψη…"));browser.reload();});
                loading.setVisibility(View.VISIBLE);
            }
        });
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK_SURVIVAL_FILE&&pendingFile!=null){
            android.webkit.ValueCallback<Uri[]> callback=pendingFile;pendingFile=null;
            callback.onReceiveValue(android.webkit.WebChromeClient.FileChooserParams.parseResult(resultCode,data));
        }
    }

    private boolean hasPackagedPath(String requestPath){
        ZipFile archive=snapshot;
        if(archive==null || requestPath==null || requestPath.contains("..")
            || requestPath.contains("\\"))return false;
        String path=requestPath.replaceFirst("^/+","");
        if(path.isEmpty())path="index.html";
        return archive.getEntry(path)!=null
            || (path.endsWith("/") && archive.getEntry(path+"index.html")!=null)
            || (!path.endsWith("/")&&!path.substring(path.lastIndexOf('/')+1).contains(".")&&(archive.getEntry(path+"/index.html")!=null||archive.getEntry(path+".html")!=null));
    }

    private synchronized File copyArchive(String name)throws Exception {
        long stamp=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;
        File output=new File(getCacheDir(),stamp+"-"+name);
        if(output.length()>1024)return output;
        File partial=File.createTempFile("site-copy-",".partial",getCacheDir());
        try{
        try(InputStream input=getAssets().open(name);
            FileOutputStream stream=new FileOutputStream(partial)) {
            byte[] data=new byte[65536];int read;
            while((read=input.read(data))!=-1)stream.write(data,0,read);
        }
        if(!partial.renameTo(output))throw new IllegalStateException("Cannot prepare offline snapshot");
        return output;
        }finally{partial.delete();}
    }

    private void unpack(File root)throws Exception {
        File marker=new File(root,".dedsec-ready");
        if(marker.exists())return;
        root.mkdirs();
        long total=0;
        try(ZipInputStream zip=new ZipInputStream(new java.io.BufferedInputStream(getAssets().open("dedsec_survival_snapshot.zip",android.content.res.AssetManager.ACCESS_STREAMING),65536))) {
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
            if(!survival) {
                File archive=null;
                File refreshed=OfflineContentUpdates.websiteCache(this);
                long installedAt=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;
                if(refreshed.isFile()&&refreshed.lastModified()>=installedAt){
                    try(ZipFile candidate=new ZipFile(refreshed)){
                        if(candidate.getEntry("index.html")!=null&&candidate.getEntry(".dedsec-source.json")!=null)archive=refreshed;
                    }catch(Exception ignored){/* Fall back to the signed APK copy. */}
                }
                if(archive==null)archive=copyArchive("dedsec_website_snapshot.zip");
                ZipFile opened=new ZipFile(archive);
                if(opened.getEntry("index.html")==null){
                    opened.close();
                    throw new IllegalStateException("Website homepage missing");
                }
                if(closing){opened.close();return;}
                snapshot=opened;
                ZipEntry metadata=opened.getEntry(".dedsec-source.json");
                if(metadata!=null)try(InputStream in=opened.getInputStream(metadata)){
                    bundledSource=OfflineContentUpdates.object(OfflineContentUpdates.read(in,32768));
                }
                runOnUiThread(()->{
                    if(closing || browser==null)return;
                    loading.setText("Loading the offline DedSec Project website…");
                    websiteReady=true;
                    if(!openRequestedLesson())browser.loadUrl("https://"+HOST+"/index.html");
                });
                return;
            }
            int version=getPackageManager().getPackageInfo(getPackageName(),0).versionCode;
            File data=new File(getFilesDir(),"embedded_survival_v"+version);
            unpack(data);
            survivalRoot=data;
            try(InputStream in=new FileInputStream(new File(data,".dedsec-source.json"))){
                bundledSource=OfflineContentUpdates.object(OfflineContentUpdates.read(in,32768));
            }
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
                    if(status==200){ready=true;break;}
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

    private void contentReady(){
        if(bundledSource==null||checkingUpdate)return;
        updateCheck.setEnabled(true);
        android.content.SharedPreferences prefs=getSharedPreferences("offline_content_checks",MODE_PRIVATE);
        String key=survival?"survival_last_check":"website_last_check";
        if(!survival&&!checkedWebsiteThisVisit){checkedWebsiteThisVisit=true;checkContent(false);}
        else if(survival&&System.currentTimeMillis()-prefs.getLong(key,0)>=86400000L)checkContent(false);
    }
    private void checkContent(boolean manual){
        if(checkingUpdate||bundledSource==null||closing)return;
        checkingUpdate=true;updateCheck.setEnabled(false);
        updateStatus.setText(t("Checking public source…","Έλεγχος δημόσιας πηγής…"));
        new Thread(()->{
            try{
                if(survival){
                    OfflineContentUpdates.SurvivalStatus result=OfflineContentUpdates.survival(survivalRoot,bundledSource);
                    runOnUiThread(()->{
                        if(closing)return;
                        completeCheck();
                        String status=result.databaseChanged?t("Database update available","Διαθέσιμη ενημέρωση βάσης"):
                            result.sourceChanged?t("Repository revision differs; app update may be available","Διαφορετική έκδοση αποθετηρίου· πιθανή ενημέρωση εφαρμογής"):
                            t("Database and source revision match","Η βάση και η έκδοση πηγής συμφωνούν");
                        updateStatus.setText(status);
                        getSharedPreferences("offline_content_checks",MODE_PRIVATE).edit().putString(survival?"survival_status":"website_status",status).apply();
                        if(result.databaseChanged||result.sourceChanged||manual){
                            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(t("Offline Survival Updates","Ενημερώσεις Offline Survival"))
                                .setMessage(status+(result.sourceChanged?t("\nApp code and full library updates use a signed launcher APK.","\nΟ κώδικας και η πλήρης βιβλιοθήκη ενημερώνονται με υπογεγραμμένο APK."):
                                    ""));
                            if(result.databaseChanged)dialog.setPositiveButton(t("Update Database","Ενημέρωση Βάσης"),(d,w)->applyDatabase(result));
                            if(result.sourceChanged)dialog.setNeutralButton(t("Check App Update","Έλεγχος Εφαρμογής"),(d,w)->checkLauncherUpdate());
                            dialog.setNegativeButton(android.R.string.cancel,null).show();
                        }
                    });
                }else{
                    OfflineContentUpdates.WebsiteStatus result=OfflineContentUpdates.website(bundledSource);
                    runOnUiThread(()->{
                        if(closing)return;
                        completeCheck();
                        String status=result.sourceChanged?t("New website revision available","Νέα έκδοση ιστοσελίδας διαθέσιμη"):
                            result.liveChanged?t("Live website changed; waiting for a newer offline snapshot","Η ιστοσελίδα άλλαξε· αναμονή νεότερου αντιγράφου"):
                            t("Offline copy matches latest public source","Το αντίγραφο συμφωνεί με την τελευταία δημόσια πηγή");
                        updateStatus.setText(status);
                        getSharedPreferences("offline_content_checks",MODE_PRIVATE).edit().putString("website_status",status).apply();
                        if(result.sourceChanged){
                            android.net.ConnectivityManager network=getSystemService(android.net.ConnectivityManager.class);
                            boolean unmetered=false;
                            try{unmetered=network!=null&&!network.isActiveNetworkMetered();}catch(RuntimeException ignored){}
                            if(!manual&&unmetered){applyWebsite(result.revision);return;}
                            new AlertDialog.Builder(this).setTitle(t("Website Updates","Ενημερώσεις Ιστοσελίδας"))
                                .setMessage(t("Download the latest verified offline snapshot? The current copy is kept if the download fails. Mobile data may be used.","Λήψη του τελευταίου επαληθευμένου αντιγράφου; Το υπάρχον διατηρείται σε αποτυχία. Ενδέχεται να χρησιμοποιηθούν δεδομένα κινητής."))
                                .setPositiveButton(t("Update Website","Ενημέρωση Ιστοσελίδας"),(d,w)->applyWebsite(result.revision))
                                .setNeutralButton(t("Open Live Site","Ζωντανή Σελίδα"),(d,w)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://ded-sec.space/"))))
                                .setNegativeButton(android.R.string.cancel,null).show();
                        }else if(manual)new AlertDialog.Builder(this).setMessage(status).setPositiveButton(android.R.string.ok,null).show();
                    });
                }
            }catch(Exception error){runOnUiThread(()->{
                if(closing)return;
                checkingUpdate=false;updateCheck.setEnabled(true);
                updateStatus.setText(t("Update check unavailable — offline copy retained","Αδυναμία ελέγχου — το αντίγραφο διατηρείται"));
                if(manual)new AlertDialog.Builder(this).setMessage(String.valueOf(error.getMessage())).setPositiveButton(android.R.string.ok,null).show();
            });}
        },"dedsec-offline-update-check").start();
    }
    private void applyWebsite(String revision){
        if(checkingUpdate||closing)return;
        checkingUpdate=true;updateCheck.setEnabled(false);
        updateStatus.setText(t("Downloading verified website snapshot…","Λήψη επαληθευμένου αντιγράφου…"));
        new Thread(()->{
            ZipFile opened=null;
            try{
                File updated=OfflineContentUpdates.downloadWebsite(this,revision);
                opened=new ZipFile(updated);
                org.json.JSONObject metadata;
                try(InputStream in=opened.getInputStream(opened.getEntry(".dedsec-source.json"))){
                    metadata=OfflineContentUpdates.object(OfflineContentUpdates.read(in,32768));
                }
                final ZipFile ready=opened;opened=null;
                runOnUiThread(()->{
                    if(closing||browser==null){try{ready.close();}catch(Exception ignored){}return;}
                    if(snapshot!=null)retiredSnapshots.add(snapshot);
                    snapshot=ready;bundledSource=metadata;completeCheck();
                    String status=t("Website updated — latest verified snapshot","Ιστοσελίδα ενημερώθηκε — τελευταίο επαληθευμένο αντίγραφο");
                    updateStatus.setText(status);
                    getSharedPreferences("offline_content_checks",MODE_PRIVATE).edit().putString("website_status",status).apply();
                    String current=browser.getUrl();
                    if(current!=null&&hasPackagedPath(Uri.parse(current).getPath()))browser.reload();
                    else browser.loadUrl("https://"+HOST+"/index.html");
                });
            }catch(Exception error){
                if(opened!=null)try{opened.close();}catch(Exception ignored){}
                runOnUiThread(()->{
                    if(closing)return;
                    checkingUpdate=false;updateCheck.setEnabled(true);
                    updateStatus.setText(t("Latest snapshot unavailable — current copy retained","Νέο αντίγραφο μη διαθέσιμο — διατηρείται το υπάρχον"));
                    Log.w(LOG,"Website refresh deferred",error);
                });
            }
        },"dedsec-website-refresh").start();
    }
    private void completeCheck(){
        checkingUpdate=false;updateCheck.setEnabled(true);
        getSharedPreferences("offline_content_checks",MODE_PRIVATE).edit()
            .putLong(survival?"survival_last_check":"website_last_check",System.currentTimeMillis()).apply();
    }
    private void checkLauncherUpdate(){
        // The updater belongs to the HOME process; avoid cross-process stale
        // SharedPreferences state while Offline Survival runs in :workspace.
        startActivity(new Intent(this,HomeActivity.class).putExtra("offline_check_launcher_update",true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }
    private void applyDatabase(OfflineContentUpdates.SurvivalStatus update){
        if(checkingUpdate||closing)return;
        checkingUpdate=true;updateCheck.setEnabled(false);
        updateStatus.setText(t("Downloading and verifying database…","Λήψη και επαλήθευση βάσης…"));
        new Thread(()->{
            boolean saved=false;
            try{
                OfflineContentUpdates.updateDatabase(survivalRoot,update);saved=true;
                Python.getInstance().getModule("offline_survival_android").callAttr("restart",survivalRoot.getAbsolutePath(),PORT);
                boolean ready=false;
                for(int i=0;i<60;i++){
                    try{
                        HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+PORT+"/").openConnection();
                        c.setConnectTimeout(700);c.setReadTimeout(700);
                        int code=c.getResponseCode();c.disconnect();if(code==200){ready=true;break;}
                    }catch(Exception ignored){}
                    Thread.sleep(350);
                }
                if(!ready)throw new IllegalStateException("Local server restart unavailable");
                runOnUiThread(()->{
                    if(closing)return;
                    completeCheck();updateStatus.setText(t("Database updated and loaded","Η βάση ενημερώθηκε και φορτώθηκε"));browser.reload();
                });
            }catch(Exception error){
                final boolean downloaded=saved;
                runOnUiThread(()->{
                    if(closing)return;
                    checkingUpdate=false;updateCheck.setEnabled(true);
                    updateStatus.setText(downloaded?t("Database saved; reopen the launcher to reload","Η βάση αποθηκεύτηκε· άνοιξε ξανά τον launcher"):
                        t("Database update failed; old data retained","Αποτυχία ενημέρωσης· διατηρούνται τα παλιά δεδομένα"));
                });
            }
        },"dedsec-survival-database-update").start();
    }

    private WebResourceResponse localAsset(String requestPath) {
        try{
            ZipFile local=snapshot;
            if(closing || local==null)return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            String path=requestPath==null?"":requestPath.replaceFirst("^/+", "");
            if(path.isEmpty())path="index.html";
            if(path.contains("..") || path.contains("\\") || path.indexOf('\0')>=0)
                throw new SecurityException("Invalid path");
            ZipEntry file=local.getEntry(path);
            if(file==null && path.endsWith("/"))file=local.getEntry(path+"index.html");
            if(file==null && !path.endsWith("/") && !path.substring(path.lastIndexOf('/')+1).contains(".")){
                file=local.getEntry(path+"/index.html");if(file==null)file=local.getEntry(path+".html");
            }
            if(file==null)return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            String resolved=file.getName();int dot=resolved.lastIndexOf('.');String extension=dot<0?"":resolved.substring(dot+1).toLowerCase(Locale.ROOT);
            String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if("js".equals(extension) || "mjs".equals(extension))mime="application/javascript";
            if("svg".equals(extension))mime="image/svg+xml";
            if("woff2".equals(extension))mime="font/woff2";
            if("json".equals(extension))mime="application/json";
            if("wasm".equals(extension))mime="application/wasm";
            if(mime==null)mime="application/octet-stream";
            return new WebResourceResponse(mime,"UTF-8",local.getInputStream(file));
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
    @Override protected void onPause(){
        if(browser!=null)browser.onPause();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        if(browser!=null)browser.onResume();
    }
    @Override protected void onDestroy(){
        closing=true;
        if(pendingFile!=null){pendingFile.onReceiveValue(null);pendingFile=null;}
        if(browser!=null){
            browser.stopLoading();
            if(browser.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup)browser.getParent()).removeView(browser);
            browser.destroy();
            browser=null;
        }
        ZipFile used=snapshot;
        snapshot=null;
        if(used!=null)try{used.close();}catch(Exception ignored){}
        for(ZipFile old:retiredSnapshots)try{old.close();}catch(Exception ignored){}
        retiredSnapshots.clear();
        super.onDestroy();
    }
}
