package com.dedsec.applauncher;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import java.util.ArrayList;

/** User-started microphone foreground service. No network recognition, recordings,
 * boot receiver, wake lock, or resident language model. Android can stop this service. */
public final class FKBackgroundWakeService extends Service {
    private static final String CHANNEL="fk_wake_local", WAKE_CHANNEL="fk_wake_request";
    static final String LISTEN_WHILE_ASLEEP="fk_listen_while_asleep";
    private static final String STOP="fk.stop", SUSPEND="fk.suspend", RESUME="fk.resume";
    private static final int ONGOING=6421, REQUEST=6422;
    private static volatile boolean running;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable listenTask=this::listen;
    private SharedPreferences launcherPreferences;
    private final SharedPreferences.OnSharedPreferenceChangeListener sleepPreference=(preferences,key)->{
        if(LISTEN_WHILE_ASLEEP.equals(key))syncListening();
    };
    private final BroadcastReceiver screenEvents=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){syncListening();}
    };
    private SpeechRecognizer recognizer;
    private String language="en-US";
    private boolean suspended, waiting;
    private int failures;
    private final Runnable watchdog=()->{if(recognizer!=null)retry(recognizer,250);};
    static boolean running(){return running;}
    static void suspendForAssistant(Context c,boolean suspend){
        if(!running)return;
        try{c.startService(new Intent(c,FKBackgroundWakeService.class).setAction(suspend?SUSPEND:RESUME));}catch(RuntimeException ignored){}
    }
    private boolean greek(){return "el-GR".equals(language);}
    private String t(String en,String el){return greek()?el:en;}
    private NotificationManager manager(){return getSystemService(NotificationManager.class);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        launcherPreferences=getSharedPreferences(HomeActivity.PREF,MODE_PRIVATE);
        launcherPreferences.registerOnSharedPreferenceChangeListener(sleepPreference);
        IntentFilter screenFilter=new IntentFilter(Intent.ACTION_SCREEN_ON);
        screenFilter.addAction(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenEvents,screenFilter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenEvents,screenFilter);
    }
    private boolean screenAllowsListening(){
        PowerManager power=getSystemService(PowerManager.class);
        return launcherPreferences.getBoolean(LISTEN_WHILE_ASLEEP,false)
            ||power==null||power.isInteractive();
    }
    private void syncListening(){
        if(!running)return;
        if(screenAllowsListening()){
            if(recognizer==null)schedule(300);
        }else{
            handler.removeCallbacks(listenTask);
            closeRecognizer();
        }
        update();
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        String action=i==null?null:i.getAction();
        if(STOP.equals(action)){stopSelf();return START_NOT_STICKY;}
        if(SUSPEND.equals(action)||RESUME.equals(action)){
            if(!running){stopSelf();return START_NOT_STICKY;}
            suspended=SUSPEND.equals(action);waiting=false;handler.removeCallbacksAndMessages(null);closeRecognizer();manager().cancel(REQUEST);
            if(!suspended)schedule(900);
            update();return START_NOT_STICKY;
        }
        if(i==null||Build.VERSION.SDK_INT<31||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED
            ||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)||!manager().areNotificationsEnabled()){
            stopSelf();return START_NOT_STICKY;
        }
        String lang=i.getStringExtra("language");language="el-GR".equals(lang)?"el-GR":"en-US";
        manager().createNotificationChannel(new NotificationChannel(CHANNEL,"FK local microphone",NotificationManager.IMPORTANCE_LOW));
        manager().createNotificationChannel(new NotificationChannel(WAKE_CHANNEL,"FK wake requests",NotificationManager.IMPORTANCE_HIGH));
        try{startForeground(ONGOING,notification());}catch(RuntimeException e){stopSelf();return START_NOT_STICKY;}
        running=true;suspended=false;waiting=false;failures=0;FKWakeSession.changed();handler.removeCallbacksAndMessages(null);closeRecognizer();schedule(100);
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,FKBackgroundWakeService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,FKAssistantActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String status=t("Local microphone · say Hey FK","Τοπικό μικρόφωνο · πες Γεια FK");
        if(suspended||waiting)status=t("Paused during request","Παύση κατά την εντολή");
        else if(!screenAllowsListening())status=t("Paused while screen is off","Παύση όσο η οθόνη είναι κλειστή");
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(t("FK background wake listening","FK ακρόαση στο παρασκήνιο"))
            .setContentText(status)
            .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open).addAction(android.R.drawable.ic_menu_close_clear_cancel,t("Stop","Διακοπή"),stop).build();
    }
    private void update(){if(running)try{manager().notify(ONGOING,notification());}catch(RuntimeException ignored){}}
    private void schedule(long delay){
        handler.removeCallbacks(listenTask);
        if(running&&!suspended&&!waiting&&screenAllowsListening())handler.postDelayed(listenTask,delay);
    }
    private void closeRecognizer(){handler.removeCallbacks(watchdog);SpeechRecognizer old=recognizer;recognizer=null;if(old!=null)try{old.cancel();old.destroy();}catch(RuntimeException ignored){}}
    private void retry(SpeechRecognizer source,long delay){if(recognizer!=source)return;closeRecognizer();schedule(delay);}
    private void listen(){
        if(!running||suspended||waiting||recognizer!=null||!screenAllowsListening())return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!manager().areNotificationsEnabled()){stopSelf();return;}
        try{
            SpeechRecognizer current=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);recognizer=current;
            current.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] bytes){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int e,Bundle b){}
                public void onResults(Bundle b){
                    if(recognizer!=current||!running)return;
                    ArrayList<String> results=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(results!=null)for(String raw:results)if(FKLocalIntents.wakeCommand(raw)!=null){failures=0;deliver(raw);return;}
                    failures=0;retry(current,850);
                }
                public void onError(int e){
                    if(recognizer!=current||!running)return;
                    if(e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){failures=0;retry(current,1200);return;}
                    if(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS||++failures>=5){stopSelf();return;}
                    retry(current,Math.min(30000L,2000L*(1L<<failures)));
                }
            });
            Intent input=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            input.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            input.putExtra(RecognizerIntent.EXTRA_LANGUAGE,language);
            input.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            input.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            input.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,5);
            current.startListening(input);handler.postDelayed(watchdog,20000);
        }catch(RuntimeException e){closeRecognizer();if(++failures>=5)stopSelf();else schedule(5000);}
    }
    private void deliver(String raw){
        closeRecognizer();waiting=true;update();
        Intent open=new Intent(this,FKAssistantActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("fk_wake_voice",true).putExtra("fk_wake_language",language).putExtra("fk_wake_command",raw);
        if(FKWakeSession.homeVisible()){
            try{
                startActivity(open);
                handler.postDelayed(()->{if(waiting&&!suspended)postRequest(open);},1200);
            }catch(RuntimeException ignored){postRequest(open);}
        }else postRequest(open);
        // Background activity starts are restricted. A notification tap is the
        // explicit continuation; never run a cloud request from this service.
        handler.postDelayed(()->{if(waiting&&!suspended){waiting=false;manager().cancel(REQUEST);update();schedule(800);}},30000);
    }
    private void postRequest(Intent open){
        PendingIntent request=PendingIntent.getActivity(this,3,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_ONE_SHOT);
        manager().notify(REQUEST,new Notification.Builder(this,WAKE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(t("FK heard the wake phrase","Το FK άκουσε τη φράση"))
            .setContentText(t("Tap to continue privately","Πάτησε για ιδιωτική συνέχεια")).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(request).setAutoCancel(true).build());
    }
    @Override public void onDestroy(){
        running=false;
        unregisterReceiver(screenEvents);
        launcherPreferences.unregisterOnSharedPreferenceChangeListener(sleepPreference);
        handler.removeCallbacksAndMessages(null);
        closeRecognizer();
        manager().cancel(REQUEST);
        stopForeground(STOP_FOREGROUND_REMOVE);
        FKWakeSession.changed();
        super.onDestroy();
    }
}
