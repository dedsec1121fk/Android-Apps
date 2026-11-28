package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import java.util.UUID;

/** Optional pairing reply while Android's own pairing dialog stays open.
 * No commands, host addresses or settings changes are accepted from the reply.
 * Pairing is explicitly started by the local user and expires after 5 minutes.
 */
public final class GhostPairingNotification extends BroadcastReceiver {
    private static final String CHANNEL="ghost_pairing_v1", PIN="ghost_pairing_pin", TOKEN="ghost_pairing_token";
    private static final String PREF="ghost_pairing_notification_v1";
    private static final int ID=7421;
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    private static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
    private static boolean greek(Context c){return "el".equals(LauncherLanguage.wrap(c).getResources().getConfiguration().getLocales().get(0).getLanguage());}
    private static String t(Context c,String en,String el){return greek(c)?el:en;}
    private static Notification.Builder builder(Context c){
        NotificationManager nm=manager(c);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Ghost Mode pairing",NotificationManager.IMPORTANCE_HIGH));
        return new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_lock)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setShowWhen(false).setLocalOnly(true);
    }
    static boolean start(Context c){
        if(Build.VERSION.SDK_INT<30)return false;
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager nm=manager(c);if(nm==null||!nm.areNotificationsEnabled())return false;
        String token=UUID.randomUUID().toString();
        if(!prefs(c).edit().putString(TOKEN,token).putLong("expires",SystemClock.elapsedRealtime()+300000L).commit())return false;
        Intent reply=new Intent(c,GhostPairingNotification.class).setAction("com.dedsec.applauncher.GHOST_PAIR_REPLY").putExtra(TOKEN,token);
        int flags=PendingIntent.FLAG_CANCEL_CURRENT;
        if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
        PendingIntent pending=PendingIntent.getBroadcast(c,ID,reply,flags);
        RemoteInput input=new RemoteInput.Builder(PIN).setLabel(t(c,"Six-digit code","Εξαψήφιος κωδικός")).build();
        Notification.Action action=new Notification.Action.Builder(null,t(c,"Enter code","Εισαγωγή κωδικού"),pending).addRemoteInput(input).build();
        nm.notify(ID,builder(c).setContentTitle(t(c,"Pair Ghost Mode","Σύζευξη Ghost Mode"))
            .setContentText(t(c,"Keep Android's pairing dialog open; reply here with its code.","Διατήρησε ανοιχτό το παράθυρο σύζευξης Android και απάντησε εδώ με τον κωδικό."))
            .addAction(action).setTimeoutAfter(300000L).setAutoCancel(false).build());
        return true;
    }
    static String consumeResult(Context c){
        String result=prefs(c).getString("result","");
        if(!result.isEmpty())prefs(c).edit().remove("result").apply();
        return result;
    }
    @Override public void onReceive(Context c,Intent intent){
        if(!"com.dedsec.applauncher.GHOST_PAIR_REPLY".equals(intent.getAction()))return;
        SharedPreferences p=prefs(c);
        String expected=p.getString(TOKEN,""),received=intent.getStringExtra(TOKEN);
        long now=SystemClock.elapsedRealtime(),expires=p.getLong("expires",0);
        if(expected.isEmpty()||!expected.equals(received)||expires<now||expires-now>300000L)return;
        KeyguardManager km=c.getSystemService(KeyguardManager.class);
        if(km!=null&&km.isDeviceLocked())return;
        android.os.Bundle values=RemoteInput.getResultsFromIntent(intent);
        CharSequence value=values==null?null:values.getCharSequence(PIN);
        if(value==null||!value.toString().matches("[0-9]{6}"))return;
        if(!p.edit().remove(TOKEN).remove("expires").commit())return;
        manager(c).cancel(ID);
        PendingResult async=goAsync();
        Context app=c.getApplicationContext();
        new GhostLocalPrivacy(app).submitPairOnly(value.toString(),result->{
            try{
                prefs(app).edit().putString("result",result).commit();
                Intent reopen=new Intent(app,GhostModeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent open=PendingIntent.getActivity(app,ID,reopen,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                manager(app).notify(ID,builder(app).setContentTitle(t(app,"Ghost Mode pairing","Σύζευξη Ghost Mode"))
                    .setContentText("PAIR_ONLY_OK".equals(result)?t(app,"Paired. Open Ghost Mode and press ON.","Έγινε σύζευξη. Άνοιξε Ghost Mode και πάτησε ON."):t(app,"Pairing failed. Reopen Ghost Mode and retry.","Αποτυχία σύζευξης. Άνοιξε Ghost Mode και δοκίμασε ξανά."))
                    .setContentIntent(open).setAutoCancel(true).build());
            }finally{async.finish();}
        });
    }
}
