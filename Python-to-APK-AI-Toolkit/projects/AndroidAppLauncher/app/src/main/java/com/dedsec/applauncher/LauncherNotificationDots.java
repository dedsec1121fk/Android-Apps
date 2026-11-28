package com.dedsec.applauncher;

import android.app.Notification;
import android.content.Intent;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Optional on-device dots. No notification text, titles or IDs are read or saved. */
public final class LauncherNotificationDots extends NotificationListenerService {
    static final String ACTION="com.dedsec.applauncher.NOTIFICATION_DOTS_CHANGED";
    private static final ConcurrentHashMap<String,Integer> counts=new ConcurrentHashMap<>();

    static int count(String packageName){
        return packageName==null?0:counts.getOrDefault(packageName,0);
    }
    private void refresh(){
        try{
            StatusBarNotification[] active=getActiveNotifications();
            HashMap<String,Integer> changed=new HashMap<>();
            if(active!=null){
                for(StatusBarNotification notice:active){
                    if(notice==null||notice.getPackageName()==null)continue;
                    Notification notification=notice.getNotification();
                    if(notification!=null && (notification.flags&Notification.FLAG_GROUP_SUMMARY)!=0)
                        continue;
                    String pkg=notice.getPackageName();
                    changed.put(pkg,Math.min(99,changed.getOrDefault(pkg,0)+1));
                }
            }
            if(counts.equals(changed))return;
            counts.clear();
            counts.putAll(changed);
            notifyLauncher();
        }catch(SecurityException ignored){
            if(!counts.isEmpty()){counts.clear();notifyLauncher();}
        }
    }
    private void notifyLauncher(){
        sendBroadcast(new Intent(ACTION).setPackage(getPackageName()));
    }
    @Override public void onListenerConnected(){
        super.onListenerConnected();refresh();
    }
    @Override public void onListenerDisconnected(){
        if(!counts.isEmpty()){counts.clear();notifyLauncher();}
        super.onListenerDisconnected();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn){refresh();}
    @Override public void onNotificationRemoved(StatusBarNotification sbn){refresh();}
}
