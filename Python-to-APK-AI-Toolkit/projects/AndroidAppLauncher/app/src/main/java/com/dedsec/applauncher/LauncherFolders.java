package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.Toast;
import android.view.ViewGroup;
import android.view.View;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Iterator;
import java.util.function.Consumer;

/** User-created home folders stored in a small portable layout-only JSON structure. */
final class LauncherFolders {
    private static final String PREF="launcher", KEY="folders";
    private static final int MAX_FOLDERS=20, MAX_MEMBERS=100;
    private LauncherFolders(){}

    // Seed only once; deleting a folder deliberately never recreates it.
    // Group the supported catalog, not unported repository scripts.
    static void seedRepositoryFolders(Context c){
        SharedPreferences p=c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        if(p.getBoolean("repository_folders_v1",false))return;
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(c);
        LinkedHashSet<String> assigned=new LinkedHashSet<>();
        for(LinkedHashSet<String> values:folders.values())assigned.addAll(values);
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            String key="embedded:"+item.packageName;
            if(assigned.contains(key))continue;
            String name=repositoryFolder(item.packageName);
            if(!folders.containsKey(name)&&folders.size()>=MAX_FOLDERS)continue;
            LinkedHashSet<String> members=folders.computeIfAbsent(name,k->new LinkedHashSet<>());
            if(members.size()<MAX_MEMBERS)members.add(key);
        }
        save(c,folders);p.edit().putBoolean("repository_folders_v1",true).apply();
    }
    static String repositoryFolder(String pkg){
        switch(pkg){
            case "com.dedsec.deadmansswitch":case "com.dedsec.server":case "com.dedsec.devicesfinder":
            case "com.dedsec.webcreator":case "script.fileconverter":case "script.filetype":case "script.smartnotes":case "script.tree":
                return "Developer Base";
            case "script.ctfgod":case "script.detective":case "script.tamagotchi":case "script.buzz":case "script.petfriends":case "script.terminalarcade":
                return "Games";
            case "com.dedsec.network":case "com.dedsec.connections":case "com.dedsec.digitalfootprint":case "script.qr":case "script.linkshield":
                return "Network Tools";
            case "script.password":case "script.loadingscreen":return "Other Tools";
            default:return "DedSec Tools";
        }
    }
    static LinkedHashSet<String> grouped(Context c){
        LinkedHashSet<String> result=new LinkedHashSet<>();
        for(LinkedHashSet<String> values:read(c).values())result.addAll(values);
        return result;
    }
    static void detach(Context c,String pkg){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(c);
        boolean changed=false;
        for(LinkedHashSet<String> values:folders.values())changed|=values.remove(pkg);
        if(changed)save(c,folders);
    }
    private static String t(Context c,String en,String el){
        return "el".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage())?el:en;
    }

    /** Fast original folder artwork; matches selected global folder palette/shape. */
    static View icon(Context c,String name){
        SharedPreferences p=c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        int preset=Math.max(0,Math.min(5,p.getInt("folder_icon_color",0)));
        int shape=Math.max(0,Math.min(2,p.getInt("folder_icon_shape",0)));
        int[] palette={0xFF7946DB,0xFF38BDF8,0xFF42B68E,
            0xFFEA9C43,0xFFF071AA,0xFFAC9BCE};
        int tint=palette[preset];
        float density=c.getResources().getDisplayMetrics().density;
        FrameLayout frame=new FrameLayout(c);
        GradientDrawable plate=new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,new int[]{tint,0xFF1D1235});
        if(shape==2)plate.setShape(GradientDrawable.OVAL);
        else plate.setCornerRadius(shape==1?3f*density:18f*density);
        plate.setStroke(Math.max(1,Math.round(2*density)),0xFFE2CFFF);
        frame.setBackground(plate);
        LinearLayout label=new LinearLayout(c);
        label.setGravity(Gravity.CENTER);
        label.setOrientation(LinearLayout.VERTICAL);
        TextView symbol=new TextView(c);
        symbol.setText("▤");
        symbol.setTextSize(23);
        symbol.setTextColor(Color.WHITE);
        symbol.setGravity(Gravity.CENTER);
        label.addView(symbol);
        LinkedHashSet<String> selected=read(c).get(name);
        int count=selected==null?0:selected.size();
        if(count>0){
            TextView quantity=new TextView(c);
            quantity.setText(String.valueOf(count));
            quantity.setTextSize(10);
            quantity.setTextColor(0xFFE9DDFF);
            quantity.setGravity(Gravity.CENTER);
            label.addView(quantity);
        }
        frame.addView(label,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        frame.setContentDescription(name);
        return frame;
    }

    static LinkedHashMap<String,LinkedHashSet<String>> read(Context c){
        LinkedHashMap<String,LinkedHashSet<String>> result=new LinkedHashMap<>();
        try{
            String raw=c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getString(KEY,"{}");
            if(raw.length()>24000)return result;
            JSONObject object=new JSONObject(raw);
            Iterator<String> names=object.keys();
            while(names.hasNext() && result.size()<MAX_FOLDERS){
                String name=names.next();
                if(name.trim().isEmpty()||name.length()>32||name.contains("|")||name.chars().anyMatch(Character::isISOControl))continue;
                JSONArray values=object.optJSONArray(name);
                if(values==null)continue;
                LinkedHashSet<String> packages=new LinkedHashSet<>();
                for(int i=0;i<values.length() && packages.size()<MAX_MEMBERS;i++){
                    String pkg=values.optString(i,"");
                    if(pkg.matches("[a-zA-Z0-9._:-]{1,160}"))packages.add(pkg);
                }
                result.put(name,packages);
            }
        }catch(Exception ignored){}
        return result;
    }
    static void save(Context c,Map<String,LinkedHashSet<String>> folders){
        try{
            JSONObject object=new JSONObject();
            int count=0;
            for(Map.Entry<String,LinkedHashSet<String>> item:folders.entrySet()){
                if(++count>MAX_FOLDERS)break;
                JSONArray values=new JSONArray();
                for(String pkg:item.getValue())if(values.length()<MAX_MEMBERS)values.put(pkg);
                object.put(item.getKey(),values);
            }
            String json=object.toString();
            if(json.length()>24000)throw new IllegalArgumentException("Folder layout too large");
            c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().putString(KEY,json).apply();
        }catch(Exception error){Toast.makeText(c,"Cannot save folders: "+error.getMessage(),Toast.LENGTH_LONG).show();}
    }
    static void create(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable refresh){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
        if(folders.size()>=MAX_FOLDERS){
            Toast.makeText(a,"Folder limit reached",Toast.LENGTH_LONG).show();return;
        }
        EditText name=new EditText(a);
        name.setSingleLine(true);
        name.setHint(t(a,"Folder Name","Όνομα Φακέλου"));
        name.setPadding(24,15,24,15);
        new AlertDialog.Builder(a).setTitle(t(a,"Create Folder","Νέος Φάκελος"))
            .setView(name)
            .setPositiveButton("Next",(d,w)->{
                String folder=name.getText().toString().trim();
                if(folder.isEmpty() || folder.length()>32 || folders.containsKey(folder)
                    || folder.contains("|")||folder.chars().anyMatch(Character::isISOControl)){
                    Toast.makeText(a,"Use a new folder name of up to 32 characters.",Toast.LENGTH_LONG).show();
                    return;
                }
                selectMembers(a,apps,folder,new LinkedHashSet<>(),refresh);
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private static void selectMembers(Activity a,List<HomeActivity.LaunchEntry> apps,
                     String name,LinkedHashSet<String> current,Runnable refresh){
        final ArrayList<HomeActivity.LaunchEntry> available=new ArrayList<>();
        for(HomeActivity.LaunchEntry e:apps)
            if(!e.pkg.startsWith("folder:"))available.add(e);
        final String[] labels=new String[available.size()];
        final boolean[] checked=new boolean[available.size()];
        final LinkedHashSet<String> selection=new LinkedHashSet<>(current);
        for(int i=0;i<labels.length;i++){
            labels[i]=available.get(i).label;
            checked[i]=selection.contains(available.get(i).pkg);
        }
        new AlertDialog.Builder(a).setTitle(t(a,"Apps in ","Εφαρμογές σε ")+name)
            .setMultiChoiceItems(labels,checked,(dialog,index,enabled)->{
                String key=available.get(index).pkg;
                if(enabled)selection.add(key);else selection.remove(key);
            })
            .setPositiveButton(t(a,"Save Folder","Αποθήκευση Φακέλου"),(d,w)->{
                LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
                for(Map.Entry<String,LinkedHashSet<String>> entry:folders.entrySet())if(!entry.getKey().equals(name))entry.getValue().removeAll(selection);
                folders.put(name,selection);
                save(a,folders);refresh.run();
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void show(Activity a,String name,List<HomeActivity.LaunchEntry> apps,
                     Consumer<HomeActivity.LaunchEntry> open,Runnable refresh){
        LinkedHashSet<String> members=read(a).get(name);
        if(members==null)return;
        final ArrayList<HomeActivity.LaunchEntry> found=new ArrayList<>();
        for(String pkg:members)for(HomeActivity.LaunchEntry entry:apps)
            if(entry.pkg.equals(pkg)){found.add(entry);break;}
        String[] labels=new String[found.size()];
        for(int i=0;i<labels.length;i++)labels[i]=found.get(i).label;
        new AlertDialog.Builder(a).setTitle(name)
            .setItems(labels,(d,index)->open.accept(found.get(index)))
            .setPositiveButton("Edit",(d,w)->selectMembers(a,apps,name,members,refresh))
            .setNeutralButton("Delete",(d,w)->remove(a,name,refresh))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void remove(Activity a,String name,Runnable refresh){
        new AlertDialog.Builder(a).setTitle(t(a,"Delete Folder","Διαγραφή Φακέλου"))
            .setMessage(t(a,"Delete '"+name+"'? Its apps return to the regular app list. No apps are uninstalled.","Διαγραφή '"+name+"'; Οι εφαρμογές επιστρέφουν στη λίστα χωρίς απεγκατάσταση."))
            .setPositiveButton("Delete",(d,w)->{
                LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
                folders.remove(name);save(a,folders);refresh.run();
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void addToFolder(Activity a,String pkg,Runnable refresh){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
        if(folders.isEmpty()){createForApp(a,pkg,refresh);return;}
        ArrayList<String> names=new ArrayList<>(folders.keySet());
        names.add(t(a,"+ Create Folder","+ Νέος Φάκελος"));
        new AlertDialog.Builder(a).setTitle(t(a,"Add App to Folder","Προσθήκη σε Φάκελο"))
            .setItems(names.toArray(new String[0]),(d,index)->{
                if(index==names.size()-1){createForApp(a,pkg,refresh);return;}
                LinkedHashMap<String,LinkedHashSet<String>> current=read(a);
                LinkedHashSet<String> members=current.get(names.get(index));
                if(members!=null && (members.contains(pkg)||members.size()<MAX_MEMBERS)){
                    for(LinkedHashSet<String> values:current.values())values.remove(pkg);
                    members.add(pkg);save(a,current);refresh.run();
                }
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private static void createForApp(Activity a,String pkg,Runnable refresh){
        if(read(a).size()>=MAX_FOLDERS){Toast.makeText(a,t(a,"Folder limit reached","Όριο φακέλων"),Toast.LENGTH_SHORT).show();return;}
        EditText name=new EditText(a);name.setSingleLine(true);name.setHint(t(a,"Folder Name","Όνομα Φακέλου"));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(t(a,"Create Folder","Νέος Φάκελος")).setView(name)
            .setPositiveButton(t(a,"Create","Δημιουργία"),null).setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            String value=name.getText().toString().trim();
            LinkedHashMap<String,LinkedHashSet<String>> current=read(a);
            if(value.isEmpty()||value.length()>32||value.contains("|")||value.chars().anyMatch(Character::isISOControl)||current.containsKey(value)||current.size()>=MAX_FOLDERS){
                name.setError(t(a,"Choose a unique name, up to 32 characters","Μοναδικό όνομα έως 32 χαρακτήρες"));return;
            }
            for(LinkedHashSet<String> values:current.values())values.remove(pkg);
            LinkedHashSet<String> members=new LinkedHashSet<>();members.add(pkg);current.put(value,members);
            save(a,current);dialog.dismiss();refresh.run();
        }));dialog.show();
    }
    static void manage(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable refresh){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
        ArrayList<String> names=new ArrayList<>(folders.keySet());
        names.add(t(a,"+ Create Folder","+ Νέος Φάκελος"));
        new AlertDialog.Builder(a).setTitle(t(a,"Home Folders","Φάκελοι Αρχικής"))
            .setItems(names.toArray(new String[0]),(d,index)->{
                if(index==names.size()-1)create(a,apps,refresh);
                else{
                    String name=names.get(index);
                    new AlertDialog.Builder(a).setTitle(name)
                        .setItems(new String[]{t(a,"Edit Members","Επεξεργασία"),t(a,"Delete Folder","Διαγραφή Φακέλου")},(menu,action)->{
                            if(action==0)selectMembers(a,apps,name,read(a).getOrDefault(name,new LinkedHashSet<>()),refresh);
                            else remove(a,name,refresh);
                        }).setNegativeButton(android.R.string.cancel,null).show();
                }
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
}
