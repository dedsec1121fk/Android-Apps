package com.dedsec.terminal;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import org.json.JSONObject;

/** Read a bounded set of display preferences, never shell commands or external app settings. */
final class TerminalPreferences {
    private static final String[] ANSI=("black red green yellow blue magenta cyan white "+
        "brightBlack brightRed brightGreen brightYellow brightBlue brightMagenta brightCyan brightWhite").split(" ");
    private final Properties colors, settings;
    TerminalPreferences(Context ctx){
        File dir=new File(ctx.getFilesDir(),"dedsec-os/workspace/.termux");
        colors=read(dir,"colors.properties");
        settings=read(dir,"termux.properties");
    }
    private static Properties read(File dir,String name){
        Properties props=new Properties();
        Path p=new File(dir,name).toPath();
        try{
            if(Files.isSymbolicLink(dir.toPath()) || !Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS) || Files.size(p)>65536)return props;
            try(InputStream in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)){props.load(in);}
        }catch(IOException|RuntimeException e){props.clear();}
        return props;
    }
    private String color(String key,int fallback){
        String value=colors.getProperty(key,"").trim();
        if(value.matches("#[a-fA-F0-9]{6}"))return value;
        if(value.matches("#[a-fA-F0-9]{3}"))return value.replaceAll("([a-fA-F0-9])","$1$1");
        return fallback==0?null:String.format(Locale.ROOT,"#%06x",fallback&0xffffff);
    }
    String display(int[] defaults,boolean photo){
        Map<String,String> theme=new HashMap<>();
        theme.put("background",photo?"#00000000":color("background",defaults[0]));
        theme.put("foreground",color("foreground",defaults[1]));
        theme.put("cursor",color("cursor",defaults[1]));
        for(int i=0;i<ANSI.length;i++){
            String c=color("color"+i,0);
            if(c!=null)theme.put(ANSI[i],c);
        }
        String cursor=settings.getProperty("terminal-cursor-style","block").trim();
        if(!cursor.matches("block|underline|bar"))cursor="block";
        int rows=5000;
        try{rows=Math.max(100,Math.min(50000,Integer.parseInt(settings.getProperty("terminal-transcript-rows","5000").trim())));}
        catch(NumberFormatException ignored){}
        Map<String,Object> options=new HashMap<>();
        options.put("theme",theme);options.put("cursorStyle",cursor);options.put("scrollback",rows);
        return new JSONObject(options).toString();
    }
}
