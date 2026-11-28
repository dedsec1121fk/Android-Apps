package com.dedsec.applauncher;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Shared app-private data only. Artwork is never interpreted as shell code. */
final class TerminalLoadingScreen {
    static final class Config {
        final String art;final int delay;
        Config(String a,int d){art=a;delay=d;}
    }
    private static AtomicFile file(Context c){return new AtomicFile(new File(c.getFilesDir(),"dedsec-os/loading-screen.json"));}
    private static boolean valid(String art,int delay){return art!=null&&!art.trim().isEmpty()&&art.length()<=8000&&delay>=0&&delay<=30;}
    static Config read(Context c){
        try{
            AtomicFile f=file(c);
            if(f.getBaseFile().length()>48000)return null;
            JSONObject json=new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));
            String art=json.getString("art");int delay=json.getInt("delay");
            return valid(art,delay)?new Config(art,delay):null;
        }catch(Exception e){return null;}
    }
    static boolean save(Context c,String art,int delay){
        if(!valid(art,delay))return false;
        AtomicFile f=file(c);FileOutputStream out=null;
        try{
            File dir=f.getBaseFile().getParentFile();if(!dir.isDirectory()&&!dir.mkdirs())return false;
            out=f.startWrite();out.write(new JSONObject().put("art",art).put("delay",delay).toString().getBytes(StandardCharsets.UTF_8));
            f.finishWrite(out);return true;
        }catch(Exception e){if(out!=null)f.failWrite(out);return false;}
    }
    static boolean remove(Context c){AtomicFile f=file(c);f.delete();return !f.getBaseFile().exists();}
    static boolean updateDelay(Context c,int delay){Config config=read(c);return config!=null&&save(c,config.art,delay);}
}
