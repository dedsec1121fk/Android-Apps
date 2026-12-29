package com.dedsec.terminal;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.system.Os;
import android.system.OsConstants;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;

/** A URI grant refers only to the copy approved in the foreground, never a path supplied by another app. */
public final class SharedDocument extends ContentProvider {
    private static final long TTL=15*60*1000L;
    private static final long MAX=32L*1024*1024;
    private static final Map<Uri,Entry> active=new HashMap<>();
    private static final class Entry {
        final File copy;
        final String display,mime;
        final long until=SystemClock.elapsedRealtime()+TTL;
        Entry(File file,String name,String type){copy=file;display=name;mime=type;}
    }

    private static File folder(Context c){return new File(c.getCacheDir(),"terminal-share");}
    @Override public boolean onCreate(){
        File[] old=folder(getContext()).listFiles();
        if(old!=null)for(File f:old)if(f.getName().startsWith("copy-"))f.delete();
        return true;
    }
    private static synchronized void discard(Uri uri){
        Entry e=active.remove(uri);
        if(e!=null)e.copy.delete();
    }
    private static synchronized void issue(Uri uri,Entry entry){
        if(active.size()>=4)throw new IllegalStateException("Too many active file grants");
        active.put(uri,entry);
        new Handler(Looper.getMainLooper()).postDelayed(()->discard(uri),TTL);
    }
    private static synchronized Entry lookup(Uri uri){
        Entry e=active.get(uri);
        if(e!=null&&SystemClock.elapsedRealtime()>=e.until){discard(uri);return null;}
        return e;
    }
    private static void copy(File source,File dest)throws Exception{
        FileDescriptor fd=Os.open(source.toString(),OsConstants.O_RDONLY|OsConstants.O_CLOEXEC|
            OsConstants.O_NOFOLLOW|OsConstants.O_NONBLOCK,0);
        try{
            if(!OsConstants.S_ISREG(Os.fstat(fd).st_mode))throw new IllegalArgumentException();
            try(InputStream in=new FileInputStream(fd);OutputStream out=new FileOutputStream(dest)){
                long size=0;
                byte[] buf=new byte[32768];
                for(int n;(n=in.read(buf))!=-1;){
                    if((size+=n)>MAX)throw new IllegalArgumentException();
                    out.write(buf,0,n);
                }
            }
        }finally{if(fd.valid())Os.close(fd);}
    }
    static String open(TerminalActivity a,DeviceApi api,String command,List<String> args)throws Exception{
        boolean send=command.equals("termux-share");
        String type=null;
        if(args.isEmpty())throw new IllegalArgumentException();
        int last=args.size()-1;
        for(int i=0;i<last;i++){
            switch(args.get(i)){
                case "--send":send=true;break;
                case "--view":send=false;break;
                case "--chooser":case "--file":break;
                case "--content-type":case "-c":
                    if(++i>=last)throw new IllegalArgumentException();
                    type=args.get(i);
                    if(!type.matches("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+"))throw new IllegalArgumentException();
                    break;
                default:throw new IllegalArgumentException();
            }
        }
        File home=new File(a.getFilesDir(),"dedsec-os/workspace").getCanonicalFile();
        File file=new File(args.get(last));
        if(!file.isAbsolute()||java.nio.file.Files.isSymbolicLink(file.toPath()))throw new IllegalArgumentException();
        file=file.getCanonicalFile();
        if(!file.toString().startsWith(home+File.separator)||!file.isFile()||file.length()>MAX)
            throw new IllegalArgumentException();
        String name=file.getName();
        String relative=file.toString().substring(home.toString().length()+1);
        if(relative.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))throw new IllegalArgumentException();
        if(type==null){
            int dot=name.lastIndexOf('.');
            if(dot>=0)type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));
            if(type==null)type="application/octet-stream";
        }
        String authority=a.getPackageName()+".terminal-share";
        Uri uri=new Uri.Builder().scheme("content").authority(authority).appendPath(UUID.randomUUID().toString()).build();
        File directory=folder(a);
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException();
        File temp=File.createTempFile("copy-",".data",directory);
        boolean handedOff=false;
        try{
            copy(file,temp);
            String action=send?a.t("Share a read-only copy?","Κοινοποίηση αντιγράφου μόνο για ανάγνωση;"):
                a.t("Open a read-only copy?","Άνοιγμα αντιγράφου μόνο για ανάγνωση;");
            api.confirm(command,action+"\n\n~/"+relative+"\n"+type+" · "+temp.length()+" B");
            issue(uri,new Entry(temp,name,type));
            Intent intent=send?new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM,uri):
                new Intent(Intent.ACTION_VIEW).setDataAndType(uri,type);
            intent.setClipData(ClipData.newRawUri(name,uri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            api.foreground(()->{a.startActivity(Intent.createChooser(intent,name));return null;});
            handedOff=true;
            return "";
        }finally{
            if(!handedOff){discard(uri);temp.delete();}
        }
    }

    @Override public String getType(Uri uri){
        Entry e=lookup(uri);
        return e==null?null:e.mime;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        Entry e=lookup(uri);
        if(e==null||!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(e.copy,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] fields,String filter,String[] args,String order){
        Entry e=lookup(uri);
        if(e==null)throw new SecurityException();
        if(fields==null)fields=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor c=new MatrixCursor(fields);
        MatrixCursor.RowBuilder row=c.newRow();
        for(String field:fields){
            if(OpenableColumns.SIZE.equals(field))row.add(e.copy.length());
            else if(OpenableColumns.DISPLAY_NAME.equals(field))row.add(e.display);
            else row.add(null);
        }
        return c;
    }
    @Override public Uri insert(Uri uri,ContentValues value){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues value,String where,String[] args){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String where,String[] args){throw new UnsupportedOperationException();}
}
