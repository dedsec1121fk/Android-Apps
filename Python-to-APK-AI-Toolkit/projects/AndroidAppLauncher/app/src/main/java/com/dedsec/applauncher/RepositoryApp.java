package com.dedsec.applauncher;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;

/** Only verified, explicitly selected packages are offered to Android's installer. */
final class RepositoryApp {
    final String pkg, name, file, sha256;
    final long bytes;
    private RepositoryApp(String pkg,String name,String file,long bytes,String sha256){
        this.pkg=pkg;this.name=name;this.file=file;this.bytes=bytes;this.sha256=sha256;
    }
    static final RepositoryApp[] ALL={
        new RepositoryApp("com.termux","Termux","Termux.apk",113880067L,"e6265a57eb5ca363808488e3b01955958bed93bc0c8a0d281849b363b11027ec"),
        new RepositoryApp("com.termux.api","Termux:API","TermuxAPI.apk",3960292L,"db1c0f87fa09453566ed3298a505a6dbac4817b0606351a68964ab921c03baf4"),
        new RepositoryApp("com.termux.styling","Termux:Styling","TermuxStyling.apk",32930486L,"799a53f096c28e2aafae918f5ab91de500526bc5461030dbceea4e89bf56b68f"),
        new RepositoryApp("com.termux.widget","Termux:Widget","TermuxWidget.apk",5873060L,"45fb3f56a7248cb8e14b24b478357e340c63d6cfabb87ff5be94b667ad1688d6"),
        new RepositoryApp("com.termux.window","Termux:Float","TermuxFloat.apk",1945141L,"380f0dbb35d3142931b8918b976bac05ff59a717e8b396b9c82f72b894b8e220"),
        new RepositoryApp("org.mozilla.fennec_fdroid","Fennec","Fennec.apk",133518220L,"741ddd6ecf8487d9517b53dddbe7a86ceee6500f1ccf2234203ec68b00f4f9c3"),
        new RepositoryApp("helium314.keyboard","HeliBoard","HeliBoard.apk",22431797L,"69b2b2fb349934371b1ed2d3569541cc0bda987f8aaf5eb5f5b157961f76de86"),
        new RepositoryApp("net.thunderbird.android","Thunderbird","Thunderbird.apk",11754721L,"d1c5e82481cfb1b3506c64da61c8788a94d2549ab6af5e007b8409322743d866"),
        new RepositoryApp("io.horizontalsystems.bankwallet","Unstoppable Wallet","UnstoppableWallet.apk",92874119L,"5f156c95f68d2d476d593011546bb9a7e0e20569bf6df59ea3abcc25999cd925"),
    };
    static RepositoryApp find(String pkg){
        for(RepositoryApp app:ALL)if(app.pkg.equals(pkg))return app;
        return null;
    }
    static RepositoryApp tile(String key){
        return key.startsWith("embedded:bundle.")?find(key.substring("embedded:bundle.".length())):null;
    }
    private static final String[] REPOSITORIES={"dedsec1121fk/DedSec-Project","sal-scar/DedSec"};
    private static void check(AtomicBoolean stop) throws IOException {
        if(stop.get())throw new InterruptedIOException("Cancelled");
    }
    void fetch(File tmp,AtomicBoolean stop,IntConsumer progress) throws IOException {
        IOException failure=new IOException("No available repository");
        for(String repository:REPOSITORIES){
            check(stop);
            progress.accept(0);
            try{
                URL target=new URL("https://media.githubusercontent.com/media/"+repository+"/main/Apps/F-Droid/"+file);
                for(int hop=0;hop<5;hop++){
                    check(stop);
                    if(!"https".equals(target.getProtocol())||!target.getHost().endsWith(".githubusercontent.com"))
                        throw new IOException("Unexpected redirect");
                    HttpsURLConnection c=(HttpsURLConnection)target.openConnection();
                    try{
                        c.setInstanceFollowRedirects(false);
                        c.setUseCaches(false);
                        c.setConnectTimeout(12000);
                        c.setReadTimeout(20000);
                        c.setRequestProperty("Accept-Encoding","identity");
                        int code=c.getResponseCode();
                        if(code==301||code==302||code==303||code==307||code==308){
                            String next=c.getHeaderField("Location");
                            if(next==null)throw new IOException("Missing location");
                            target=new URL(target,next);
                            continue;
                        }
                        long length=c.getContentLengthLong();
                        if(code!=200||(length!=-1&&length!=bytes))throw new IOException("Unavailable or wrong size");
                        try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(tmp)){
                            copyChecked(in,out,stop,progress);
                        }
                        return;
                    }finally{c.disconnect();}
                }
                throw new IOException("Too many redirects");
            }catch(IOException e){failure=e;}
        }
        throw failure;
    }
    void copyChecked(InputStream in,OutputStream out,AtomicBoolean stop,IntConsumer progress)throws IOException{
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
        byte[] buf=new byte[65536];
        long received=0;int last=0;
        for(int n;(n=in.read(buf))!=-1;){
            check(stop);
            received+=n;
            if(received>bytes)throw new IOException("Excess bytes");
            out.write(buf,0,n);digest.update(buf,0,n);
            int pct=(int)(received*100/bytes);
            if(pct>last){last=pct;progress.accept(pct);}
        }
        StringBuilder hash=new StringBuilder();
        for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
        if(received!=bytes||!sha256.equals(hash.toString()))throw new IOException("File verification failed");
    }
}
