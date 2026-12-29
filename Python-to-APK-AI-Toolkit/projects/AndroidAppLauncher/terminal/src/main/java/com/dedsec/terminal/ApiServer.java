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
    private static final String[] COMMANDS={"termux-battery-status","termux-info","termux-vibrate",
        "termux-toast","termux-clipboard-get","termux-clipboard-set","termux-volume",
        "termux-notification","termux-notification-remove","termux-dialog","termux-tts-speak",
        "termux-share","termux-open-url","termux-sensor","termux-tts-engines","dedsec-api","dedsec-storage","dedsec-hash","dedsec-download"};
    final PackageCatalog packages;
    private final String socket="dedsec."+UUID.randomUUID();
    private final TerminalActivity activity;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LocalServerSocket server;
    private volatile boolean closed;
    private volatile LocalSocket active;
    private File bin;
    ApiServer(TerminalActivity a) {
        activity=a;
        packages=new PackageCatalog(a);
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
                try{reply=run(args);}
                catch(PackageCatalog.Problem e){status=1;reply=e.getMessage();}
                catch(Exception e){status=1;reply=e instanceof IllegalArgumentException?"Invalid command or arguments":"Unavailable, cancelled or denied";}
                out.write(status);out.write((reply+"\n").getBytes(StandardCharsets.UTF_8));out.flush();
            }catch(IOException ignored){if(closed)return;}
            finally{active=null;}
        }
    }
    private String run(List<String> args)throws Exception{
        String name=args.remove(0);
        if(name.equals("dedsec-api")&&!args.isEmpty()){
            name=args.remove(0);
            if(name.equals("help")||name.equals("--help"))return help();
            if(!name.startsWith("dedsec-")&&!name.startsWith("termux-"))name="termux-"+name;
        }
        String text=String.join(" ",args);
        if(text.indexOf(0)>=0)throw new IllegalArgumentException();
        switch(name){
            case "dedsec-pkg":return packages.run(args);
            case "dedsec-api":return help();
            case "termux-info":return "DedSec Terminal "+(packages.bundled()?"0.10":"0.9")+" / Android API "+Build.VERSION.SDK_INT+"\n"+String.join(", ",Build.SUPPORTED_ABIS);
            case "termux-battery-status":{
                Intent i=activity.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if(i==null)throw new IOException();
                int level=i.getIntExtra("level",-1),scale=i.getIntExtra("scale",100);
                int type=i.getIntExtra("plugged",0);
                int state=i.getIntExtra("status",1);
                return new JSONObject().put("percentage",level<0||scale<=0?JSONObject.NULL:Math.round(100f*level/scale))
                    .put("temperature",i.getIntExtra("temperature",0)/10.0)
                    .put("plugged",type==0?"UNPLUGGED":type==1?"PLUGGED_AC":type==2?"PLUGGED_USB":"PLUGGED_WIRELESS")
                    .put("status",state==2?"CHARGING":state==3?"DISCHARGING":state==4?"NOT_CHARGING":state==5?"FULL":"UNKNOWN").toString();
            }
            case "dedsec-storage":return new JSONObject().put("free_bytes",activity.getFilesDir().getUsableSpace())
                .put("total_bytes",activity.getFilesDir().getTotalSpace()).toString();
            case "termux-sensor":{
                if(args.size()!=1||!(args.get(0).equals("-l")||args.get(0).equals("--list")))
                    throw new IllegalArgumentException();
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
                AudioManager audio=activity.getSystemService(AudioManager.class);
                JSONArray result=new JSONArray();
                String[] types={"call","system","ring","music","alarm","notification"};
                for(int i=0;i<types.length;i++)result.put(new JSONObject().put("stream",types[i])
                    .put("volume",audio.getStreamVolume(i)).put("max_volume",audio.getStreamMaxVolume(i)));
                if(!args.isEmpty())throw new IllegalArgumentException();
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
                if(text.isEmpty()||text.length()>8192)throw new IllegalArgumentException();
                return ask(name,text);
            case "termux-open-url":{
                if(args.size()!=1||text.length()>2048||text.indexOf('\\')>=0)throw new IllegalArgumentException();
                java.net.URI url=java.net.URI.create(text);
                if(!("https".equalsIgnoreCase(url.getScheme())||"http".equalsIgnoreCase(url.getScheme()))
                        ||url.getHost()==null||url.getRawUserInfo()!=null||!url.toASCIIString().equals(text))
                    throw new IllegalArgumentException();
                return ask(name,text);
            }
            case "termux-notification":
                if(args.size()==4&&args.get(0).equals("--title")&&args.get(2).equals("--content"))
                    text=args.get(1)+"\n"+args.get(3);
                else if(args.size()==2&&args.get(0).equals("--content"))text=args.get(1);
                else if(args.size()!=1&&text.startsWith("-"))throw new IllegalArgumentException();
                return ask(name,text);
            case "termux-toast":
                if(args.size()==2&&args.get(0).equals("-s"))text=args.get(1);
                return ask(name,text);
            case "termux-clipboard-get":
                if(!args.isEmpty())throw new IllegalArgumentException();
                return ask(name,"");
            case "termux-clipboard-set":
            case "termux-notification-remove":case "termux-dialog":
            case "termux-tts-speak":
                if(text.length()>(name.equals("termux-tts-speak")?4000:8192))throw new IllegalArgumentException();
                return ask(name,text);
            default:throw new IllegalArgumentException();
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
                if(name.equals("termux-notification-remove")){
                    activity.getSystemService(NotificationManager.class).cancel("terminal-api".hashCode());result.complete("");return;
                }
                AlertDialog.Builder b=new AlertDialog.Builder(activity).setTitle("DedSec API · "+name);
                android.widget.EditText answer=new android.widget.EditText(activity);
                answer.setSaveEnabled(false);
                if(name.equals("termux-dialog"))b.setView(answer);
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
                                    case "termux-dialog":result.complete(new JSONObject().put("code",-1).put("text",answer.getText().toString()).toString());return;
                                    case "termux-notification":
                                        if(!activity.getSystemService(NotificationManager.class).areNotificationsEnabled())throw new IOException();
                                        TerminalTools.notifyUser(activity,"terminal-api","DedSec Terminal",text);break;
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
        try{if(server!=null)server.close();}catch(IOException ignored){}
        LocalSocket current=active;
        try{if(current!=null)current.close();}catch(IOException ignored){}
        worker.shutdownNow();
        if(bin!=null){for(String c:COMMANDS)new File(bin,c).delete();bin.delete();}
    }
}
