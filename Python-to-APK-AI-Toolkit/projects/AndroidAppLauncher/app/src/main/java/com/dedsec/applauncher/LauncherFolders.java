package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.Toast;
import android.view.ViewGroup;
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

    static LinkedHashMap<String,LinkedHashSet<String>> read(Context c){
        LinkedHashMap<String,LinkedHashSet<String>> result=new LinkedHashMap<>();
        try{
            String raw=c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getString(KEY,"{}");
            if(raw.length()>24000)return result;
            JSONObject object=new JSONObject(raw);
            Iterator<String> names=object.keys();
            while(names.hasNext() && result.size()<MAX_FOLDERS){
                String name=names.next();
                if(name.isEmpty() || name.length()>32)continue;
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
        name.setHint("Folder name");
        name.setPadding(24,15,24,15);
        new AlertDialog.Builder(a).setTitle("Create folder")
            .setView(name)
            .setPositiveButton("Next",(d,w)->{
                String folder=name.getText().toString().trim();
                if(folder.isEmpty() || folder.length()>32 || folders.containsKey(folder)
                    || folder.contains("|")){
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
        new AlertDialog.Builder(a).setTitle("Apps in "+name)
            .setMultiChoiceItems(labels,checked,(dialog,index,enabled)->{
                String key=available.get(index).pkg;
                if(enabled)selection.add(key);else selection.remove(key);
            })
            .setPositiveButton("Save folder",(d,w)->{
                LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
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
        new AlertDialog.Builder(a).setTitle("Delete folder")
            .setMessage("Remove '"+name+"' from the home screen? Apps remain installed.")
            .setPositiveButton("Delete",(d,w)->{
                LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
                folders.remove(name);save(a,folders);refresh.run();
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void addToFolder(Activity a,String pkg,Runnable refresh){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
        if(folders.isEmpty()){Toast.makeText(a,"Create a home folder first.",Toast.LENGTH_LONG).show();return;}
        String[] names=folders.keySet().toArray(new String[0]);
        new AlertDialog.Builder(a).setTitle("Add app to folder")
            .setItems(names,(d,index)->{
                LinkedHashMap<String,LinkedHashSet<String>> current=read(a);
                LinkedHashSet<String> members=current.get(names[index]);
                if(members!=null && members.size()<MAX_MEMBERS){
                    members.add(pkg);save(a,current);refresh.run();
                }
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void manage(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable refresh){
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
        ArrayList<String> names=new ArrayList<>(folders.keySet());
        names.add("+ Create folder");
        new AlertDialog.Builder(a).setTitle("Home folders")
            .setItems(names.toArray(new String[0]),(d,index)->{
                if(index==names.size()-1)create(a,apps,refresh);
                else selectMembers(a,apps,names.get(index),
                    folders.get(names.get(index)),refresh);
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
}
