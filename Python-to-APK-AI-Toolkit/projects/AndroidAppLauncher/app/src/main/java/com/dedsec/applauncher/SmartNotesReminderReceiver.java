package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import org.json.*;

/** Private, local-only inexact alarm. No exact-alarm or privileged permission. */
public final class SmartNotesReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL="dedsec_smart_notes";
    private static final String ACTION="com.dedsec.applauncher.SMART_NOTE_REMINDER";
    private static boolean validLanguage(String lang){return "en".equals(lang)||"el".equals(lang);}
    private static boolean allowed(Context c){
        NotificationManager n=c.getSystemService(NotificationManager.class);
        if(n==null||!n.areNotificationsEnabled())return false;
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationChannel channel=n.getNotificationChannel(CHANNEL);
        return channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static String identity(String lang,String title,String iso,String text){
        try{
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(new JSONArray().put(lang).put(title).put(iso).put(text).toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder id=new StringBuilder();for(byte b:bytes)id.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return id.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static boolean schedule(Context c,String lang,String title,String iso,String text,long at){
        if(!validLanguage(lang)||title==null||iso==null||text==null||at<=System.currentTimeMillis()||!allowed(c))return false;
        try{
            String id=identity(lang,title,iso,text);
            AlarmManager alarms=c.getSystemService(AlarmManager.class);if(alarms==null)return false;
            // The broadcast stores an identity only; private note text is read at delivery.
            Intent intent=new Intent(c,SmartNotesReminderReceiver.class).setAction(ACTION)
                .setData(Uri.parse("dedsec-notes://reminder/"+lang+"/"+id));
            PendingIntent pending=PendingIntent.getBroadcast(c,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending);
            return true;
        }catch(RuntimeException e){return false;}
    }
    @Override public void onReceive(Context c,Intent intent){
        if(!ACTION.equals(intent.getAction())||intent.getData()==null||!allowed(c))return;
        java.util.List<String> segments=intent.getData().getPathSegments();
        if(segments.size()!=2||!validLanguage(segments.get(0)))return;
        String lang=segments.get(0),id=segments.get(1);
        if(!id.matches("[0-9a-f]{64}"))return;
        try{
            File file=new File(c.getFilesDir(),"original_scripts/smartnotes/"+lang+"/.smart_notes.json");
            if(!file.isFile()||file.length()>8*1024*1024)return;
            JSONArray reminders=new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8)).optJSONArray("_reminders");
            if(reminders==null)return;
            for(int i=0;i<reminders.length();i++){
                JSONObject r=reminders.optJSONObject(i);if(r==null)continue;
                String title=r.optString("title",""),iso=r.optString("datetime",""),text=r.optString("text","");
                // A deleted or edited reminder cannot produce an obsolete notification.
                if(!id.equals(identity(lang,title,iso,text)))continue;
                NotificationManager n=c.getSystemService(NotificationManager.class);if(n==null)return;
                n.createNotificationChannel(new NotificationChannel(CHANNEL,"Smart Notes reminders",NotificationManager.IMPORTANCE_DEFAULT));
                Intent open=new Intent(c,OriginalScriptActivity.class).putExtra("script","smartnotes");
                PendingIntent tap=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                Notification notification=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(tap).build();
                n.notify(id,827,notification);return;
            }
        }catch(Exception ignored){}
    }
}
