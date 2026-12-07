package com.dedsec.fileexplorer;

import android.app.Activity;
import android.content.Intent;

/** Open the root tools in the current app, never require another APK. */
public final class RootEntry {
    static final String PACKAGE="com.dedsec.fileexplorer";
    private RootEntry(){}
    // Session-local evidence only: never persist an authorization across process
    // restarts. Every privileged operation still independently checks UID 0.
    private static volatile boolean verified;
    private static volatile boolean denied;
    static void recordRootCheck(boolean granted){verified=granted;denied=!granted;}
    public static boolean rootVerified(){return verified;}
    public static String rootStatus(boolean greek){
        if(verified)return greek?"Rooted · επιβεβαιωμένο":"Rooted · verified";
        if(suAvailable())return denied?(greek?"Root εντοπίστηκε · χωρίς άδεια":"Root detected · not granted"):
            (greek?"Root εντοπίστηκε · ανεπιβεβαίωτο":"Root detected · unverified");
        return greek?"Unrooted · δεν εντοπίστηκε root":"Unrooted · root not detected";
    }
    public static void open(Activity activity,boolean greek){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek));
    }
    public static void openPage(Activity activity,boolean greek,String page){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek).putExtra("root_page",page));
    }
    static Process startSu(String command)throws java.io.IOException{
        java.io.IOException last=null;
        // A missing PATH is different from a root manager refusing a request.
        // Never retry after a started process reports denial.
        for(String binary:new String[]{"su","/system/bin/su","/system/xbin/su","/sbin/su","/debug_ramdisk/su"}){
            try{return new ProcessBuilder(binary,"-c",command).redirectErrorStream(true).start();}
            catch(java.io.IOException e){last=e;}
        }
        throw new java.io.IOException("No accessible su executable. Check that Magisk is installed, root is active after boot, and DedSec Launcher is allowed in Superuser.",last);
    }
    public static void managePackage(Activity activity,boolean greek,String pkg){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek).putExtra("root_page","package").putExtra("root_package",pkg));
    }
    public static boolean suAvailable(){
        String path=System.getenv("PATH");
        if(path!=null)for(String dir:path.split(java.io.File.pathSeparator)){
            if(!dir.isEmpty()&&new java.io.File(dir,"su").canExecute())return true;
        }
        for(String file:new String[]{"/system/bin/su","/system/xbin/su","/sbin/su","/debug_ramdisk/su"})
            if(new java.io.File(file).canExecute())return true;
        return false;
    }
    public static void request(Activity activity,boolean greek){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek).putExtra("request_root",true));
    }
}
