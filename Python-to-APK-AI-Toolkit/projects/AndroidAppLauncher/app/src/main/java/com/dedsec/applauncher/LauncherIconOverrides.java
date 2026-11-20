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
    private LauncherIconOverrides(){}

    static Drawable load(Context context,String pkg) {
        String uri=LauncherAdvanced.customIcon(context,pkg);
        if(uri==null||uri.isEmpty() || !uri.startsWith("content://"))return null;
        try{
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
            while(larger/options.inSampleSize>256 && options.inSampleSize<128){
                if(options.inSampleSize==0)options.inSampleSize=1;
                options.inSampleSize*=2;
            }
            if(options.inSampleSize<=0)options.inSampleSize=1;
            try(InputStream stream=context.getContentResolver().openInputStream(resource)){
                if(stream==null)return null;
                Bitmap bitmap=BitmapFactory.decodeStream(stream,null,options);
                return bitmap==null?null:new BitmapDrawable(context.getResources(),bitmap);
            }
        }catch(Exception ignored){return null;}
    }
}
