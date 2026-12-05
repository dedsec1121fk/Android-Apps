package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.widget.Toast;
import java.io.*;
import java.nio.file.*;

public final class RootEntry {
    static final String PACKAGE="com.dedsec.fileexplorer";
    private RootEntry(){}
    public static void open(Activity activity,boolean greek){
        Intent intent=new Intent();
        if(PACKAGE.equals(activity.getPackageName())){
            activity.startActivity(intent.setClassName(PACKAGE,PACKAGE+".RootToolsActivity").putExtra("greek",greek));
            return;
        }
        try{
            PackageManager pm=activity.getPackageManager();
            PackageInfo app=pm.getPackageInfo(PACKAGE,0);
            if(app.versionCode>=7&&pm.checkSignatures(activity.getPackageName(),PACKAGE)==PackageManager.SIGNATURE_MATCH){
                activity.startActivity(intent.setClassName(PACKAGE,PACKAGE+".ExplorerActivity")
                    .putExtra("root_tools",true).putExtra("launcher_language",greek?"el":"en"));
                return;
            }
        }catch(PackageManager.NameNotFoundException ignored){}
        new AlertDialog.Builder(activity).setTitle("File Explorer")
            .setMessage(greek?"Εγκατάστησε το υπογεγραμμένο File Explorer για να παραχωρήσεις root μόνο σε αυτή την εφαρμογή.":"Install the signed File Explorer so root permission belongs only to that app.")
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(greek?"Εγκατάσταση":"Install",(dialog,which)->new Thread(()->{
                try{
                    File dir=new File(activity.getCacheDir(),"restore");Files.createDirectories(dir.toPath());
                    Path tmp=Files.createTempFile(dir.toPath(),"explorer",".tmp");
                    try(InputStream in=activity.getAssets().open("restore/FileExplorer.apk")){
                        Files.copy(in,tmp,StandardCopyOption.REPLACE_EXISTING);
                        Files.move(tmp,new File(dir,"FileExplorer.apk").toPath(),StandardCopyOption.REPLACE_EXISTING);
                    }finally{Files.deleteIfExists(tmp);}
                    activity.runOnUiThread(()->{
                        if(activity.isDestroyed())return;
                        try{activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(
                            Uri.parse("content://com.dedsec.applauncher.offline/restore/FileExplorer.apk"),"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                        catch(RuntimeException e){Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show();}
                    });
                }catch(IOException e){activity.runOnUiThread(()->Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show());}
            },"explorer-install").start()).show();
    }
}
