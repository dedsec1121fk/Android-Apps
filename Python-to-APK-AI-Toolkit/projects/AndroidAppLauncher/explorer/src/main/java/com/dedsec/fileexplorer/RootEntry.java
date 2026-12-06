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
    public static void request(Activity activity,boolean greek){
        activity.startActivity(new Intent(activity,RootToolsActivity.class).putExtra("greek",greek).putExtra("request_root",true));
    }
}
