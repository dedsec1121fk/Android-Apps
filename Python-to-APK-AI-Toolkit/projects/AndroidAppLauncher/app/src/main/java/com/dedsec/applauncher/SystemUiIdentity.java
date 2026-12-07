package com.dedsec.applauncher;

import android.os.Build;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Best-effort firmware identity from public build fields and non-root properties. */
final class SystemUiIdentity {
    private static volatile String cached;
    private SystemUiIdentity(){}
    static String current(){String value=cached;return value==null?fallback(Build.MANUFACTURER,Build.MODEL):value;}
    static synchronized String measure(){
        if(cached!=null)return cached;
        Map<String,String> props=new HashMap<>();
        Process process=null;
        try{
            process=new ProcessBuilder("/system/bin/getprop").redirectErrorStream(true).start();
            final Process readerProcess=process;
            FutureTask<Map<String,String>> reader=new FutureTask<>(()->{
                Map<String,String> result=new HashMap<>();
                try(BufferedReader in=new BufferedReader(new InputStreamReader(readerProcess.getInputStream(),"UTF-8"))){
                    String line;int total=0;
                    while((line=in.readLine())!=null){
                        total+=line.length();if(total>262144)break;
                        int split=line.indexOf("]: [");
                        if(line.startsWith("[")&&split>1&&line.endsWith("]"))
                            result.put(line.substring(1,split),line.substring(split+4,line.length()-1));
                    }
                }
                return result;
            });
            Thread thread=new Thread(reader,"system-ui-properties");thread.setDaemon(true);thread.start();
            if(process.waitFor(2,TimeUnit.SECONDS))props=reader.get(1,TimeUnit.SECONDS);
        }catch(Exception ignored){}
        finally{if(process!=null)process.destroyForcibly();}
        cached=identify(Build.MANUFACTURER,Build.MODEL,props);
        return cached;
    }
    private static String property(Map<String,String> p,String key){
        String value=p.get(key);return value==null?"":value.trim();
    }
    private static boolean present(Map<String,String> p,String key){return !property(p,key).isEmpty();}
    static String identify(String maker,String model,Map<String,String> p){
        // ROM markers take precedence over hardware manufacturer.
        if(present(p,"ro.lineage.version")||present(p,"ro.lineage.build.version"))return "LineageOS";
        if(present(p,"ro.crdroid.version"))return "crDroid";
        if(present(p,"ro.evolution.version"))return "Evolution X";
        if(present(p,"ro.build.version.oneui")||present(p,"ro.build.version.sep"))return "One UI";
        if(present(p,"ro.mi.os.version.name")||present(p,"ro.mi.os.version.code"))return "HyperOS";
        if(present(p,"ro.miui.ui.version.name"))return "MIUI";
        if(present(p,"ro.build.version.oplusrom")||present(p,"ro.build.version.opporom")){
            String vendor=maker==null?"":maker.toLowerCase(Locale.ROOT);
            if(vendor.contains("oneplus"))return "OxygenOS";
            if(vendor.contains("realme"))return "realme UI";
            return "ColorOS / Oplus";
        }
        if(present(p,"ro.build.version.emui"))return "EMUI";
        if(present(p,"ro.vivo.os.name")){
            String os=property(p,"ro.vivo.os.name");
            if(os.toLowerCase(Locale.ROOT).contains("origin"))return "OriginOS";
            return "Funtouch / vivo UI";
        }
        if(present(p,"ro.build.version.magic"))return "MagicOS";
        if(present(p,"ro.tcl.ui.version")||present(p,"ro.tcl.version.ui"))return "TCL UI";
        if(present(p,"ro.nothing.version"))return "Nothing OS";
        return fallback(maker,model);
    }
    static String fallback(String maker,String model){
        String brand=maker==null?"":maker.toLowerCase(Locale.ROOT);
        String device=model==null?"":model.toLowerCase(Locale.ROOT);
        if(brand.contains("samsung"))return "One UI (likely)";
        if(brand.equals("google")&&device.startsWith("pixel"))return "Pixel UI (likely)";
        if(brand.contains("tcl")||brand.contains("alcatel"))return "TCL Android (UI unknown)";
        if(brand.contains("motorola"))return "Motorola Android";
        return "Android (UI unknown)";
    }
}
