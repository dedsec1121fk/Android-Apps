package com.dedsec.applauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * Private read-only URI gateway for explicit Android package installer intents.
 * No exported provider and no arbitrary file-path access. Callers receive only
 * a temporary one-file read grant from Intent.FLAG_GRANT_READ_URI_PERMISSION.
 */
public final class OfflineApkProvider extends ContentProvider {
    private static final String AUTHORITY="com.dedsec.applauncher.offline";
    static Uri uriFor(String filename) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath("apk").appendPath(filename).build();
    }
    static Uri uriForUpdate(String filename) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
            .appendPath("updates").appendPath(filename).build();
    }
    private File checked(Uri uri) throws FileNotFoundException {
        if(uri==null || !AUTHORITY.equals(uri.getAuthority())
            || uri.getPathSegments().size()!=2
            || (!"apk".equals(uri.getPathSegments().get(0))
                && !"updates".equals(uri.getPathSegments().get(0))))
            throw new FileNotFoundException("Invalid APK URI");
        String filename=uri.getPathSegments().get(1);
        String area=uri.getPathSegments().get(0);
        if("updates".equals(area)){
            if(!LauncherUpdateManager.ready(getContext())
                || !filename.equals(LauncherUpdateManager.prefs(getContext())
                        .getString("ready_file","")))
                throw new FileNotFoundException("No verified launcher update");
            File verified=LauncherUpdateManager.file(getContext(),filename);
            if(verified==null || !verified.isFile())
                throw new FileNotFoundException("Verified update file unavailable");
            return verified;
        }
        if(!"apk".equals(area) || !filename.matches("[A-Za-z0-9_-]{1,80}\\.apk"))
            throw new FileNotFoundException("Invalid APK filename");
        File file=new File(getContext().getCacheDir(),"install-cache/"+filename);
        if(!file.isFile())throw new FileNotFoundException("APK unavailable");
        return file;
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){return "application/vnd.android.package-archive";}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if(!"r".equals(mode))throw new FileNotFoundException("Read-only provider");
        return ParcelFileDescriptor.open(checked(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,
        String[] selectionArgs,String sortOrder) {
        try{
            File file=checked(uri);
            String[] columns=projection==null?
                new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor cursor=new MatrixCursor(columns);
            Object[] result=new Object[columns.length];
            for(int i=0;i<columns.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(columns[i]))result[i]=file.getName();
                else if(OpenableColumns.SIZE.equals(columns[i]))result[i]=file.length();
            }
            cursor.addRow(result);
            return cursor;
        }catch(Exception ignored){return null;}
    }
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String where,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String where,String[] args){throw new UnsupportedOperationException();}
}
