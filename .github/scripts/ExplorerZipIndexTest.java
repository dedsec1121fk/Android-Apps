package com.dedsec.fileexplorer;

import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;

public class ExplorerZipIndexTest {
    private static InputStream fixture(int count,int blocks)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(bytes)){
            byte[] data=new byte[32768];
            for(int i=0;i<count;i++){
                zip.putNextEntry(new ZipEntry("folder/in\nvoice"+i+".txt"));
                for(int j=0;j<blocks;j++)zip.write(data);
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
    public static void main(String[] args)throws Exception{
        AtomicBoolean signal=new AtomicBoolean();
        ExplorerZipIndex small=ExplorerZipIndex.read(fixture(3,1),signal);
        if(small.names.size()!=3||!small.names.get(0).equals("folder/in?voice0.txt")||small.limited)throw new AssertionError();
        if(small.matching(" VOICE1.TXT ").size()!=1||!small.matching("absent").isEmpty()||small.matching("").size()!=3)
            throw new AssertionError("ZIP search by partial path");
        if(!ExplorerZipIndex.read(fixture(1001,0),signal).limited)throw new AssertionError("entry limit");
        if(!ExplorerZipIndex.read(fixture(1,2049),signal).limited)throw new AssertionError("expanded byte limit");
        try{ExplorerZipIndex.read(new ByteArrayInputStream(new byte[8]),signal);throw new AssertionError("invalid input");}catch(IOException expected){}
        signal.set(true);
        try{ExplorerZipIndex.read(fixture(1,1),signal);throw new AssertionError("cancel");}catch(InterruptedIOException expected){}
        try{ExplorerZipIndex.read(fixture(1001,0),signal);throw new AssertionError("cancel empty entries");}catch(InterruptedIOException expected){}
        System.out.println("[PASS] Read-only ZIP preview, control characters, cancellation, entry and expansion limits");
    }
}
