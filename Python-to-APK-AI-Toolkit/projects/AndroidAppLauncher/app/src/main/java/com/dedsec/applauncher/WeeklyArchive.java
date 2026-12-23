package com.dedsec.applauncher;

import android.content.Context;
import java.io.*;
import java.util.zip.*;
import java.net.*;
import java.nio.file.*;
import static com.dedsec.applauncher.OfflineContentUpdates.*;

final class WeeklyArchive {
    static final String[] repos={"DedSec-Project","dedsec1121fk.github.io","dedsec1121fk","Praying-Project"};
    static final String[] dirs={"dedsec-project-repository-snapshots","dedsec-website-snapshots","github-profile-repository-snapshots","praying-project-repository-snapshots"};
    static File local(Context c){return new File(c.getFilesDir(),"project-current.zip");}
    static String head(int i)throws Exception{
        String sha=commit(repos[i]).getString("sha");
        if(!sha.matches("[a-f0-9]{40}"))throw new IOException("Invalid revision");
        return sha;
    }
    static String websiteRevision(Context c)throws Exception{
        if(websiteCache(c).isFile()){
            try(ZipFile zip=new ZipFile(websiteCache(c));InputStream in=zip.getInputStream(zip.getEntry(".dedsec-source.json"))){
                return object(read(in,32768)).getString("revision");
            }
        }
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(c.getAssets().open("dedsec_website_snapshot.zip")))){
            ZipEntry e;
            while((e=zip.getNextEntry())!=null)if(".dedsec-source.json".equals(e.getName()))return object(read(zip,32768)).getString("revision");
        }
        return "";
    }
    static String saved(Context c)throws Exception{
        if(!local(c).isFile())return "";
        try(ZipFile zip=new ZipFile(local(c));InputStream in=zip.getInputStream(zip.getEntry("revisions.txt"))){
            return new String(read(in,256),"UTF-8");
        }
    }
    static synchronized void update(Context c,String token)throws Exception{
        if(!token.matches("[a-f0-9]{40}(,[a-f0-9]{40}){3}"))throw new IOException("Invalid snapshot ID");
        String[] hashes=token.split(","),prior=saved(c).split(",");
        File temp=new File(c.getFilesDir(),"archive.pending");
        byte[] buf=new byte[65536];
        try{
            long budget=Math.min(2L<<30,c.getFilesDir().getUsableSpace()-(128L<<20));
            try(ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temp)));
                ZipFile old=prior.length==4?new ZipFile(local(c)):null){
                out.setLevel(0);
                for(int i=0;i<4;i++){
                    String path=dirs[i]+"/current-working-tree.tar.gz";
                    out.putNextEntry(new ZipEntry(path));
                    HttpURLConnection conn=null;
                    try{
                        if(old==null||!prior[i].equals(hashes[i])){
                            conn=(HttpURLConnection)new URL("https://codeload.github.com/dedsec1121fk/"+repos[i]+"/tar.gz/"+hashes[i]).openConnection();
                            conn.setInstanceFollowRedirects(false);
                            conn.setConnectTimeout(15000);conn.setReadTimeout(30000);
                            if(conn.getResponseCode()!=200)throw new IOException("Archive unavailable");
                        }
                        try(InputStream in=conn==null?old.getInputStream(old.getEntry(path)):conn.getInputStream()){
                            int n;long size=0;
                            while((n=in.read(buf))!=-1){
                                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                                if((budget-=n)<0)throw new IOException("Storage limit");
                                out.write(buf,0,n);size+=n;
                            }
                            if(size<18||(conn!=null&&conn.getContentLengthLong()>=0&&size!=conn.getContentLengthLong()))throw new IOException("Incomplete archive");
                        }
                    }finally{if(conn!=null)conn.disconnect();}
                    out.closeEntry();
                }
                out.putNextEntry(new ZipEntry("revisions.txt"));out.write(token.getBytes("UTF-8"));out.closeEntry();
            }
            try(ZipFile zip=new ZipFile(temp)){
                long limit=8L<<30;
                for(String dir:dirs){
                    try(GZIPInputStream in=new GZIPInputStream(zip.getInputStream(zip.getEntry(dir+"/current-working-tree.tar.gz")))){
                        int n;long size=0;
                        while((n=in.read(buf))!=-1){
                            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                            if((limit-=n)<0)throw new IOException("Expansion limit");
                            size+=n;
                        }
                        if(size<1024||size%512!=0)throw new IOException("Incomplete tar");
                    }
                }
            }
            Files.move(temp.toPath(),local(c).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{temp.delete();}
    }
}
