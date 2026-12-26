package com.dedsec.applauncher;

final class TimeRules {
    private TimeRules(){}
    static String key(String app){
        String prefix="embedded:bundle.";
        return app.startsWith(prefix)?app.substring(prefix.length()):app;
    }
    static boolean overLimit(long foregroundMs,int minutes){
        return minutes>0 && foregroundMs>=minutes*60000L;
    }
    static long remaining(long until,long now){
        return until>now?(until-now-1)/60000+1:0;
    }
    // Merge consecutive resume events. Clamp all intervals to the local day.
    static final class Usage {
        final long midnight,now;
        long start=-1,total;
        Usage(long midnight,long now){this.midnight=midnight;this.now=now;}
        void event(long timestamp, boolean active){
            long at=Math.max(midnight,Math.min(now,timestamp));
            if(active){if(start<0)start=at;}
            else if(start>=0){total+=Math.max(0,at-start);start=-1;}
        }
        long millis(){return total+(start<0?0:Math.max(0,now-start));}
    }
}
