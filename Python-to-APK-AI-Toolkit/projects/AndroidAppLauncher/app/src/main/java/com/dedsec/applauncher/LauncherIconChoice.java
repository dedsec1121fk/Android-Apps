package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;

/** Only MAIN/LAUNCHER aliases change. HomeActivity remains the stable HOME component. */
final class LauncherIconChoice {
    private static final String[] ALIASES={"LauncherIconOriginal","LauncherIconButterflyBlack","LauncherIconButterflyWhite","LauncherIconCharon"};
    private static final int[] ICONS={R.mipmap.ic_launcher,R.mipmap.ic_launcher_butterfly_black,R.mipmap.ic_launcher_butterfly_white,R.mipmap.ic_launcher_charon};
    private LauncherIconChoice(){}
    static String label(int index,boolean greek){
        String[] names=greek?new String[]{"Αρχικό","Μαύρη πεταλούδα","Λευκή πεταλούδα","Charon"}:
            new String[]{"Original","Black butterfly","White butterfly","Charon"};
        return names[index];
    }
    private static ComponentName component(Activity activity,int index){
        return new ComponentName(activity.getPackageName(),activity.getPackageName()+"."+ALIASES[index]);
    }
    private static boolean enabled(Activity a,int index){
        int state=a.getPackageManager().getComponentEnabledSetting(component(a,index));
        return state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            (state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT&&index==0);
    }
    static int current(Activity a){
        for(int i=0;i<ALIASES.length;i++)if(enabled(a,i))return i;
        return 0;
    }
    private static void set(Activity a,int index){
        if(index<0||index>=ALIASES.length)throw new IllegalArgumentException("Invalid launcher icon");
        PackageManager pm=a.getPackageManager();
        if(Build.VERSION.SDK_INT>=33){
            ArrayList<PackageManager.ComponentEnabledSetting> settings=new ArrayList<>();
            for(int i=0;i<ALIASES.length;i++)
                settings.add(new PackageManager.ComponentEnabledSetting(component(a,i),
                    i==index?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP));
            pm.setComponentEnabledSettings(settings);
        }else{
            // Always enable the new entry before disabling any previous entry.
            pm.setComponentEnabledSetting(component(a,index),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP);
            for(int i=0;i<ALIASES.length;i++)if(i!=index)
                pm.setComponentEnabledSetting(component(a,i),PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP);
        }
    }
    static void apply(Activity a,int index,boolean greek,Runnable changed){
        try{
            set(a,index);
            changed.run();
            Toast.makeText(a,greek?"Το εικονίδιο άλλαξε. Το Android ίσως χρειαστεί χρόνο για ανανέωση.":"Launcher icon changed. Android may take a moment to update it.",Toast.LENGTH_LONG).show();
        }catch(RuntimeException error){
            Toast.makeText(a,(greek?"Αποτυχία αλλαγής εικονιδίου: ":"Could not change launcher icon: ")+error.getMessage(),Toast.LENGTH_LONG).show();
        }
    }
    static void show(Activity a,boolean greek,Runnable changed){
        int current=current(a);
        float density=a.getResources().getDisplayMetrics().density;
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return ICONS.length;}
            @Override public Object getItem(int position){return label(position,greek);}
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View old,ViewGroup parent){
                LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
                int pad=Math.round(12*density);row.setPadding(pad,pad,pad,pad);
                ImageView icon=new ImageView(a);icon.setImageResource(ICONS[position]);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int size=Math.round(54*density);row.addView(icon,new LinearLayout.LayoutParams(size,size));
                TextView name=new TextView(a);name.setTextSize(16);name.setPadding(pad,0,pad,0);
                name.setText(label(position,greek)+(position==current?" ✓":""));
                row.addView(name,new LinearLayout.LayoutParams(0,-2,1));return row;
            }
        };
        new AlertDialog.Builder(a).setTitle(greek?"Εικονίδιο Launcher":"Launcher app icon")
            .setAdapter(adapter,(d,index)->apply(a,index,greek,changed))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
}
