package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Portable, local-only launcher layout enhancements. No privileged APIs. */
final class LauncherAdvanced {
    static final String PREF="launcher";
    private static final String GROUPS="drawer_groups", DOCK="dock_apps";
    private static final int MAX_GROUPS=12, MAX_MEMBERS=180, MAX_DOCK=32;
    static final int[] ICON_COLORS={0xFF7946DB,0xFF38BDF8,0xFF42B68E,0xFFEA9C43,0xFFF071AA,0xFFAC9BCE};
    private LauncherAdvanced(){}

    static SharedPreferences prefs(Context c){
        return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
    }
    static String customLabel(Context c,String key,String original){
        String edited=prefs(c).getString("label_"+key,"");
        return edited==null||edited.isEmpty()?original:edited;
    }
    static String customIcon(Context c,String key){
        return prefs(c).getString("custom_icon_"+key,"");
    }
    static int iconColor(Context context,String key,int fallback){
        return prefs(context).getInt("icon_color_"+key,fallback);
    }
    static void chooseIconColor(Activity a,String key,boolean greek,Runnable refresh){
        String[] palette=greek
            ?new String[]{"Μωβ","Γαλάζιο","Πράσινο","Πορτοκαλί","Ροζ","Απαλό μωβ"}
            :new String[]{"Purple","Blue","Green","Orange","Pink","Lavender"};
        new AlertDialog.Builder(a).setTitle(greek?"Χρώμα εικονιδίου":"Icon color")
            .setItems(palette,(d,index)->{
                prefs(a).edit().putInt("icon_color_"+key,ICON_COLORS[index]).apply();
                refresh.run();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    static void resetLabel(Activity a,String pkg,Runnable refresh){
        prefs(a).edit().remove("label_"+pkg).apply();
        refresh.run();
    }
    static void rename(Activity a,String pkg,String current,Runnable refresh){
        EditText value=new EditText(a);
        value.setSingleLine(true);
        value.setText(customLabel(a,pkg,current));
        value.setSelectAllOnFocus(true);
        boolean folder=pkg.startsWith("folder:");
        boolean greek="el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage());
        AlertDialog.Builder editor=new AlertDialog.Builder(a).setTitle(folder
            ?(greek?"Μετονομασία φακέλου":"Rename folder"):a.getString(R.string.rename_app)).setView(value);
        if(!folder)editor.setMessage(R.string.rename_app_note);
        editor
            .setPositiveButton(R.string.save,(dialog,button)->{
                String name=value.getText().toString().trim();
                if(name.length()>44){
                    Toast.makeText(a,R.string.invalid_app_name,Toast.LENGTH_LONG).show();
                    return;
                }
                prefs(a).edit().putString("label_"+pkg,name).apply();
                refresh.run();
            })
            .setNeutralButton(R.string.reset,(dialog,button)->{
                resetLabel(a,pkg,refresh);
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    static LinkedHashSet<String> dock(Context c){
        LinkedHashSet<String> entries=new LinkedHashSet<>();
        String stored=prefs(c).getString(DOCK,"");
        if(stored==null||stored.length()>6500)return entries;
        for(String pkg:stored.split("\\|")){
            if(entries.size()>=MAX_DOCK)break;
            if(LauncherWorkspace.validLayoutKey(pkg))entries.add(pkg);
        }
        return entries;
    }
    static LinkedHashMap<String,Integer> dockSlots(Context c){
        LinkedHashMap<String,Integer> positions=new LinkedHashMap<>();
        LinkedHashSet<String> apps=dock(c);
        java.util.HashSet<Integer> occupied=new java.util.HashSet<>();
        try{
            JSONObject stored=new JSONObject(prefs(c).getString("dock_slots","{}"));
            for(String key:apps){
                int slot=stored.optInt(key,-1);
                if(slot>=0&&slot<MAX_DOCK&&occupied.add(slot))positions.put(key,slot);
            }
        }catch(Exception ignored){}
        int next=0;
        for(String key:apps){
            if(positions.containsKey(key))continue;
            while(occupied.contains(next))next++;
            if(next>=MAX_DOCK)break;
            positions.put(key,next);occupied.add(next);
        }
        return positions;
    }
    private static void saveDockSlots(Context c,Map<String,Integer> positions){
        ArrayList<Map.Entry<String,Integer>> sorted=new ArrayList<>(positions.entrySet());
        sorted.sort(Map.Entry.comparingByValue());
        JSONObject json=new JSONObject();ArrayList<String> order=new ArrayList<>();
        try{
            for(Map.Entry<String,Integer> entry:sorted){
                json.put(entry.getKey(),entry.getValue());order.add(entry.getKey());
            }
            prefs(c).edit().putString(DOCK,TextUtils.join("|",order)).putString("dock_slots",json.toString()).apply();
        }catch(Exception ex){throw new IllegalStateException("Cannot save dock positions",ex);}
    }
    static void saveDock(Context c,LinkedHashSet<String> apps){
        if(apps.size()>MAX_DOCK)throw new IllegalArgumentException("Too many dock apps");
        LinkedHashMap<String,Integer> positions=dockSlots(c);
        positions.keySet().retainAll(apps);
        java.util.HashSet<Integer> used=new java.util.HashSet<>(positions.values());
        for(String key:apps)if(!positions.containsKey(key)){
            int next=0;while(used.contains(next))next++;
            positions.put(key,next);used.add(next);
        }
        saveDockSlots(c,positions);
    }
    static void moveDock(Context c,String key,int destination){
        if(destination<0||destination>=MAX_DOCK)return;
        LinkedHashMap<String,Integer> positions=dockSlots(c);
        Integer from=positions.get(key);if(from==null)return;
        String displaced=null;
        for(Map.Entry<String,Integer> entry:positions.entrySet())
            if(entry.getValue()==destination&&!entry.getKey().equals(key)){displaced=entry.getKey();break;}
        if(displaced!=null)positions.put(displaced,from);
        positions.put(key,destination);saveDockSlots(c,positions);
    }
    static void chooseDockPosition(Activity a,String pkg,java.util.function.IntConsumer complete){
        LinkedHashMap<String,Integer> positions=dockSlots(a);
        if(!positions.containsKey(pkg))return;
        boolean greek="el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage());
        String[] labels=new String[MAX_DOCK];
        for(int i=0;i<labels.length;i++){
            String name=greek?"Κενό":"Empty";
            for(Map.Entry<String,Integer> entry:positions.entrySet())if(entry.getValue()==i){
                String key=entry.getKey();
                DedSecCatalog.Item item=key.startsWith("embedded:")?DedSecCatalog.byPackage(key.substring(9)):null;
                name=key.startsWith("folder:")?key.substring(7):item!=null?item.name:key;
                try{if(item==null&&!key.startsWith("folder:"))name=a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(key,0)).toString();}catch(Exception ignored){}
                name=customLabel(a,key,name);
                break;
            }
            labels[i]=(greek?"Σελίδα ":"Page ")+(i/4+1)+" · "+(greek?"Θέση ":"Slot ")+(i%4+1)+" — "+name;
        }
        new AlertDialog.Builder(a).setTitle(greek?"Μετακίνηση στο Dock":"Move in Dock")
            .setSingleChoiceItems(labels,positions.get(pkg),(dialog,index)->{
                moveDock(a,pkg,index);dialog.dismiss();complete.accept(index);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    static void toggleDock(Activity a,HomeActivity.LaunchEntry entry,Runnable update){
        LinkedHashSet<String> saved=dock(a);
        if(!saved.remove(entry.pkg)){
            if(saved.size()>=MAX_DOCK){
                Toast.makeText(a,R.string.dock_limit,Toast.LENGTH_LONG).show();return;
            }
            saved.add(entry.pkg);
        }
        saveDock(a,saved);update.run();
    }
    static void manageDock(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable update){
        ArrayList<HomeActivity.LaunchEntry> available=new ArrayList<>();
        for(HomeActivity.LaunchEntry entry:apps)
            if(!entry.pkg.startsWith("folder:"))available.add(entry);
        for(String name:LauncherFolders.read(a).keySet()){
            available.add(new HomeActivity.LaunchEntry(name,"folder:"+name,
                a.getDrawable(android.R.drawable.ic_menu_agenda)));
        }
        LinkedHashSet<String> previous=dock(a);
        String[] names=new String[available.size()];
        boolean[] checked=new boolean[available.size()];
        for(int i=0;i<names.length;i++){
            names[i]=customLabel(a,available.get(i).pkg,available.get(i).label);
            checked[i]=previous.contains(available.get(i).pkg);
        }
        LinkedHashSet<String> selection=new LinkedHashSet<>(previous);
        new AlertDialog.Builder(a).setTitle(R.string.manage_dock)
            .setMultiChoiceItems(names,checked,(dialog,index,on)->{
                String pkg=available.get(index).pkg;
                if(on)selection.add(pkg);else selection.remove(pkg);
            })
            .setPositiveButton(R.string.save,(dialog,index)->{
                if(selection.size()>MAX_DOCK){
                    Toast.makeText(a,R.string.dock_limit,Toast.LENGTH_LONG).show();return;
                }
                saveDock(a,selection);update.run();
            })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    static void reorderDock(Activity a,Runnable update){
        ArrayList<String> values=new ArrayList<>(dock(a));
        if(values.isEmpty())return;
        String[] labels=new String[values.size()];
        for(int i=0;i<labels.length;i++){
            String key=values.get(i);
            DedSecCatalog.Item item=key.startsWith("embedded:")?DedSecCatalog.byPackage(key.substring(9)):null;
            String name=key.startsWith("folder:")?key.substring(7):item!=null?item.name:key;
            try{if(item==null&&!key.startsWith("folder:"))name=a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(key,0)).toString();}catch(Exception ignored){}
            labels[i]=customLabel(a,key,name);
        }
        new AlertDialog.Builder(a).setTitle(R.string.reorder_dock)
            .setItems(labels,(dialog,index)->chooseDockPosition(a,values.get(index),slot->update.run()))
            .setNegativeButton(R.string.close,null).show();
    }

    static LinkedHashMap<String,LinkedHashSet<String>> drawerGroups(Context c){
        LinkedHashMap<String,LinkedHashSet<String>> result=new LinkedHashMap<>();
        String raw=prefs(c).getString(GROUPS,"{}");
        if(raw==null || raw.length()>36000)return result;
        try{
            JSONObject all=new JSONObject(raw);
            java.util.Iterator<String> names=all.keys();
            while(names.hasNext()&&result.size()<MAX_GROUPS){
                String name=names.next();
                if(name.trim().isEmpty()||name.length()>32)continue;
                JSONArray members=all.optJSONArray(name);
                if(members==null)continue;
                LinkedHashSet<String> keys=new LinkedHashSet<>();
                for(int index=0;index<members.length()&&keys.size()<MAX_MEMBERS;index++){
                    String key=members.optString(index,"");
                    if(key.matches("[a-zA-Z0-9._:-]{1,160}"))keys.add(key);
                }
                result.put(name,keys);
            }
        }catch(Exception ignored){}
        return result;
    }
    static void saveGroups(Context c,Map<String,LinkedHashSet<String>> groups){
        try{
            JSONObject object=new JSONObject();
            if(groups.size()>MAX_GROUPS)throw new IllegalArgumentException("Group limit");
            for(Map.Entry<String,LinkedHashSet<String>> group:groups.entrySet()){
                String name=group.getKey();
                if(name.length()>32 || name.trim().isEmpty())throw new IllegalArgumentException("Invalid group name");
                if(group.getValue().size()>MAX_MEMBERS)throw new IllegalArgumentException("Too many apps");
                JSONArray members=new JSONArray();
                for(String pkg:group.getValue())members.put(pkg);
                object.put(name,members);
            }
            String result=object.toString();
            if(result.length()>36000)throw new IllegalArgumentException("Group storage full");
            prefs(c).edit().putString(GROUPS,result).apply();
        }catch(Exception error){
            Toast.makeText(c,error.getMessage(),Toast.LENGTH_LONG).show();
        }
    }
    static void manageGroups(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable updated){
        LinkedHashMap<String,LinkedHashSet<String>> groups=drawerGroups(a);
        ArrayList<String> names=new ArrayList<>(groups.keySet());
        names.add(a.getString(R.string.new_drawer_group));
        new AlertDialog.Builder(a).setTitle(R.string.manage_drawer_groups)
            .setItems(names.toArray(new String[0]),(d,index)->{
                if(index==names.size()-1)createGroup(a,apps,updated);
                else editGroup(a,names.get(index),apps,updated);
            }).setNegativeButton(R.string.close,null).show();
    }
    private static void createGroup(Activity a,List<HomeActivity.LaunchEntry> apps,Runnable updated){
        if(drawerGroups(a).size()>=MAX_GROUPS){
            Toast.makeText(a,R.string.drawer_group_limit,Toast.LENGTH_LONG).show();return;
        }
        EditText input=new EditText(a);
        input.setSingleLine(true);
        input.setHint(R.string.group_name);
        new AlertDialog.Builder(a).setTitle(R.string.new_drawer_group)
            .setView(input).setPositiveButton(R.string.continue_action,(d,which)->{
                String name=input.getText().toString().trim();
                if(name.isEmpty() || name.length()>32 || name.contains("|") ||
                    drawerGroups(a).containsKey(name)){
                    Toast.makeText(a,R.string.invalid_group_name,Toast.LENGTH_LONG).show();
                    return;
                }
                editMembers(a,name,apps,updated);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    static void editGroup(Activity a,String name,List<HomeActivity.LaunchEntry> apps,Runnable updated){
        new AlertDialog.Builder(a).setTitle(name)
            .setItems(new String[]{a.getString(R.string.edit_group_members),
                    a.getString(R.string.rename_group),
                    "el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage())?"Μετακίνηση αριστερά":"Move left",
                    "el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage())?"Μετακίνηση δεξιά":"Move right",
                    a.getString(R.string.delete_group)},(dialog,index)->{
                if(index==0)editMembers(a,name,apps,updated);
                else if(index==1){
                    EditText value=new EditText(a);value.setText(name);
                    new AlertDialog.Builder(a).setTitle(R.string.rename_group).setView(value)
                        .setPositiveButton(R.string.save,(d,i)->{
                            String newName=value.getText().toString().trim();
                            LinkedHashMap<String,LinkedHashSet<String>> entries=drawerGroups(a);
                            if(newName.trim().isEmpty()||newName.length()>32||entries.containsKey(newName)){
                                Toast.makeText(a,R.string.invalid_group_name,Toast.LENGTH_LONG).show();return;
                            }
                            LinkedHashMap<String,LinkedHashSet<String>> renamed=new LinkedHashMap<>();
                            entries.forEach((key,members)->renamed.put(key.equals(name)?newName:key,members));
                            saveGroups(a,renamed);updated.run();
                        }).setNegativeButton(android.R.string.cancel,null).show();
                }else if(index==2||index==3){
                    LinkedHashMap<String,LinkedHashSet<String>> entries=drawerGroups(a);
                    ArrayList<String> order=new ArrayList<>(entries.keySet());
                    int position=order.indexOf(name),target=position+(index==2?-1:1);
                    if(position<0||target<0||target>=order.size())return;
                    Collections.swap(order,position,target);
                    LinkedHashMap<String,LinkedHashSet<String>> moved=new LinkedHashMap<>();
                    for(String key:order)moved.put(key,entries.get(key));
                    saveGroups(a,moved);updated.run();
                }else new AlertDialog.Builder(a).setTitle(R.string.delete_group)
                    .setMessage(name)
                    .setPositiveButton(R.string.delete_group,(d,i)->{
                        LinkedHashMap<String,LinkedHashSet<String>> entries=drawerGroups(a);
                        entries.remove(name);saveGroups(a,entries);updated.run();
                    }).setNegativeButton(android.R.string.cancel,null).show();
            }).show();
    }
    private static void editMembers(Activity a,String name,List<HomeActivity.LaunchEntry> apps,Runnable updated){
        LinkedHashSet<String> chosen=new LinkedHashSet<>(drawerGroups(a).getOrDefault(name,new LinkedHashSet<>()));
        String[] labels=new String[apps.size()];boolean[] marked=new boolean[apps.size()];
        for(int i=0;i<apps.size();i++){
            HomeActivity.LaunchEntry entry=apps.get(i);
            labels[i]=customLabel(a,entry.pkg,entry.label);
            marked[i]=chosen.contains(entry.pkg);
        }
        new AlertDialog.Builder(a).setTitle(name)
            .setMultiChoiceItems(labels,marked,(d,i,on)->{
                String id=apps.get(i).pkg;
                if(on)chosen.add(id);else chosen.remove(id);
            })
            .setPositiveButton(R.string.save,(d,i)->{
                if(chosen.size()>MAX_MEMBERS){
                    Toast.makeText(a,R.string.drawer_group_limit,Toast.LENGTH_LONG).show();return;
                }
                LinkedHashMap<String,LinkedHashSet<String>> all=drawerGroups(a);
                all.put(name,chosen);
                saveGroups(a,all);updated.run();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    static void setIconSwipe(Activity a,HomeActivity.LaunchEntry entry,
                  List<HomeActivity.LaunchEntry> all,Runnable updated){
        boolean greek="el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage());
        new AlertDialog.Builder(a).setTitle(R.string.icon_swipe_action)
            .setItems(greek?new String[]{"Σύρσιμο προς τα πάνω","Σύρσιμο προς τα κάτω"}:
                new String[]{"Swipe up","Swipe down"},(d,i)->chooseSwipeAction(a,entry,all,updated,i==1))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private static void chooseSwipeAction(Activity a,HomeActivity.LaunchEntry entry,
                  List<HomeActivity.LaunchEntry> all,Runnable updated,boolean down){
        ArrayList<String> titles=new ArrayList<>();
        ArrayList<String> ids=new ArrayList<>();
        titles.add(a.getString(R.string.icon_swipe_none));ids.add("");
        titles.add(a.getString(R.string.icon_swipe_info));ids.add("@info");
        titles.add(a.getString(R.string.icon_swipe_drawer));ids.add("@drawer");
        for(HomeActivity.LaunchEntry item:all){
            if(!item.pkg.equals(entry.pkg)){
                titles.add(a.getString(R.string.icon_swipe_launch)+" "+customLabel(a,item.pkg,item.label));
                ids.add(item.pkg);
            }
        }
        new AlertDialog.Builder(a).setTitle(R.string.icon_swipe_action)
            .setItems(titles.toArray(new String[0]),(d,i)->{
                prefs(a).edit().putString(swipeKey(entry.pkg,down),ids.get(i)).apply();
                updated.run();
            }).setNegativeButton(R.string.close,null).show();
    }
    static String swipe(Context a,String pkg,boolean down){return prefs(a).getString(swipeKey(pkg,down),"");}
    private static String swipeKey(String pkg,boolean down){return (down?"swipedown_":"swipe_")+pkg;}
}
