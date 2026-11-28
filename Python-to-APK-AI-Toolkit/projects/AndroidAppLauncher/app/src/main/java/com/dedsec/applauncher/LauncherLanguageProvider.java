package com.dedsec.applauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** A private, read-only cross-process locale source. */
public final class LauncherLanguageProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(android.os.Binder.getCallingUid()!=android.os.Process.myUid())throw new SecurityException("Private launcher language");
        if(!"language".equals(method))throw new IllegalArgumentException("Unknown method");
        Context context=getContext();
        Bundle result=new Bundle();
        result.putString("language",context.getSharedPreferences("ui",Context.MODE_PRIVATE).getString("language",""));
        return result;
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){throw new UnsupportedOperationException();}
    @Override public String getType(Uri uri){return null;}
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
}
