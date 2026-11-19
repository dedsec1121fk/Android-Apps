package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.provider.Settings;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A transparent privacy-controls guide, not a privileged hardware kill switch. */
public final class GhostModeActivity extends Activity {
    private static final int BG=0xFF0A0911, PURPLE=0xFF8B5CF6;
    private int phase=0;
    private boolean enabling=true;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(28,36,28,36);
        layout.setBackgroundColor(BG);
        TextView name=new TextView(this);
        name.setText("GHOST-MODE");
        name.setTextSize(29);
        name.setGravity(Gravity.CENTER);
        name.setTextColor(Color.WHITE);
        layout.addView(name,new LinearLayout.LayoutParams(-1,70));
        TextView info=new TextView(this);
        info.setText("Android requires your confirmation for airplane mode, camera, microphone and location. This app does not secretly change system settings.");
        info.setTextSize(15);
        info.setTextColor(0xFFDDCCEE);
        info.setGravity(Gravity.CENTER);
        layout.addView(info,new LinearLayout.LayoutParams(-1,110));
        Button on=new Button(this);
        on.setText("ON");
        on.setTextColor(Color.WHITE);
        on.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PURPLE));
        on.setOnClickListener(v->begin(true));
        layout.addView(on,new LinearLayout.LayoutParams(-1,66));
        Button off=new Button(this);
        off.setText("OFF");
        off.setTextColor(Color.WHITE);
        off.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF48315E));
        off.setOnClickListener(v->begin(false));
        layout.addView(off,new LinearLayout.LayoutParams(-1,66));
        setContentView(layout);
    }
    private void begin(boolean turnOn){
        enabling=turnOn;
        phase=0;
        next();
    }
    private void next(){
        String[] titles={"Airplane mode","Camera and microphone privacy","Location"};
        if(phase>=titles.length){
            new AlertDialog.Builder(this).setTitle("Ghost-Mode")
                .setMessage("Review the system switches yourself. Ghost-Mode cannot verify or force all device-wide states. No privacy mode has been silently enabled.")
                .setPositiveButton(android.R.string.ok,null).show();
            return;
        }
        final int step=phase++;
        String[] action= enabling?
            new String[]{"Enable airplane mode","Block camera and microphone access","Turn off location access"}:
            new String[]{"Restore airplane mode to your preference","Restore camera and microphone access","Restore location access"};
        new AlertDialog.Builder(this).setTitle(titles[step])
            .setMessage(action[step]+" in Android Settings, then return here to continue.")
            .setPositiveButton("Open settings",(d,w)->{
                String intent=step==0?Settings.ACTION_AIRPLANE_MODE_SETTINGS:
                    step==1?"android.settings.PRIVACY_SETTINGS":Settings.ACTION_LOCATION_SOURCE_SETTINGS;
                try{startActivity(new Intent(intent));}
                catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
            })
            .setNeutralButton("Next",(d,w)->next())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
}
