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
    static void compressBatch(ContentResolver resolver,Uri tree,Uri parent,String name,List<Uri> sources,List<String> names,List<String> types)throws Exception{
        if(sources.isEmpty()||sources.size()!=names.size()||sources.size()!=types.size())throw new IOException("Invalid selection");
        Uri archive=create(resolver,parent,"application/zip",name);
        try(OutputStream raw=resolver.openOutputStream(archive);ZipOutputStream zip=new ZipOutputStream(raw)){
            int[] count={0};long[] bytes={0};Set<String> paths=new HashSet<>();
            for(int i=0;i<sources.size();i++){
                String entry=names.get(i);
                if(entry==null||entry.isEmpty()||entry.equals(".")||entry.equals("..")||entry.indexOf('/')>=0||entry.indexOf('\\')>=0)throw new IOException("Unsafe filename");
                zipTree(resolver,tree,archive,sources.get(i),entry,types.get(i),zip,paths,new HashSet<>(),count,bytes,0);
            }
        }catch(Exception e){rollback(resolver,archive,e);throw e;}
    }
    private static void zipTree(ContentResolver resolver,Uri tree,Uri archive,Uri source,String path,String type,ZipOutputStream zip,Set<String> paths,Set<String> ancestors,int[] count,long[] bytes,int depth)throws Exception{
        if(depth>64||++count[0]>MAX_ENTRIES||!paths.add(path))throw new IOException("Duplicate or too many archive entries");
        String id=DocumentsContract.getDocumentId(source);
        if(id.equals(DocumentsContract.getDocumentId(archive)))return;
        if(!ancestors.add(id))throw new IOException("Circular folder");
        boolean directory=Document.MIME_TYPE_DIR.equals(type);
        zip.putNextEntry(new ZipEntry(path+(directory?"/":"")));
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
    static boolean supported(String name){return name.toLowerCase(Locale.ROOT).matches(".*\\.(zip|gz|xz|tgz|txz|tar)$");}
    static void extractOther(ContentResolver resolver,Uri source,Uri parent,String name)throws Exception{
        String lower=name.toLowerCase(Locale.ROOT);
        boolean tar=lower.endsWith(".tar")||lower.endsWith(".tar.gz")||lower.endsWith(".tar.xz")||lower.endsWith(".tgz")||lower.endsWith(".txz");
        Uri root=create(resolver,parent,Document.MIME_TYPE_DIR,name+" (extracted)");
        try(InputStream raw=resolver.openInputStream(source);InputStream decoded=lower.endsWith("gz")?new GZIPInputStream(raw):
                lower.endsWith("xz")?new org.tukaani.xz.XZInputStream(raw,65536):raw){
            if(!tar){
                String file=name.substring(0,name.lastIndexOf('.'));if(file.isEmpty())file="output";
                Uri target=create(resolver,root,"application/octet-stream",file);
                try(OutputStream out=resolver.openOutputStream(target)){copy(decoded,out,MAX_OUTPUT);}
                return;
            }
            try(org.apache.commons.compress.archivers.tar.TarArchiveInputStream in=new org.apache.commons.compress.archivers.tar.TarArchiveInputStream(decoded)){
                Map<String,Uri> dirs=new HashMap<>();dirs.put("",root);Set<String> seen=new HashSet<>();long bytes=0;int count=0;
                org.apache.commons.compress.archivers.tar.TarArchiveEntry e;
                while((e=in.getNextTarEntry())!=null){
                    if(++count>MAX_ENTRIES||!(e.isDirectory()||e.isFile())||e.isSymbolicLink()||e.isLink()||e.isSparse())throw new IOException("Unsupported TAR entry");
                    String path=e.getName();while(path.startsWith("./"))path=path.substring(2);
                    if(e.isDirectory()&&path.endsWith("/"))path=path.substring(0,path.length()-1);
                    if(e.isDirectory()&&(path.isEmpty()||path.equals(".")))continue;
                    String[] parts=path.split("/",-1);
                    if(parts.length>64||!seen.add(path))throw new IOException("Invalid TAR path");
                    String key="";Uri dir=root;
                    for(int i=0;i<parts.length;i++){
                        String part=parts[i];if(part.isEmpty()||part.equals("..")||part.equals(".")||part.indexOf('\\')>=0)throw new IOException("Invalid TAR path");
                        key+="/"+part;
                        if(i==parts.length-1&&!e.isDirectory()){
                            Uri target=create(resolver,dir,"application/octet-stream",part);
                            try(OutputStream out=resolver.openOutputStream(target)){bytes+=copy(in,out,MAX_OUTPUT-bytes);}
                        }else{Uri next=dirs.get(key);if(next==null){next=create(resolver,dir,Document.MIME_TYPE_DIR,part);dirs.put(key,next);}dir=next;}
                    }
                }
                if(count==0)throw new IOException("Empty TAR archive");
            }
        }catch(Exception e){rollback(resolver,root,e);throw e;}
    }
    static void extract(ContentResolver resolver,Uri source,Uri parent,String name) throws Exception {
        if(!name.toLowerCase(Locale.ROOT).endsWith(".zip")){extractOther(resolver,source,parent,name);return;}
        Uri root=create(resolver,parent,Document.MIME_TYPE_DIR,name+" (extracted)");
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(resolver.openInputStream(source)))){
            Map<String,Uri> directories=new HashMap<>();directories.put("",root);
            Set<String> seen=new HashSet<>();long bytes=0;int count=0;ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                if(++count>MAX_ENTRIES)throw new IOException("Too many archive entries");
                String path=entry.getName();
                if(path.endsWith("/")&&entry.isDirectory())path=path.substring(0,path.length()-1);
                String[] parts=path.split("/",-1);
                if(parts.length>64||path.indexOf('\\')>=0||!seen.add(path))throw new IOException("Invalid archive path");
                String key="";Uri dir=root;
                for(int i=0;i<parts.length;i++){
                    String part=parts[i];
                    if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("Invalid archive path");
                    key=key+"/"+part;
                    if(i==parts.length-1&&!entry.isDirectory()){
                        String extension=part.contains(".")?part.substring(part.lastIndexOf('.')+1).toLowerCase(Locale.ROOT):"";
                        String type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                        Uri output=create(resolver,dir,type==null?"application/octet-stream":type,part);
                        try(OutputStream out=resolver.openOutputStream(output)){bytes+=copy(zip,out,MAX_OUTPUT-bytes);}
                    }else{
                        Uri child=directories.get(key);
                        if(child==null){child=create(resolver,dir,Document.MIME_TYPE_DIR,part);directories.put(key,child);}
                        dir=child;
                    }
                }
                zip.closeEntry();
            }
            if(count==0)throw new IOException("Empty or unreadable ZIP");
        }catch(Exception e){rollback(resolver,root,e);throw e;}
    }
    private ExplorerArchives(){}
}
