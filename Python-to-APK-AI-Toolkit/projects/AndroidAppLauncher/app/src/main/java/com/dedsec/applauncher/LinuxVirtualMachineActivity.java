package com.dedsec.applauncher;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Isolated user-space x86 machine with its own guest kernel. No Termux, root,
 * Android JavaScript bridge, or guest network relay. Guest assets are fetched
 * only after explicit user consent and retained in private storage. */
public final class LinuxVirtualMachineActivity extends Activity {
    private static final String ORIGIN="https://dedsec-vm.invalid/";
    private static final String[] FILES={"seabios.bin","vgabios.bin","buildroot.bin"};
    private static final String[] URLS={"https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/seabios.bin","https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/vgabios.bin","https://i.copy.sh/buildroot-bzimage68.bin"};
    private static final long[] LIMITS={2*1024*1024,2*1024*1024,24*1024*1024};
    private static final Set<String> ASSETS=new HashSet<>(Arrays.asList("index.html","vm.js","vm.css","libv86.js","v86.wasm","v86-fallback.wasm","LICENSE.txt","SOURCES.txt"));
    private LinearLayout body;private TextView status;private Button install;private WebView web;private File cache;
    private volatile boolean disposed;private volatile HttpURLConnection current;private boolean greek;
    private String t(String en,String el){return greek?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        cache=new File(getFilesDir(),"dedsec-linux-vm");body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(LauncherHardwareSkin.BLACK);body.setPadding(dp(8),dp(8),dp(8),dp(8));
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back=new Button(this);back.setText(t("Back","Πίσω"));back.setOnClickListener(v->finish());bar.addView(back);
        TextView heading=new TextView(this);heading.setText("DEDSEC OS / LINUX VM");heading.setGravity(Gravity.CENTER);heading.setTextColor(0xffc99ef1);heading.setTextSize(16);bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));body.addView(bar);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setPadding(dp(8),dp(8),dp(8),dp(8));body.addView(status);
        install=new Button(this);install.setAllCaps(false);install.setText(t("Install Linux boot image (one-time download)","Εγκατάσταση εικόνας Linux (μία λήψη)"));
        install.setOnClickListener(v->installGuest());body.addView(install);
        LauncherSafeInsets.apply(body);setContentView(body);
        status.setText(t("Checking Linux files…","Έλεγχος αρχείων Linux…"));install.setEnabled(false);
        new Thread(()->{
            boolean valid=validGuest();
            runOnUiThread(()->{if(disposed)return;if(valid)openVm();else{install.setEnabled(true);status.setText(t("Independent 32-bit Linux virtual machine. Download the upstream Buildroot kernel and firmware once (under 10 MB normally). No Termux or root. Networking inside the guest is disabled.","Ανεξάρτητη εικονική μηχανή Linux 32-bit. Λήψη πυρήνα Buildroot και firmware μία φορά. Χωρίς Termux ή root. Το δίκτυο του guest είναι απενεργοποιημένο."));}});
        },"linux-vm-check").start();
    }
    private static String digest(File file)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}
        StringBuilder s=new StringBuilder();for(byte v:d.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();
    }
    private boolean validGuest(){
        try{
            Properties manifest=new Properties();try(InputStream in=new FileInputStream(new File(cache,"verified.properties"))){manifest.load(in);}
            for(int i=0;i<FILES.length;i++){File f=new File(cache,FILES[i]);if(!f.isFile()||f.length()<1024||f.length()>LIMITS[i]||!digest(f).equals(manifest.getProperty(FILES[i])))return false;}
            try(RandomAccessFile k=new RandomAccessFile(new File(cache,"buildroot.bin"),"r")){k.seek(0x202);return k.readInt()==0x48647253;}
        }catch(Exception ignored){return false;}
    }
    private void installGuest(){
        install.setEnabled(false);
        new Thread(()->{
            try{
                if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Guest directory unavailable");
                new File(cache,"verified.properties").delete();Properties manifest=new Properties();
                for(int i=0;i<FILES.length;i++){
                    if(disposed)return;final String filename=FILES[i];
                    runOnUiThread(()->{if(!disposed)status.setText(t("Downloading ","Λήψη ")+filename);});
                    File target=new File(cache,filename),temp=new File(cache,filename+".part");
                    HttpURLConnection connection=(HttpURLConnection)new URL(URLS[i]).openConnection();current=connection;
                    connection.setConnectTimeout(20000);connection.setReadTimeout(30000);connection.setInstanceFollowRedirects(false);
                    connection.setRequestProperty("User-Agent","DedSec-Linux-VM/1.0");
                    try{
                        int code=connection.getResponseCode();if(code!=200)throw new IOException("HTTP "+code+" "+filename);
                        long total=0;try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(temp)){
                            byte[] buffer=new byte[32768];int n;while((n=in.read(buffer))!=-1){if(disposed)throw new IOException("Cancelled");total+=n;if(total>LIMITS[i])throw new IOException("Guest image exceeds limit");out.write(buffer,0,n);}out.getFD().sync();
                        }
                        if(total<1024)throw new IOException("Incomplete "+filename);
                        if(i==2)try(RandomAccessFile k=new RandomAccessFile(temp,"r")){k.seek(0x202);if(k.readInt()!=0x48647253)throw new IOException("Not a Linux bzImage");}
                        if(target.exists()&&!target.delete())throw new IOException("Cannot replace image");
                        if(!temp.renameTo(target))throw new IOException("Cannot commit image");
                        manifest.setProperty(filename,digest(target));
                    }finally{current=null;connection.disconnect();temp.delete();}
                }
                File metadata=new File(cache,"verified.properties");try(FileOutputStream out=new FileOutputStream(metadata)){manifest.store(out,"Local integrity hashes, fetched over HTTPS");out.getFD().sync();}
                if(!validGuest())throw new IOException("Guest verification failed");
                runOnUiThread(()->{if(!disposed)openVm();});
            }catch(Exception e){runOnUiThread(()->{if(!disposed){status.setText(t("Installation failed: ","Αποτυχία εγκατάστασης: ")+e.getMessage());install.setEnabled(true);}});}
        },"linux-vm-download").start();
    }
    private WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    private void openVm(){
        if(disposed||web!=null)return;status.setVisibility(android.view.View.GONE);install.setVisibility(android.view.View.GONE);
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
                    else if(Arrays.asList(FILES).contains(name))in=new FileInputStream(new File(cache,name));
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
    @Override protected void onDestroy(){disposed=true;HttpURLConnection c=current;if(c!=null)c.disconnect();if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
