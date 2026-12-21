package com.dedsec.applauncher;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Version 1 wraps a complete layout ZIP. Authenticate bounded records so that
 * even a multi-GB guest image never requires a multi-GB GCM decrypt buffer. */
final class ProtectedBackup {
    static final int MAGIC=0x44534231; // DSB1
    private static final int BLOCK=256*1024;
    private static SecretKeySpec key(char[] password,byte[] salt)throws GeneralSecurityException{
        PBEKeySpec spec=new PBEKeySpec(password,salt,600000,256);
        try{
            byte[] raw=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try{return new SecretKeySpec(raw,"AES");}finally{Arrays.fill(raw,(byte)0);}
        }finally{spec.clearPassword();}
    }
    private static Cipher record(int mode,SecretKeySpec key,byte[] header,int index,int length)throws GeneralSecurityException{
        byte[] iv=ByteBuffer.allocate(12).put(header,20,8).putInt(index).array();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode,key,new GCMParameterSpec(128,iv));
        c.updateAAD(header);
        c.updateAAD(ByteBuffer.allocate(4).putInt(length).array());
        return c;
    }
    static void protect(InputStream in,OutputStream output,char[] password)throws Exception{
        byte[] header=new byte[28];new SecureRandom().nextBytes(header);
        ByteBuffer.wrap(header).putInt(MAGIC);
        SecretKeySpec key=key(password,Arrays.copyOfRange(header,4,20));
        DataOutputStream out=new DataOutputStream(output);out.write(header);
        byte[] buffer=new byte[BLOCK];
        for(int i=0;;i++){
            int length=0,n;
            while(length<BLOCK&&(n=in.read(buffer,length,BLOCK-length))!=-1)length+=n;
            out.writeInt(length);
            out.write(record(Cipher.ENCRYPT_MODE,key,header,i,length).doFinal(buffer,0,length));
            if(length==0)break; // Authenticated end marker prevents silent truncation.
        }
        out.flush();
    }
    static void unlock(InputStream input,OutputStream out,char[] password,long max)throws Exception{
        DataInputStream in=new DataInputStream(input);
        byte[] header=new byte[28];in.readFully(header);
        if(ByteBuffer.wrap(header).getInt()!=MAGIC)throw new IOException("Unknown backup format");
        SecretKeySpec key=key(password,Arrays.copyOfRange(header,4,20));
        byte[] buffer=new byte[BLOCK+16];
        for(int i=0;;i++){
            int length=in.readInt();
            if(length<0||length>BLOCK||length>max||i>16384)throw new IOException("Invalid backup size");
            in.readFully(buffer,0,length+16);
            byte[] plain=record(Cipher.DECRYPT_MODE,key,header,i,length).doFinal(buffer,0,length+16);
            if(length==0){
                if(in.read()!=-1)throw new IOException("Unexpected trailing data");
                return;
            }
            out.write(plain);max-=length;
        }
    }
}
