package com.dedsec.terminal;

import android.content.Intent;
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
        try{
            String[] args={"-I","-S","-c",adapter(a),address,Integer.toString(Process.myUid()),
                           nonce,Integer.toString(cols),Integer.toString(rows)};
            Intent request=new Intent(ACTION).setClassName(PKG,PKG+".app.RunCommandService")
                .putExtra(ACTION+"_PATH",ROOT+"usr/bin/python")
                .putExtra(ACTION+"_ARGUMENTS",args)
                .putExtra(ACTION+"_WORKDIR",ROOT+"home")
                .putExtra(ACTION+"_BACKGROUND",true);
            if(closed||a.isFinishing()||a.startService(request)==null)throw new IOException();
            StructPollfd poll=new StructPollfd();
            poll.fd=acceptor.getFileDescriptor();
            poll.events=(short)OsConstants.POLLIN;
            long deadline=SystemClock.elapsedRealtime()+15000;
            while(!closed&&SystemClock.elapsedRealtime()<deadline){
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
        }finally{acceptor.close();}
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
