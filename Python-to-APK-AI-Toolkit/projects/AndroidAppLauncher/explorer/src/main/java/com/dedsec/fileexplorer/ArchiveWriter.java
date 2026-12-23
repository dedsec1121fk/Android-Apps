package com.dedsec.fileexplorer;

import java.io.*;
import java.util.*;
import java.nio.channels.SeekableByteChannel;
import java.util.zip.*;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.*;
import org.apache.commons.compress.archivers.sevenz.*;
import org.tukaani.xz.LZMA2Options;

/** Streaming output. Only 7z needs a seekable document. */
final class ArchiveWriter extends OutputStream {
    private ZipOutputStream plain;
    private net.lingala.zip4j.io.outputstream.ZipOutputStream secure;
    private SevenZOutputFile seven;
    private final int level;

    ArchiveWriter(OutputStream stream,SeekableByteChannel channel,int level,char[] password)throws IOException{
        this.level=level;
        if(channel!=null){
            seven=new SevenZOutputFile(channel,password.length==0?null:password);
            if(level==0)seven.setContentCompression(SevenZMethod.COPY);
            else seven.setContentMethods(Collections.singletonList(new SevenZMethodConfiguration(
                SevenZMethod.LZMA2,new LZMA2Options(level==1?0:level==9?3:2))));
        }else if(password.length>0){
            secure=new net.lingala.zip4j.io.outputstream.ZipOutputStream(stream,password);
        }else{
            plain=new ZipOutputStream(stream);
            plain.setLevel(level);
        }
    }
    void begin(String name,boolean folder)throws IOException{
        if(seven!=null){
            SevenZArchiveEntry entry=new SevenZArchiveEntry();
            entry.setName(name);entry.setDirectory(folder);seven.putArchiveEntry(entry);
        }else if(secure!=null){
            ZipParameters p=new ZipParameters();
            p.setFileNameInZip(name+(folder?"/":""));
            p.setEncryptFiles(!folder);
            p.setEncryptionMethod(EncryptionMethod.AES);
            p.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
            p.setCompressionLevel(level==1?CompressionLevel.FASTEST:level==9?CompressionLevel.MAXIMUM:CompressionLevel.NORMAL);
            if(folder)p.setEntrySize(0);
            secure.putNextEntry(p);
        }else plain.putNextEntry(new ZipEntry(name+(folder?"/":"")));
    }
    void closeEntry()throws IOException{
        if(seven!=null)seven.closeArchiveEntry();
        else if(secure!=null)secure.closeEntry();
        else plain.closeEntry();
    }
    @Override public void write(int value)throws IOException{write(new byte[]{(byte)value},0,1);}
    @Override public void write(byte[] b,int off,int len)throws IOException{
        if(seven!=null)seven.write(b,off,len);
        else if(secure!=null)secure.write(b,off,len);
        else plain.write(b,off,len);
    }
    @Override public void close()throws IOException{
        if(seven!=null)seven.close();
        else if(secure!=null)secure.close();
        else plain.close();
    }
}
