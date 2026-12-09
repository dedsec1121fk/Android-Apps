package com.dedsec.applauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.io.InputStream;

/** User-picked on-device icons from an Android SAF document. No network or uploads. */
final class LauncherIconOverrides {
    private static final android.util.LruCache<String,Bitmap> icons=new android.util.LruCache<String,Bitmap>(2*1024*1024){
        @Override protected int sizeOf(String key,Bitmap icon){return icon.getAllocationByteCount();}
    };
    private LauncherIconOverrides(){}
    static void clearCache(){icons.evictAll();}

    static Drawable load(Context context,String pkg) {
        String uri=LauncherAdvanced.customIcon(context,pkg);
        if(uri==null||uri.isEmpty())return null;
        if(!uri.startsWith("content://")){
            try{
                java.io.File file=new java.io.File(Uri.parse(uri).getPath()).getCanonicalFile();
                java.io.File root=new java.io.File(context.getFilesDir(),"layout-icons").getCanonicalFile();
                if(!"file".equals(Uri.parse(uri).getScheme())||!file.getPath().startsWith(root.getPath()+java.io.File.separator))return null;
            }catch(Exception e){return null;}
        }
        try{
            Bitmap cached=icons.get(uri);
            if(cached!=null && !cached.isRecycled())
                return new BitmapDrawable(context.getResources(),cached);
            Uri resource=Uri.parse(uri);
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            try(InputStream stream=context.getContentResolver().openInputStream(resource)){
                if(stream==null)return null;
                BitmapFactory.decodeStream(stream,null,bounds);
            }
            if(bounds.outWidth<=0||bounds.outHeight<=0
                || bounds.outWidth>16000||bounds.outHeight>16000)return null;
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inPreferredConfig=Bitmap.Config.ARGB_8888;
            int larger=Math.max(bounds.outWidth,bounds.outHeight);
            options.inSampleSize=1;
            while(larger/options.inSampleSize>192 && options.inSampleSize<128){
                options.inSampleSize*=2;
            }
            try(InputStream stream=context.getContentResolver().openInputStream(resource)){
                if(stream==null)return null;
                Bitmap bitmap=BitmapFactory.decodeStream(stream,null,options);
                if(bitmap==null)return null;
                icons.put(uri,bitmap);
                return new BitmapDrawable(context.getResources(),bitmap);
            }
        }catch(Exception ignored){return null;}
    }
}
