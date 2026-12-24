package com.dedsec.fileexplorer;

import android.content.ContentResolver;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class ExplorerArchives {
    private static final long MAX_OUTPUT=2L*1024*1024*1024;
    private static final int MAX_ENTRIES=20000;
    private static Uri create(ContentResolver resolver,Uri parent,String mime,String name) throws IOException {
        Uri created=DocumentsContract.createDocument(resolver,parent,mime,name);
        if(created==null)throw new IOException(name);
        return created;
    }
    private static void rollback(ContentResolver resolver,Uri item,Exception failure){
        try{DocumentsContract.deleteDocument(resolver,item);}catch(Exception cleanup){failure.addSuppressed(cleanup);}
    }
    private static long copy(InputStream in,OutputStream out,long remaining) throws IOException {
        byte[] buffer=new byte[65536];long bytes=0;int n;
        while((n=in.read(buffer))!=-1){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            bytes+=n;if(bytes>remaining)throw new IOException("Archive exceeds the extraction limit");
            out.write(buffer,0,n);
        }
        return bytes;
    }
    static void compress(ContentResolver resolver,Uri source,Uri parent,String name) throws Exception {
        Uri zip=create(resolver,parent,"application/zip",name+".zip");
        try(InputStream in=resolver.openInputStream(source);ZipOutputStream out=new ZipOutputStream(resolver.openOutputStream(zip))){
            if(in==null)throw new FileNotFoundException(name);
            out.putNextEntry(new ZipEntry(name.replace('/','_').replace('\\','_')));
            copy(in,out,Long.MAX_VALUE);out.closeEntry();
        }catch(Exception e){rollback(resolver,zip,e);throw e;}
    }
    static void compressBatch(ContentResolver resolver,Uri tree,Uri parent,String name,List<Uri> sources,List<String> names,List<String> types,int level,char[] password)throws Exception{
        if(sources.isEmpty()||sources.size()!=names.size()||sources.size()!=types.size())throw new IOException("Invalid selection");
        boolean seven=name.endsWith(".7z");
        Uri archive=create(resolver,parent,seven?"application/x-7z-compressed":"application/zip",name);
        try(OutputStream raw=seven?openSeekable(resolver,archive):resolver.openOutputStream(archive);
            ArchiveWriter zip=new ArchiveWriter(Objects.requireNonNull(raw),seven?((FileOutputStream)raw).getChannel():null,level,password)){
            int[] count={0};long[] bytes={0};Set<String> paths=new HashSet<>();
            for(int i=0;i<sources.size();i++){
                String entry=names.get(i);
                if(entry==null||entry.isEmpty()||entry.equals(".")||entry.equals("..")||entry.indexOf('/')>=0||entry.indexOf('\\')>=0)throw new IOException("Unsafe filename");
                zipTree(resolver,tree,archive,sources.get(i),entry,types.get(i),zip,paths,new HashSet<>(),count,bytes,0);
            }
        }catch(Exception e){rollback(resolver,archive,e);throw e;}
    }
    private static FileOutputStream openSeekable(ContentResolver resolver,Uri archive)throws IOException{
        android.os.ParcelFileDescriptor fd=resolver.openFileDescriptor(archive,"rwt");
        if(fd==null)throw new IOException("Seekable destination required for 7z");
        return new android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd);
    }
    private static void zipTree(ContentResolver resolver,Uri tree,Uri archive,Uri source,String path,String type,ArchiveWriter zip,Set<String> paths,Set<String> ancestors,int[] count,long[] bytes,int depth)throws Exception{
        if(depth>64||++count[0]>MAX_ENTRIES||!paths.add(path))throw new IOException("Duplicate or too many archive entries");
        String id=DocumentsContract.getDocumentId(source);
        if(id.equals(DocumentsContract.getDocumentId(archive)))return;
        if(!ancestors.add(id))throw new IOException("Circular folder");
        boolean directory=Document.MIME_TYPE_DIR.equals(type);
        zip.begin(path,directory);
        if(!directory){
            try(InputStream in=resolver.openInputStream(source)){if(in==null)throw new FileNotFoundException(path);bytes[0]+=copy(in,zip,MAX_OUTPUT-bytes[0]);}
        }
        zip.closeEntry();
        if(directory){
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
            try(android.database.Cursor c=resolver.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
                if(c==null)throw new IOException("Folder unavailable");
                while(c.moveToNext()){
                    String child=c.getString(1);
                    if(child==null||child.isEmpty()||child.equals(".")||child.equals("..")||child.indexOf('/')>=0||child.indexOf('\\')>=0)throw new IOException("Unsafe filename");
                    zipTree(resolver,tree,archive,DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)),path+"/"+child,c.getString(2),zip,paths,ancestors,count,bytes,depth+1);
                }
            }
        }
        ancestors.remove(id);
    }
    static boolean supported(String name){return name.toLowerCase(Locale.ROOT).matches(".*\\.(zip|cbz|jar|7z|gz|xz|tgz|txz|tar|bz2|tbz|tbz2)$");}
    static void extractOther(ContentResolver resolver,Uri source,Uri parent,String name,boolean test)throws Exception{
        String lower=name.toLowerCase(Locale.ROOT);
        boolean tar=lower.endsWith(".tar")||lower.endsWith(".tar.gz")||lower.endsWith(".tar.xz")||lower.endsWith(".tgz")||lower.endsWith(".txz")||lower.endsWith(".tar.bz2")||lower.endsWith(".tbz")||lower.endsWith(".tbz2");
        Uri root=test?null:create(resolver,parent,Document.MIME_TYPE_DIR,name+" (extracted)");
        try(InputStream raw=resolver.openInputStream(source);InputStream decoded=lower.endsWith("gz")?new GZIPInputStream(raw):
                lower.endsWith("xz")?new org.tukaani.xz.XZInputStream(raw,65536):
                lower.endsWith("bz2")||lower.endsWith(".tbz")?new org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(raw,true):raw){
            if(!tar){
                if(test){copy(decoded,ZipExtraction.DISCARD,MAX_OUTPUT);return;}
                String file=name.substring(0,name.lastIndexOf('.'));if(file.isEmpty())file="output";
                Uri target=create(resolver,root,"application/octet-stream",file);
                try(OutputStream out=resolver.openOutputStream(target)){copy(decoded,out,MAX_OUTPUT);}
                return;
            }
            try(org.apache.commons.compress.archivers.tar.TarArchiveInputStream in=new org.apache.commons.compress.archivers.tar.TarArchiveInputStream(decoded)){
                ZipExtraction output=new ZipExtraction(resolver,root,null);int count=0;
                org.apache.commons.compress.archivers.tar.TarArchiveEntry e;
                while((e=in.getNextTarEntry())!=null){
                    if(++count>MAX_ENTRIES||!(e.isDirectory()||e.isFile())||e.isSymbolicLink()||e.isLink()||e.isSparse())throw new IOException("Unsupported TAR entry");
                    String path=e.getName();while(path.startsWith("./"))path=path.substring(2);
                    if(e.isDirectory()&&path.endsWith("/"))path=path.substring(0,path.length()-1);
                    if(e.isDirectory()&&(path.isEmpty()||path.equals(".")))continue;
                    if(!e.isCheckSumOK()||e.getSize()<0||e.getSize()>MAX_OUTPUT-output.bytes)throw new IOException("Invalid TAR header");
                    long actual=output.entry(path,e.isDirectory(),in);
                    if(actual!=e.getSize())throw new IOException("Truncated TAR entry");
                }
                if(count==0)throw new IOException("Empty TAR archive");
                if(test)copy(decoded,ZipExtraction.DISCARD,MAX_OUTPUT-output.bytes);
            }
        }catch(Exception e){if(root!=null)rollback(resolver,root,e);throw e;}
    }
    static void extract(ContentResolver resolver, Uri source, Uri sourceParent, Uri destination, String name) throws Exception {
        process(resolver,source,sourceParent,destination,name,new char[0],null,false);
    }
    static ExplorerZipIndex listSeven(ContentResolver resolver,Uri source,java.util.concurrent.atomic.AtomicBoolean cancelled)throws IOException{
        android.os.ParcelFileDescriptor fd=resolver.openFileDescriptor(source,"r");
        if(fd==null)throw new FileNotFoundException();
        ExplorerZipIndex result=new ExplorerZipIndex();
        try(android.os.ParcelFileDescriptor.AutoCloseInputStream input=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd);
            org.apache.commons.compress.archivers.sevenz.SevenZFile seven=org.apache.commons.compress.archivers.sevenz.SevenZFile.builder()
                .setSeekableByteChannel(input.getChannel()).setMaxMemoryLimitKiB(65536).get()){
            for(org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry entry:seven.getEntries()){
                if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(result.names.size()>=ExplorerZipIndex.MAX_ENTRIES){result.limited=true;break;}
                String label=entry.getName();
                if(entry.isAntiItem()||label==null||label.isEmpty())throw new IOException("Unsupported 7z entry");
                if(entry.isDirectory()&&!label.endsWith("/"))label+="/";
                if(label.length()>400)label=label.substring(0,397)+"…";
                result.names.add(label.replaceAll("[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]","?"));
            }
        }
        return result;
    }
    static void process(ContentResolver resolver,Uri source,Uri sourceParent,Uri destination,String name,char[] password,String selected,boolean test)throws Exception{
        String lower=name.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".7z")){
            android.os.ParcelFileDescriptor fd=resolver.openFileDescriptor(source,"r");
            if(fd==null)throw new FileNotFoundException(name);
            try(android.os.ParcelFileDescriptor.AutoCloseInputStream input=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd);
                org.apache.commons.compress.archivers.sevenz.SevenZFile seven=org.apache.commons.compress.archivers.sevenz.SevenZFile.builder()
                    .setSeekableByteChannel(input.getChannel()).setPassword(password.length==0?(char[])null:password).setMaxMemoryLimitKiB(65536).get()){
                Uri root=test?null:create(resolver,destination,Document.MIME_TYPE_DIR,name+" (extracted)");
                ZipExtraction out=new ZipExtraction(resolver,root,selected);
                try{
                    org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry entry;
                    InputStream data=new InputStream(){
                        public int read()throws IOException{return seven.read();}
                        public int read(byte[] b,int off,int len)throws IOException{return seven.read(b,off,len);}
                    };
                    while((entry=seven.getNextEntry())!=null){
                        if(entry.isAntiItem()||entry.getName()==null||entry.getSize()>MAX_OUTPUT)throw new IOException("Unsupported 7z entry");
                        out.entry(entry.getName(),entry.isDirectory(),data);
                    }
                    if(out.count==0||!out.matched)throw new IOException("Missing 7z entry");
                }catch(Exception e){if(root!=null)rollback(resolver,root,e);throw e;}
            }
            return;
        }
        if(!lower.endsWith(".zip")&&!lower.endsWith(".jar")&&!lower.endsWith(".cbz")){
            extractOther(resolver,source,destination,name,test);
            return;
        }
        List<Uri> parts=lower.endsWith(".zip")?splitParts(resolver,sourceParent,name):Collections.emptyList();
        Uri root=test?null:create(resolver,destination,Document.MIME_TYPE_DIR,name+" (extracted)");
        ZipExtraction output=new ZipExtraction(resolver,root,selected);
        try{
            if(parts.isEmpty()){
                try(InputStream raw=resolver.openInputStream(source)){
                    if(raw==null)throw new FileNotFoundException(name);
                    if(password.length>0){
                        try(net.lingala.zip4j.io.inputstream.ZipInputStream encrypted=new net.lingala.zip4j.io.inputstream.ZipInputStream(new BufferedInputStream(raw),password)){
                            net.lingala.zip4j.model.LocalFileHeader entry;
                            while((entry=encrypted.getNextEntry())!=null)output.entry(entry.getFileName(),entry.isDirectory(),encrypted);
                        }
                    }else try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw))){
                        ZipEntry entry;
                        while((entry=zip.getNextEntry())!=null){
                            output.entry(entry.getName(),entry.isDirectory(),zip);
                            zip.closeEntry();
                        }
                    }
                }
            }else{
                extractSplit(resolver,parts,source,output);
            }
            if(selected!=null&&!output.matched)throw new IOException("Selected path no longer exists");
            if(output.count==0)throw new IOException("Empty or unreadable ZIP");
        }catch(Exception e){if(root!=null)rollback(resolver,root,e);throw e;}
    }

    private static List<Uri> splitParts(ContentResolver resolver,Uri parent,String name)throws IOException{
        if(parent==null)return Collections.emptyList();
        String parentId=DocumentsContract.getDocumentId(parent);
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(parent,parentId);
        String base=name.substring(0,name.length()-4);
        java.util.regex.Pattern pattern=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(base)+"[.]z([0-9]{2})",java.util.regex.Pattern.CASE_INSENSITIVE);
        TreeMap<Integer,Uri> found=new TreeMap<>();
        try(android.database.Cursor cursor=resolver.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
            if(cursor==null)return Collections.emptyList();
            while(cursor.moveToNext()){
                String sibling=cursor.getString(1);
                if(sibling==null||Document.MIME_TYPE_DIR.equals(cursor.getString(2)))continue;
                java.util.regex.Matcher match=pattern.matcher(sibling);
                if(!match.matches())continue;
                int number=Integer.parseInt(match.group(1));
                Uri segment=DocumentsContract.buildDocumentUriUsingTree(parent,cursor.getString(0));
                if(number==0||found.put(number,segment)!=null)throw new IOException("Duplicate or invalid split ZIP segment: "+sibling);
            }
        }
        ArrayList<Uri> parts=new ArrayList<>(found.size());
        for(Map.Entry<Integer,Uri> part:found.entrySet()){
            int expected=parts.size()+1;
            if(part.getKey()!=expected)throw new IOException(String.format(Locale.ROOT,"Missing split ZIP segment: %s.z%02d",base,expected));
            parts.add(part.getValue());
        }
        return parts;
    }

    private static void extractSplit(ContentResolver resolver,List<Uri> parts,Uri last,ZipExtraction output)throws IOException{
        ArrayList<Uri> ordered=new ArrayList<>(parts);
        ordered.add(last);
        ArrayList<android.os.ParcelFileDescriptor.AutoCloseInputStream> streams=new ArrayList<>();
        java.nio.channels.SeekableByteChannel[] channels=new java.nio.channels.SeekableByteChannel[ordered.size()];
        try{
            for(int index=0;index<ordered.size();index++){
                android.os.ParcelFileDescriptor descriptor=resolver.openFileDescriptor(ordered.get(index),"r");
                if(descriptor==null)throw new FileNotFoundException("Split ZIP segment unavailable");
                android.os.ParcelFileDescriptor.AutoCloseInputStream stream=new android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor);
                streams.add(stream);
                channels[index]=stream.getChannel();
            }
            try(java.nio.channels.SeekableByteChannel channel=org.apache.commons.compress.archivers.zip.ZipSplitReadOnlySeekableByteChannel.forOrderedSeekableByteChannels(channels);
                org.apache.commons.compress.archivers.zip.ZipFile zip=org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(channel).get()){
                Enumeration<org.apache.commons.compress.archivers.zip.ZipArchiveEntry> entries=zip.getEntries();
                while(entries.hasMoreElements()){
                    org.apache.commons.compress.archivers.zip.ZipArchiveEntry entry=entries.nextElement();
                    if(entry.isUnixSymlink()||!zip.canReadEntryData(entry))throw new IOException("Unsupported split ZIP entry: "+entry.getName());
                    try(CheckedInputStream in=new CheckedInputStream(zip.getInputStream(entry),new CRC32())){
                        long written=output.entry(entry.getName(),entry.isDirectory(),in);
                        if(written!=entry.getSize()||in.getChecksum().getValue()!=entry.getCrc())throw new IOException("Damaged split ZIP entry: "+entry.getName());
                    }
                }
            }
        }finally{
            for(InputStream stream:streams)try{stream.close();}catch(IOException ignored){}
        }
    }

    private static final class ZipExtraction {
        private final ContentResolver resolver;
        private final Uri root;
        private final Map<String,Uri> directories=new HashMap<>();
        private final Set<String> seen=new HashSet<>();
        private int count;
        private long bytes;

        private final String selected;
        private boolean matched;
        private static final OutputStream DISCARD=new OutputStream(){
            @Override public void write(int b){}
            @Override public void write(byte[] b,int off,int len){}
        };
        ZipExtraction(ContentResolver resolver,Uri root,String selected){this.resolver=resolver;this.root=root;this.selected=selected;}

        long entry(String path,boolean directory,InputStream data)throws IOException{
            if(++count>MAX_ENTRIES)throw new IOException("Too many archive entries");
            if(directory&&path.endsWith("/"))path=path.substring(0,path.length()-1);
            String[] parts=path.split("/",-1);
            if(parts.length>64||path.indexOf('\\')>=0||!seen.add(path))throw new IOException("Invalid archive path");
            String key="";
            for(String part:parts)if(part.isEmpty()||part.equals(".")||part.equals("..")||part.indexOf(0)>=0)throw new IOException("Invalid archive path");
            boolean include=selected==null||selected.equals(path+(directory?"/":""))||(selected.endsWith("/")&&path.startsWith(selected));
            matched|=include;
            if(directory&&data.read()!=-1)throw new IOException("Unexpected folder contents");
            if(root==null||!include){
                long n=directory?0:copy(data,DISCARD,MAX_OUTPUT-bytes);
                bytes+=n;
                return n;
            }
            Uri parent=root;
            for(int index=0;index<parts.length;index++){
                String part=parts[index];
                if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("Invalid archive path");
                key+="/"+part;
                if(index==parts.length-1&&!directory){
                    int dot=part.lastIndexOf('.');
                    String extension=dot<0?"":part.substring(dot+1).toLowerCase(Locale.ROOT);
                    String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                    Uri file=create(resolver,parent,type==null?"application/octet-stream":type,part);
                    try(OutputStream out=resolver.openOutputStream(file)){
                        if(out==null)throw new IOException("Cannot write: "+part);
                        long written=copy(data,out,MAX_OUTPUT-bytes);
                        bytes+=written;
                        return written;
                    }
                }
                Uri child=directories.get(key);
                if(child==null){child=create(resolver,parent,Document.MIME_TYPE_DIR,part);directories.put(key,child);}
                parent=child;
            }
            return 0;
        }
    }

    private ExplorerArchives(){}
}
