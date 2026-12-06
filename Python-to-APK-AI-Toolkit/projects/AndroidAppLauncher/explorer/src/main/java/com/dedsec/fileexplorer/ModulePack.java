package com.dedsec.fileexplorer;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** A preservation archive, never a flashable module. Does not execute imported code. */
final class ModulePack {
    private static final long FILE_LIMIT=256L*1024*1024, TOTAL_LIMIT=512L*1024*1024;
    private static final int MAX_FILES=32, MAX_ENTRIES=20000;
    private ModulePack(){}
    static String inspect(File file)throws IOException{
        try(ZipFile zip=new ZipFile(file)){
            Set<String> names=new HashSet<>();
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry entry=entries.nextElement();String name=entry.getName();
                if(names.size()>=MAX_ENTRIES||!names.add(name)||name.startsWith("/")||name.contains("\\")
                    ||Arrays.asList(name.split("/")).contains("..")||name.indexOf('\0')>=0)
                    throw new IOException("Unsafe or duplicate archive entry");
            }
            ZipEntry prop=zip.getEntry("module.prop");
            if(prop==null||prop.isDirectory()||prop.getSize()<=0||prop.getSize()>65536)throw new IOException("Missing or invalid module.prop");
            String id=null;
            try(InputStream in=zip.getInputStream(prop);ByteArrayOutputStream metadata=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;
                while((n=in.read(buffer))!=-1){if(metadata.size()+n>65536)throw new IOException("Metadata too large");metadata.write(buffer,0,n);}
                if(metadata.size()!=prop.getSize())throw new IOException("Metadata length mismatch");
                for(String line:new String(metadata.toByteArray(),StandardCharsets.UTF_8).split("\\r?\\n")){
                    if(line.startsWith("id=")){if(id!=null)throw new IOException("Duplicate module id");id=line.substring(3).trim();}
                }
            }
            if(id==null||!id.matches("[A-Za-z][A-Za-z0-9._-]{0,127}"))throw new IOException("Invalid module id");
            return id;
        }
    }
    private static String hex(byte[] value){
        StringBuilder out=new StringBuilder();for(byte b:value)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    static int export(Context context,List<Uri> sources,Uri destination)throws Exception{
        if(sources.isEmpty()||sources.size()>MAX_FILES)throw new IOException("Select 1–32 module ZIPs");
        ContentResolver resolver=context.getContentResolver();
        File directory=Files.createTempDirectory(context.getCacheDir().toPath(),"module-pack-").toFile();
        LinkedHashMap<String,File> files=new LinkedHashMap<>();
        LinkedHashMap<String,String> hashes=new LinkedHashMap<>();
        long total=0;boolean writing=false;
        try{
            for(Uri uri:sources){
                if(uri.equals(destination))throw new IOException("Source and destination cannot be the same");
                File staged=File.createTempFile("module-", ".zip",directory);
                MessageDigest digest=MessageDigest.getInstance("SHA-256");long size=0;
                try(InputStream in=resolver.openInputStream(uri);OutputStream out=new FileOutputStream(staged)){
                    if(in==null)throw new IOException("Cannot read selected module");
                    byte[] buf=new byte[65536];int n;
                    while((n=in.read(buf))!=-1){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        size+=n;total+=n;if(size>FILE_LIMIT||total>TOTAL_LIMIT)throw new IOException("Module pack exceeds size limit");
                        digest.update(buf,0,n);out.write(buf,0,n);
                    }
                }
                String id=inspect(staged),name=id+".zip";
                if(files.putIfAbsent(name,staged)!=null)throw new IOException("Duplicate module id: "+id);
                hashes.put(name,hex(digest.digest()));
            }
            writing=true;
            try(OutputStream raw=resolver.openOutputStream(destination,"w")){
                if(raw==null)throw new IOException("Cannot write destination");
                try(ZipOutputStream zip=new ZipOutputStream(raw)){
                    zip.setLevel(0);
                    StringBuilder sums=new StringBuilder();
                    for(Map.Entry<String,File> item:files.entrySet()){
                        zip.putNextEntry(new ZipEntry(item.getKey()));
                        try(InputStream in=new FileInputStream(item.getValue())){
                            byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){
                                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                                zip.write(buf,0,n);
                            }
                        }
                        zip.closeEntry();sums.append(hashes.get(item.getKey())).append("  ").append(item.getKey()).append('\n');
                    }
                    zip.putNextEntry(new ZipEntry("SHA256SUMS.txt"));zip.write(sums.toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                    zip.putNextEntry(new ZipEntry("README.txt"));zip.write(("This is a backup container, NOT a flashable Magisk module.\nExtract individual ZIP files and verify SHA256SUMS.txt. Checksums show file integrity, not trust or device compatibility. No imported module has been executed or installed.\n").getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                }
            }
            return files.size();
        }catch(Exception error){
            if(writing)try{android.provider.DocumentsContract.deleteDocument(resolver,destination);}catch(Exception ignored){}
            throw error;
        }finally{
            File[] staged=directory.listFiles();if(staged!=null)for(File file:staged)file.delete();directory.delete();
        }
    }
}
