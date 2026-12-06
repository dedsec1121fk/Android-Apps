package com.dedsec.fileexplorer;

import android.app.Activity;
import android.content.Intent;

/** Open the root tools in the current app, never require another APK. */
public final class RootEntry {
    static final String PACKAGE="com.dedsec.fileexplorer";
    private RootEntry(){}
    public static void open(Activity activity,boolean greek){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek));
    }
    public static boolean suAvailable(){
        String path=System.getenv("PATH");
        if(path!=null)for(String dir:path.split(java.io.File.pathSeparator)){
            if(!dir.isEmpty()&&new java.io.File(dir,"su").canExecute())return true;
        }
        for(String file:new String[]{"/system/bin/su","/system/xbin/su","/sbin/su"})
            if(new java.io.File(file).canExecute())return true;
        return false;
    }
    public static void request(Activity activity,boolean greek){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek).putExtra("request_root",true));
    }
}
