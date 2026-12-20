package com.dedsec.fileexplorer;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.*;
import android.os.storage.*;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** Presents authorized shared-storage volumes through the same document interface as SAF locations. */
public final class SharedStorageProvider extends DocumentsProvider {
    static boolean allowed(Context c){
        if(Build.VERSION.SDK_INT>=30)return Environment.isExternalStorageManager();
        return c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)==android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    static Map<String,File> volumes(Context c){
        Map<String,File> result=new LinkedHashMap<>();
        result.put("primary",Environment.getExternalStorageDirectory());
        if(Build.VERSION.SDK_INT>=30)for(StorageVolume v:c.getSystemService(StorageManager.class).getStorageVolumes()){
            if(!v.isPrimary()&&v.getUuid()!=null&&v.getDirectory()!=null)result.put(v.getUuid(),v.getDirectory());
        }
        if(Build.VERSION.SDK_INT<30)for(File appDir:c.getExternalFilesDirs(null)){
            if(appDir==null)continue;
            StorageVolume volume=c.getSystemService(StorageManager.class).getStorageVolume(appDir);
            if(volume==null||volume.isPrimary()||volume.getUuid()==null)continue;
            File android=appDir;
            while(android!=null&&!"Android".equals(android.getName()))android=android.getParentFile();
            if(android!=null&&android.getParentFile()!=null)result.put(volume.getUuid(),android.getParentFile());
        }
        return result;
    }
    public boolean onCreate(){return true;}
    private File resolve(String id)throws FileNotFoundException{return resolve(getContext(),id);}
    static int visibleCount(Context context,String id,boolean hidden,java.util.function.BooleanSupplier cancelled){
        try(DirectoryStream<Path> stream=Files.newDirectoryStream(resolve(context,id).toPath())){
            int count=0;
            boolean androidFolder="Android".equalsIgnoreCase(id.substring(id.indexOf(':')+1));
            for(Path path:stream){
                if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())return -1;
                String name=path.getFileName().toString();
                if(!hidden&&name.startsWith("."))continue;
                if(androidFolder&&("data".equalsIgnoreCase(name)||"obb".equalsIgnoreCase(name)))continue;
                if(!Files.isSymbolicLink(path))count++;
            }
            return count;
        }catch(IOException|RuntimeException unavailable){return -1;}
    }
    private static File resolve(Context context,String id)throws FileNotFoundException{
        if(!allowed(context))throw new FileNotFoundException("Storage access required");
        return checkedPath(volumes(context),id);
    }
    private static File checkedPath(Map<String,File> roots,String id)throws FileNotFoundException{
        int sep=id.indexOf(':');if(sep<0)throw new FileNotFoundException(id);
        File root=roots.get(id.substring(0,sep));if(root==null)throw new FileNotFoundException(id);
        String relative=id.substring(sep+1);
        if(!relative.isEmpty())for(String part:relative.split("/",-1))nameCheck(part);
        try{
            root=root.getCanonicalFile();File f=relative.isEmpty()?root:new File(root,relative);
            if(!f.equals(f.getCanonicalFile())||!(f.equals(root)||f.toPath().startsWith(root.toPath())))throw new FileNotFoundException(id);
            if(relative.matches("(?i)Android/(data|obb)(/.*)?"))throw new FileNotFoundException(id);
            return f;
        }catch(IOException e){throw new FileNotFoundException(id);}
    }
    private static String child(String parent,String name){return parent+(parent.endsWith(":")?"":"/")+name;}
    private static void nameCheck(String name)throws FileNotFoundException{
        if(name==null||name.isEmpty()||name.equals(".")||name.equals("..")||name.contains("/")||name.indexOf(0)>=0)throw new FileNotFoundException("Invalid filename");
    }
    private static String mime(File f){
        if(f.isDirectory())return Document.MIME_TYPE_DIR;String name=f.getName();int dot=name.lastIndexOf('.');
        String type=dot<0?null:MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));return type==null?"application/octet-stream":type;
    }
    private static MatrixCursor cursor(String[] projection,String... defaults){return new MatrixCursor(projection==null?defaults:projection);}
    @Override public Cursor queryRoots(String[] projection){
        MatrixCursor c=cursor(projection,Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_FLAGS);
        // The system picker already exposes these volumes through its own provider.
        return c;
    }
    private MatrixCursor documents(String[] p){return cursor(p,Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED);}
    private static void add(MatrixCursor c,String id,File f){
        int flags=0;boolean dir=f.isDirectory();
        if(f.canWrite()){
            if(dir)flags|=Document.FLAG_DIR_SUPPORTS_CREATE;else flags|=Document.FLAG_SUPPORTS_WRITE;
            if(!id.endsWith(":"))flags|=Document.FLAG_SUPPORTS_DELETE|Document.FLAG_SUPPORTS_MOVE|Document.FLAG_SUPPORTS_RENAME;
        }
        if(mime(f).startsWith("image/"))flags|=Document.FLAG_SUPPORTS_THUMBNAIL;
        MatrixCursor.RowBuilder row=c.newRow();
        for(String col:c.getColumnNames()){
            Object value=null;
            switch(col){case Document.COLUMN_DOCUMENT_ID:value=id;break;case Document.COLUMN_DISPLAY_NAME:value=f.getName();break;
            case Document.COLUMN_MIME_TYPE:value=mime(f);break;case Document.COLUMN_FLAGS:value=flags;break;
            case Document.COLUMN_SIZE:value=dir?null:f.length();break;case Document.COLUMN_LAST_MODIFIED:value=f.lastModified();break;}
            row.add(value);
        }
    }
    @Override public Cursor queryDocument(String id,String[] p)throws FileNotFoundException{
        File f=resolve(id);if(!f.exists())throw new FileNotFoundException(id);MatrixCursor c=documents(p);add(c,id,f);return c;
    }
    @Override public Cursor queryChildDocuments(String id,String[] p,String sort)throws FileNotFoundException{
        if(!allowed(getContext()))throw new FileNotFoundException("Storage access required");
        Map<String,File> roots=volumes(getContext());
        File f=checkedPath(roots,id);MatrixCursor c=documents(p);File[] children=f.listFiles();
        if(children==null){if(!f.exists())throw new FileNotFoundException(id);return c;}
        for(File entry:children){String key=child(id,entry.getName());try{add(c,key,checkedPath(roots,key));}catch(FileNotFoundException ignored){}}
        return c;
    }
    @Override public boolean isChildDocument(String parent,String candidate){
        try{Path a=resolve(parent).toPath(),b=resolve(candidate).toPath();return !a.equals(b)&&b.startsWith(a);}catch(IOException e){return false;}
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        File f=resolve(id);if(!f.isFile())throw new FileNotFoundException(id);
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(mode));
    }
    @Override public AssetFileDescriptor openDocumentThumbnail(String id,android.graphics.Point size,CancellationSignal signal)throws FileNotFoundException{
        return new AssetFileDescriptor(openDocument(id,"r",signal),0,AssetFileDescriptor.UNKNOWN_LENGTH);
    }
    @Override public String createDocument(String parent,String type,String name)throws FileNotFoundException{
        nameCheck(name);int dot=name.lastIndexOf('.');String base=dot>0?name.substring(0,dot):name,ext=dot>0?name.substring(dot):"";
        for(int i=0;i<10000;i++){String key=child(parent,i==0?name:base+" ("+i+")"+ext);File f=resolve(key);
            try{if(Document.MIME_TYPE_DIR.equals(type)?f.mkdir():f.createNewFile())return key;if(!f.exists())throw new IOException();}
            catch(IOException e){throw new FileNotFoundException(key);}
        }throw new FileNotFoundException(name);
    }
    private String relocate(String from,String to)throws FileNotFoundException{
        if(from.endsWith(":")||from.endsWith(":Android")||isChildDocument(from,to))throw new FileNotFoundException(to);
        try{Files.move(resolve(from).toPath(),resolve(to).toPath());return to;}catch(IOException e){throw new FileNotFoundException(e.toString());}
    }
    @Override public String renameDocument(String id,String name)throws FileNotFoundException{
        nameCheck(name);return relocate(id,id.substring(0,Math.max(id.lastIndexOf(':'),id.lastIndexOf('/'))+1)+name);
    }
    @Override public String moveDocument(String id,String parent,String dest)throws FileNotFoundException{
        if(!resolve(parent).equals(resolve(id).getParentFile()))throw new FileNotFoundException(id);return relocate(id,child(dest,resolve(id).getName()));
    }
    @Override public void deleteDocument(String id)throws FileNotFoundException{
        if(id.endsWith(":")||id.endsWith(":Android"))throw new FileNotFoundException(id);
        try{Files.walkFileTree(resolve(id).toPath(),new SimpleFileVisitor<Path>(){
            @Override public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes attrs)throws IOException{
                if(p.endsWith("Android/data")||p.endsWith("Android/obb"))throw new IOException("Protected directory");return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult visitFile(Path p,BasicFileAttributes attrs)throws IOException{Files.delete(p);return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult postVisitDirectory(Path p,IOException error)throws IOException{if(error!=null)throw error;Files.delete(p);return FileVisitResult.CONTINUE;}
        });}catch(IOException e){throw new FileNotFoundException(e.toString());}
    }
}
