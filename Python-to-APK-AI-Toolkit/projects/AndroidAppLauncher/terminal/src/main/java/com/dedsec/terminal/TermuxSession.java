package com.dedsec.terminal;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/**
 * A view of one dedicated tmux session through Termux's RUN_COMMAND contract.
 * No shared paths, listener, remote service, shell interpolation or input replay.
 * Termux owns the shell. Closing this view detaches it.
 */
final class TermuxSession implements Closeable {
    private static final String PKG="com.termux", ACTION=PKG+".RUN_COMMAND";
    private static final String ROOT="/data/data/com.termux/files/";
    final int number;
    private final String name,target;
    static String name(int number){
        if(number<1||number>4)throw new IllegalArgumentException();
        return number==1?"terminal":"terminal"+number;
    }
    TermuxSession(int number){
        this.number=number;
        name=name(number);target="="+name+":";
    }
    private static final String HEX="0123456789abcdef";
    private static final Pattern HEADER=Pattern.compile("^(\\d+) (\\d+) (\\d+)\\r?\\n");
    private static final ConcurrentHashMap<String,CompletableFuture<Bundle>> calls=new ConcurrentHashMap<>();
    private final ByteArrayOutputStream keys=new ByteArrayOutputStream();
    private volatile CompletableFuture<Bundle> waiting;
    private volatile boolean closed,connected;
    private boolean visible;
    private int cols=80,rows=24;
    private String issue="tmux";

    boolean connected(){return connected&&!closed;}
    String issue(){return issue;}
    synchronized void visible(boolean value){
        if(visible==value)return;
        visible=value;
        // Never replay pending key presses into a reattached or switched tab.
        if(!visible)keys.reset();
        notifyAll();
    }
    synchronized void resize(int x,int y){
        cols=Math.max(2,Math.min(x,240));rows=Math.max(2,Math.min(y,100));
        notifyAll();
    }
    synchronized boolean send(byte[] data){
        if(!visible||!connected()||keys.size()+data.length>32768)return false;
        keys.write(data,0,data.length);notifyAll();return true;
    }
    static boolean result(Intent intent){
        String id=intent.getAction();
        if(id==null||!id.startsWith("vt."))return false;
        CompletableFuture<Bundle> callback=calls.remove(id);
        if(callback!=null){
            try{
                Bundle b=intent.getBundleExtra("result");
                if(b==null)throw new IllegalArgumentException();
                callback.complete(b);
            }catch(RuntimeException e){callback.completeExceptionally(e);}
        }
        return true;
    }
    private Bundle execute(TerminalActivity a,String... args)throws Exception{
        if(closed||a.isFinishing()||a.checkSelfPermission(PKG+".permission.RUN_COMMAND")!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException();
        String id="vt."+UUID.randomUUID();
        Intent result=new Intent(a,TermuxBridge.Result.class).setAction(id);
        PendingIntent callback=PendingIntent.getBroadcast(a,0,result,PendingIntent.FLAG_ONE_SHOT|
            (Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
        CompletableFuture<Bundle> response=new CompletableFuture<>();
        waiting=response;
        calls.put(id,response);
        try{
            ArrayList<String> cmd=new ArrayList<>(Arrays.asList("-u","-L","dedsec","-f","/dev/null"));
            Collections.addAll(cmd,args);
            Intent request=new Intent(ACTION).setClassName(PKG,PKG+".app.RunCommandService")
                .putExtra(ACTION+"_PATH",ROOT+"usr/bin/tmux")
                .putExtra(ACTION+"_ARGUMENTS",cmd.toArray(new String[0]))
                .putExtra(ACTION+"_WORKDIR",ROOT+"home")
                .putExtra(ACTION+"_BACKGROUND",true)
                .putExtra(ACTION+"_PENDING_INTENT",callback);
            if(closed||a.startService(request)==null)throw new IOException();
            return response.get(15,TimeUnit.SECONDS);
        }finally{
            calls.remove(id);waiting=null;callback.cancel();
        }
    }
    private static int status(Bundle b){return b.getInt("exitCode",-1);}
    private static String hex(byte b){
        return ""+HEX.charAt((b&255)>>>4)+HEX.charAt(b&15);
    }
    // Only rendered text and color/style codes are needed. Never let a screen
    // snapshot send control requests back into the shell.
    static String render(String raw)throws IOException{
        Matcher m=HEADER.matcher(raw);
        if(!m.find())throw new IOException("cursor");
        int x=Integer.parseInt(m.group(1)),y=Integer.parseInt(m.group(2)),height=Integer.parseInt(m.group(3));
        if(x>512||height>512||height==0||y>=height)throw new IOException("geometry");
        String body=raw.substring(m.end()).replace("\r","")
            .replaceAll("\\x1b(?!\\[[0-9;:]*m)|[\\x00-\\x09\\x0b-\\x1a\\x1c-\\x1f\\x7f-\\x9f]","");
        if(body.endsWith("\n"))body=body.substring(0,body.length()-1);
        return "\033[?25l\033[0m\033[3J\033[H\033[2J"+body.replace("\n","\r\n")
            +"\033[0m\033["+(y+1)+";"+(x+1)+"H\033[?25h";
    }
    private synchronized void awaitVisible()throws InterruptedException{
        while(!closed&&!visible)wait();
    }
    void run(TerminalActivity a,LiveShell tab)throws Exception{
        awaitVisible();
        if(closed)return;
        int w,h;
        synchronized(this){w=cols;h=rows;}
        if(status(execute(a,"has-session","-t","="+name))!=0){
            Bundle made=execute(a,"new-session","-d","-s",name,"-x",""+w,"-y",""+h);
            if(status(made)!=0){issue="tmux ("+status(made)+")";throw new IOException();}
        }
        int lastW=-1,lastH=-1,idle=0;
        String previous=null;
        while(!closed){
            awaitVisible();
            ArrayList<String> cmd=new ArrayList<>();
            int count;
            synchronized(this){
                if(closed)return;
                if(!visible)continue;
                w=cols;h=rows;
                if(w!=lastW||h!=lastH){
                    Collections.addAll(cmd,"resize-window","-t",target,"-x",""+w,"-y",""+h,";");
                    lastW=w;lastH=h;
                }
                count=Math.min(keys.size(),1024);
                if(count>0){
                    byte[] typed=keys.toByteArray();keys.reset();
                    keys.write(typed,count,typed.length-count);
                    Collections.addAll(cmd,"send-keys","-t",target,"-H");
                    for(int i=0;i<count;i++)cmd.add(hex(typed[i]));
                    cmd.add(";");
                }
            }
            Collections.addAll(cmd,"display-message","-p","-t",target,"#{cursor_x} #{cursor_y} #{pane_height}",";",
                "capture-pane","-p","-e","-S","-60","-t",target);
            Bundle screen=execute(a,cmd.toArray(new String[0]));
            if(status(screen)!=0){
                if(connected)return;
                issue="tmux display ("+status(screen)+")";throw new IOException();
            }
            String raw=screen.getString("stdout","");
            boolean changed=!raw.equals(previous);
            if(changed){
                String picture=render(raw);
                if(!connected){connected=true;tab.termuxReady();}
                tab.display(picture.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                previous=raw;
            }
            idle=(count!=0||changed)?0:Math.min(5,idle+1);
            synchronized(this){
                if(!closed&&visible&&keys.size()==0&&w==cols&&h==rows)
                    wait(Math.min(5000,200L<<idle));
            }
        }
    }
    @Override public synchronized void close(){
        closed=true;keys.reset();notifyAll();
        CompletableFuture<Bundle> call=waiting;
        if(call!=null)call.cancel(false);
    }
}
