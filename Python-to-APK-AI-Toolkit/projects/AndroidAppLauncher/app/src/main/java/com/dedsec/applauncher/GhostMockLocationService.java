package com.dedsec.applauncher;
import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import java.security.SecureRandom;

/** Developer-options mock provider for explicit user testing. Android marks these fixes as mock. */
public final class GhostMockLocationService extends Service {
    private static final String CHANNEL="dedsec_mock_location";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LocationManager manager;
    private boolean installed;
    private double latitude,longitude;
    private final Runnable tick=new Runnable(){public void run(){
        if(!installed)return;
        try{
            Location location=new Location(LocationManager.GPS_PROVIDER);
            location.setLatitude(latitude);location.setLongitude(longitude);
            location.setAltitude(0);location.setAccuracy(20);
            location.setTime(System.currentTimeMillis());location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            manager.setTestProviderLocation(LocationManager.GPS_PROVIDER,location);
            handler.postDelayed(this,2000);
        }catch(RuntimeException error){stopSelf();}
    }};
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(installed)return START_NOT_STICKY;
        try{
            NotificationManager notifications=getSystemService(NotificationManager.class);
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"Mock location testing",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,94,new Intent(this,GhostMockLocationService.class).setAction("stop"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            SecureRandom random=new SecureRandom();
            latitude=-60+random.nextDouble()*120;longitude=-180+random.nextDouble()*360;
            Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("DedSec mock GPS • test location").setContentText(String.format(java.util.Locale.ROOT,"%.4f, %.4f — simulated",latitude,longitude))
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
            startForeground(941,n);
            manager=getSystemService(LocationManager.class);
            manager.addTestProvider(LocationManager.GPS_PROVIDER,false,true,false,false,true,true,true,android.location.Criteria.POWER_LOW,android.location.Criteria.ACCURACY_FINE);
            installed=true;
            manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER,true);
            getSharedPreferences("ghost_mock",0).edit().putBoolean("active",true).putString("coordinates",String.format(java.util.Locale.ROOT,"%.4f, %.4f",latitude,longitude)).apply();
            tick.run();
        }catch(RuntimeException error){
            getSharedPreferences("ghost_mock",0).edit().putString("error","Select DedSec as mock location app, allow location permission and enable location.").apply();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        handler.removeCallbacksAndMessages(null);
        if(installed&&manager!=null)try{manager.removeTestProvider(LocationManager.GPS_PROVIDER);}catch(RuntimeException ignored){}
        installed=false;getSharedPreferences("ghost_mock",0).edit().putBoolean("active",false).remove("coordinates").apply();
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
