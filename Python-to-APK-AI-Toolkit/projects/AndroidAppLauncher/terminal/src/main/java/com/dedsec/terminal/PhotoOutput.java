package com.dedsec.terminal;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.UUID;

/** One transient output grant to the camera chosen through Android's capture UI. */
public final class PhotoOutput extends ContentProvider {
    private static File file;
    private static Uri key;
    static synchronized Uri issue(Context context,File destination){
        String authority=context.getPackageName()+".photo-output";
        if(context.getPackageManager().resolveContentProvider(authority,0)==null)throw new UnsupportedOperationException();
        if(key!=null)throw new IllegalStateException();
        file=destination;
        key=new Uri.Builder().scheme("content").authority(authority).appendPath(UUID.randomUUID().toString()).build();
        return key;
    }
    static synchronized void clear(Uri uri){
        if(uri.equals(key)){key=null;file=null;}
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){return "image/jpeg";}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        synchronized(PhotoOutput.class){
            if(!uri.equals(key)||file==null)throw new FileNotFoundException();
            int flags=ParcelFileDescriptor.parseMode(mode);
            return ParcelFileDescriptor.open(file,flags);
        }
    }
    @Override public Cursor query(Uri uri,String[] fields,String where,String[] args,String order){
        synchronized(PhotoOutput.class){
            if(!uri.equals(key)||file==null)throw new SecurityException();
            if(fields==null)fields=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
            MatrixCursor c=new MatrixCursor(fields);
            MatrixCursor.RowBuilder row=c.newRow();
            for(String field:fields){
                if(OpenableColumns.SIZE.equals(field))row.add(file.length());
                else if(OpenableColumns.DISPLAY_NAME.equals(field))row.add("photo.jpg");
                else row.add(null);
            }
            return c;
        }
    }
    @Override public Uri insert(Uri uri,ContentValues value){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues value,String where,String[] args){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String where,String[] args){throw new UnsupportedOperationException();}
}
