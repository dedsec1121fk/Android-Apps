package com.dedsec.applauncher;
import java.io.*;
import java.util.*;
import java.security.GeneralSecurityException;
public class ProtectedBackupTest {
    private static final char[] password="Δοκιμή σε αντίγραφο 42".toCharArray();
    static byte[] encode(byte[] bytes)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        ProtectedBackup.protect(new ByteArrayInputStream(bytes),out,password);
        return out.toByteArray();
    }
    static byte[] decode(byte[] bytes,char[] pass,int limit)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        ProtectedBackup.unlock(new ByteArrayInputStream(bytes),out,pass,limit);return out.toByteArray();
    }
    static void reject(byte[] bytes,char[] pass,int limit)throws Exception{
        try{decode(bytes,pass,limit);throw new AssertionError("Invalid archive accepted");}
        catch(IOException|GeneralSecurityException expected){}
    }
    public static void main(String[] args)throws Exception{
        byte[] source=new byte[3*256*1024+71];new Random(13).nextBytes(source);
        byte[] archive=encode(source);
        if(Arrays.equals(archive,encode(source))||!Arrays.equals(source,decode(archive,password,source.length)))
            throw new AssertionError("Backup round trip");
        reject(archive,"wrong password".toCharArray(),source.length);
        reject(archive,password,source.length-1);
        reject(Arrays.copyOf(archive,archive.length-20),password,source.length);
        reject(Arrays.copyOf(archive,archive.length+1),password,source.length);
        archive[313573]^=1;reject(archive,password,source.length);
        System.out.println("[PASS] Protected backup round trip, wrong password, damaged, oversized and truncated backups");
    }
}
