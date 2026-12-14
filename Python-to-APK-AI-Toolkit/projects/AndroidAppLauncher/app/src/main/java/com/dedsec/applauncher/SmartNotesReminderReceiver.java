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
    private static File registry(Context c,String lang,String id){
        File dir=new File(c.getFilesDir(),"smartnotes_alarms/"+lang);
        return new File(dir,id+".json");
    }
    private static boolean writeAlarm(Context c,String lang,String id,long at){
        android.util.AtomicFile file=new android.util.AtomicFile(registry(c,lang,id));
        java.io.FileOutputStream out=null;
        try{
            if(!file.getBaseFile().getParentFile().isDirectory()&&!file.getBaseFile().getParentFile().mkdirs())return false;
            out=file.startWrite();
            out.write(new JSONObject().put("at",at).toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);return true;
        }catch(Exception e){if(out!=null)file.failWrite(out);return false;}
    }
    private static JSONArray readNotes(Context c,String lang)throws Exception{
        File file=new File(c.getFilesDir(),"original_scripts/smartnotes/"+lang+"/.smart_notes.json");
        if(!file.isFile()||file.length()>8*1024*1024)return null;
        return new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8)).optJSONArray("_reminders");
    }
    private static boolean arm(Context c,String lang,String id,long at){
        AlarmManager alarms=c.getSystemService(AlarmManager.class);if(alarms==null)return false;
        Intent intent=new Intent(c,SmartNotesReminderReceiver.class).setAction(ACTION)
            .setData(Uri.parse("dedsec-notes://reminder/"+lang+"/"+id));
        PendingIntent pending=PendingIntent.getBroadcast(c,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending);return true;
    }
    private static void restore(Context c){
        if(!allowed(c))return;
        long now=System.currentTimeMillis();
        for(String lang:new String[]{"en","el"}){
            try{
                JSONArray notes=readNotes(c,lang);if(notes==null)continue;
                java.util.HashSet<String> valid=new java.util.HashSet<>();
                for(int i=0;i<notes.length();i++){
                    JSONObject r=notes.optJSONObject(i);if(r!=null)valid.add(identity(lang,r.optString("title",""),r.optString("datetime",""),r.optString("text","")));
                }
                File directory=new File(c.getFilesDir(),"smartnotes_alarms/"+lang);
                File[] records=directory.listFiles();if(records==null)continue;
                for(File record:records){
                    String name=record.getName();
                    if(!name.matches("[0-9a-f]{64}\\.json"))continue;
                    String id=name.substring(0,64);
                    android.util.AtomicFile atomic=new android.util.AtomicFile(record);
                    if(!valid.contains(id)){atomic.delete();continue;}
                    try{
                        long at=new JSONObject(new String(atomic.readFully(),StandardCharsets.UTF_8)).optLong("at",0L);
                        if(at<=now){atomic.delete();continue;}
                        arm(c,lang,id,at);
                    }catch(Exception ignored){}
                }
            }catch(Exception ignored){}
        }
    }
    static boolean schedule(Context c,String lang,String title,String iso,String text,long at){
        if(!validLanguage(lang)||title==null||iso==null||text==null||at<=System.currentTimeMillis()||!allowed(c))return false;
        try{
            String id=identity(lang,title,iso,text);
            if(!writeAlarm(c,lang,id,at))return false;
            if(arm(c,lang,id,at))return true;
            new android.util.AtomicFile(registry(c,lang,id)).delete();return false;
        }catch(RuntimeException e){return false;}
    }
    @Override public void onReceive(Context c,Intent intent){
        if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())||Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())){
            final PendingResult pending=goAsync();
            Context app=c.getApplicationContext();
            new Thread(()->{try{restore(app);}finally{pending.finish();}},"smart-notes-restore").start();
            return;
        }
        if(!ACTION.equals(intent.getAction())||intent.getData()==null)return;
        java.util.List<String> segments=intent.getData().getPathSegments();
        if(segments.size()!=2||!validLanguage(segments.get(0)))return;
        String lang=segments.get(0),id=segments.get(1);
        if(!id.matches("[0-9a-f]{64}"))return;
        new android.util.AtomicFile(registry(c,lang,id)).delete();
        if(!allowed(c))return;
        try{
            JSONArray reminders=readNotes(c,lang);
            if(reminders==null)return;
            for(int i=0;i<reminders.length();i++){
                JSONObject r=reminders.optJSONObject(i);if(r==null)continue;
                String title=r.optString("title",""),iso=r.optString("datetime",""),text=r.optString("text","");
                // A deleted or edited reminder cannot produce an obsolete notification.
                if(!id.equals(identity(lang,title,iso,text)))continue;
                NotificationManager n=c.getSystemService(NotificationManager.class);if(n==null)return;
                n.createNotificationChannel(new NotificationChannel(CHANNEL,"Smart Notes reminders",NotificationManager.IMPORTANCE_DEFAULT));
                Intent open=new Intent(c,SmartNotesActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse("dedsec-module:"+SmartNotesActivity.class.getName())).putExtra("launcher_language",lang).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
                PendingIntent tap=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                Notification notification=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(tap).build();
                n.notify(id,827,notification);return;
            }
        }catch(Exception ignored){}
    }
}
