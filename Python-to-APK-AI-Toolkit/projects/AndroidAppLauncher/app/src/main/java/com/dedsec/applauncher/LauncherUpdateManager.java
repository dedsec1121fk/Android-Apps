package com.dedsec.applauncher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.pm.PackageInstaller;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Private GitHub source repo cannot be fetched by anonymous Android clients.
 * Read this tiny, publicly readable manifest from the user's public DedSec Project
 * repository; APK release assets are served by that same public GitHub repo.
 *
 * No tokens/keys/passwords are shipped in the APK. No silent installs.
 */
final class LauncherUpdateManager {
    static final String PREF="launcher_updates";
    static final String FEED="https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/main/launcher-updates/stable.json";
    static final String RELEASE_PREFIX="https://github.com/dedsec1121fk/DedSec-Project/releases/download/";
    static final String STATUS_ACTION="com.dedsec.applauncher.UPDATE_STATUS";
    static final String STATUS_PERMISSION="com.dedsec.applauncher.permission.INTERNAL_UPDATE_STATUS";
    private static final String TAG="DedSecUpdates";
    private static final int MAX_METADATA=32768;
    private static final long MIN_BYTES=30000L, MAX_BYTES=1536L*1024*1024;

    private LauncherUpdateManager(){}

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF,Context.MODE_PRIVATE);
    }
    static boolean enabled(Context c) {return prefs(c).getBoolean("enabled",true);}
    static boolean wifiOnly(Context c) {return prefs(c).getBoolean("wifi_only",true);}
    static void enabled(Context c,boolean value) {
        prefs(c).edit().putBoolean("enabled",value).apply();
        LauncherUpdateJobs.cancelChecks(c);
        if(value)bootstrap(c);
        changed(c);
    }
    static void wifiOnly(Context c,boolean value){
        prefs(c).edit().putBoolean("wifi_only",value).apply();
        LauncherUpdateJobs.cancelChecks(c);
        if(enabled(c))bootstrap(c);
        changed(c);
    }
    static boolean ready(Context c){
        SharedPreferences p=prefs(c);
        String name=p.getString("ready_file","");
        if(name.isEmpty() || !p.getBoolean("ready",false))return false;
        File f=file(c,name);
        return f!=null && f.isFile() && f.length()==p.getLong("ready_size",-1);
    }
    static void bootstrap(Context c) {
        SharedPreferences p=prefs(c);
        if(p.getBoolean("ready",false)) {
            try{
                if(p.getInt("ready_version",0)<=installedVersion(c))discard(c);
            }catch(Exception ignored){}
        }
        if(!enabled(c))return;
        LauncherUpdateJobs.scheduleWeekly(c);
        String today=WeeklyUpdates.week();
        if(!today.equals(p.getString("complete_week",""))) {
            LauncherUpdateJobs.checkSoon(c);
        }
        recoverDownload(c);
    }
    static void checkManually(Activity a,Runnable completion) {
        new Thread(()->{
            checkOnce(a.getApplicationContext(),true);
            WeeklyUpdates.checkContent(a.getApplicationContext(),true);
            if(completion!=null)a.runOnUiThread(completion);
        },"dedsec-update-manual-check").start();
    }
    static String describe(Context c) {
        SharedPreferences p=prefs(c);
        String status=p.getString("state","not_checked");
        boolean greek=isGreek(c);
        String date=p.getString("last_checked","");
        String prefix=greek?"Τελευταίος έλεγχος: ":"Last checked: ";
        String result;
        if(ready(c)){
            String issue=p.getString("install_error","");
            result=(greek?"Έτοιμη για εγκατάσταση: ":"Downloaded, ready to install: ")
                +p.getString("ready_name","")+(issue.isEmpty()?"":"\n"+issue);
        }else if("downloading".equals(status)){
            result=greek?"Η ενημέρωση κατεβαίνει στο παρασκήνιο.":"Update downloading in background.";
        }else if("checking".equals(status)){
            result=greek?"Έλεγχος ενημερώσεων…":"Checking for updates…";
        }else if("offered".equals(status)){
            result=greek?"Διαθέσιμη ενημέρωση. Δες τις εκκρεμότητες.":"Update available. Review pending downloads.";
        }else if("no_release".equals(status)){
            result=greek?"Δεν έχει δημοσιευτεί νεότερη έκδοση στο δημόσιο κανάλι.":"No new version published to the public channel.";
        }else if("up_to_date".equals(status)){
            result=greek?"Έχεις την πιο πρόσφατη έκδοση.":"You are on the latest published version.";
        }else if("failed".equals(status)){
            result=(greek?"Αποτυχία ενημέρωσης: ":"Update check failed: ")
                +p.getString("error","Unknown");
        }else{
            result=greek?"Ο αυτόματος έλεγχος δεν έχει εκτελεστεί ακόμη.":"No update check completed yet.";
        }
        return result+(date.isEmpty()?"":"\n"+prefix+date);
    }
    static String changelog(Context c) {
        SharedPreferences p=prefs(c);
        if(!ready(c))return "";
        boolean greek=isGreek(c);
        String text=p.getString(greek?"ready_changes_el":"ready_changes_en","");
        if(text.isEmpty())text=p.getString(greek?"ready_changes_en":"ready_changes_el","");
        return (greek?"Αλλαγές νέας έκδοσης:\n":"What's new:\n")+text;
    }
    static void changed(Context c) {
        // Explicit package and signature permission prevent unrelated third-party
        // applications from spoofing trusted updater UI state changes.
        Intent i=new Intent(STATUS_ACTION).setPackage(c.getPackageName());
        c.sendBroadcast(i,STATUS_PERMISSION);
    }
    static boolean isGreek(Context c) {
        return "el".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    static void checkOnce(Context c,boolean manual){checkOnce(c,manual,"");}
    static synchronized void checkOnce(Context c,boolean manual,String approval) {
        if(!enabled(c) && !manual)return;
        SharedPreferences p=prefs(c);
        p.edit().putString("state","checking").apply();
        changed(c);
        try{
            int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            boolean preview="8468565a2fbeabcf83725e3db0a71784c2fd0171dcf7705daef8a8a39177980d".equalsIgnoreCase(certificateHash(c.getPackageManager().getPackageInfo(c.getPackageName(),flags)));
            JSONObject m=fetchManifest(preview);
            int candidate=m.getInt("versionCode");
            String name=m.optString("versionName","");
            long ownVersion=installedVersion(c);
            p.edit().putString("last_day",LocalDate.now().toString())
                .putString("last_checked",java.time.ZonedDateTime.now().toString())
                .remove("error").apply();
            if(!m.optBoolean("available",false) || candidate<=0) {
                WeeklyUpdates.clear(c,0);
                p.edit().putString("state","no_release").apply();
                return;
            }
            if(candidate<=ownVersion){
                WeeklyUpdates.clear(c,0);
                p.edit().putString("state","up_to_date").apply();
                return;
            }
            if(ready(c) && p.getInt("ready_version",0)>=candidate){
                p.edit().putString("state","ready").apply();
                return;
            }
            if(p.getLong("download_id",-1)>=0 && p.getInt("pending_version",0)>=candidate){
                p.edit().putString("state","downloading").apply();
                recoverDownload(c);
                return;
            }
            // Older feeds have only the ARM64 asset. Never hand a mismatched APK to PackageInstaller.
            JSONArray variants=m.optJSONArray("variants");
            JSONObject selected=null;
            for(String abi:Build.SUPPORTED_ABIS){
                if(variants!=null)for(int i=0;i<variants.length();i++){
                    JSONObject file=variants.optJSONObject(i);
                    if(file!=null&&abi.equals(file.optString("abi"))){selected=file;break;}
                }
                if(selected!=null)break;
                if("arm64-v8a".equals(abi)){selected=m;break;}
            }
            if(selected==null){
                WeeklyUpdates.clear(c,0);
                p.edit().putString("state","no_release").apply();
                return;
            }
            String url=selected.getString("apkUrl");
            String digest=selected.getString("apkSha256").toLowerCase(Locale.ROOT);
            long bytes=selected.getLong("apkBytes");
            if(!url.startsWith(RELEASE_PREFIX) || url.contains("..")
                || !url.endsWith(".apk") || !digest.matches("[a-f0-9]{64}")
                || bytes<MIN_BYTES || bytes>MAX_BYTES
                || !c.getPackageName().equals(m.getString("packageName"))
                || m.getInt("schema")!=1 || !(preview?"preview":"stable").equals(m.getString("channel")))
                throw new SecurityException("Update manifest did not pass validation");
            String revision=candidate+"-"+digest;
            if(!revision.equals(approval)){
                WeeklyUpdates.offer(c,0,revision,manual);
                p.edit().putString("state","offered").apply();
                return;
            }
            String safeName="DedSecLauncher-v"+candidate+".apk";
            File target=file(c,safeName);
            if(target==null)throw new IllegalStateException("App download storage unavailable");
            File dir=target.getParentFile();
            if(!dir.exists()&&!dir.mkdirs())throw new IllegalStateException("Unable to prepare download folder");
            StatFs space=new StatFs(dir.getAbsolutePath());
            // Keep space for the downloaded APK and a second copy for package installation.
            if(space.getAvailableBytes()<2*bytes+128L*1024*1024)
                throw new IllegalStateException("Not enough storage for download and APK installation");
            if(target.exists()&&!target.delete())
                throw new IllegalStateException("Unable to replace pending download");
            String notesEn=notes(m.optJSONArray("changes_en"));
            String notesEl=notes(m.optJSONArray("changes_el"));
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(url))
                .setTitle("DedSec Launcher "+name)
                .setDescription("Verified offline launcher update; installation requires approval")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(!wifiOnly(c))
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(c,Environment.DIRECTORY_DOWNLOADS,
                    "launcher-updates/"+safeName);
            DownloadManager manager=(DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);
            if(manager==null)throw new IllegalStateException("Android DownloadManager unavailable");
            long id=manager.enqueue(request);
            p.edit().putLong("download_id",id)
                .putInt("pending_version",candidate)
                .putString("pending_name",name)
                .putString("pending_file",safeName)
                .putString("pending_sha",digest)
                .putLong("pending_bytes",bytes)
                .putString("pending_changes_en",notesEn)
                .putString("pending_changes_el",notesEl)
                .putString("state","downloading").apply();
            Log.i(TAG,"Queued version "+candidate+" using Android DownloadManager");
        }catch(Exception e){
            p.edit().putString("state","failed")
                .putString("error",e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())
                .putString("last_day",LocalDate.now().toString())
                .putString("last_checked",java.time.ZonedDateTime.now().toString())
                .apply();
            Log.w(TAG,"Update check unavailable",e);
        }finally{changed(c);}
    }

    private static JSONObject fetchManifest(boolean preview) throws Exception{
        URL url=new URL(preview?FEED.replace("stable.json","preview.json"):FEED);
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept","application/json");
        connection.setRequestProperty("User-Agent","DedSecLauncherAndroid/2.1");
        try{
            if(connection.getResponseCode()!=200)
                throw new IllegalStateException("Update feed HTTP "+connection.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=connection.getInputStream()){
                byte[] block=new byte[4096];
                int count;
                while((count=in.read(block))!=-1){
                    if(out.size()+count>MAX_METADATA)
                        throw new SecurityException("Update feed exceeds the size limit");
                    out.write(block,0,count);
                }
            }
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }finally{connection.disconnect();}
    }

    private static long installedVersion(Context c)throws Exception{
        PackageInfo p=c.getPackageManager().getPackageInfo(c.getPackageName(),0);
        return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
    }
    private static String notes(JSONArray array){
        if(array==null)return "";
        StringBuilder b=new StringBuilder();
        for(int i=0;i<Math.min(array.length(),16);i++){
            String line=array.optString(i,"").trim().replace("\n"," ");
            if(line.length()>240)line=line.substring(0,240);
            if(!line.isEmpty())b.append("• ").append(line).append("\n");
        }
        return b.toString().trim();
    }
    static File file(Context c,String name) {
        if(name==null || !name.matches("DedSecLauncher-v[0-9]{1,10}\\.apk"))return null;
        File root=c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if(root==null)return null;
        return new File(root,"launcher-updates/"+name);
    }

    static void recoverDownload(Context c){
        SharedPreferences p=prefs(c);
        long id=p.getLong("download_id",-1);
        if(id<0)return;
        DownloadManager dm=(DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);
        if(dm==null)return;
        try(android.database.Cursor cursor=dm.query(new DownloadManager.Query().setFilterById(id))){
            if(cursor==null||!cursor.moveToFirst()){
                downloadError(c,new IllegalStateException("Pending download was removed by Android"));
                return;
            }
            int state=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if(state==DownloadManager.STATUS_SUCCESSFUL || state==DownloadManager.STATUS_FAILED)
                LauncherUpdateJobs.scheduleVerification(c);
        }catch(Exception e){Log.w(TAG,"Unable to query download state",e);}
    }
    static void verifyDownload(Context c){
        SharedPreferences p=prefs(c);
        long id=p.getLong("download_id",-1);
        if(id<0)return;
        DownloadManager manager=(DownloadManager)c.getSystemService(Context.DOWNLOAD_SERVICE);
        if(manager==null)return;
        try(android.database.Cursor result=manager.query(new DownloadManager.Query().setFilterById(id))){
            if(result==null || !result.moveToFirst())
                throw new IllegalStateException("Pending APK download no longer exists");
            int state=result.getInt(result.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if(state==DownloadManager.STATUS_PENDING || state==DownloadManager.STATUS_RUNNING
                || state==DownloadManager.STATUS_PAUSED)return;
            if(state!=DownloadManager.STATUS_SUCCESSFUL)
                throw new IllegalStateException("Android download did not complete");
        }catch(Exception error){
            downloadError(c,error);return;
        }
        File downloaded=file(c,p.getString("pending_file",""));
        try{
            if(downloaded==null || !downloaded.isFile()
                || downloaded.length()!=p.getLong("pending_bytes",-1))
                throw new SecurityException("Downloaded APK has an invalid length");
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(downloaded)){
                byte[] buffer=new byte[1024*1024];
                int count;
                while((count=in.read(buffer))!=-1)md.update(buffer,0,count);
            }
            if(!hex(md.digest()).equalsIgnoreCase(p.getString("pending_sha","")))
                throw new SecurityException("Downloaded APK checksum mismatch");
            int flags=Build.VERSION.SDK_INT>=28?
                PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageManager pm=c.getPackageManager();
            PackageInfo proposed=pm.getPackageArchiveInfo(downloaded.getAbsolutePath(),flags);
            PackageInfo current=pm.getPackageInfo(c.getPackageName(),flags);
            if(proposed==null || !c.getPackageName().equals(proposed.packageName))
                throw new SecurityException("Downloaded APK package mismatch");
            long candidate=Build.VERSION.SDK_INT>=28?
                proposed.getLongVersionCode():proposed.versionCode;
            if(candidate!=p.getInt("pending_version",0)
                || candidate<=installedVersion(c))
                throw new SecurityException("Downloaded APK version is not newer");
            if(!certificateHash(proposed).equals(certificateHash(current)))
                throw new SecurityException("Different APK signing key; a stable production signing certificate is required");
            p.edit().remove("install_error").putBoolean("ready",true)
                .putString("ready_file",p.getString("pending_file",""))
                .putString("ready_name",p.getString("pending_name",""))
                .putInt("ready_version",p.getInt("pending_version",0))
                .putLong("ready_size",p.getLong("pending_bytes",-1))
                .putString("ready_sha",p.getString("pending_sha",""))
                .putString("ready_changes_en",p.getString("pending_changes_en",""))
                .putString("ready_changes_el",p.getString("pending_changes_el",""))
                .putString("state","ready").remove("download_id").apply();
            changed(c);
        }catch(Exception e){downloadError(c,e);}
    }
    private static String certificateHash(PackageInfo p)throws Exception{
        Signature[] signatures;
        if(Build.VERSION.SDK_INT>=28 && p.signingInfo!=null)
            signatures=p.signingInfo.getApkContentsSigners();
        else signatures=p.signatures;
        if(signatures==null || signatures.length!=1)
            throw new SecurityException("A single verifiable signing certificate is required");
        return hex(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()));
    }
    private static String hex(byte[] data){
        StringBuilder b=new StringBuilder(data.length*2);
        for(byte value:data)b.append(String.format(Locale.ROOT,"%02x",value&255));
        return b.toString();
    }
    private static void downloadError(Context c,Exception error){
        SharedPreferences p=prefs(c);
        File bad=file(c,p.getString("pending_file",""));
        if(bad!=null && bad.exists())bad.delete();
        p.edit().remove("download_id").putString("state","failed")
            .putString("error",error.getMessage()==null?error.toString():error.getMessage())
            .apply();
        changed(c);
        Log.w(TAG,"Downloaded update rejected",error);
    }
    static void discard(Context c){
        SharedPreferences p=prefs(c);
        File f=file(c,p.getString("ready_file",""));
        if(f!=null)f.delete();
        p.edit().putBoolean("ready",false).remove("ready_file").remove("ready_name")
            .remove("ready_changes_en").remove("ready_changes_el").putString("state","not_checked").apply();
        changed(c);
    }
    private static final AtomicBoolean staging=new AtomicBoolean();

    // Hash exactly what Android receives. A provider URI may be revoked if HOME
    // is recreated while the system is still reading a large update.
    private static void stage(Context c) throws Exception {
        SharedPreferences p=prefs(c);
        File apk=file(c,p.getString("ready_file",""));
        long bytes=p.getLong("ready_size",-1);
        String expected=p.getString("ready_sha","");
        if(apk==null || !apk.isFile() || apk.length()!=bytes || bytes<MIN_BYTES || bytes>MAX_BYTES)
            throw new SecurityException(isGreek(c)?"Ελλιπές APK":"Incomplete update APK");
        PackageInstaller installer=c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setSize(bytes);
        if(Build.VERSION.SDK_INT>=31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id=installer.createSession(params);
        boolean committed=false;
        try(PackageInstaller.Session session=installer.openSession(id)){
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(apk); OutputStream out=session.openWrite("base.apk",0,bytes)){
                byte[] buf=new byte[512*1024];
                int n;
                long total=0;
                while((n=in.read(buf))!=-1) {
                    total+=n;
                    if(total>bytes)break;
                    digest.update(buf,0,n);
                    out.write(buf,0,n);
                }
                if(total!=bytes || !hex(digest.digest()).equalsIgnoreCase(expected)
                        || !expected.equals(p.getString("ready_sha","")) || !ready(c))
                    throw new SecurityException(isGreek(c)?"Αποτυχία ελέγχου APK":"Update integrity check failed");
                session.fsync(out);
            }
            Intent result=new Intent(c,LauncherInstallResult.class).setAction(String.valueOf(id));
            int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
            PendingIntent callback=PendingIntent.getBroadcast(c,id,result,flags);
            if(!p.edit().putInt("install_session",id).remove("install_error").commit())
                throw new java.io.IOException("Installer session state");
            session.commit(callback.getIntentSender());
            committed=true;
        }finally{
            if(!committed){
                if(p.getInt("install_session",-1)==id)p.edit().remove("install_session").apply();
                try{installer.abandonSession(id);}catch(RuntimeException ignored){}
            }
        }
    }

    static void install(Activity activity) {
        if(!ready(activity)){
            Toast.makeText(activity,R.string.update_missing,Toast.LENGTH_LONG).show();return;
        }
        if(Build.VERSION.SDK_INT>=26 && !activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle(R.string.update_install)
                .setMessage(R.string.install_permission_info)
                .setPositiveButton(R.string.open_settings,(d,w)->activity.startActivity(
                    new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+activity.getPackageName()))))
                .setNegativeButton(android.R.string.cancel,null).show();
            return;
        }
        String title=prefs(activity).getString("ready_name","");
        new AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_install_title,title))
            .setMessage(R.string.update_install_confirm)
            .setPositiveButton(R.string.update_install,(d,w)->{
                if(!staging.compareAndSet(false,true))return;
                Context c=activity.getApplicationContext();
                Toast.makeText(c,isGreek(c)?"Έλεγχος και προετοιμασία APK…":"Verifying and preparing update…",Toast.LENGTH_LONG).show();
                new Thread(()->{
                    try { stage(c); }
                    catch(Exception e){
                        String message=e.toString();
                        prefs(c).edit().putString("install_error",message).apply();
                        changed(c);
                        activity.runOnUiThread(()->Toast.makeText(c,message,Toast.LENGTH_LONG).show());
                    }finally{staging.set(false);}
                },"dedsec-stage-update").start();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
}
