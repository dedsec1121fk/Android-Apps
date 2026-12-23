package com.dedsec.applauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentCallbacks2;
import android.os.Bundle;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import android.content.Intent;
import android.os.StatFs;
import java.security.MessageDigest;
import java.util.*;

/** Isolated user-space x86 machine with its own guest kernel. No Termux, root,
 * mandatory remote service. The local snapshot bridge writes only to an explicitly selected document. All guest assets are packaged in the APK and served locally. */
public final class LinuxVirtualMachineActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private static final String ORIGIN="https://dedsec-vm.invalid/";
    private static final Set<String> ASSETS=new HashSet<>(Arrays.asList(
        "index.html","vm.js","vm.css","libv86.js","v86.wasm","v86-fallback.wasm",
        "seabios.bin","vgabios.bin","buildroot.bin","tinycore.iso","LICENSE.txt","SOURCES.txt","guest-manifest.json"));
    private static final int EXPORT_SNAPSHOT=7622, IMPORT_SNAPSHOT=7623;
    private static final long SNAPSHOT_MAX=64L*1024*1024+1024;
    private final SnapshotBridge snapshotBridge=new SnapshotBridge();
    private ValueCallback<Uri[]> snapshotPicker;
    private boolean exportPicker;
    private boolean autoDesktop;
    private String customImageHash="";
    private LinearLayout body,bar;private boolean expanded;private WebView web;private Button importButton;private File customImage;
    private static final int PICK_IMAGE=7621;private static final long MAX_IMAGE=128L*1024*1024;
    private volatile boolean disposed;private boolean greek;private boolean foreground;
    private static final long MIB=1024L*1024;
    // Decimal MB targets for Linux, separate from the HOME PSS gate.
    // WebView's isolated renderer is not fully measurable or allocation-limited
    // by this app. This watchdog is a conservative estimate, NOT a kernel cap.
    private static final long UNROOTED_BUDGET=300_000_000L,ROOTED_BUDGET=400_000_000L;
    private static final long RENDERER_RESERVE=16_000_000L;
    private long linuxBudget=UNROOTED_BUDGET;
    private boolean verifiedRootBudget;
    private volatile long guestReservation;
    private volatile boolean budgetActive,budgetTripped;
    private final java.util.concurrent.atomic.AtomicBoolean budgetStopQueued=new java.util.concurrent.atomic.AtomicBoolean();
    private java.util.concurrent.ScheduledExecutorService budgetMonitor;
    private volatile int sessionGeneration;
    private void stopBudgetMonitor(){
        sessionGeneration++;
        if(budgetMonitor!=null){budgetMonitor.shutdownNow();budgetMonitor=null;}
        budgetStopQueued.set(false);
    }
    private void startBudgetMonitor(){
        if(budgetMonitor!=null||disposed)return;
        final int generation=++sessionGeneration;
        budgetMonitor=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(task->{
            Thread thread=new Thread(task,"dedsec-linux-budget");thread.setDaemon(true);return thread;
        });
        budgetMonitor.scheduleWithFixedDelay(()->{
            if(disposed||!budgetActive||budgetTripped||generation!=sessionGeneration)return;
            long host;
            try{host=android.os.Debug.getPss()*1024L;}catch(RuntimeException error){host=0;}
            long estimate=host+guestReservation+RENDERER_RESERVE;
            if((host<=0||estimate>=linuxBudget)&&generation==sessionGeneration&&budgetStopQueued.compareAndSet(false,true)){
                final long measuredHost=host,measuredEstimate=estimate;
                runOnUiThread(()->{
                    if(generation!=sessionGeneration)return;
                    if(disposed||!budgetActive||budgetTripped){budgetStopQueued.set(false);return;}
                    android.util.Log.w("DedSecLinuxBudget","Stopping VM: host PSS="+measuredHost+
                        " estimated bytes="+measuredEstimate+" budget="+linuxBudget);
                    stopBudgetSession();
                });
            }
        },0,1,java.util.concurrent.TimeUnit.SECONDS);
    }
    private void cancelSnapshotTransfer(){
        snapshotBridge.cancel();exportPicker=false;
        if(snapshotPicker!=null){snapshotPicker.onReceiveValue(null);snapshotPicker=null;}
    }
    private void stopBudgetSession(){
        if(disposed||budgetTripped)return;
        stopBudgetMonitor();budgetTripped=true;budgetActive=false;guestReservation=0;cancelSnapshotTransfer();
        if(web!=null){web.stopLoading();body.removeView(web);web.destroy();web=null;}
        if(expanded)setExpanded(false);
        if(!isFinishing()&&!disposed)new android.app.AlertDialog.Builder(this)
            .setTitle(t("Linux memory safeguard","Προστασία μνήμης Linux"))
            .setMessage(t("Linux was stopped because its monitored memory estimate reached the budget or measurement was unavailable. Unsaved changes may be lost. Try the smaller terminal profile. Total renderer memory cannot be guaranteed by Android.",
                "Το Linux σταμάτησε επειδή η εκτίμηση μνήμης έφτασε στο όριο ή δεν ήταν διαθέσιμη. Μη αποθηκευμένες αλλαγές μπορεί να χαθούν. Δοκίμασε το μικρότερο προφίλ τερματικού."))
            .setPositiveButton(t("Choose profile","Επιλογή προφίλ"),(d,w)->{
                if(!hasHeadroom()){finish();return;}autoDesktop=false;budgetTripped=false;budgetStopQueued.set(false);openVm();
            }).setNegativeButton(t("Close","Κλείσιμο"),(d,w)->finish()).setCancelable(false).show();
    }
    private boolean recordGuestReservation(String message){
        if(!message.startsWith("DEDSEC_VM_RAM:"))return false;
        int ram;
        try{ram=Integer.parseInt(message.substring("DEDSEC_VM_RAM:".length()));}
        catch(NumberFormatException error){return true;}
        if(ram==0){guestReservation=0;stopBudgetMonitor();return true;}
        int maximum=verifiedRootBudget&&!constrainedDevice()?256:192;
        if((ram!=128&&ram!=160&&ram!=192&&ram!=256)||ram>maximum){body.post(this::stopBudgetSession);return true;}
        // Reserve the entire configured guest memory plus maximum virtual VGA.
        // May double-count pages on older in-process WebViews; this is intentional.
        guestReservation=(ram+8L)*MIB;
        startBudgetMonitor();
        android.util.Log.i("DedSecLinuxBudget","Guest profile MiB="+ram+" monitored bytes="+linuxBudget);
        return true;
    }
    private boolean constrainedDevice(){ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);if(am==null)return false;ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();am.getMemoryInfo(info);return am.isLowRamDevice()||info.totalMem<5L*1024*MIB;}
    private boolean hasHeadroom(){ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);if(am==null)return true;ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();am.getMemoryInfo(info);return !info.lowMemory && info.availMem>=Math.max(Math.max(350*MIB,linuxBudget+64*MIB),info.threshold+128*MIB);}
    private long lastMemoryWarning;
    private void handleMemoryPressure(){
        if(disposed||web==null)return;
        android.util.Log.i("DedSecLinuxBudget","Memory pressure foreground="+foreground);
        // A trim callback is advisory, not an indication of a renderer death.
        // Keep the live VM in the foreground; do not discard unsaved work.
        if(!foreground){web.evaluateJavascript("window.dedsecPause && window.dedsecPause()",null);return;}
        long now=android.os.SystemClock.elapsedRealtime();
        if(lastMemoryWarning!=0&&now-lastMemoryWarning<30000)return;
        lastMemoryWarning=now;
        web.evaluateJavascript("window.dedsecMemoryWarning && window.dedsecMemoryWarning()",null);
    }
    private void rotateGuest(){
        boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(landscape?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        body.requestLayout();
        if(web!=null)web.post(()->{if(web!=null)web.evaluateJavascript("window.dedsecFit && window.dedsecFit()",null);});
    }
    private String t(String en,String el){return greek?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);verifiedRootBudget=getIntent().getBooleanExtra("root_budget_verified",false);linuxBudget=verifiedRootBudget?ROOTED_BUDGET:UNROOTED_BUDGET;autoDesktop=getIntent().getBooleanExtra("auto_desktop",true);customImage=new File(getFilesDir(),"linux-vm-custom.img");greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(LauncherHardwareSkin.BLACK);body.setPadding(dp(8),dp(8),dp(8),dp(8));
        bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back=new Button(this);back.setText(t("Back","Πίσω"));back.setOnClickListener(v->finish());bar.addView(back);
        TextView heading=new TextView(this);heading.setText("DEDSEC / LINUX");heading.setGravity(Gravity.CENTER);heading.setTextColor(0xffc99ef1);heading.setTextSize(16);bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));Button full=new Button(this);full.setText(t("Full screen","Πλήρης οθόνη"));full.setOnClickListener(v->setExpanded(true));bar.addView(full);body.addView(bar);
        importButton=new Button(this);importButton.setAllCaps(false);importButton.setText(t("Import x86 Linux ISO / IMG (max 128 MiB)","Εισαγωγή x86 Linux ISO / IMG (έως 128 MiB)"));importButton.setOnClickListener(v->confirmImport());body.addView(importButton,new LinearLayout.LayoutParams(-1,-2));
        LauncherSafeInsets.apply(body);setContentView(body);
        if(!hasHeadroom()){Toast.makeText(this,t("Not enough free RAM. Close other apps and reopen DedSec Linux.","Ανεπαρκής RAM. Κλείσε άλλες εφαρμογές και άνοιξε ξανά το DedSec Linux."),Toast.LENGTH_LONG).show();finish();return;}
        // A portable backup can replace the image without restoring local preferences.
        // Derive its actual identity off the UI thread before exposing saved guest profiles.
        if(!customImage.isFile()){openVm();return;}
        importButton.setEnabled(false);
        new Thread(()->{
            try{
                String hash=hashCustomImage(customImage);
                runOnUiThread(()->{if(disposed||isFinishing())return;customImageHash=hash;importButton.setEnabled(true);openVm();});
            }catch(Exception e){runOnUiThread(()->{if(disposed||isFinishing())return;importButton.setEnabled(true);Toast.makeText(this,t("Cannot verify custom Linux image. Import a valid image to continue.","Δεν επαληθεύτηκε η εικόνα Linux. Εισήγαγε έγκυρη εικόνα."),Toast.LENGTH_LONG).show();});}
        },"dedsec-linux-image-identity").start();
    }
    private static String hashCustomImage(File image)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");long size=0;
        try(InputStream in=new FileInputStream(image)){
            byte[] buffer=new byte[32768];int n;
            while((n=in.read(buffer))!=-1){size+=n;if(size>MAX_IMAGE)throw new IOException("Image exceeds 128 MiB");digest.update(buffer,0,n);}
        }
        if(size<32768)throw new IOException("Image too small");
        StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
        return hash.toString();
    }
    private void setExpanded(boolean value){
        expanded=value;bar.setVisibility(value?android.view.View.GONE:android.view.View.VISIBLE);importButton.setVisibility(value?android.view.View.GONE:android.view.View.VISIBLE);
        body.setPadding(value?0:dp(8),value?0:dp(8),value?0:dp(8),value?0:dp(8));
        if(android.os.Build.VERSION.SDK_INT>=30){
            android.view.WindowInsetsController controller=getWindow().getInsetsController();
            if(controller!=null){if(value){controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);controller.hide(android.view.WindowInsets.Type.systemBars());}else controller.show(android.view.WindowInsets.Type.systemBars());}
        }else getWindow().getDecorView().setSystemUiVisibility(value?(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN|android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY):0);
        if(web!=null)web.evaluateJavascript("window.setVmExpanded && window.setVmExpanded("+value+")",null);
    }
    @Override public void onBackPressed(){if(expanded){setExpanded(false);return;}super.onBackPressed();}
    private WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    private void openVm(){
        if(disposed||budgetTripped||web!=null)return;
        guestReservation=0;budgetActive=true;
        web=new WebView(this);web.setBackgroundColor(LauncherHardwareSkin.BLACK);
        // This WebView is restricted to bundled local pages and has no remote frames.
        // The bridge accepts bounded data only for a native document-picker grant.
        web.addJavascriptInterface(snapshotBridge,"DedSecSnapshot");
        if(android.os.Build.VERSION.SDK_INT>=26)web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,true);
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
        final WebView owner=web;
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
                if(view!=web||!localSnapshotPage()||snapshotPicker!=null||exportPicker){callback.onReceiveValue(null);return true;}
                snapshotPicker=callback;
                try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),IMPORT_SNAPSHOT);}
                catch(RuntimeException e){snapshotPicker=null;callback.onReceiveValue(null);}
                return true;
            }
            @Override public boolean onConsoleMessage(ConsoleMessage m){if(web!=owner||disposed)return true;if("DEDSEC_VM_STARTED:v86.wasm".equals(m.message())||"DEDSEC_VM_STARTED:v86-fallback.wasm".equals(m.message())){android.util.Log.i("DedSecLinuxBudget",m.message());return true;}if(m.message().startsWith("DEDSEC_FILE_EXPORT:")&&m.message().length()<=115){
                    if(localSnapshotPage())chooseSnapshotExport(m.message().substring("DEDSEC_FILE_EXPORT:".length()).replaceAll("[^\\p{L}\\p{N}._ -]","_"));
                    return true;
                }if("DEDSEC_SNAPSHOT_EXPORT".equals(m.message())){if(localSnapshotPage())chooseSnapshotExport("DedSec-Linux.snapshot");return true;}if(recordGuestReservation(m.message()))return true;if("DEDSEC_VM_EXPAND".equals(m.message())){setExpanded(true);return true;}if("DEDSEC_VM_EXIT".equals(m.message())){setExpanded(false);return true;}if("DEDSEC_VM_ROTATE".equals(m.message())){rotateGuest();return true;}return super.onConsoleMessage(m);} });
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(v!=web)return true;
                android.util.Log.e("DedSecLinuxBudget","Renderer lost crashed="+detail.didCrash());
                stopBudgetMonitor();budgetActive=false;guestReservation=0;
                web=null;autoDesktop=false;
                cancelSnapshotTransfer();body.removeView(v);v.destroy();
                if(expanded)setExpanded(false);
                if(!disposed&&!budgetTripped&&!isFinishing())new android.app.AlertDialog.Builder(LinuxVirtualMachineActivity.this)
                .setTitle(t("Linux renderer stopped","Το Linux σταμάτησε"))
                .setMessage(t(detail.didCrash()?"The renderer crashed. Unsaved changes may be lost. Reopen to restore a saved session.":"Android reclaimed the renderer. Unsaved changes may be lost. Close other apps and reopen to restore a saved session.","Ο renderer σταμάτησε. Μη αποθηκευμένες αλλαγές μπορεί να χαθούν. Άνοιξε ξανά για επαναφορά."))
                .setPositiveButton(t("Reopen","Άνοιγμα"),(d,w)->{if(hasHeadroom())openVm();else finish();})
                .setNegativeButton(t("Close","Κλείσιμο"),(d,w)->finish()).setCancelable(false).show();
                return true;}
            private boolean local(Uri u){return "https".equals(u.getScheme())&&"dedsec-vm.invalid".equals(u.getHost())&&u.getPort()==-1;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !local(req.getUrl());}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri u=req.getUrl();if(!local(u)||!"GET".equals(req.getMethod()))return denied();
                String path=u.getPath();if(path==null||!path.startsWith("/"))return denied();String name=path.substring(1);
                try{
                    InputStream in;
                    if(ASSETS.contains(name))in=getAssets().open("linux-vm/"+name);
                    else if("custom.img".equals(name)&&!customImageHash.isEmpty()&&customImage.isFile()&&customImage.length()<=MAX_IMAGE)in=new FileInputStream(customImage);
                    else return denied();
                    String mime=name.endsWith(".html")?"text/html":name.endsWith(".js")?"application/javascript":name.endsWith(".css")?"text/css":name.endsWith(".wasm")?"application/wasm":name.endsWith(".txt")?"text/plain":"application/octet-stream";
                    Map<String,String> headers=new HashMap<>();headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-store");
                    return new WebResourceResponse(mime,mime.startsWith("text/")||mime.equals("application/javascript")?"UTF-8":null,200,"OK",headers,in);
                }catch(Exception e){return denied();}
            }
        });
        body.addView(web,new LinearLayout.LayoutParams(-1,0,1));web.loadUrl(ORIGIN+"index.html?lang="+(greek?"el":"en")+"&low="+(constrainedDevice()?"1":"0")+"&rootBudget="+(verifiedRootBudget?"1":"0")+"&custom="+customImageHash+"&desktop="+(autoDesktop?"1":"0"));
    }
    private boolean localSnapshotPage(){
        if(web==null||disposed)return false;
        String url=web.getUrl();return url!=null&&(url.equals(ORIGIN+"index.html")||url.startsWith(ORIGIN+"index.html?"));
    }
    private void chooseSnapshotExport(String name){
        if(exportPicker||snapshotPicker!=null||snapshotBridge.active())return;
        exportPicker=true;
        try{
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream");
            i.putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(i,EXPORT_SNAPSHOT);
        }catch(RuntimeException e){exportPicker=false;if(web!=null)web.evaluateJavascript("window.dedsecSnapshotCancelled()",null);}
    }
    // A private staged file prevents incomplete JS transfers from overwriting the
    // selected document. A provider failure can still leave an incomplete export.
    // Compare the provider's actual bytes, including EOF, without keeping
    // a second snapshot in RAM. Some providers can short-write silently.
    static void verifySnapshot(InputStream original,InputStream saved)throws IOException{
        if(saved==null)throw new IOException("Cannot verify exported snapshot");
        byte[] left=new byte[32768],right=new byte[32768];
        DataInputStream check=new DataInputStream(saved);
        for(int n;(n=original.read(left))!=-1;){
            check.readFully(right,0,n);
            for(int i=0;i<n;i++)if(left[i]!=right[i])throw new IOException("Snapshot readback mismatch");
        }
        if(check.read()!=-1)throw new IOException("Trailing snapshot data");
    }

    public final class SnapshotBridge {
        @JavascriptInterface public boolean admitGuest(int ram){
            if(disposed||budgetTripped||!budgetActive)return false;
            try{
                if(ram!=128&&ram!=160&&ram!=192&&ram!=256)return false;
                if(ram==256&&(!verifiedRootBudget||constrainedDevice()))return false;
                long host=android.os.Debug.getPss()*1024L;
                return host>0&&host+(ram+8L)*MIB+RENDERER_RESERVE<linuxBudget&&hasHeadroom();
            }catch(RuntimeException unavailable){return false;}
        }
        private File temp;private FileOutputStream out;private Uri target;private String token;private long bytes;
        synchronized boolean active(){return token!=null;}
        synchronized String begin(Uri uri)throws IOException{
            cancel();
            if(disposed||!"content".equals(uri.getScheme()))throw new IOException("Invalid snapshot destination");
            if(new StatFs(getCacheDir().getPath()).getAvailableBytes()<SNAPSHOT_MAX+8L*1024*1024)throw new IOException("Not enough space for snapshot");
            temp=File.createTempFile("linux-snapshot-",".part",getCacheDir());
            try{out=new FileOutputStream(temp);}catch(IOException e){cancel();throw e;}
            target=uri;token=UUID.randomUUID().toString();bytes=0;return token;
        }
        @JavascriptInterface public synchronized boolean write(String supplied,String encoded,boolean last){
            if(disposed||token==null||!token.equals(supplied)||encoded==null||encoded.length()>44000)return false;
            try{
                if(!last){
                    byte[] data=android.util.Base64.decode(encoded,android.util.Base64.NO_WRAP);
                    if(data.length<1||data.length>32768||bytes+data.length>SNAPSHOT_MAX)throw new IOException("Snapshot size limit");
                    out.write(data);bytes+=data.length;return true;
                }
                if(!encoded.isEmpty()||bytes<1)throw new IOException("Empty export");
                out.getFD().sync();out.close();out=null;
                try(InputStream input=new FileInputStream(temp);OutputStream destination=getContentResolver().openOutputStream(target,"wt")){
                    if(destination==null)throw new IOException("Cannot open snapshot destination");
                    byte[] buffer=new byte[32768];int n;while((n=input.read(buffer))!=-1)destination.write(buffer,0,n);destination.flush();
                }
                try(InputStream original=new FileInputStream(temp);InputStream saved=getContentResolver().openInputStream(target)){
                    verifySnapshot(original,saved);
                }
                cancel();return true;
            }catch(Exception e){cancel();return false;}
        }
        @JavascriptInterface public synchronized void abort(String supplied){if(token!=null&&token.equals(supplied))cancel();}
        synchronized void cancel(){
            if(out!=null)try{out.close();}catch(IOException ignored){}
            if(temp!=null)temp.delete();temp=null;out=null;target=null;token=null;bytes=0;
        }
    }
    private void confirmImport(){
        new android.app.AlertDialog.Builder(this).setTitle(t("Replace custom Linux image?","Αντικατάσταση εικόνας Linux;"))
          .setMessage(t("Save and stop Linux first. Select a bootable 32-bit x86 BIOS ISO or raw disk image up to 128 MiB. One custom image is kept. Compatibility is not guaranteed. Networking remains optional.","Αποθήκευσε και σταμάτησε πρώτα το Linux. Επίλεξε εικόνα x86 32-bit BIOS έως 128 MiB. Διατηρείται μία εικόνα. Η δικτύωση είναι προαιρετική."))
          .setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Choose file","Επιλογή αρχείου"),(d,w)->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");try{startActivityForResult(i,PICK_IMAGE);}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
          }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==IMPORT_SNAPSHOT){
            ValueCallback<Uri[]> callback=snapshotPicker;snapshotPicker=null;
            Uri uri=result==RESULT_OK&&data!=null?data.getData():null;
            if(callback!=null)callback.onReceiveValue(uri!=null&&"content".equals(uri.getScheme())?new Uri[]{uri}:null);
            return;
        }
        if(request==EXPORT_SNAPSHOT){
            if(!exportPicker)return;
            exportPicker=false;Uri uri=result==RESULT_OK&&data!=null?data.getData():null;
            if(!localSnapshotPage())return;
            if(uri!=null)try{String token=snapshotBridge.begin(uri);web.evaluateJavascript("window.dedsecExportSnapshot("+org.json.JSONObject.quote(token)+")",null);return;}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
            web.evaluateJavascript("window.dedsecSnapshotCancelled()",null);return;
        }
        if(request!=PICK_IMAGE||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();importButton.setEnabled(false);
        new Thread(()->{
            File temp=new File(getFilesDir(),"linux-vm-custom.part");
            try{
                if(new StatFs(getFilesDir().getPath()).getAvailableBytes()<MAX_IMAGE+512L*1024*1024)throw new IOException(t("Keep at least 640 MiB free.","Ανεπαρκής χώρος."));
                MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0;
                try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("Missing file");
                    byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){if(disposed)throw new IOException("Cancelled");total+=n;if(total>MAX_IMAGE)throw new IOException("Image exceeds 128 MiB");digest.update(b,0,n);out.write(b,0,n);}out.getFD().sync();
                }
                if(total<32768)throw new IOException("Image too small");
                boolean valid=false;try(RandomAccessFile f=new RandomAccessFile(temp,"r")){
                    f.seek(510);valid=f.readUnsignedShort()==0x55aa;
                    if(total>32774){f.seek(32769);byte[] magic=new byte[5];f.readFully(magic);valid|=Arrays.equals(magic,new byte[]{67,68,48,48,49});}
                }
                if(!valid)throw new IOException("Not a recognized ISO or MBR disk image");
                StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
                if(!temp.renameTo(customImage))throw new IOException("Could not replace image");
                getPreferences(MODE_PRIVATE).edit().putString("custom_sha",hash.toString()).apply();
                runOnUiThread(()->{if(disposed)return;customImageHash=hash.toString();autoDesktop=false;cancelSnapshotTransfer();if(web!=null){stopBudgetMonitor();budgetActive=false;guestReservation=0;body.removeView(web);web.destroy();web=null;}openVm();importButton.setEnabled(true);Toast.makeText(this,t("Custom Linux imported","Η εικόνα Linux εισήχθη"),Toast.LENGTH_SHORT).show();});
            }catch(Exception e){runOnUiThread(()->{if(!disposed){importButton.setEnabled(true);Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}});}
            finally{temp.delete();}
        },"dedsec-linux-import").start();
    }
    @Override protected void onPause(){foreground=false;if(web!=null){web.evaluateJavascript("window.dedsecPause && window.dedsecPause()",null);web.onPause();}super.onPause();}
    @Override protected void onResume(){super.onResume();foreground=true;if(web!=null){web.onResume();web.evaluateJavascript("window.dedsecResume && window.dedsecResume()",null);}}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level==ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL||level==ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW||level==ComponentCallbacks2.TRIM_MEMORY_COMPLETE||(!foreground&&level==ComponentCallbacks2.TRIM_MEMORY_MODERATE))handleMemoryPressure();}
    @Override public void onLowMemory(){super.onLowMemory();handleMemoryPressure();}
    @Override protected void onDestroy(){disposed=true;cancelSnapshotTransfer();budgetActive=false;guestReservation=0;stopBudgetMonitor();if(web!=null){web.stopLoading();body.removeView(web);web.destroy();web=null;}super.onDestroy();}
}
