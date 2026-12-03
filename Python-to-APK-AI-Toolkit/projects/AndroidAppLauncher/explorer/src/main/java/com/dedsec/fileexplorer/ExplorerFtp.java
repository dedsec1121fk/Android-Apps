package com.dedsec.fileexplorer;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;

final class ExplorerFtp implements Closeable {
    private final ContentResolver resolver;
    private final Uri tree;
    private final ServerSocket control;
    private ServerSocket passive;
    private Socket client,data;
    private volatile boolean closed;
    final String password;
    final String address;
    private static final class Node{
        final String id,name;final boolean dir;final long size;
        Node(String id,String name,boolean dir,long size){this.id=id;this.name=name;this.dir=dir;this.size=size;}
    }
    ExplorerFtp(ContentResolver resolver,Uri tree) throws IOException{
        this.resolver=resolver;this.tree=tree;
        InetAddress lan=null;
        for(NetworkInterface network:Collections.list(NetworkInterface.getNetworkInterfaces())){
            if(!network.isUp()||network.isLoopback())continue;
            for(InetAddress ip:Collections.list(network.getInetAddresses()))
                if(ip instanceof Inet4Address&&ip.isSiteLocalAddress()){lan=ip;break;}
            if(lan!=null)break;
        }
        if(lan==null)throw new IOException("No local IPv4 network");
        byte[] random=new byte[12];new SecureRandom().nextBytes(random);
        password=android.util.Base64.encodeToString(random,android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);
        control=new ServerSocket(0,1,lan);address="ftp://"+lan.getHostAddress()+":"+control.getLocalPort();
        new Thread(this::serve,"Explorer-FTP").start();
    }
    private void serve(){
        while(!closed){
            try(Socket peer=control.accept()){
                synchronized(this){if(closed)return;client=peer;}
                if(!peer.getInetAddress().isSiteLocalAddress())continue;
                peer.setSoTimeout(90000);session(peer);
            }catch(IOException|RuntimeException ignored){}finally{synchronized(this){client=null;resetData();}}
        }
    }
    private List<Node> children(Node parent)throws IOException{
        ArrayList<Node> rows=new ArrayList<>();Uri uri=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent.id);
        try(Cursor c=resolver.query(uri,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE},null,null,null)){
            if(c==null)throw new IOException();
            while(c.moveToNext()){
                String name=c.getString(1);if(name==null||name.contains("/")||name.contains("\r")||name.contains("\n"))continue;
                rows.add(new Node(c.getString(0),name,Document.MIME_TYPE_DIR.equals(c.getString(2)),c.getLong(3)));
            }
        }
        return rows;
    }
    private ArrayList<Node> resolve(List<Node> cwd,String path)throws IOException{
        ArrayList<Node> stack=new ArrayList<>(path.startsWith("/")?cwd.subList(0,1):cwd);
        for(String part:path.split("/")){
            if(part.isEmpty()||part.equals("."))continue;
            if(part.equals("..")){if(stack.size()>1)stack.remove(stack.size()-1);continue;}
            Node last=stack.get(stack.size()-1),match=null;if(!last.dir)throw new IOException();
            for(Node child:children(last))if(part.equals(child.name)){match=child;break;}
            if(match==null)throw new IOException();stack.add(match);
        }
        return stack;
    }
    private static String line(InputStream in)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        while(bytes.size()<=4096){int b=in.read();if(b==-1)return null;if(b==10)return bytes.toString("UTF-8");if(b!=13)bytes.write(b);}
        throw new IOException();
    }
    private synchronized void resetData(){
        try{if(data!=null)data.close();}catch(IOException ignored){}
        try{if(passive!=null)passive.close();}catch(IOException ignored){}
        passive=null;data=null;
    }
    private void session(Socket peer)throws IOException{
        java.io.PrintWriter out=new java.io.PrintWriter(new OutputStreamWriter(peer.getOutputStream(),StandardCharsets.UTF_8),true);
        InputStream input=new BufferedInputStream(peer.getInputStream());boolean user=false,logged=false;int failures=0;
        ArrayList<Node> cwd=new ArrayList<>();cwd.add(new Node(DocumentsContract.getTreeDocumentId(tree),"",true,0));
        reply(out,"220 File Explorer ready");
        String raw;while((raw=line(input))!=null){
            int sp=raw.indexOf(' ');String cmd=(sp<0?raw:raw.substring(0,sp)).toUpperCase(Locale.ROOT),arg=sp<0?"":raw.substring(sp+1);
            if(cmd.equals("QUIT")){reply(out,"221 Goodbye");return;}
            if(cmd.equals("USER")){logged=false;user=arg.equals("dedsec");reply(out,"331 Password required");continue;}
            if(cmd.equals("PASS")){logged=user&&password.equals(arg);reply(out,logged?"230 Logged in":"530 Login failed");if(!logged&&++failures>=3)return;continue;}
            if(!logged){reply(out,"530 Login required");continue;}
            try{
                if(cmd.equals("SYST"))reply(out,"215 UNIX Type: L8");
                else if(cmd.equals("TYPE")||cmd.equals("NOOP")||cmd.equals("OPTS"))reply(out,"200 OK");
                else if(cmd.equals("FEAT")){reply(out,"211-Features");reply(out," EPSV");reply(out," UTF8");reply(out," SIZE");reply(out,"211 End");}
                else if(cmd.equals("PWD")||cmd.equals("XPWD")){
                    StringBuilder path=new StringBuilder();for(int i=1;i<cwd.size();i++)path.append('/').append(cwd.get(i).name.replace("\"","\"\""));
                    reply(out,"257 \""+(path.length()==0?"/":path)+"\"");
                }else if(cmd.equals("CWD")||cmd.equals("CDUP")){
                    ArrayList<Node> dest=resolve(cwd,cmd.equals("CDUP")?"..":arg);if(!dest.get(dest.size()-1).dir)throw new IOException();cwd=dest;reply(out,"250 Directory changed");
                }else if(cmd.equals("PASV")||cmd.equals("EPSV")){
                    synchronized(this){resetData();if(closed)return;passive=new ServerSocket(0,1,control.getInetAddress());passive.setSoTimeout(12000);
                        int port=passive.getLocalPort();reply(out,cmd.equals("EPSV")?"229 Entering Extended Passive Mode (|||"+port+"|)":"227 Entering Passive Mode ("+control.getInetAddress().getHostAddress().replace('.',',')+","+(port>>8)+","+(port&255)+")");}
                }else if(cmd.equals("LIST")||cmd.equals("NLST")||cmd.equals("RETR")||cmd.equals("SIZE")){
                    ArrayList<Node> stack=resolve(cwd,cmd.equals("LIST")&&arg.startsWith("-")?"":arg);Node node=stack.get(stack.size()-1);
                    if(cmd.equals("SIZE")){if(node.dir)throw new IOException();reply(out,"213 "+node.size);continue;}
                    ServerSocket listener=passive;if(listener==null){reply(out,"425 Use passive mode");continue;}
                    reply(out,"150 Opening data connection");
                    try(Socket channel=listener.accept()){
                        synchronized(this){if(closed)return;data=channel;}
                        if(!channel.getInetAddress().equals(peer.getInetAddress()))throw new IOException();
                        OutputStream dest=new BufferedOutputStream(channel.getOutputStream());
                        if(cmd.equals("RETR")){
                            if(node.dir)throw new IOException();try(InputStream src=resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree,node.id))){
                                if(src==null)throw new IOException();byte[] b=new byte[32768];int n;while((n=src.read(b))!=-1)dest.write(b,0,n);}
                        }else for(Node row:node.dir?children(node):Collections.singletonList(node)){
                            String record=(cmd.equals("NLST")?"":(row.dir?"dr-xr-xr-x":"-r--r--r--")+" 1 owner group "+row.size+" Jan 01  2000 ")+row.name+"\r\n";
                            dest.write(record.getBytes(StandardCharsets.UTF_8));
                        }
                        dest.flush();
                    }finally{resetData();}
                    reply(out,"226 Transfer complete");
                }else reply(out,"502 Command unavailable");
            }catch(IOException|RuntimeException e){reply(out,"550 Operation unavailable");}
        }
    }
    private static void reply(PrintWriter out,String message){out.print(message+"\r\n");out.flush();}
    @Override public synchronized void close(){closed=true;resetData();try{control.close();}catch(IOException ignored){}try{if(client!=null)client.close();}catch(IOException ignored){}}
}
