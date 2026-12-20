package com.dedsec.fileexplorer;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Read-only, bounded ZIP listing. No extraction or temporary files. */
final class ExplorerZipIndex {
    static final int MAX_ENTRIES=1000;
    static final long MAX_BYTES=64L*1024*1024;
    final ArrayList<String> names=new ArrayList<>();
    boolean limited;
    private static void checkCancelled(java.util.concurrent.atomic.AtomicBoolean cancelled)throws InterruptedIOException{
        if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    ArrayList<String> matching(String query){
        String term=query.trim().toLowerCase(Locale.ROOT);
        ArrayList<String> hits=new ArrayList<>();
        for(String name:names)if(name.toLowerCase(Locale.ROOT).contains(term))hits.add(name);
        return hits;
    }
    static ExplorerZipIndex read(InputStream source,java.util.concurrent.atomic.AtomicBoolean cancelled)throws IOException{
        ExplorerZipIndex result=new ExplorerZipIndex();
        byte[] buffer=new byte[32768];
        long scanned=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(source))){
            while(true){
                checkCancelled(cancelled);
                ZipEntry entry=zip.getNextEntry();
                if(entry==null)break;
                if(result.names.size()==MAX_ENTRIES){result.limited=true;break;}
                String name=entry.getName();
                if(name.length()>400)name=name.substring(0,397)+"…";
                result.names.add(name.replaceAll("[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]","?"));
                int n;
                while((n=zip.read(buffer))!=-1){
                    checkCancelled(cancelled);
                    if((scanned+=n)>MAX_BYTES){result.limited=true;return result;}
                }
            }
        }
        if(result.names.isEmpty())throw new IOException("Empty or invalid ZIP");
        return result;
    }
}
