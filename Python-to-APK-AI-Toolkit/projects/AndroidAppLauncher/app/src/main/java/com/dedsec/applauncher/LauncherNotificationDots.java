package com.dedsec.applauncher;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.Map;

/** Counts notifications locally, using only package and channel IDs. */
public final class LauncherNotificationDots extends NotificationListenerService {
    static final String ACTION="com.dedsec.applauncher.NOTIFICATION_DOTS_CHANGED";
    private static volatile Map<String,Integer> external=new HashMap<>();
    private static volatile Map<String,Integer> own=new HashMap<>();

    static int count(String packageName){
        if(packageName==null)return 0;
        return (packageName.startsWith("embedded:")?own:external).getOrDefault(packageName,0);
    }
    static String embeddedKey(String channel){
        if(channel==null)return null;
        if(channel.startsWith("dedsec.module.")){
            String key=channel.substring("dedsec.module.".length());
            return DedSecCatalog.byPackage(key)==null?null:"embedded:"+key;
        }
        switch(channel){
            case "butsystem_server":return "embedded:com.dedsec.butsystem";
            case "fk_wake_local":case "fk_wake_request":return "embedded:com.dedsec.fk";
            case "ghost_camera_reservation":case "dedsec_mock_location":case "ghost_pairing_v1":return "embedded:com.dedsec.ghostmode";
            case "dedsec_smart_notes":return "embedded:script.smartnotes";
            default:return null;
        }
    }
    private static void add(Map<String,Integer> counts,String key){
        if(key!=null)counts.put(key,Math.min(99,counts.getOrDefault(key,0)+1));
    }
    static boolean refreshOwn(Context context){
        Map<String,Integer> changed=new HashMap<>();
        try{
            NotificationManager nm=context.getSystemService(NotificationManager.class);
            if(nm!=null)for(StatusBarNotification notice:nm.getActiveNotifications()){
                Notification n=notice.getNotification();
                if(n!=null&&(n.flags&Notification.FLAG_GROUP_SUMMARY)==0)add(changed,embeddedKey(n.getChannelId()));
            }
        }catch(RuntimeException ignored){}
        if(own.equals(changed))return false;
        own=changed;
        return true;
    }
    private void refresh(){
        Map<String,Integer> changed=new HashMap<>();
        try{
            StatusBarNotification[] active=getActiveNotifications();
            if(active!=null)for(StatusBarNotification notice:active){
                if(notice==null||getPackageName().equals(notice.getPackageName()))continue;
                Notification notification=notice.getNotification();
                if(notification!=null&&(notification.flags&Notification.FLAG_GROUP_SUMMARY)==0)add(changed,notice.getPackageName());
            }
        }catch(SecurityException ignored){}
        boolean changedExternal=!external.equals(changed);
        external=changed;
        boolean changedOwn=refreshOwn(this);
        if(changedExternal||changedOwn)notifyLauncher();
    }
    private void notifyLauncher(){sendBroadcast(new Intent(ACTION).setPackage(getPackageName()));}
    @Override public void onListenerConnected(){super.onListenerConnected();refresh();}
    @Override public void onListenerDisconnected(){external=new HashMap<>();refreshOwn(this);notifyLauncher();super.onListenerDisconnected();}
    @Override public void onNotificationPosted(StatusBarNotification sbn){refresh();}
    @Override public void onNotificationRemoved(StatusBarNotification sbn){refresh();}
}
