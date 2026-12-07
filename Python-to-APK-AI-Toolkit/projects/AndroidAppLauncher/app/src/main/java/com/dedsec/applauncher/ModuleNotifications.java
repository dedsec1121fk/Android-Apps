package com.dedsec.applauncher;
import android.app.*;
import android.content.*;
import android.os.Build;
import android.content.pm.PackageManager;

/** Optional notifications for real module events, not app launches. */
public final class ModuleNotifications {
    private ModuleNotifications(){}
    static String channel(String key){return "dedsec.module."+key;}
    public static void ensureChannels(Context context){
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        if(manager==null)return;
        for(DedSecCatalog.Item item:DedSecCatalog.APPS)
            manager.createNotificationChannel(new NotificationChannel(channel(item.packageName),item.name,NotificationManager.IMPORTANCE_DEFAULT));
    }
    public static void post(Context context,String key,String title,String message){
        DedSecCatalog.Item item=DedSecCatalog.byPackage(key);
        if(item==null)return;
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        if(manager==null||!manager.areNotificationsEnabled())return;
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        try{
            String channel=channel(key);
            manager.createNotificationChannel(new NotificationChannel(channel,item.name,NotificationManager.IMPORTANCE_DEFAULT));
            Intent intent=new Intent(context,HomeActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(android.net.Uri.parse("dedsec-notification:"+key))
                .putExtra("fk_open_embedded",key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent open=PendingIntent.getActivity(context,key.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            manager.notify(key,1,new Notification.Builder(context,channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(message)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build());
        }catch(RuntimeException ignored){}
    }
}
