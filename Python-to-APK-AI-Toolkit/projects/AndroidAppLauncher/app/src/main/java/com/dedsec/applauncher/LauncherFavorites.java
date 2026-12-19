package com.dedsec.applauncher;

import java.util.Collection;
import java.util.LinkedHashSet;

/** Add new built-ins once, preserving existing favorite order and explicit removals. */
final class LauncherFavorites {
    static final String AUTO="auto_builtin_favorites";
    static final String SEEN="builtin_favorites_seen";
    private LauncherFavorites(){}
    static LinkedHashSet<String> parse(String value){
        LinkedHashSet<String> result=new LinkedHashSet<>();
        if(value!=null)for(String key:value.split("\\|"))if(!key.isEmpty())result.add(key);
        return result;
    }
    static LinkedHashSet<String> reconcile(LinkedHashSet<String> pins,LinkedHashSet<String> seen,
                          Collection<String> catalog,boolean legacySeeded){
        // Old releases stored only the pinned list. Missing entries in those
        // layouts may be intentional, so treat the existing catalog as seen.
        if(legacySeeded)seen.addAll(catalog);
        LinkedHashSet<String> added=new LinkedHashSet<>();
        for(String key:catalog)if(seen.add(key)&&pins.add(key))added.add(key);
        return added;
    }
    static boolean place(java.util.Map<String,LinkedHashSet<String>> folders,String key,String target,int limit){
        LinkedHashSet<String> members=folders.get(target);
        if(members==null||members.size()>=limit)return false;
        for(LinkedHashSet<String> group:folders.values())if(group.contains(key))return false;
        return members.add(key);
    }
}
