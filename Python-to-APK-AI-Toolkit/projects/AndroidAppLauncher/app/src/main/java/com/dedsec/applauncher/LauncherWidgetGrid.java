package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;

/** Optional per-page half-cell widget placement; original widget IDs stay device-local. */
final class LauncherWidgetGrid {
    private static final String PREF="launcher";
    private LauncherWidgetGrid(){}

    static boolean enabled(Context c){
        return c.getSharedPreferences(PREF,Context.MODE_PRIVATE)
            .getBoolean("widgets_on_home",true);
    }
    static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    static int get(Context c,int id,String part,int fallback){
        return c.getSharedPreferences(PREF,Context.MODE_PRIVATE)
            .getInt("widget_grid_"+id+"_"+part,fallback);
    }
    static void set(Context c,int id,int page,int x,int y,int width,int height,
                    int columns,int rows){
        int maxX=Math.max(2,columns*2),maxY=Math.max(2,rows*2);
        page=clamp(page,0,LauncherWorkspace.MAX_PAGES-1);
        width=clamp(width,1,maxX);
        height=clamp(height,1,maxY);
        x=clamp(x,0,maxX-width);
        y=clamp(y,0,maxY-height);
        SharedPreferences.Editor prefs=c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit();
        prefs.putInt("widget_grid_"+id+"_page",page)
            .putInt("widget_grid_"+id+"_x",x)
            .putInt("widget_grid_"+id+"_y",y)
            .putInt("widget_grid_"+id+"_w",width)
            .putInt("widget_grid_"+id+"_h",height).apply();
    }
    static int placeNew(Context c,int id,int start,int cols,int rows,java.util.List<Integer> ids){
        int w=Math.min(cols*2,4),h=Math.min(rows*2,3);
        for(int p=0;p<LauncherWorkspace.MAX_PAGES;p++){
            int page=(start+p)%LauncherWorkspace.MAX_PAGES;
            for(int y=0;y+h<=rows*2;y++)for(int x=0;x+w<=cols*2;x++){
                boolean free=true;
                for(int other:ids)if(other!=id&&get(c,other,"page",0)==page){
                    int left=get(c,other,"x",0),top=get(c,other,"y",0);
                    if(x<left+get(c,other,"w",4)&&x+w>left&&y<top+get(c,other,"h",3)&&y+h>top){free=false;break;}
                }
                if(free){set(c,id,page,x,y,w,h,cols,rows);return page;}
            }
        }
        set(c,id,start,0,0,w,h,cols,rows);return start;
    }
    static void move(Context c,int id,int x,int y,int columns,int rows){
        set(c,id,get(c,id,"page",0),x,y,
            get(c,id,"w",Math.min(columns*2,4)),
            get(c,id,"h",Math.min(rows*2,3)),columns,rows);
    }
    static void remove(Context c,int id){
        SharedPreferences.Editor edit=c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit();
        for(String key:new String[]{"page","x","y","w","h"})
            edit.remove("widget_grid_"+id+"_"+key);
        edit.apply();
    }
    private static NumberPicker spinner(Context c,String label,int min,int max,int selected,
                                        LinearLayout parent){
        LinearLayout row=new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption=new TextView(c);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setTextColor(0xFFDED3F2);
        int densityHeight=(int)(56*c.getResources().getDisplayMetrics().density+0.5f);
        row.addView(caption,new LinearLayout.LayoutParams(0,densityHeight,1));
        NumberPicker picker=new NumberPicker(c);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setWrapSelectorWheel(false);
        picker.setValue(clamp(selected,min,max));
        int pickerWidth=(int)(100*c.getResources().getDisplayMetrics().density+0.5f);
        int pickerHeight=(int)(118*c.getResources().getDisplayMetrics().density+0.5f);
        row.addView(picker,new LinearLayout.LayoutParams(pickerWidth,pickerHeight));
        parent.addView(row);
        return picker;
    }
    static void configure(Activity activity,int widgetId,int columns,int rows,Runnable refresh){
        int xMax=columns*2,yMax=rows*2;
        LinearLayout content=new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(24,10,24,10);
        content.setBackgroundColor(0xFF0A0911);
        NumberPicker page=spinner(activity,activity.getString(R.string.widget_position_page),
            1,LauncherWorkspace.MAX_PAGES,get(activity,widgetId,"page",0)+1,content);
        NumberPicker x=spinner(activity,activity.getString(R.string.widget_position_x),
            1,xMax,get(activity,widgetId,"x",0)+1,content);
        NumberPicker y=spinner(activity,activity.getString(R.string.widget_position_y),
            1,yMax,get(activity,widgetId,"y",0)+1,content);
        NumberPicker width=spinner(activity,activity.getString(R.string.widget_position_w),
            1,xMax,get(activity,widgetId,"w",Math.min(xMax,4)),content);
        NumberPicker height=spinner(activity,activity.getString(R.string.widget_position_h),
            1,yMax,get(activity,widgetId,"h",Math.min(yMax,3)),content);
        // Keep all placement controls reachable on Android 8 / small phones.
        // Without a scroll container, five tall NumberPickers were clipped.
        ScrollView scroller=new ScrollView(activity);
        scroller.setFillViewport(false);
        scroller.addView(content);
        new AlertDialog.Builder(activity)
            .setTitle(R.string.widget_placement)
            .setMessage(R.string.widget_grid_note)
            .setView(scroller)
            .setPositiveButton(R.string.save,(dialog,which)->{
                set(activity,widgetId,page.getValue()-1,x.getValue()-1,y.getValue()-1,
                    width.getValue(),height.getValue(),columns,rows);
                refresh.run();
            })
            .setNegativeButton(android.R.string.cancel,null)
            .show();
    }
}
