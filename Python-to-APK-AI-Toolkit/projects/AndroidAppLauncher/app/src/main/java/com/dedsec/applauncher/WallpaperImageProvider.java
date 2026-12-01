package com.dedsec.applauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public final class WallpaperImageProvider extends ContentProvider {
    static File image(Context c){return new File(c.getCacheDir(),"dedsec-wallpaper-picker.png");}
    static Uri uri(Context c){return new Uri.Builder().scheme("content")
        .authority(c.getPackageName()+".wallpaperimage").appendPath("wallpaper.png").build();}
    private File checked(Uri u)throws FileNotFoundException{
        if(!uri(getContext()).equals(u)||!image(getContext()).isFile())throw new FileNotFoundException("Wallpaper image unavailable");
        return image(getContext());
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return uri(getContext()).equals(u)?"image/png":null;}
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException("Read-only wallpaper");
        return ParcelFileDescriptor.open(checked(u),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u,String[] projection,String selection,String[] args,String sort){
        try{
            File f=checked(u);
            String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor c=new MatrixCursor(columns);
            Object[] row=new Object[columns.length];
            for(int i=0;i<columns.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(columns[i]))row[i]="DedSec-wallpaper.png";
                else if(OpenableColumns.SIZE.equals(columns[i]))row[i]=f.length();
            }
            c.addRow(row);return c;
        }catch(FileNotFoundException e){return null;}
    }
    @Override public Uri insert(Uri u,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
}
