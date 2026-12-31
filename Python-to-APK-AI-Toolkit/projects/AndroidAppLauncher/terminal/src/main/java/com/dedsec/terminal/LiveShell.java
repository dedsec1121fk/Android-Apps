package com.dedsec.terminal;

import java.lang.Process;
import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.view.View;
import android.webkit.*;
import java.util.concurrent.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** One offline VT screen and one PTY. No JS interface, navigation, or network access. */
final class LiveShell implements AutoCloseable {
    private static final String ORIGIN="https://appassets.androidplatform.net";
    private static final String PAGE=ORIGIN+"/terminal/live.html";
    private final TerminalActivity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor writer=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128));
    private final Semaphore slots=new Semaphore(8);
    private WebMessagePort port;
    private volatile Process child;
    private volatile OutputStream keyboard;
    private final TermuxSession termux;
    boolean isTermux(){return termux!=null;}
    int slot(){return isTermux()?termux.number:0;}
    boolean connected(){return !closed&&(isTermux()?termux.connected():keyboard!=null);}
    void termuxVisible(boolean active){if(isTermux())termux.visible(active);}
    void termuxReady(){ui.post(()->{if(!closed){describe();activity.refreshSessionTitle(this);}});}
    void display(byte[] data)throws InterruptedException{
        slots.acquire();
        String payload=Base64.encodeToString(data,Base64.NO_WRAP);
        ui.post(()->post("W"+payload));
    }
    private volatile boolean closed;
    private boolean ready, ended;
    private String label="";
    String label(){return label;}
    boolean ended(){return ended;}
    void rename(String value){label=value;describe();}
    private void describe(){
        String state=ended?" · exit":connected()?" · PTY":"";
        view.setContentDescription((isTermux()?"Termux "+slot():"VT "+id)+state+(label.isEmpty()?"":" · "+label));
    }
    private volatile int cols=80,rows=24;
    private final int id;
    final WebView view;
    private static boolean initialized;
    private static WebView web(Context context){
        if(!initialized && Build.VERSION.SDK_INT>=28){
            if(!context.getPackageName().equals(Application.getProcessName())){
                try{WebView.setDataDirectorySuffix("dedsec_terminal");}catch(IllegalStateException alreadyInitialized){}
            }
            initialized=true;
        }
        return new WebView(context);
    }
    LiveShell(TerminalActivity a,int id,int slot){
        termux=slot==0?null:new TermuxSession(slot);
        activity=a;this.id=id;
        view=web(a);
        view.setBackgroundColor(Color.BLACK);
        WebSettings settings=view.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setDomStorageEnabled(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setJavaScriptEnabled(true);
        view.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r){
                String url=r.getUrl().toString();
                if(url.matches("https://appassets[.]androidplatform[.]net/terminal/(live[.]html|live[.]js|xterm[.]js|addon-fit[.]js|xterm[.]css)")){
                    try{
                        String mime=url.endsWith(".js")?"application/javascript":url.endsWith(".css")?"text/css":"text/html";
                        return new WebResourceResponse(mime,"UTF-8",a.getAssets().open(url.substring(ORIGIN.length()+1)));
                    }catch(IOException ignored){}
                }
                return new WebResourceResponse("text/plain","UTF-8",null);
            }
            @Override public void onPageFinished(WebView w,String url){
                if(closed||port!=null||!url.equals(PAGE))return;
                WebMessagePort[] pair=w.createWebMessageChannel();
                port=pair[0];
                port.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){
                    @Override public void onMessage(WebMessagePort p,WebMessage m){
                        if(!closed&&m.getData()!=null)receive(m.getData());
                    }
                });
                w.postWebMessage(new WebMessage("start",new WebMessagePort[]{pair[1]}),Uri.parse(ORIGIN));
            }
            @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){
                ui.post(()->{if(!closed)activity.removeLive(LiveShell.this);});return true;
            }
        });
        view.setContentDescription((isTermux()?"Termux "+slot():"VT "+id));
        view.loadUrl(PAGE);
        ui.postDelayed(()->{if(!closed&&!ready)activity.liveFailure(this);},15000);
    }
    private void receive(String data){
        if(data.equals("OK")&&!ready){
            ready=true;activity.styleLive(this);activity.showKeyboard(this);
            new Thread(this::run,"terminal-vt-"+id).start();
        }else if(data.equals("A"))slots.release();
        else if(data.startsWith("R")&&data.matches("R[0-9]{1,4},[0-9]{1,4}")){
            String[] parts=data.substring(1).split(",");
            cols=Math.min(512,Math.max(2,Integer.parseInt(parts[0])));
            rows=Math.min(512,Math.max(2,Integer.parseInt(parts[1])));
            resize();
        }else if(data.startsWith("D"))activity.keyboardInput(this,data.substring(1));
        else if(data.equals("MISS"))activity.noMatch(this);
        else if(data.startsWith("S")&&data.length()>1&&data.length()<=16385)
            activity.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                android.content.ClipData.newPlainText("DedSec",data.substring(1)));
    }
    void post(String data){
        if(port!=null&&!closed)port.postMessage(new WebMessage(data));
    }
    void style(int size,int[] colors){
        post(String.format(Locale.ROOT,"T{\"background\":\"#%06x\",\"foreground\":\"#%06x\",\"cursor\":\"#%06x\"}",
            colors[0]&0xffffff,colors[1]&0xffffff,colors[1]&0xffffff));
        post("F"+size);
    }
    private void resize(){
        if(isTermux())termux.resize(cols,rows);
        else write((byte)'R',cols,rows,null);
    }
    void send(String data){
        byte[] bytes=data.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>16384){activity.busy();return;}
        if(isTermux()){
            if(!connected()){activity.vtNotRunning(this);return;}
            if(bytes.length>0&&!termux.send(bytes))activity.busy();
            return;
        }
        if(bytes.length>0)write((byte)'D',0,bytes.length,bytes);
    }
    private void write(byte op,int a,int b,byte[] bytes){
        OutputStream current=keyboard;
        if(closed)return;
        if(current==null){
            if(op=='D')activity.vtNotRunning(this);
            return;
        }
        try{
            writer.execute(()->{
                try{
                    if(closed||current!=keyboard)return;
                    DataOutputStream out=new DataOutputStream(current);
                    out.writeByte(op);out.writeShort(a);out.writeShort(b);
                    if(bytes!=null)out.write(bytes);
                    out.flush();
                }catch(IOException ignored){/* read end reports session exit */}
            });
        }catch(RejectedExecutionException full){activity.busy();}
    }
    private void run(){
        File rc=null;
        Process process=null;
        try{
            if(isTermux()){
                termux.run(activity,this);
                return;
            }
            File home=new File(activity.getFilesDir(),"dedsec-os/workspace");
            if(!home.isDirectory()&&!home.mkdirs()&&!home.isDirectory())throw new IOException();
            rc=File.createTempFile("live-",".rc",activity.getCacheDir());
            String script="unset LD_PRELOAD\nPS1='[$PWD] $ '\nset -o emacs\n"+activity.api.aliases()
                +"alias termux-battery-status='\"$DEDSEC_API\" termux-battery-status'\n"
                +"alias termux-info='\"$DEDSEC_API\" termux-info'\n"
                +"alias dedsec-hash='/system/bin/toybox sha256sum'\n"
                +"alias dedsec-storage='/system/bin/df -k'\n"
                +"if [ -n \"$BASH_VERSION\" ]; then shopt -s checkwinsize checkhash; fi\n";
            try(FileOutputStream file=new FileOutputStream(rc);InputStream defaults=activity.getAssets().open("terminal/interactive.rc")){
                file.write(script.getBytes(StandardCharsets.UTF_8));
                byte[] chunk=new byte[4096];
                for(int n;(n=defaults.read(chunk))!=-1;)file.write(chunk,0,n);
            }
            ProcessBuilder pb=new ProcessBuilder(new File(activity.getApplicationInfo().nativeLibraryDir,"libdedsecpty.so").toString())
                .directory(home).redirectErrorStream(true);
            pb.environment().put("TERM","xterm-256color");
            pb.environment().put("COLORTERM","truecolor");
            pb.environment().put("ENV",rc.toString());
            pb.environment().put("HOME",home.toString());
            pb.environment().put("TMPDIR",activity.getCacheDir().toString());
            pb.environment().put("DEDSEC_LIVE","1");
            activity.api.configure(pb);
            process=pb.start();child=process;
            pump(process.getInputStream(),process.getOutputStream());
        }catch(Exception failure){
            if(!isTermux()&&!closed){
                String why=activity.t("Could not start Bash","Αδυναμία εκκίνησης Bash");
                ui.post(()->{if(!closed)post("W"+Base64.encodeToString((why+" · "+failure.getClass().getSimpleName()+"\r\n").getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP));});
            }
            if(isTermux()&&!closed){
                String cause=termux.issue()+" · "+failure.getClass().getSimpleName();
                ui.post(()->{if(!closed)activity.termuxUnavailable(this,cause);});
            }
        }finally{
            keyboard=null;
            if(isTermux())termux.close();
            child=null;
            if(process!=null&&process.isAlive())process.destroyForcibly();
            if(rc!=null)rc.delete();
            ui.post(()->{if(!closed){
                ended=true;describe();activity.refreshSessionTitle(this);
                String message=activity.t("\r\n[Session ended]\r\n","\r\n[Τέλος συνεδρίας]\r\n");
                post("W"+Base64.encodeToString(message.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP));
            }});
        }
    }
    private void pump(InputStream in,OutputStream out)throws Exception{
        if(closed)return;
        keyboard=out;
        ui.post(()->{if(!closed){resize();describe();activity.refreshSessionTitle(this);}});
        byte[] buf=new byte[8192];
        int n;
        while(!closed&&(n=in.read(buf))!=-1){
            slots.acquire();
            if(closed)break;
            String payload=Base64.encodeToString(buf,0,n,Base64.NO_WRAP);
            ui.post(()->post("W"+payload));
        }
    }
    @Override public void close(){
        closed=true;keyboard=null;slots.release(10);
        if(isTermux())termux.close();
        Process p=child;if(p!=null)p.destroyForcibly();
        writer.shutdownNow();ui.removeCallbacksAndMessages(null);
        if(port!=null)port.close();
        view.destroy();
    }
}
