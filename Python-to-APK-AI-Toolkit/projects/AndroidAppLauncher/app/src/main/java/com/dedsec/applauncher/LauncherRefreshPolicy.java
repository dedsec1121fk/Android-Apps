package com.dedsec.applauncher;

/** UI-thread policy for brief failures while Android updates packages and widgets. */
final class LauncherRefreshPolicy {
    private static final long[] DELAYS={750L,2500L,8000L};
    private int failures;
    long failed(){
        if(failures>=DELAYS.length)return -1;
        return DELAYS[failures++];
    }
    void reset(){failures=0;}

    static boolean keepWidget(int id,int[] hostIds){
        if(hostIds==null)return true;
        for(int hosted:hostIds)if(hosted==id)return true;
        return false;
    }
    static int returnedWidget(int pending,int returned){
        // Configuration activities may omit the result ID, but cannot select another widget.
        return pending>0&&pending==returned?pending:-1;
    }
    static int pixelsToDp(int px,float density){
        return Math.max(1,Math.round(px/(density>0?density:1f)));
    }
}
