package com.dedsec.applauncher;

import android.app.ActivityManager;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;

/** Explicit, CPU-only local generation. Model is never loaded at launcher startup.
 * No network during inference, no tool execution, no access to other applications. */
final class FKOfflineAI {
    private static final long MIB=1024L*1024;
    private static final long LIMIT=600*MIB;
    private final Context app;
    private final File model;
    private final ArrayDeque<String> history=new ArrayDeque<>();
    private static volatile boolean busy=false;
    private int epoch=0;
    interface Callback {void result(String answer,String error);}
    FKOfflineAI(Context c){app=c.getApplicationContext();model=new File(app.getFilesDir(),"fk-offline.task");}
    boolean supported(){return Build.SUPPORTED_64_BIT_ABIS.length>0 && android.os.Process.is64Bit();}
    boolean configured(){return model.isFile()&&model.length()>MIB&&model.length()<=LIMIT;}
    synchronized boolean busy(){return busy;}
    synchronized void clearHistory(){history.clear();epoch++;}
    synchronized boolean delete(){if(busy)return false;clearHistory();return !model.exists()||model.delete();}
    private boolean claim(){synchronized(FKOfflineAI.class){if(busy)return false;busy=true;return true;}}
    private static synchronized void release(){busy=false;}
    private String error(Throwable e){String s=e.getMessage();return s==null?e.getClass().getSimpleName():s.substring(0,Math.min(200,s.length()));}
    void importModel(Uri uri,Callback cb){install(uri,null,cb);}
    void install(Uri uri,FKModelDownload download,Callback cb){
        if(!supported()){cb.result(null,"64-bit Android process required");return;}
        if(!claim()){cb.result(null,"FK is busy");return;}
        new Thread(()->{
            File tmp=new File(app.getFilesDir(),"fk-offline.part");
            String failure=null;
            try{
                if(new StatFs(app.getFilesDir().getPath()).getAvailableBytes()<LIMIT+256*MIB)throw new IOException("Keep at least 856 MiB free");
                long total=0;
                try(InputStream in=download==null?app.getContentResolver().openInputStream(uri):download.open();FileOutputStream out=new FileOutputStream(tmp)){
                    if(in==null)throw new IOException("Cannot open model");
                    byte[] b=new byte[65536];int n;
                    while((n=in.read(b))!=-1){total+=n;if(total>LIMIT)throw new IOException("Model exceeds 600 MiB");if(download!=null)download.record(b,n,total);out.write(b,0,n);}
                    out.getFD().sync();
                }
                if(download!=null)download.verify();
                if(total<MIB)throw new IOException("Invalid model size");
                // A MediaPipe .task is a ZIP bundle. Reject arbitrary native binaries.
                try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(tmp)){
                    if(zip.size()<1||zip.size()>128)throw new IOException("Invalid task bundle");
                    boolean tflite=false;java.util.Enumeration<? extends java.util.zip.ZipEntry> entries=zip.entries();
                    while(entries.hasMoreElements()){java.util.zip.ZipEntry entry=entries.nextElement();if(entry.getName().endsWith(".tflite"))tflite=true;}
                    if(!tflite)throw new IOException("No TFLite model in task bundle");
                }
                Files.move(tmp.toPath(),model.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
                clearHistory();
            }catch(Exception e){failure=error(e);}finally{tmp.delete();release();}
            cb.result(failure==null?"Model imported. Offline inference is ready to try.":null,failure);
        },"fk-import-model").start();
    }
    private String deviceContext(){
        ActivityManager am=(ActivityManager)app.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();if(am!=null)am.getMemoryInfo(m);
        long disk=new StatFs(app.getFilesDir().getPath()).getAvailableBytes()/MIB;
        android.os.BatteryManager battery=(android.os.BatteryManager)app.getSystemService(Context.BATTERY_SERVICE);
        int percent=battery==null?-1:battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return "Android "+Build.VERSION.RELEASE+"; total RAM "+m.totalMem/MIB+" MiB; available RAM "+m.availMem/MIB+" MiB; free storage "+disk+" MiB; battery "+percent+"%.";
    }
    void ask(String query,boolean greek,Callback cb){
        if(!supported()||!configured()){cb.result(null,"Import a compatible small CPU .task model on 64-bit Android first");return;}
        if(query==null||query.trim().isEmpty()||query.length()>1000){cb.result(null,"Use 1–1000 characters per question");return;}
        if(!claim()){cb.result(null,"FK is busy");return;}
        final int turnEpoch;final String previous;
        synchronized(this){turnEpoch=epoch;previous=String.join("\n",history);}
        new Thread(()->{
            String answer=null,failure=null;
            LlmInference engine=null;
            try{
                ActivityManager am=(ActivityManager)app.getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();if(am!=null)am.getMemoryInfo(m);
                if(m.lowMemory||m.availMem<Math.max(900*MIB,model.length()+384*MIB))throw new IllegalStateException("Not enough available RAM. Close DedSec Linux and other apps first.");
                String prompt="You are FK, DedSec Launcher assistant. Answer briefly in "+(greek?"Greek":"English")+". Do not claim to execute actions. Draft configurations as text for review; never execute them. DedSec OS Lite runs Tiny Core x86 offline with 128/192/256 MiB guest RAM, no guest networking. Device: "+deviceContext()+"\n"+previous+"\nUser: "+query+"\nFK:";
                LlmInference.LlmInferenceOptions options=LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(model.getAbsolutePath()).setMaxTokens(1024)
                    .setPreferredBackend(LlmInference.Backend.CPU).build();
                engine=LlmInference.createFromOptions(app,options);
                answer=engine.generateResponse(prompt);
                if(answer==null||answer.trim().isEmpty())throw new IllegalStateException("Model produced no text");
                answer=answer.trim();if(answer.length()>6000)answer=answer.substring(0,6000);
                synchronized(this){if(epoch==turnEpoch){String entry="User: "+query.substring(0,Math.min(240,query.length()))+"\nFK: "+answer.substring(0,Math.min(320,answer.length()));history.addLast(entry);while(history.size()>2)history.removeFirst();}}
            }catch(Exception|LinkageError e){failure=error(e);answer=null;}
            finally{try{if(engine!=null)engine.close();}catch(Exception ignored){}finally{release();}}
            cb.result(answer,failure);
        },"fk-local-inference").start();
    }
}
