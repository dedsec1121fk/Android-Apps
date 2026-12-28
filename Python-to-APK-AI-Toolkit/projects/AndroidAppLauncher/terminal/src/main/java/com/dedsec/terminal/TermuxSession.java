package com.dedsec.terminal;

import android.content.Intent;
import android.app.PendingIntent;
import android.os.Bundle;
import java.util.concurrent.ConcurrentHashMap;
import android.content.pm.PackageManager;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

/** One explicitly approved, same-device session. The Termux app owns the PTY. */
final class TermuxSession implements Closeable {
    private static final String PKG="com.termux", ACTION=PKG+".RUN_COMMAND";
    private static final String ROOT="/data/data/com.termux/files/";
    private volatile boolean closed;
    private volatile LocalSocket peer;
    private static final ConcurrentHashMap<String,TermuxSession> starting=new ConcurrentHashMap<>();
    private volatile String issue="";
    String issue(){return issue;}
    static boolean startupResult(Intent intent){
        if(intent.getAction()==null)return false;
        TermuxSession session=starting.remove(intent.getAction());
        if(session==null)return false;
        try{
            Bundle result=intent.getBundleExtra("result");
            if(result==null)throw new IllegalArgumentException();
            String error=result.getString("stderr","")+" "+result.getString("errmsg","");
            // Limit status messages to a diagnostic code, never shell output.
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("DSVT:([a-z]+:[A-Za-z]+:[0-9]+)").matcher(error);
            session.issue=m.find()?m.group(1):"python ("+result.getInt("exitCode",-1)+")";
        }catch(RuntimeException invalid){session.issue="Termux";}
        return true;
    }

    private static String adapter(TerminalActivity a) throws IOException {
        try(InputStream in=a.getAssets().open("terminal/termux_session.py");
            ByteArrayOutputStream data=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];
            int len;
            while((len=in.read(buf))!=-1)data.write(buf,0,len);
            return new String(data.toByteArray(),StandardCharsets.UTF_8);
        }
    }

    LocalSocket connect(TerminalActivity a, int cols, int rows) throws Exception {
        if(closed||a.checkSelfPermission(PKG+".permission.RUN_COMMAND")!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException();
        int uid=a.getPackageManager().getApplicationInfo(PKG,0).uid;
        String address="dedsec.vt."+UUID.randomUUID();
        String nonce=UUID.randomUUID().toString();
        LocalServerSocket acceptor=new LocalServerSocket(address);
        String id="vt."+UUID.randomUUID();
        PendingIntent callback=null;
        try{
            String[] args={"-I","-S","-c",adapter(a),address,Integer.toString(Process.myUid()),
                           nonce,Integer.toString(cols),Integer.toString(rows)};
            Intent request=new Intent(ACTION).setClassName(PKG,PKG+".app.RunCommandService")
                .putExtra(ACTION+"_PATH",ROOT+"usr/bin/python")
                .putExtra(ACTION+"_ARGUMENTS",args)
                .putExtra(ACTION+"_WORKDIR",ROOT+"home")
                .putExtra(ACTION+"_BACKGROUND",true);
            if("com.dedsec.terminal".equals(a.getPackageName())){
                Intent result=new Intent(a,TermuxBridge.Result.class).setAction(id);
                callback=PendingIntent.getBroadcast(a,0,result,PendingIntent.FLAG_ONE_SHOT|
                    (android.os.Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
                starting.put(id,this);
                request.putExtra(ACTION+"_PENDING_INTENT",callback);
            }
            if(closed||a.isFinishing()||a.startService(request)==null)throw new IOException();
            StructPollfd poll=new StructPollfd();
            poll.fd=acceptor.getFileDescriptor();
            poll.events=(short)OsConstants.POLLIN;
            long deadline=SystemClock.elapsedRealtime()+15000;
            while(!closed&&issue.isEmpty()&&SystemClock.elapsedRealtime()<deadline){
                if(Os.poll(new StructPollfd[]{poll},250)==0)continue;
                if((poll.revents&OsConstants.POLLIN)==0)throw new IOException();
                LocalSocket candidate=acceptor.accept();
                boolean accepted=false;
                try{
                    if(candidate.getPeerCredentials().getUid()!=uid)continue;
                    candidate.setSoTimeout(4000);
                    DataInputStream input=new DataInputStream(candidate.getInputStream());
                    byte[] proof=new byte[nonce.length()];
                    input.readFully(proof);
                    if(!Arrays.equals(proof,nonce.getBytes(StandardCharsets.US_ASCII))||closed)continue;
                    candidate.getOutputStream().write('Y');
                    if(input.readInt()!=0x50545931)throw new IOException("PTY");
                    candidate.setSoTimeout(0);
                    peer=candidate;
                    if(closed)throw new IOException();
                    accepted=true;
                    return candidate;
                }finally{
                    if(!accepted)candidate.close();
                }
            }
            throw new IOException("Termux did not start");
        }catch(Exception e){
            if(issue.isEmpty())issue=e.getClass().getSimpleName();
            throw e;
        }finally{
            starting.remove(id);
            if(callback!=null)callback.cancel();
            acceptor.close();
        }
    }

    @Override public void close(){
        closed=true;
        LocalSocket current=peer;
        peer=null;
        if(current!=null){
            try{current.shutdownInput();}catch(IOException ignored){}
            try{current.shutdownOutput();}catch(IOException ignored){}
            try{current.close();}catch(IOException ignored){}
        }
    }
}
