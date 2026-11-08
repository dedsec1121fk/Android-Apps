package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import android.provider.Settings;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Opt-in, local, offline installation, subject to Android's normal confirmation UI.
 * Assets exist only in the optional offline launcher build; the small lite build
 * has the catalog and can launch installed apps but contains no companion APK data.
 */
final class OfflineInstaller {
    private static final ExecutorService COPY=Executors.newSingleThreadExecutor();
    private static final int BUFFER=65536;
    private OfflineInstaller(){}

    static void install(Activity context,DedSecCatalog.Item item,Runnable refreshed){
        String asset="apk/"+item.apk;
        try(InputStream check=context.getAssets().open(asset)) {
            // Exists only in offline variant. Closing immediately avoids loading huge APKs.
        }catch(Exception unavailable){
            new AlertDialog.Builder(context)
                .setTitle(item.name).setMessage(R.string.offline_bundle_needed)
                .setPositiveButton(android.R.string.ok,null).show();
            return;
        }
        if(Build.VERSION.SDK_INT>=26 && !context.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(context)
                .setTitle(R.string.install)
                .setMessage(R.string.install_permission_info)
                .setPositiveButton(R.string.open_settings,(d,which)->{
                    Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+context.getPackageName()));
                    context.startActivity(settings);
                }).setNegativeButton(android.R.string.cancel,null).show();
            return;
        }
        new AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.install_title,item.name))
            .setMessage(R.string.install_confirmation)
            .setPositiveButton(R.string.continue_action,(dialog,which)->extract(context,item,refreshed))
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private static void extract(Activity activity,DedSecCatalog.Item item,Runnable onReturn){
        AlertDialog busy=new AlertDialog.Builder(activity)
            .setTitle(item.name).setMessage(R.string.preparing_apk)
            .setCancelable(false).create();
        busy.show();
        COPY.execute(()->{
            File part=null;
            try {
                Map<String,String[]> manifest=manifest(activity);
                String[] expected=manifest.get(item.apk);
                if(expected==null)throw new IllegalStateException("APK integrity metadata missing");
                long length=Long.parseLong(expected[1]);
                if(length<=0 || length>512L*1024*1024)
                    throw new IllegalStateException("Unexpected APK size");
                File folder=new File(activity.getCacheDir(),"install-cache");
                if(!folder.isDirectory() && !folder.mkdirs())
                    throw new IllegalStateException("Cannot make installation cache");
                StatFs space=new StatFs(folder.getAbsolutePath());
                if(space.getAvailableBytes()<length+12L*1024*1024)
                    throw new IllegalStateException(activity.getString(R.string.storage_low));
                // Cache one installer at a time to minimize persistent storage usage.
                File[] previous=folder.listFiles();
                if(previous!=null)for(File file:previous)if(file.isFile())file.delete();
                File out=new File(folder,item.apk);
                part=new File(folder,item.apk+".part");
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                long count=0;
                try(InputStream input=activity.getAssets().open("apk/"+item.apk);
                    FileOutputStream output=new FileOutputStream(part)) {
                    byte[] chunk=new byte[BUFFER];
                    int n;
                    while((n=input.read(chunk))!=-1) {
                        if(Thread.currentThread().isInterrupted())
                            throw new InterruptedException("Cancelled");
                        count+=n;
                        if(count>length)throw new IllegalStateException("APK exceeds verified size");
                        sha.update(chunk,0,n);
                        output.write(chunk,0,n);
                    }
                    output.getFD().sync();
                }
                if(count!=length || !hex(sha.digest()).equalsIgnoreCase(expected[0]))
                    throw new SecurityException(activity.getString(R.string.apk_integrity_failed));
                // PackageManager requires a real .apk filename on some OEM systems,
                // so verify the exact staged file after its atomic final rename.
                if(!part.renameTo(out))
                    throw new IllegalStateException("Cannot finalize cached APK");
                PackageInfo info=activity.getPackageManager().getPackageArchiveInfo(
                    out.getAbsolutePath(),0);
                if(info==null || !item.packageName.equals(info.packageName)){
                    out.delete();
                    throw new SecurityException(activity.getString(R.string.apk_package_mismatch));
                }
                activity.runOnUiThread(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    busy.dismiss();
                    try {
                        Intent install=new Intent(Intent.ACTION_VIEW);
                        install.setDataAndType(OfflineApkProvider.uriFor(item.apk),
                            "application/vnd.android.package-archive");
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        activity.startActivity(install);
                        if(onReturn!=null)onReturn.run();
                    }catch(Exception problem){
                        Toast.makeText(activity,activity.getString(R.string.error,
                            problem.getMessage()),Toast.LENGTH_LONG).show();
                    }
                });
            }catch(Exception e){
                if(part!=null)part.delete();
                activity.runOnUiThread(()->{
                    if(activity.isFinishing()||activity.isDestroyed())return;
                    busy.dismiss();
                    new AlertDialog.Builder(activity).setTitle(R.string.install)
                        .setMessage(activity.getString(R.string.error,
                            e.getMessage()==null?e.toString():e.getMessage()))
                        .setPositiveButton(android.R.string.ok,null).show();
                });
            }
        });
    }

    private static Map<String,String[]> manifest(Activity a) throws Exception{
        Map<String,String[]> out=new HashMap<>();
        try(BufferedReader input=new BufferedReader(new InputStreamReader(
            a.getAssets().open("apk_inventory.tsv"), StandardCharsets.UTF_8))){
            String line;
            while((line=input.readLine())!=null){
                String[] fields=line.split("\\t");
                if(fields.length==3 && fields[0].matches("[A-Za-z0-9_-]+\\.apk")
                    && fields[1].matches("[a-fA-F0-9]{64}") && fields[2].matches("[0-9]+"))
                    out.put(fields[0],new String[]{fields[1],fields[2]});
            }
        }
        return out;
    }
    private static String hex(byte[] data){
        StringBuilder s=new StringBuilder(data.length*2);
        for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }
}
