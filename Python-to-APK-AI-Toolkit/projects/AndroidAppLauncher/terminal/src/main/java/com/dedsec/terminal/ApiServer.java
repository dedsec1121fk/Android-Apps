package com.dedsec.terminal;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.net.*;
import android.os.*;
import android.widget.Toast;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Fixed, local Android operations only. The caller must share this application's UID. */
final class ApiServer implements Closeable {
    private static final String[] COMMANDS={"termux-setup-storage","termux-reload-settings","termux-battery-status","termux-info","termux-vibrate",
        "termux-toast","termux-clipboard-get","termux-clipboard-set","termux-volume",
        "termux-notification","termux-notification-remove","termux-dialog","termux-tts-speak",
        "termux-camera-photo","termux-contact-list","termux-wallpaper","termux-wifi-enable","termux-microphone-record",
        "termux-notification-channel","termux-fingerprint","termux-infrared-frequencies","termux-infrared-transmit",
        "termux-api-start","termux-api-stop","termux-usb","termux-media-scan","termux-telephony-deviceinfo",
        "termux-audio-info","termux-brightness","termux-camera-info",
        "termux-location","termux-wifi-scaninfo","termux-telephony-cellinfo","termux-nfc","termux-keystore","termux-job-scheduler",
        "termux-download","termux-media-player","termux-notification-list","termux-speech-to-text",
        "termux-torch","termux-wifi-connectioninfo","termux-telephony-call","termux-sms-send",
        "termux-saf-managedir","termux-saf-dirs","termux-saf-ls","termux-saf-stat","termux-saf-create",
        "termux-saf-mkdir","termux-saf-read","termux-saf-write","termux-saf-rm","dedsec-saf-revoke",
        "termux-share","termux-storage-get","termux-open-url","termux-open","termux-sensor","termux-tts-engines","dedsec-api","dedsec-storage","dedsec-hash","dedsec-download"};
    final PackageCatalog packages;
    final DeviceApi device;
    private final String socket="dedsec."+UUID.randomUUID();
    private final TerminalActivity activity;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LocalServerSocket server;
    private volatile boolean closed;
    private volatile LocalSocket active;
    private File bin;
    private boolean paused;
    private CompletableFuture<Uri> picker;
    private int pickerCode;
    private int nextPicker=1200;
    boolean picked(int request,Uri uri){
        if(picker==null||request!=pickerCode)return false;
        CompletableFuture<Uri> current=picker;
        picker=null;
        if(uri==null||!"content".equals(uri.getScheme()))current.cancel(false);
        else current.complete(uri);
        return true;
    }
    private String importFile(String path)throws Exception{
        File home=new File(activity.getFilesDir(),"dedsec-os/workspace").getCanonicalFile();
        File file=new File(path);
        if(!file.isAbsolute())file=new File(home,path);
        File dest=file.getCanonicalFile();
        if(!dest.toString().startsWith(home+File.separator)||!dest.getParentFile().isDirectory()
                ||dest.exists()||Files.isSymbolicLink(file.toPath()))throw new IllegalArgumentException();
        CompletableFuture<Uri> chosen=new CompletableFuture<>();
        activity.runOnUiThread(()->{
            if(closed||activity.isFinishing()||!activity.hasWindowFocus()||chosen.isDone()){chosen.cancel(false);return;}
            try{
                picker=chosen;
                pickerCode=nextPicker++;
                if(nextPicker>=64000)nextPicker=1200;
                activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),pickerCode);
            }catch(RuntimeException e){chosen.completeExceptionally(e);}
        });
        Uri uri;
        try{uri=chosen.get(32,TimeUnit.SECONDS);}
        finally{
            chosen.cancel(false);
            activity.runOnUiThread(()->{if(picker==chosen)picker=null;});
        }
        // Copy only the user's selection. Publish it atomically, never replace an existing file.
        File part=File.createTempFile("import-",".part",home);
        try{
            try(InputStream in=activity.getContentResolver().openInputStream(uri);
                OutputStream out=new FileOutputStream(part)){
                if(in==null)throw new IOException();
                byte[] buf=new byte[32768];
                long size=0;
                for(int n;(n=in.read(buf))!=-1;){
                    if(closed||(size+=n)>128L*1024*1024)throw new IOException();
                    out.write(buf,0,n);
                }
            }
            if(closed||!dest.getParentFile().getCanonicalFile().equals(dest.getParentFile()))throw new IOException();
            Files.createLink(dest.toPath(),part.toPath());
            return "";
        }finally{part.delete();}
    }
    ApiServer(TerminalActivity a) {
        activity=a;
        device=new DeviceApi(a);
        packages=new PackageCatalog(a,COMMANDS);
        try{
            server=new LocalServerSocket(socket);
            worker.execute(this::serve);
        }catch(IOException ignored){return;}
        try{
            bin=Files.createTempDirectory(a.getCacheDir().toPath(),"commands-").toFile();
            File library=new File(a.getApplicationInfo().nativeLibraryDir,"libdedsecpty.so");
            for(String cmd:COMMANDS)android.system.Os.symlink(library.toString(),new File(bin,cmd).toString());
        }catch(Exception ignored){/* The explicit client also works without links. */}
    }
    void configure(ProcessBuilder b)throws Exception{
        packages.configure(b.environment());
        if(server==null)return;
        Map<String,String> env=b.environment();
        env.put("DEDSEC_SOCKET",socket);
        env.put("DEDSEC_API",new File(activity.getApplicationInfo().nativeLibraryDir,"libdedsecpty.so").toString());
        if(bin!=null)env.put("PATH",bin+":"+env.get("PATH"));
    }
    String aliases(){
        if(server==null)return "";
        StringBuilder s=new StringBuilder();
        for(String c:COMMANDS)if(!c.equals("termux-battery-status")&&!c.equals("dedsec-hash")&&!c.equals("dedsec-storage")&&!c.equals("termux-info"))
            s.append("alias ").append(c).append("='\"$DEDSEC_API\" ").append(c).append("'\n");
        return s.toString();
    }
    String help(){
        String commands=String.join("\n",COMMANDS);
        return activity.canVibrate()?commands:commands.replace("termux-vibrate\n","");
    }
    private void serve(){
        while(!closed){
            try(LocalSocket client=server.accept()){
                active=client;
                if(closed||client.getPeerCredentials().getUid()!=android.os.Process.myUid())continue;
                client.setSoTimeout(3500);
                DataInputStream in=new DataInputStream(client.getInputStream());
                OutputStream out=client.getOutputStream();
                int count=in.readInt(),remaining=16384;
                if(count<1||count>48)continue;
                List<String> args=new ArrayList<>();
                for(int i=0;i<count;i++){
                    int n=in.readInt();
                    if(n<0||n>8192||n>remaining)throw new IOException();
                    remaining-=n;
                    byte[] data=new byte[n];in.readFully(data);
                    args.add(new String(data,StandardCharsets.UTF_8));
                }
                int status=0;
                String reply;
                try{
                    int pos=args.get(0).equals("dedsec-api")?1:0;
                    if(!paused&&args.size()>=pos+2&&(args.get(pos).equals("termux-keystore")||
                            (pos==1&&args.get(pos).equals("keystore")))){
                        String action=args.get(pos+1);
                        if(action.equals("sign")||action.equals("verify")){
                            device.keys.stream(args.subList(pos+1,args.size()),in,out);
                            continue;
                        }
                    }
                    if(!paused&&args.size()==pos+2){
                        String op=args.get(pos);
                        if(pos==1&&!op.startsWith("termux-"))op="termux-"+op;
                        if(op.equals("termux-saf-read")||op.equals("termux-saf-write")){
                            device.documents.stream(op.endsWith("write"),args.get(pos+1),in,out);
                            continue;
                        }
                    }
                    reply=run(args);
                }
                catch(PackageCatalog.Problem e){status=1;reply=e.getMessage();}
                catch(Exception e){status=1;reply=e instanceof IllegalArgumentException?"Invalid command or arguments":"Unavailable, cancelled or denied";}
                out.write(status);out.write((reply+"\n").getBytes(StandardCharsets.UTF_8));out.flush();
            }catch(IOException ignored){if(closed)return;}
            finally{active=null;}
        }
    }
    private String storageLinks()throws Exception{
        // Android may alias /data/user/0 to /data/data. Trust the OS-provided
        // files root, then reject links in each workspace component.
        File storage=activity.getFilesDir().getCanonicalFile();
        for(String component:new String[]{"dedsec-os","workspace","storage"}){
            storage=new File(storage,component);
            if(!storage.mkdir()&&!Files.isDirectory(storage.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))
                throw new PackageCatalog.Problem("Cannot create storage links · "+component);
        }
        Map<String,File> targets=new LinkedHashMap<>();
        targets.put("shared",Environment.getExternalStorageDirectory());
        for(String type:new String[]{Environment.DIRECTORY_DOWNLOADS,Environment.DIRECTORY_DOCUMENTS,
              Environment.DIRECTORY_PICTURES,Environment.DIRECTORY_DCIM,Environment.DIRECTORY_MOVIES,Environment.DIRECTORY_MUSIC}){
            targets.put(type.equals(Environment.DIRECTORY_DOWNLOADS)?"downloads":type.toLowerCase(Locale.ROOT),
                Environment.getExternalStoragePublicDirectory(type));
        }
        File[] appDirs=activity.getExternalFilesDirs(null);
        for(int i=0;i<appDirs.length;i++)if(appDirs[i]!=null)targets.put("external-"+i,appDirs[i]);
        List<String> linked=new ArrayList<>();
        for(Map.Entry<String,File> entry:targets.entrySet()){
            File dir=entry.getValue();
            if(!dir.isDirectory()||!dir.canRead())continue;
            File alias=new File(storage,entry.getKey());
            try{
                if(!Files.exists(alias.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    android.system.Os.symlink(dir.getAbsolutePath(),alias.getAbsolutePath());
                if(Files.isSymbolicLink(alias.toPath())&&dir.getAbsolutePath().equals(android.system.Os.readlink(alias.getAbsolutePath()))
                        &&alias.isDirectory())linked.add("~/storage/"+entry.getKey());
            }catch(android.system.ErrnoException|SecurityException denied){
                // Scoped storage may deny one public directory but permit others.
                continue;
            }
        }
        return String.join("\n",linked)+"\n"+activity.t(
            "Android storage permissions still apply. Use dedsec-download FILE to export or termux-storage-get FILE to import.",
            "Ισχύουν οι άδειες του Android. Εξαγωγή με dedsec-download ΑΡΧΕΙΟ ή εισαγωγή με termux-storage-get ΑΡΧΕΙΟ.");
    }
    private String run(List<String> args)throws Exception{
        String name=args.remove(0);
        if(name.equals("dedsec-api")&&!args.isEmpty()){
            name=args.remove(0);
            if(name.equals("help")||name.equals("--help"))return help();
            if(!name.startsWith("dedsec-")&&!name.startsWith("termux-"))name="termux-"+name;
        }
        if(name.equals("termux-api-start")&&args.isEmpty())paused=false;
        if(name.equals("termux-api-stop")&&args.isEmpty()){
            paused=true;
            device.foreground(()->{device.paused();return "";});
            return "Android API paused · termux-api-start";
        }
        if(paused&&!name.equals("dedsec-pkg")&&!name.equals("dedsec-api"))throw new IOException();
        String text=String.join(" ",args);
        if(text.indexOf(0)>=0)throw new IllegalArgumentException();
        switch(name){
            case "dedsec-pkg":return packages.run(args);
            case "dedsec-api":return help();
            case "termux-setup-storage":
                if(!args.isEmpty())throw new IllegalArgumentException();
                return storageLinks();
            case "termux-reload-settings":
                if(!args.isEmpty())throw new IllegalArgumentException();
                return device.foreground(()->{
                    activity.reloadTerminalPreferences();
                    return activity.t("Terminal settings reloaded","Οι ρυθμίσεις φορτώθηκαν");
                });
            case "termux-info":return "DedSec Terminal "+(packages.bundled()?"0.15":"0.9")+" / Android API "+Build.VERSION.SDK_INT+"\n"+String.join(", ",Build.SUPPORTED_ABIS);
            case "termux-battery-status":{
                Intent i=activity.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if(i==null)throw new IOException();
                int level=i.getIntExtra("level",-1),scale=i.getIntExtra("scale",100);
                int type=i.getIntExtra("plugged",0);
                int state=i.getIntExtra("status",1);
                String[] health={"UNKNOWN","UNKNOWN","GOOD","OVERHEAT","DEAD","OVER_VOLTAGE","UNSPECIFIED_FAILURE","COLD"};
                int h=i.getIntExtra(BatteryManager.EXTRA_HEALTH,1);
                JSONObject battery=new JSONObject().put("percentage",level<0||scale<=0?JSONObject.NULL:Math.round(100f*level/scale))
                    .put("temperature",i.getIntExtra("temperature",0)/10.0)
                    .put("plugged",type==0?"UNPLUGGED":type==1?"PLUGGED_AC":type==2?"PLUGGED_USB":type==4?"PLUGGED_WIRELESS":type==8?"PLUGGED_DOCK":"PLUGGED_"+type)
                    .put("status",state==2?"CHARGING":state==3?"DISCHARGING":state==4?"NOT_CHARGING":state==5?"FULL":"UNKNOWN")
                    .put("health",h>=0&&h<health.length?health[h]:"UNKNOWN")
                    .put("level",level).put("scale",scale)
                    .put("present",i.getBooleanExtra(BatteryManager.EXTRA_PRESENT,false))
                    .put("technology",i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY));
                if(i.hasExtra(BatteryManager.EXTRA_VOLTAGE))battery.put("voltage",i.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0));
                BatteryManager bm=activity.getSystemService(BatteryManager.class);
                if(bm!=null){
                    int[] keys={BatteryManager.BATTERY_PROPERTY_CURRENT_NOW,BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE,
                        BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER};
                    String[] fields={"current","current_average","charge_counter"};
                    for(int k=0;k<keys.length;k++){
                        int value=bm.getIntProperty(keys[k]);
                        if(value!=Integer.MIN_VALUE)battery.put(fields[k],value);
                    }
                    long energy=bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
                    if(energy!=Long.MIN_VALUE)battery.put("energy",energy);
                }
                if(Build.VERSION.SDK_INT>=34&&i.hasExtra(BatteryManager.EXTRA_CYCLE_COUNT))
                    battery.put("cycle",i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT,-1));
                return battery.toString();
            }
            case "dedsec-storage":return new JSONObject().put("free_bytes",activity.getFilesDir().getUsableSpace())
                .put("total_bytes",activity.getFilesDir().getTotalSpace()).toString();
            case "termux-sensor":{
                if(args.size()!=1||!(args.get(0).equals("-l")||args.get(0).equals("--list")))
                    return device.run(name,args);
                android.hardware.SensorManager sensors=activity.getSystemService(android.hardware.SensorManager.class);
                JSONArray names=new JSONArray();
                for(android.hardware.Sensor sensor:sensors.getSensorList(android.hardware.Sensor.TYPE_ALL))
                    names.put(sensor.getName());
                return new JSONObject().put("sensors",names).toString();
            }
            case "termux-tts-engines":{
                if(!args.isEmpty())throw new IllegalArgumentException();
                JSONArray engines=new JSONArray();
                android.content.pm.PackageManager pm=activity.getPackageManager();
                for(android.content.pm.ResolveInfo info:pm.queryIntentServices(new Intent("android.intent.action.TTS_SERVICE"),0)){
                    if(info.serviceInfo!=null&&info.serviceInfo.exported)
                        engines.put(new JSONObject().put("name",info.serviceInfo.packageName).put("label",info.loadLabel(pm).toString()));
                }
                return engines.toString();
            }
            case "termux-volume":{
                if(!args.isEmpty())return device.run(name,args);
                AudioManager audio=activity.getSystemService(AudioManager.class);
                JSONArray result=new JSONArray();
                String[] types={"call","system","ring","music","alarm","notification"};
                for(int i=0;i<types.length;i++)result.put(new JSONObject().put("stream",types[i])
                    .put("volume",audio.getStreamVolume(i)).put("max_volume",audio.getStreamMaxVolume(i)));
                return result.toString();
            }
            case "dedsec-download":
                if(args.size()!=1)throw new IllegalArgumentException();
                ask(name,text);
                File home=new File(activity.getFilesDir(),"dedsec-os/workspace");
                return DownloadPublisher.publish(activity,home,"shell",new File(home,text));
            case "termux-vibrate":{
                int ms=args.isEmpty()?250:args.size()==2&&args.get(0).equals("-d")?Integer.parseInt(args.get(1)):-1;
                if(ms<1||ms>3000)throw new IllegalArgumentException();
                return ask(name,Integer.toString(ms));
            }
            case "termux-share":
                if(args.size()>1&&args.get(0).equals("--file"))
                    return SharedDocument.open(activity,device,name,args);
                if(text.isEmpty()||text.length()>8192)throw new IllegalArgumentException();
                return ask(name,text);
            case "termux-storage-get":
                if(args.size()!=1||text.isEmpty())throw new IllegalArgumentException();
                return importFile(text);
            case "termux-open":case "termux-open-url":{
                if(name.equals("termux-open")&&!args.isEmpty()&&args.get(args.size()-1).startsWith("/"))
                    return SharedDocument.open(activity,device,name,args);
                if(args.size()!=1||text.length()>2048||text.indexOf('\\')>=0)throw new IllegalArgumentException();
                java.net.URI url=java.net.URI.create(text);
                if(!("https".equalsIgnoreCase(url.getScheme())||"http".equalsIgnoreCase(url.getScheme()))
                        ||url.getHost()==null||url.getRawUserInfo()!=null||!url.toASCIIString().equals(text))
                    throw new IllegalArgumentException();
                return ask("termux-open-url",text);
            }
            case "termux-toast":
                if(args.size()==2&&args.get(0).equals("-s"))text=args.get(1);
                return ask(name,text);
            case "termux-clipboard-get":
                if(!args.isEmpty())throw new IllegalArgumentException();
                return ask(name,"");
            case "termux-dialog":return new ShellDialog(activity).run(args);
            case "termux-clipboard-set":
            case "termux-tts-speak":
                if(text.length()>(name.equals("termux-tts-speak")?4000:8192))throw new IllegalArgumentException();
                return ask(name,text);
            default:return device.run(name,args);
        }
    }
    private String ask(String name,String text)throws Exception{
        CompletableFuture<String> result=new CompletableFuture<>();
        activity.runOnUiThread(()->{
            if(closed||result.isDone()||!activity.hasWindowFocus()||activity.isFinishing()){
                result.cancel(false);return;
            }
            try{
                if(name.equals("termux-toast")){
                    Toast.makeText(activity,"DedSec · "+text,Toast.LENGTH_SHORT).show();result.complete("");return;
                }
                if(name.equals("termux-vibrate")){
                    Vibrator vib=activity.getSystemService(Vibrator.class);
                    if(vib==null||!vib.hasVibrator())throw new IllegalStateException();
                    vib.vibrate(VibrationEffect.createOneShot(Integer.parseInt(text),VibrationEffect.DEFAULT_AMPLITUDE));
                    result.complete("");return;
                }
                AlertDialog.Builder b=new AlertDialog.Builder(activity).setTitle("DedSec API · "+name);
                b.setMessage(name.equals("termux-clipboard-get")?activity.t("Share clipboard text with this shell?","Να δοθεί το κείμενο του προχείρου στο κέλυφος;"):text)
                    .setNegativeButton(android.R.string.cancel,(d,w)->result.cancel(false))
                    .setOnCancelListener(d->result.cancel(false))
                    .setPositiveButton(android.R.string.ok,(d,w)->{
                        if(result.isDone()||closed)return;
                        activity.getWindow().getDecorView().postDelayed(()->{
                            if(result.isDone()||closed||!activity.hasWindowFocus()){result.cancel(false);return;}
                            try{
                                ClipboardManager cb=activity.getSystemService(ClipboardManager.class);
                                switch(name){
                                    case "termux-share":
                                        Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);
                                        activity.startActivity(Intent.createChooser(share,activity.t("Share text","Κοινοποίηση κειμένου")));
                                        break;
                                    case "termux-open-url":
                                        activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(text)).addCategory(Intent.CATEGORY_BROWSABLE));
                                        break;
                                    case "termux-clipboard-get":
                                        ClipData clip=cb.getPrimaryClip();
                                        CharSequence value=clip==null||clip.getItemCount()==0?null:clip.getItemAt(0).getText();
                                        String s=value==null?"":value.toString();
                                        if(s.length()>16384)throw new IOException();
                                        result.complete(s);return;
                                    case "termux-clipboard-set":cb.setPrimaryClip(ClipData.newPlainText("DedSec",text));break;
                                    case "termux-tts-speak":activity.speak(text,result);return;
                                }
                                result.complete("");
                            }catch(Exception e){result.completeExceptionally(e);}
                        },180);
                    });
                AlertDialog dialog=b.show();
                result.whenComplete((v,e)->activity.runOnUiThread(()->{if(dialog.isShowing())dialog.dismiss();}));
            }catch(Exception e){result.completeExceptionally(e);}
        });
        try{return result.get(35,TimeUnit.SECONDS);}
        finally{result.cancel(false);}
    }
    @Override public void close(){
        closed=true;
        device.close();
        if(picker!=null)picker.cancel(false);
        try{if(server!=null)server.close();}catch(IOException ignored){}
        LocalSocket current=active;
        try{if(current!=null)current.close();}catch(IOException ignored){}
        worker.shutdownNow();
        if(bin!=null){for(String c:COMMANDS)new File(bin,c).delete();bin.delete();}
    }
}
