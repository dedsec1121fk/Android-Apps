package com.dedsec.terminal;

import android.app.*;
import android.content.*;
import android.hardware.*;
import android.hardware.camera2.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.speech.RecognizerIntent;
import android.view.WindowManager;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;

/** Local and foreground-only device integrations. No external broadcast command endpoint. */
final class DeviceApi implements AutoCloseable {
    private final TerminalActivity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile boolean closed;
    private volatile CompletableFuture<Intent> selection;
    private int request=16000;
    private CompletableFuture<Boolean> cameraPermission;
    private MediaPlayer player;
    private String track,torch;
    final DocumentApi documents;
    final NearbyApi nearby;
    final KeyApi keys;

    DeviceApi(TerminalActivity a){activity=a;documents=new DocumentApi(this,a);nearby=new NearbyApi(this,a);keys=new KeyApi(this);}
    String t(String en,String el){return activity.t(en,el);}
    static void require(boolean valid){if(!valid)throw new IllegalArgumentException();}
    <T>T foreground(Callable<T> action)throws Exception{
        CompletableFuture<T> task=new CompletableFuture<>();
        ui.post(()->{
            if(closed||activity.isFinishing()||!activity.hasWindowFocus()||task.isDone()){task.cancel(false);return;}
            try{task.complete(action.call());}catch(Exception e){task.completeExceptionally(e);}
        });
        try{return task.get(4,TimeUnit.SECONDS);}
        finally{task.cancel(false);}
    }
    void confirm(String command,String message)throws Exception{
        CompletableFuture<Boolean> decision=new CompletableFuture<>();
        foreground(()->{
            AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("DedSec · "+command)
                .setMessage(message).setPositiveButton(android.R.string.ok,(d,w)->decision.complete(true))
                .setNegativeButton(android.R.string.cancel,(d,w)->decision.complete(false))
                .setOnCancelListener(d->decision.complete(false)).show();
            decision.whenComplete((v,e)->ui.post(()->{if(dialog.isShowing())dialog.dismiss();}));
            return null;
        });
        try{if(!decision.get(27,TimeUnit.SECONDS))throw new CancellationException();}
        finally{decision.cancel(false);}
        // Ensure the confirmation window has given focus back to Terminal.
        Thread.sleep(200);
    }
    Intent pick(Intent intent)throws Exception{
        CompletableFuture<Intent> response=new CompletableFuture<>();
        foreground(()->{
            selection=response;
            if(++request>=30000)request=16000;
            activity.startActivityForResult(intent,request);
            return null;
        });
        try{return response.get(34,TimeUnit.SECONDS);}
        finally{response.cancel(false);if(selection==response)selection=null;}
    }
    boolean picked(int code,int result,Intent data){
        CompletableFuture<Intent> pending=selection;
        if(pending==null||request!=code)return false;
        if(result==Activity.RESULT_OK)pending.complete(data);
        else pending.cancel(false);
        return true;
    }
    private void allowCamera()throws Exception{
        if(activity.checkSelfPermission(android.Manifest.permission.CAMERA)==0)return;
        CompletableFuture<Boolean> permission=new CompletableFuture<>();
        foreground(()->{
            cameraPermission=permission;
            activity.requestPermissions(new String[]{android.Manifest.permission.CAMERA},781);
            return null;
        });
        try{if(!permission.get(15,TimeUnit.SECONDS))throw new SecurityException();}
        finally{permission.cancel(false);}
        Thread.sleep(240);
    }
    boolean permission(int code,int[] results){
        if(code!=781)return nearby.permission(code);
        if(cameraPermission!=null)cameraPermission.complete(results.length>0&&results[0]==0);
        return true;
    }
    private void turnOff(){
        if(torch!=null){
            try{activity.getSystemService(CameraManager.class).setTorchMode(torch,false);}
            catch(Exception ignored){}
            torch=null;
        }
    }
    void paused(){turnOff();nearby.stop();}
    private void stopPlayer(){
        if(player!=null){player.release();player=null;track=null;}
    }
    @Override public void close(){
        closed=true;
        turnOff();stopPlayer();nearby.close();
        if(selection!=null)selection.cancel(false);
        if(cameraPermission!=null)cameraPermission.cancel(false);
    }
    private String audio()throws Exception{
        AudioManager m=activity.getSystemService(AudioManager.class);
        return new JSONObject().put("PROPERTY_OUTPUT_SAMPLE_RATE",m.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
            .put("PROPERTY_OUTPUT_FRAMES_PER_BUFFER",m.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER))
            .put("AUDIOTRACK_SAMPLE_RATE",AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC))
            .put("BLUETOOTH_A2DP_IS_ON",m.isBluetoothA2dpOn()).put("WIREDHEADSET_IS_CONNECTED",m.isWiredHeadsetOn()).toString();
    }
    private String cameras()throws Exception{
        CameraManager service=activity.getSystemService(CameraManager.class);
        JSONArray result=new JSONArray();
        for(String id:service.getCameraIdList()){
            CameraCharacteristics c=service.getCameraCharacteristics(id);
            Integer face=c.get(CameraCharacteristics.LENS_FACING);
            JSONArray sizes=new JSONArray(),focal=new JSONArray();
            android.hardware.camera2.params.StreamConfigurationMap map=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            android.util.Size[] jpeg=map==null?null:map.getOutputSizes(android.graphics.ImageFormat.JPEG);
            if(jpeg!=null)for(android.util.Size size:jpeg)
                sizes.put(new JSONObject().put("width",size.getWidth()).put("height",size.getHeight()));
            float[] lengths=c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if(lengths!=null)for(float value:lengths)focal.put(value);
            result.put(new JSONObject().put("id",id).put("facing",face==null?"unknown":face==0?"front":face==1?"back":"external")
                .put("jpeg_output_sizes",sizes).put("focal_lengths",focal)
                .put("flash_available",Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))));
        }
        return result.toString();
    }
    private String controlPlayer(List<String> args)throws Exception{
        require(!args.isEmpty());
        String cmd=args.get(0);
        if(cmd.equals("play")&&args.size()==2){
            File home=new File(activity.getFilesDir(),"dedsec-os/workspace").getCanonicalFile();
            File src=new File(args.get(1));
            File file=(src.isAbsolute()?src:new File(home,args.get(1))).getCanonicalFile();
            require(file.toString().startsWith(home+File.separator)&&file.isFile());
            confirm("termux-media-player",t("Play file ","Αναπαραγωγή αρχείου ")+file.getName());
            MediaPlayer fresh=new MediaPlayer();
            try{
                try(FileInputStream in=new FileInputStream(file)){fresh.setDataSource(in.getFD());}
                fresh.prepare();
                return foreground(()->{
                    stopPlayer();
                    fresh.setOnCompletionListener(mp->ui.post(()->{if(player==mp)stopPlayer();}));
                    fresh.start();player=fresh;track=file.getName();
                    return "Playing "+track;
                });
            }catch(Exception e){fresh.release();throw e;}
        }
        require(args.size()==1);
        return foreground(()->{
            if(cmd.equals("stop")){stopPlayer();return "Stopped";}
            if(player==null)return "No track currently playing";
            if(cmd.equals("play"))player.start();
            else if(cmd.equals("pause"))player.pause();
            else require(cmd.equals("info"));
            return (player.isPlaying()?"Playing ":"Paused ")+track+" · "+player.getCurrentPosition()+"/"+player.getDuration()+" ms";
        });
    }
    private String sensor(List<String> args)throws Exception{
        int wanted=1,interval=200;
        String filter=null;
        for(int i=0;i<args.size();i++){
            String flag=args.get(i);require(i+1<args.size());
            String value=args.get(++i);
            switch(flag){
                case "-s":filter=value.toLowerCase(Locale.ROOT);break;
                case "-n":wanted=Integer.parseInt(value);break;
                case "-d":interval=Integer.parseInt(value);break;
                default:throw new IllegalArgumentException();
            }
        }
        require(filter!=null&&!filter.isEmpty()&&wanted>=1&&wanted<=25&&interval>=20&&interval<=3000&&wanted*interval<=12000);
        SensorManager mgr=activity.getSystemService(SensorManager.class);
        Sensor found=null;
        for(Sensor s:mgr.getSensorList(Sensor.TYPE_ALL)){
            if(s.getName().toLowerCase(Locale.ROOT).contains(filter)||s.getStringType().toLowerCase(Locale.ROOT).contains(filter)){
                found=s;break;
            }
        }
        require(found!=null);
        Sensor target=found;
        int count=wanted,delay=interval;
        CompletableFuture<String> result=new CompletableFuture<>();
        SensorEventListener listener=new SensorEventListener(){
            int samples;
            final List<String> rows=new ArrayList<>();
            long last;
            @Override public void onAccuracyChanged(Sensor s,int value){}
            @Override public void onSensorChanged(SensorEvent event){
                if(closed||!activity.hasWindowFocus()){result.cancel(false);return;}
                if(result.isDone()||event.timestamp-last<delay*1000000L)return;
                last=event.timestamp;
                try{
                    JSONArray values=new JSONArray();
                    for(float v:event.values)values.put(Float.isFinite(v)?(Object)v:JSONObject.NULL);
                    rows.add(new JSONObject().put(target.getName(),new JSONObject().put("values",values)).toString());
                    if(++samples>=count)result.complete(String.join("\n",rows));
                }catch(Exception e){result.completeExceptionally(e);}
            }
        };
        try{
            if(!foreground(()->mgr.registerListener(listener,target,Math.min(delay,1000)*1000,ui)))throw new IOException();
            return result.get(16,TimeUnit.SECONDS);
        }finally{result.cancel(false);mgr.unregisterListener(listener);}
    }
    private String authorize(List<String> args)throws Exception{
        if(Build.VERSION.SDK_INT<28)throw new UnsupportedOperationException();
        String title=t("Confirm in Terminal","Επιβεβαίωση στο Terminal"),description="",subtitle="";
        for(int i=0;i<args.size();i+=2){
            require(i+1<args.size());
            String value=args.get(i+1);
            require(value.length()<180);
            switch(args.get(i)){
                case "-t":title=value;break;
                case "-d":description=value;break;
                case "-s":subtitle=value;break;
                case "-c":break;
                default:throw new IllegalArgumentException();
            }
        }
        android.hardware.biometrics.BiometricPrompt.Builder prompt=new android.hardware.biometrics.BiometricPrompt.Builder(activity)
            .setTitle("DedSec · "+title).setSubtitle(subtitle).setDescription(description);
        CompletableFuture<String> result=new CompletableFuture<>();
        CancellationSignal cancel=new CancellationSignal();
        try{
            foreground(()->{
                Executor executor=activity.getMainExecutor();
                prompt.setNegativeButton(activity.getString(android.R.string.cancel),executor,(d,w)->result.cancel(false))
                    .build().authenticate(cancel,executor,new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                        @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult auth){
                            result.complete("{\"auth_result\":\"AUTH_RESULT_SUCCESS\"}");
                        }
                        @Override public void onAuthenticationError(int code,CharSequence reason){
                            result.completeExceptionally(new IOException(reason.toString()));
                        }
                    });
                return null;
            });
            return result.get(33,TimeUnit.SECONDS);
        }finally{cancel.cancel();}
    }
    private String infrared(String name,List<String> args)throws Exception{
        android.hardware.ConsumerIrManager service=activity.getSystemService(android.hardware.ConsumerIrManager.class);
        if(name.endsWith("frequencies")){
            require(args.isEmpty());
            JSONArray ranges=new JSONArray();
            if(service!=null&&service.hasIrEmitter()){
                android.hardware.ConsumerIrManager.CarrierFrequencyRange[] caps=service.getCarrierFrequencies();
                if(caps!=null)for(android.hardware.ConsumerIrManager.CarrierFrequencyRange cap:caps)
                    ranges.put(new JSONObject().put("min",cap.getMinFrequency()).put("max",cap.getMaxFrequency()));
            }
            return ranges.toString();
        }
        if(service==null||!service.hasIrEmitter())throw new UnsupportedOperationException();
        require(args.size()==3&&args.get(0).equals("-f"));
        int hz=Integer.parseInt(args.get(1));
        String[] parts=args.get(2).split(",");
        require(hz>=10000&&hz<=100000&&parts.length>0&&parts.length<=512);
        int[] pattern=new int[parts.length];long duration=0;
        for(int i=0;i<parts.length;i++){
            pattern[i]=Integer.parseInt(parts[i]);require(pattern[i]>0);
            duration+=pattern[i];
        }
        require(duration<=2000000);
        confirm(name,hz+" Hz · "+duration+" µs");
        service.transmit(hz,pattern);
        return "";
    }
    private String notification(String name,List<String> args)throws Exception{
        NotificationManager m=activity.getSystemService(NotificationManager.class);
        String id="terminal-api",title="DedSec Terminal",body="",channel="terminal_tools";
        boolean once=false;
        if(name.endsWith("-remove")){
            require(args.size()<=1);
            if(!args.isEmpty())id="terminal-api-"+args.get(0);
            m.cancel(id.hashCode());
            return "";
        }
        if(name.endsWith("-channel")){
            require(args.size()==2&&args.get(0).equals("-d")&&args.get(1).matches("[a-zA-Z0-9._-]{1,60}"));
            confirm(name,t("Delete Terminal channel ","Διαγραφή καναλιού του Terminal ")+args.get(1));
            m.deleteNotificationChannel("terminal-custom-"+args.get(1));
            return "";
        }
        if(!m.areNotificationsEnabled())throw new IOException();
        if(!args.isEmpty()&&!args.get(0).startsWith("-"))body=String.join(" ",args);
        else while(!args.isEmpty()){
            String flag=args.remove(0);
            if(flag.equals("--alert-once")){once=true;continue;}
            require(!args.isEmpty());
            String value=args.remove(0);
            switch(flag){
                case "--content":case "-c":body=value;break;
                case "--title":case "-t":title=value;break;
                case "--id":case "-i":id="terminal-api-"+value;break;
                case "--channel":require(value.matches("[a-zA-Z0-9._-]{1,60}"));channel="terminal-custom-"+value;break;
                default:throw new IllegalArgumentException();
            }
        }
        require(!body.isEmpty()&&body.length()<=4096&&title.length()<=200);
        confirm(name,title+"\n"+body);
        m.createNotificationChannel(new NotificationChannel(channel,channel.equals("terminal_tools")?"DedSec Terminal":channel.substring(16),
            NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(id.hashCode(),new Notification.Builder(activity,channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(once).build());
        return "";
    }
    File workspaceFile(String path,boolean output)throws Exception{
        File home=new File(activity.getFilesDir(),"dedsec-os/workspace").getCanonicalFile();
        File named=new File(path);
        if(!named.isAbsolute())named=new File(home,path);
        File dest=named.getCanonicalFile();
        require(!path.isEmpty()&&dest.toString().startsWith(home+File.separator)&&dest.getParentFile().isDirectory());
        require(output?!dest.exists()&&!java.nio.file.Files.isSymbolicLink(named.toPath()):dest.isFile());
        return dest;
    }
    private String capture(List<String> args,boolean photo)throws Exception{
        if(photo)require(args.size()==1);
        else require(args.size()==2&&args.get(0).equals("-f"));
        File dest=workspaceFile(args.get(args.size()-1),true);
        if(photo)allowCamera();
        File tmp=File.createTempFile("new-capture-",photo?".jpg":".audio",activity.getCacheDir());
        try{
            if(photo){
                Uri uri=PhotoOutput.issue(activity,tmp);
                int access=Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION;
                try{
                    Intent camera=new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                        .putExtra(android.provider.MediaStore.EXTRA_OUTPUT,uri).addFlags(access);
                    camera.setClipData(ClipData.newRawUri("photo",uri));
                    pick(camera);
                }finally{
                    PhotoOutput.clear(uri);
                    activity.revokeUriPermission(uri,access);
                }
                android.graphics.BitmapFactory.Options info=new android.graphics.BitmapFactory.Options();
                info.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeFile(tmp.toString(),info);
                if(info.outWidth<1||info.outHeight<1)throw new IOException();
            }else{
                Intent result=pick(new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION));
                Uri selected=result==null?null:result.getData();
                if(selected==null||!"content".equals(selected.getScheme()))throw new IOException();
                try(InputStream in=activity.getContentResolver().openInputStream(selected);OutputStream out=new FileOutputStream(tmp)){
                    byte[] data=new byte[32768];long total=0;
                    for(int n;(n=in.read(data))!=-1;){
                        if((total+=n)>64L*1024*1024)throw new IOException();
                        out.write(data,0,n);
                    }
                }
            }
            require(tmp.length()>0&&tmp.length()<=64L*1024*1024);
            // Copy to a fresh inode. An external camera must never retain a handle on the saved file.
            File staged=File.createTempFile("result-",".part",dest.getParentFile());
            try{
                java.nio.file.Files.copy(tmp.toPath(),staged.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                java.nio.file.Files.createLink(dest.toPath(),staged.toPath());
            }finally{staged.delete();}
            return dest.toString();
        }finally{tmp.delete();}
    }
    private String contact()throws Exception{
        Uri source=android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
        Intent result=pick(new Intent(Intent.ACTION_PICK,source));
        Uri uri=result==null?null:result.getData();
        if(uri==null||!"content".equals(uri.getScheme())||!source.getAuthority().equals(uri.getAuthority()))throw new IOException();
        String[] fields={android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER};
        try(android.database.Cursor c=activity.getContentResolver().query(uri,fields,null,null,null)){
            if(c==null||!c.moveToFirst())throw new IOException();
            return new JSONArray().put(new JSONObject().put("name",c.getString(0)).put("number",c.getString(1))).toString();
        }
    }
    private String wallpaper(List<String> args)throws Exception{
        boolean lock=args.remove("-l");
        require(args.size()==2&&args.get(0).equals("-f"));
        File image=workspaceFile(args.get(1),false);
        confirm("termux-wallpaper",(lock?t("Change the lock screen?","Αλλαγή οθόνης κλειδώματος;"):
            t("Change the home wallpaper?","Αλλαγή ταπετσαρίας αρχικής οθόνης;"))+"\n"+image.getName());
        try(InputStream in=new FileInputStream(image)){
            WallpaperManager.getInstance(activity).setStream(in,null,false,lock?WallpaperManager.FLAG_LOCK:WallpaperManager.FLAG_SYSTEM);
        }
        return "";
    }
    private String network()throws Exception{
        ConnectivityManager services=activity.getSystemService(ConnectivityManager.class);
        Network active=services.getActiveNetwork();
        NetworkCapabilities caps=active==null?null:services.getNetworkCapabilities(active);
        boolean connected=caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        JSONObject details=new JSONObject().put("supplicant_state",connected?"COMPLETED":"DISCONNECTED");
        if(connected){
            android.net.wifi.WifiManager wifi=activity.getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
            android.net.wifi.WifiInfo info=wifi.getConnectionInfo();
            if(info!=null)details.put("frequency_mhz",info.getFrequency()).put("link_speed_mbps",info.getLinkSpeed())
                .put("rssi",info.getRssi()).put("ssid",info.getSSID());
            LinkProperties props=services.getLinkProperties(active);
            if(props!=null)for(LinkAddress addr:props.getLinkAddresses())if(addr.getAddress() instanceof java.net.Inet4Address)
                details.put("ip",addr.getAddress().getHostAddress());
        }
        return details.toString();
    }
    private String download(List<String> args)throws Exception{
        String title=null,description="";
        while(args.size()>1){
            String option=args.remove(0);
            String value=args.remove(0);
            if(option.equals("-t"))title=value;
            else if(option.equals("-d"))description=value;
            else throw new IllegalArgumentException();
        }
        require(args.size()==1);
        java.net.URI url=java.net.URI.create(args.get(0));
        require("https".equalsIgnoreCase(url.getScheme())&&url.getHost()!=null&&url.getRawUserInfo()==null);
        Uri uri=Uri.parse(url.toASCIIString());
        if(title==null)title=uri.getLastPathSegment();
        if(title==null||title.isEmpty())title="download";
        require(title.length()<=150&&!title.startsWith(".")&&!title.contains("/")&&!title.contains("\\")&&!title.matches(".*[\\p{Cntrl}].*"));
        confirm("termux-download",uri+"\n\nDownloads/DedSec Terminal/"+title);
        DownloadManager.Request job=new DownloadManager.Request(uri).setTitle(title).setDescription(description)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"DedSec Terminal/"+title);
        return Long.toString(activity.getSystemService(DownloadManager.class).enqueue(job));
    }
    String run(String name,List<String> args)throws Exception{
        if(name.startsWith("termux-saf-")||name.equals("dedsec-saf-revoke"))return documents.run(name,args);
        switch(name){
            case "termux-notification":case "termux-notification-channel":case "termux-notification-remove":return notification(name,args);
            case "termux-location":case "termux-wifi-scaninfo":case "termux-telephony-cellinfo":case "termux-nfc":
                return nearby.run(name,args);
            case "termux-keystore":return keys.run(args);
            case "termux-job-scheduler":return TerminalJob.run(activity,this,args);
            case "termux-fingerprint":return authorize(args);
            case "termux-infrared-frequencies":case "termux-infrared-transmit":return infrared(name,args);
            case "termux-usb":{
                require(args.equals(Collections.singletonList("-l")));
                android.hardware.usb.UsbManager usb=activity.getSystemService(android.hardware.usb.UsbManager.class);
                JSONArray names=new JSONArray();
                if(usb!=null)for(String path:usb.getDeviceList().keySet())names.put(path);
                return names.toString();
            }
            case "termux-telephony-deviceinfo":{
                require(args.isEmpty());
                android.telephony.TelephonyManager phone=activity.getSystemService(android.telephony.TelephonyManager.class);
                if(phone==null)return "{}";
                return new JSONObject().put("network_country_iso",phone.getNetworkCountryIso())
                    .put("network_operator",phone.getNetworkOperator()).put("network_operator_name",phone.getNetworkOperatorName())
                    .put("network_roaming",phone.isNetworkRoaming()).put("phone_type",phone.getPhoneType())
                    .put("sim_country_iso",phone.getSimCountryIso()).put("sim_operator",phone.getSimOperator())
                    .put("sim_operator_name",phone.getSimOperatorName()).put("sim_state",phone.getSimState()).toString();
            }
            case "termux-media-scan":{
                args.remove("-v");
                require(args.size()==1);
                File downloads=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"DedSec Terminal").getCanonicalFile();
                File item=new File(args.get(0));
                item=(item.isAbsolute()?item:new File(downloads,args.get(0))).getCanonicalFile();
                require(item.toString().startsWith(downloads+File.separator)&&item.isFile());
                String path=item.toString();
                CompletableFuture<String> indexed=new CompletableFuture<>();
                MediaScannerConnection.scanFile(activity,new String[]{path},null,
                    (src,uri)->{if(uri!=null)indexed.complete(uri.toString());else indexed.cancel(false);});
                return indexed.get(12,TimeUnit.SECONDS);
            }
            case "termux-camera-photo":return capture(args,true);
            case "termux-microphone-record":return capture(args,false);
            case "termux-contact-list":require(args.isEmpty());return contact();
            case "termux-wallpaper":return wallpaper(args);
            case "termux-wifi-enable":{
                require(args.size()==1&&(args.get(0).equals("true")||args.get(0).equals("false")));
                return foreground(()->{
                    activity.startActivity(new Intent(Build.VERSION.SDK_INT>=29?
                        android.provider.Settings.Panel.ACTION_WIFI:android.provider.Settings.ACTION_WIFI_SETTINGS));
                    return t("Confirm the Wi-Fi change in Android.","Επιβεβαίωσε την αλλαγή Wi-Fi στο Android.");
                });
            }
            case "termux-download":return download(args);
            case "termux-audio-info":require(args.isEmpty());return audio();
            case "termux-camera-info":require(args.isEmpty());return cameras();
            case "termux-sensor":return sensor(args);
            case "termux-media-player":return controlPlayer(args);
            case "termux-wifi-connectioninfo":require(args.isEmpty());return network();
            case "termux-volume":{
                require(args.size()==2);
                int type=Arrays.asList("call","system","ring","music","alarm","notification").indexOf(args.get(0));
                require(type>=0);
                AudioManager audio=activity.getSystemService(AudioManager.class);
                int level=Integer.parseInt(args.get(1));
                require(level>=0&&level<=audio.getStreamMaxVolume(type));
                confirm(name,String.join(" ",args));
                return foreground(()->{audio.setStreamVolume(type,level,AudioManager.FLAG_SHOW_UI);return "";});
            }
            case "termux-brightness":{
                require(args.size()==1);
                boolean auto=args.get(0).equalsIgnoreCase("auto");
                int level=auto?0:Integer.parseInt(args.get(0));
                require(level>=0&&level<=255);
                return foreground(()->{
                    WindowManager.LayoutParams p=activity.getWindow().getAttributes();
                    p.screenBrightness=auto?WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE:Math.max(0.02f,level/255f);
                    activity.getWindow().setAttributes(p);
                    return "";
                });
            }
            case "termux-torch":{
                require(args.size()==1);
                if(args.get(0).equals("off"))return foreground(()->{turnOff();return "";});
                require(args.get(0).equals("on"));
                allowCamera();
                return foreground(()->{
                    CameraManager cameras=activity.getSystemService(CameraManager.class);
                    for(String id:cameras.getCameraIdList())if(Boolean.TRUE.equals(cameras.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){
                        cameras.setTorchMode(id,true);torch=id;return "";
                    }
                    throw new IOException();
                });
            }
            case "termux-speech-to-text":{
                require(args.isEmpty()||args.equals(Collections.singletonList("-p")));
                Intent result=pick(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM));
                ArrayList<String> words=result.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if(words==null||words.isEmpty())throw new IOException();
                return words.get(0);
            }
            case "termux-telephony-call":{
                require(args.size()==1&&args.get(0).matches("[+0-9][0-9 -]{1,28}"));
                return foreground(()->{activity.startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",args.get(0),null)));return "";});
            }
            case "termux-sms-send":{
                require(args.size()==3&&args.get(0).equals("-n")&&args.get(1).matches("[+0-9][0-9 -]{1,28}"));
                return foreground(()->{
                    activity.startActivity(new Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",args.get(1),null))
                        .putExtra("sms_body",args.get(2)));
                    return "";
                });
            }
            case "termux-notification-list":{
                require(args.isEmpty());
                JSONArray notes=new JSONArray();
                for(android.service.notification.StatusBarNotification note:activity.getSystemService(NotificationManager.class).getActiveNotifications()){
                    String channel=note.getNotification().getChannelId();
                    if(!"terminal_tools".equals(channel)&&(channel==null||!channel.startsWith("terminal-custom-")))continue;
                    Bundle extras=note.getNotification().extras;
                    notes.put(new JSONObject().put("id",note.getId()).put("packageName",note.getPackageName())
                        .put("title",extras.getCharSequence(Notification.EXTRA_TITLE)).put("content",extras.getCharSequence(Notification.EXTRA_TEXT)));
                }
                return notes.toString();
            }
            case "termux-api-start":require(args.isEmpty());return "DedSec API · ready";
            default:throw new IllegalArgumentException();
        }
    }
}
