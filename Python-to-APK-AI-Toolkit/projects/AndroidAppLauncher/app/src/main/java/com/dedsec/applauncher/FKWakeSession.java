package com.dedsec.applauncher;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

/** Opt-in, visible home-screen wake session. No recording storage, network
 * fallback, background service, or startup permission request. */
final class FKWakeSession {
    private final Activity activity;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private SpeechRecognizer recognizer;
    private boolean active;
    private long deadline;
    private String language;
    private int failures;
    FKWakeSession(Activity activity,Runnable changed){
        this.activity=activity;this.changed=changed;
    }
    static boolean available(Activity a){
        return Build.VERSION.SDK_INT>=31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(a);
    }
    boolean active(){return active;}
    void start(String language){
        stop();
        if(!available(activity) || !activity.hasWindowFocus() ||
            activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                !=PackageManager.PERMISSION_GRANTED)return;
        this.language=language;deadline=SystemClock.elapsedRealtime()+180000;
        active=true;failures=0;changed.run();
        handler.postDelayed(this::stop,180000);
        listen();
    }
    void stop(){
        active=false;handler.removeCallbacksAndMessages(null);
        if(recognizer!=null){
            SpeechRecognizer old=recognizer;recognizer=null;
            try{old.cancel();old.destroy();}catch(RuntimeException ignored){}
        }
        changed.run();
    }
    private void listen(){
        if(!active || !activity.hasWindowFocus() ||
            SystemClock.elapsedRealtime()>=deadline ||
            activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                !=PackageManager.PERMISSION_GRANTED){stop();return;}
        try{
            final SpeechRecognizer current=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
            recognizer=current;
            current.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onPartialResults(Bundle b){}
                public void onEvent(int type,Bundle b){}
                public void onResults(Bundle b){
                    if(!active||recognizer!=current)return;
                    ArrayList<String> matches=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String command=matches==null||matches.isEmpty()?null:FKLocalIntents.wakeCommand(matches.get(0));
                    if(command!=null){
                        stop();
                        Intent i=new Intent(activity,FKAssistantActivity.class);
                        i.putExtra("fk_wake_voice",true);
                        i.putExtra("fk_wake_language",language);
                        if(!command.isEmpty())i.putExtra("fk_wake_command",command);
                        activity.startActivity(i);return;
                    }
                    failures=0;retry(current,900);
                }
                public void onError(int code){
                    if(!active||recognizer!=current)return;
                    if(code==SpeechRecognizer.ERROR_NO_MATCH ||
                        code==SpeechRecognizer.ERROR_SPEECH_TIMEOUT){retry(current,1200);return;}
                    if(++failures>=2){stop();return;}
                    retry(current,2500);
                }
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            request.putExtra(RecognizerIntent.EXTRA_LANGUAGE,language);
            request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            request.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            current.startListening(request);
        }catch(RuntimeException ex){stop();}
    }
    private void retry(SpeechRecognizer current,long delay){
        if(recognizer!=current)return;
        recognizer=null;
        try{current.destroy();}catch(RuntimeException ignored){}
        if(active)handler.postDelayed(this::listen,delay);
    }
}
