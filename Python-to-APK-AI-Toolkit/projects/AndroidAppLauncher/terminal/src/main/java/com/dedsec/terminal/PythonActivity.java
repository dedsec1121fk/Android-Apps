package com.dedsec.terminal;

/** Private interpreter process. No commands or file names are taken from intents. */
public final class PythonActivity extends com.dedsec.applauncher.OriginalScriptActivity {
    public int batteryPercent(){
        android.os.BatteryManager battery=getSystemService(android.os.BatteryManager.class);
        int level=battery==null?-1:battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return level>=0&&level<=100?level:-1;
    }
}
