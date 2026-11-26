package com.dedsec.applauncher;
import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.speech.SpeechRecognizer;
import java.lang.ref.WeakReference;

/** UI controller only; microphone lifecycle belongs to the opt-in foreground service. */
final class FKWakeSession {
    private final Activity activity;
    private final Runnable changed;
    private static WeakReference<FKWakeSession> controller=new WeakReference<>(null);
    private static volatile boolean homeVisible;
    FKWakeSession(Activity activity,Runnable changed){this.activity=activity;this.changed=changed;controller=new WeakReference<>(this);}
    static boolean available(Activity a){return Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(a);}
    static void setHomeVisible(boolean value){homeVisible=value;}
    static boolean homeVisible(){return homeVisible;}
    static void changed(){FKWakeSession s=controller.get();if(s!=null&&!s.activity.isDestroyed())s.activity.runOnUiThread(s.changed);}
    boolean active(){return FKBackgroundWakeService.running();}
    void start(String language){
        if(!available(activity)||!activity.hasWindowFocus())return;
        try{activity.startForegroundService(new Intent(activity,FKBackgroundWakeService.class).putExtra("language",language));}
        catch(RuntimeException e){android.widget.Toast.makeText(activity,"FK listening could not start",android.widget.Toast.LENGTH_LONG).show();}
    }
    void stop(){activity.stopService(new Intent(activity,FKBackgroundWakeService.class));}
}
