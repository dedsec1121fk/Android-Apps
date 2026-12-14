package com.dedsec.applauncher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

final class AppMonitorCommands {
    private AppMonitorCommands() {}

    static Map<Integer,Double> parseBattery(BufferedReader input) throws IOException {
        Map<Integer,Double> result=new HashMap<>();
        for(String line;(line=input.readLine())!=null;){
            String[] fields=line.split(",",7);
            if(fields.length<6||!"l".equals(fields[2])||!"pwi".equals(fields[3])||!"uid".equals(fields[4]))continue;
            try{
                int uid=Integer.parseInt(fields[1]);
                double mah=Double.parseDouble(fields[5]);
                if(uid>=0&&Double.isFinite(mah)&&mah>=0)result.put(uid,mah);
            }catch(NumberFormatException ignored){}
        }
        return result;
    }

    static Map<Integer,Double> battery() throws Exception {
        // -c reads current data. --checkin has different persistence semantics.
        Process process=new ProcessBuilder("su","-c","dumpsys -t 8 batterystats -c --charged")
            .redirectErrorStream(true).start();
        FutureTask<Map<Integer,Double>> reader=new FutureTask<>(()->{
            try(BufferedReader input=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                return parseBattery(input);
            }
        });
        new Thread(reader,"monitor-battery-reader").start();
        try{
            Map<Integer,Double> result=reader.get(10,TimeUnit.SECONDS);
            if(!process.waitFor(1,TimeUnit.SECONDS)||process.exitValue()!=0)
                throw new IOException("Battery stats unavailable");
            return result;
        }finally{
            reader.cancel(true);
            process.destroyForcibly();
        }
    }

    static void stop(String packageName,int userId) throws Exception {
        if(userId<0||!packageName.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+"))
            throw new IllegalArgumentException("Invalid package or user");
        Process process=new ProcessBuilder("su","-c","am force-stop --user "+userId+" "+packageName)
            .redirectErrorStream(true).start();
        try{
            if(!process.waitFor(8,TimeUnit.SECONDS)||process.exitValue()!=0)
                throw new IOException("Activity manager refused the request");
        }finally{process.destroyForcibly();}
    }
}
