package com.dedsec.applauncher;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Movable home grid; removing an app closes gaps while explicit moves remain available. */
final class LauncherWorkspace {
    private static final String KEY="workspace_slots";
    static final int MAX_SLOTS=700,MAX_PAGES=8;
    private LauncherWorkspace(){}
    static boolean validLayoutKey(String key){
        if(key==null)return false;
        if(key.startsWith("folder:")){
            String name=key.substring(7);
            return !name.trim().isEmpty()&&name.length()<=32&&name.indexOf('|')<0&&name.chars().noneMatch(Character::isISOControl);
        }
        return key.matches("[a-zA-Z0-9._:-]{1,160}");
    }

    static LinkedHashMap<String,Integer> read(
        SharedPreferences preferences,List<HomeActivity.LaunchEntry> favorites){
        LinkedHashMap<String,Integer> result=new LinkedHashMap<>();
        HashSet<Integer> occupied=new HashSet<>();
        String raw=preferences.getString(KEY,"{}");
        JSONObject record=null;
        try{if(raw!=null && raw.length()<=100000)record=new JSONObject(raw);}
        catch(Exception ignored){}
        for(HomeActivity.LaunchEntry item:favorites){
            String pkg=item.pkg;
            int slot=record==null?-1:record.optInt(pkg,-1);
            if(slot>=0 && slot<MAX_SLOTS && occupied.add(slot)){
                result.put(pkg,slot);
            }
        }
        // Restored but not yet installed apps keep their reserved slots.
        boolean preserve=preferences.getBoolean("layout_preserve_missing",false);
        if(preserve&&record!=null){
            java.util.Iterator<String> keys=record.keys();
            while(keys.hasNext()){
                String key=keys.next();int slot=record.optInt(key,-1);
                if(!result.containsKey(key)&&validLayoutKey(key)&&slot>=0&&slot<MAX_SLOTS&&occupied.add(slot))result.put(key,slot);
            }
        }
        int next=0;
        for(HomeActivity.LaunchEntry item:favorites){
            if(result.containsKey(item.pkg))continue;
            while(next<MAX_SLOTS && occupied.contains(next))next++;
            if(next>=MAX_SLOTS)break;
            result.put(item.pkg,next);
            occupied.add(next);
            next++;
        }
        // Stored positions include removed, hidden, or uninstalled entries.
        // Only removal compacts; explicit moves into empty cells stay intact.
        boolean removed=false;
        if(record!=null){
            java.util.Iterator<String> keys=record.keys();
            while(keys.hasNext())if(!result.containsKey(keys.next())){removed=true;break;}
        }
        if(removed&&!preserve)result=compact(result);
        boolean changed=record==null||record.length()!=result.size();
        if(!changed)for(Map.Entry<String,Integer> item:result.entrySet())
            if(record.optInt(item.getKey(),-1)!=item.getValue()){changed=true;break;}
        if(changed)save(preferences,result);
        return result;
    }
    static LinkedHashMap<String,Integer> compact(Map<String,Integer> positions){
        ArrayList<Map.Entry<String,Integer>> ordered=new ArrayList<>(positions.entrySet());
        ordered.sort(Map.Entry.comparingByValue());
        LinkedHashMap<String,Integer> packed=new LinkedHashMap<>();
        for(Map.Entry<String,Integer> item:ordered)packed.put(item.getKey(),packed.size());
        return packed;
    }
    static void save(SharedPreferences preferences,Map<String,Integer> positions){
        try{
            JSONObject state=new JSONObject();
            for(Map.Entry<String,Integer> row:positions.entrySet()){
                String name=row.getKey();int slot=row.getValue();
                if(validLayoutKey(name) &&
                    slot>=0 && slot<MAX_SLOTS)state.put(name,slot);
            }
            preferences.edit().putString(KEY,state.toString()).apply();
        }catch(Exception ignored){}
    }
    static int pageCount(SharedPreferences preferences,Map<String,Integer> positions,int perPage){
        int max=0;
        for(int index:positions.values())max=Math.max(index+1,max);
        int needed=Math.max(1,(max+perPage-1)/perPage);
        return Math.max(needed,Math.max(1,Math.min(MAX_PAGES,
            preferences.getInt("workspace_pages",1))));
    }
    static ArrayList<HomeActivity.LaunchEntry> page(
            Map<String,Integer> positions,List<HomeActivity.LaunchEntry> favorites,
            int page,int perPage){
        ArrayList<HomeActivity.LaunchEntry> result=new ArrayList<>();
        LinkedHashMap<Integer,HomeActivity.LaunchEntry> at=new LinkedHashMap<>();
        for(HomeActivity.LaunchEntry app:favorites){
            Integer slot=positions.get(app.pkg);
            if(slot!=null)at.put(slot,app);
        }
        int start=page*perPage;
        for(int i=0;i<perPage;i++){
            HomeActivity.LaunchEntry app=at.get(start+i);
            result.add(app!=null?app:new HomeActivity.LaunchEntry(
                "", "slot:"+(start+i),null,true));
        }
        return result;
    }
    static void move(SharedPreferences p,List<HomeActivity.LaunchEntry> favorites,
                      String pkg,int absolute){
        if(absolute<0 || absolute>=MAX_SLOTS)return;
        LinkedHashMap<String,Integer> positions=read(p,favorites);
        Integer from=positions.get(pkg);
        if(from==null)return;
        String displaced=null;
        for(Map.Entry<String,Integer> entry:positions.entrySet()){
            if(!entry.getKey().equals(pkg) && entry.getValue()==absolute){
                displaced=entry.getKey();
                break;
            }
        }
        if(displaced!=null)positions.put(displaced,from);
        positions.put(pkg,absolute);
        save(p,positions);
    }
    static String safeBackup(String raw){
        if(raw==null || raw.length()>100000)
            throw new IllegalArgumentException("Invalid workspace data");
        try{
            JSONObject record=new JSONObject(raw);
            if(record.length()>MAX_SLOTS)throw new IllegalArgumentException("Too many positions");
            java.util.Iterator<String> names=record.keys();
            HashSet<Integer> slots=new HashSet<>();
            while(names.hasNext()){
                String name=names.next();int slot=record.getInt(name);
                if(!validLayoutKey(name) ||
                    slot<0 || slot>=MAX_SLOTS || !slots.add(slot))
                    throw new IllegalArgumentException("Invalid workspace position");
            }
        }catch(org.json.JSONException error){
            throw new IllegalArgumentException("Invalid workspace JSON",error);
        }
        return raw;
    }
}
