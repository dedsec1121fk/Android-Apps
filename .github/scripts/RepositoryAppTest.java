package com.dedsec.applauncher;

import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;
import java.util.zip.ZipFile;

class RepositoryAppTest {
    static int calls;
    static byte[] source;
    public static void main(String[] args)throws Exception{
        RepositoryApp app=RepositoryApp.find("com.termux.window");
        if(app==null||RepositoryApp.ALL.length!=8||RepositoryApp.find("io.horizontalsystems.bankwallet")!=null||RepositoryApp.find("org.fdroid.fdroid")!=null)throw new AssertionError();
        File file=File.createTempFile("verified",".apk");
        try{
            if(args.length==0){
                app.fetch(file,new AtomicBoolean(),p->{});
                source=Files.readAllBytes(file.toPath());
            }else try(ZipFile zip=new ZipFile(args[0])){
                for(RepositoryApp item:RepositoryApp.ALL){
                    try(InputStream stream=zip.getInputStream(zip.getEntry(item.file))){
                        item.copyChecked(stream,OutputStream.nullOutputStream(),new AtomicBoolean(),x->{});
                    }
                }
                source=zip.getInputStream(zip.getEntry(app.file)).readAllBytes();
            }
            URL.setURLStreamHandlerFactory(protocol->!"https".equals(protocol)?null:new URLStreamHandler(){
                public URLConnection openConnection(URL u){
                    return new HttpsURLConnection(u){
                        public void connect(){}
                        public void disconnect(){}
                        public boolean usingProxy(){return false;}
                        public String getCipherSuite(){return "";}
                        public Certificate[] getLocalCertificates(){return null;}
                        public Certificate[] getServerCertificates(){return null;}
                        public int getResponseCode(){calls++;return 200;}
                        public long getContentLengthLong(){return -1;}
                        public InputStream getInputStream(){
                            byte[] data=source.clone();
                            if(!url.getPath().contains("/sal-scar/"))data[0]^=1;
                            return new ByteArrayInputStream(data);
                        }
                    };
                }
            });
            app.fetch(file,new AtomicBoolean(),p->{});
            if(calls!=2||!java.util.Arrays.equals(source,Files.readAllBytes(file.toPath())))throw new AssertionError("mirror fallback");
            try{app.fetch(file,new AtomicBoolean(true),p->{});throw new AssertionError("cancellation");}catch(InterruptedIOException ok){}
            try{app.copyChecked(new ByteArrayInputStream(new byte[4]),OutputStream.nullOutputStream(),new AtomicBoolean(),p->{});throw new AssertionError("truncation");}catch(IOException ok){}
            System.out.println("[PASS] Repository APK check, fallback after corrupt first mirror, cancellation and truncation");
        }finally{file.delete();}
    }
}
