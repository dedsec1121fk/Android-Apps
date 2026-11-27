package com.dedsec.applauncher;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.*;
import android.os.*;
import android.content.pm.ServiceInfo;

/** Optional, visible camera reservation; opens a device but never creates
 * a capture session, records, takes pictures, or consumes camera frames.
 * Android may preempt this reservation at any time. This is not sensor privacy. */
public final class GhostCameraReservationService extends Service {
    private static final String CHANNEL="ghost_camera_reservation";
    private static final int ID=7132;
    private static volatile String state="OFF";
    private CameraDevice camera;
    private HandlerThread worker;
    private volatile boolean stopping;
    public static String state(){return state;}
    @Override public IBinder onBind(Intent intent){return null;}
    private void notificationChannel(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Ghost camera reservation",NotificationManager.IMPORTANCE_LOW));
    }
    private Notification notification(){
        Intent stop=new Intent(this,GhostCameraReservationService.class).setAction("stop");
        PendingIntent release=PendingIntent.getService(this,1,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent open=new Intent(this,GhostModeActivity.class);
        PendingIntent settings=PendingIntent.getActivity(this,2,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("Ghost Mode — camera reservation")
            .setContentText("Experimental; Android may preempt. No images captured.")
            .setContentIntent(settings).setOngoing(true)
            .addAction(new Notification.Action.Builder(null,"Release camera",release).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null||"stop".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){state="PERMISSION_REQUIRED";stopSelf();return START_NOT_STICKY;}
        if(worker!=null)return START_NOT_STICKY;
        try{
            notificationChannel();
            if(Build.VERSION.SDK_INT>=29)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(ID,notification());
            state="STARTING";
            stopping=false;
            worker=new HandlerThread("GhostCameraReservation");worker.start();
            Handler handler=new Handler(worker.getLooper());
            handler.post(this::openCamera);
        }catch(RuntimeException ex){state="UNAVAILABLE";stopSelf();}
        return START_NOT_STICKY;
    }
    @android.annotation.SuppressLint("MissingPermission")
    private void openCamera(){
        if(stopping)return;
        try{
            CameraManager manager=getSystemService(CameraManager.class);
            String[] ids=manager.getCameraIdList();
            if(ids.length==0){state="NO_CAMERA";stopSelf();return;}
            String chosen=ids[0];
            for(String id:ids){
                Integer facing=manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if(facing!=null&&facing==CameraCharacteristics.LENS_FACING_BACK){chosen=id;break;}
            }
            manager.openCamera(chosen,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice device){
                    if(stopping){device.close();return;}
                    camera=device;state="RESERVED_ONE_CAMERA";
                }
                @Override public void onDisconnected(CameraDevice device){device.close();camera=null;state="PREEMPTED";stopSelf();}
                @Override public void onError(CameraDevice device,int error){device.close();camera=null;state="UNAVAILABLE";stopSelf();}
            },new Handler(worker.getLooper()));
        }catch(CameraAccessException|RuntimeException ex){state="UNAVAILABLE";stopSelf();}
    }
    @Override public void onDestroy(){
        stopping=true;
        if(camera!=null){camera.close();camera=null;}
        if(worker!=null){worker.quitSafely();worker=null;}
        if("RESERVED_ONE_CAMERA".equals(state)||"STARTING".equals(state))state="OFF";
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
