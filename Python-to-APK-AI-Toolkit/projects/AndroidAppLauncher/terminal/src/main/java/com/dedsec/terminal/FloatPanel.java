package com.dedsec.terminal;

import android.content.Intent;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Reparent the existing terminal, never clone a process or inject input into another app. */
final class FloatPanel {
    private final TerminalActivity activity;
    private final WindowManager wm;
    private final LinearLayout panel;
    private LinearLayout overlay;
    private WindowManager.LayoutParams params;
    private ViewGroup parent;
    private int index;
    private android.content.SharedPreferences layout;
    private void saveLayout(){
        if(!shown()||layout==null)return;
        layout.edit().putInt("width",params.width).putInt("height",params.height)
            .putInt("left",params.x).putInt("top",params.y).apply();
    }
    private ViewGroup.LayoutParams original;
    FloatPanel(TerminalActivity a,LinearLayout content){
        activity=a;panel=content;wm=a.getWindowManager();
    }
    private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private int width(){return activity.getResources().getDisplayMetrics().widthPixels;}
    private int height(){return activity.getResources().getDisplayMetrics().heightPixels;}
    boolean shown(){return overlay!=null;}
    void show(){
        if(shown())return;
        if(!Settings.canDrawOverlays(activity)){
            try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+activity.getPackageName())));}
            catch(RuntimeException e){activity.unavailable();}
            return;
        }
        parent=(ViewGroup)panel.getParent();index=parent.indexOfChild(panel);original=panel.getLayoutParams();
        overlay=new LinearLayout(activity);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setBackgroundColor(0xff463063);
        LinearLayout row=new LinearLayout(activity);
        overlay.addView(row,new LinearLayout.LayoutParams(-1,dp(44)));
        TextView move=new TextView(activity);
        move.setText("  ⠿  DedSec Float");move.setTextColor(0xffffffff);move.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(move,new LinearLayout.LayoutParams(0,-1,1));
        Button minimize=new Button(activity);
        minimize.setText("−");minimize.setMinWidth(0);
        minimize.setContentDescription(activity.t("Minimize window","Ελαχιστοποίηση παραθύρου"));
        minimize.setOnClickListener(v->{
            android.view.inputmethod.InputMethodManager keyboard=activity.getSystemService(android.view.inputmethod.InputMethodManager.class);
            if(keyboard!=null)keyboard.hideSoftInputFromWindow(panel.getWindowToken(),0);
            restore(false);
        });
        row.addView(minimize,new LinearLayout.LayoutParams(dp(48),-1));
        Button full=new Button(activity);full.setText("↗");full.setMinWidth(0);
        full.setContentDescription(activity.t("Return to terminal","Επιστροφή στο τερματικό"));
        full.setOnClickListener(v->restore(true));row.addView(full,new LinearLayout.LayoutParams(dp(54),-1));
        TextView resize=new TextView(activity);
        resize.setText("↘");resize.setGravity(Gravity.CENTER);resize.setTextColor(0xffffffff);resize.setTextSize(20);
        resize.setContentDescription(activity.t("Resize","Μέγεθος"));
        row.addView(resize,new LinearLayout.LayoutParams(dp(52),-1));
        params=new WindowManager.LayoutParams(Math.min(width(),dp(480)),Math.min(height(),dp(350)),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|
            WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
        layout=activity.getSharedPreferences(width()>height()?"float_wide":"float_tall",0);
        params.width=Math.min(width(),Math.max(dp(270),layout.getInt("width",params.width)));
        params.height=Math.min(height(),Math.max(dp(205),layout.getInt("height",params.height)));
        params.gravity=Gravity.TOP|Gravity.START;
        params.x=Math.min(Math.max(0,layout.getInt("left",0)),width()-params.width);
        params.y=Math.min(Math.max(0,layout.getInt("top",dp(55))),height()-params.height);
        params.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        move.setOnTouchListener(drag(false));resize.setOnTouchListener(drag(true));
        try{
            parent.removeView(panel);overlay.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
            wm.addView(overlay,params);
            activity.moveTaskToBack(true);
        }catch(RuntimeException e){restore(false);activity.unavailable();}
    }
    private View.OnTouchListener drag(boolean size){
        return new View.OnTouchListener(){
            float x,y;int initialX,initialY;
            @Override public boolean onTouch(View v,MotionEvent event){
                if(!shown())return false;
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    x=event.getRawX();y=event.getRawY();
                    initialX=size?params.width:params.x;initialY=size?params.height:params.y;
                }else if(event.getActionMasked()==MotionEvent.ACTION_MOVE){
                    int a=initialX+Math.round(event.getRawX()-x),b=initialY+Math.round(event.getRawY()-y);
                    if(size){params.width=Math.min(width(),Math.max(dp(270),a));params.height=Math.min(height(),Math.max(dp(205),b));}
                    else{params.x=a;params.y=b;}
                    constrain();
                }else if(event.getActionMasked()==MotionEvent.ACTION_UP){
                    saveLayout();
                }
                return true;
            }
        };
    }
    void constrain(){
        if(!shown())return;
        params.width=Math.min(params.width,width());params.height=Math.min(params.height,height());
        params.x=Math.max(0,Math.min(params.x,width()-params.width));
        params.y=Math.max(0,Math.min(params.y,height()-params.height));
        layout=activity.getSharedPreferences(width()>height()?"float_wide":"float_tall",0);
        try{wm.updateViewLayout(overlay,params);}catch(RuntimeException e){restore(false);}
    }
    void restore(boolean bringBack){
        if(!shown())return;
        LinearLayout old=overlay;overlay=null;activity.updateTermuxVisibility();
        old.removeView(panel);
        try{wm.removeViewImmediate(old);}catch(RuntimeException ignored){}
        if(panel.getParent()==null)parent.addView(panel,Math.min(index,parent.getChildCount()),original);
        if(bringBack){
            try{
                for(android.app.ActivityManager.AppTask task:activity.getSystemService(android.app.ActivityManager.class).getAppTasks()){
                    if(task.getTaskInfo().id==activity.getTaskId()){task.moveToFront();break;}
                }
            }catch(RuntimeException ignored){}
        }
    }
}
