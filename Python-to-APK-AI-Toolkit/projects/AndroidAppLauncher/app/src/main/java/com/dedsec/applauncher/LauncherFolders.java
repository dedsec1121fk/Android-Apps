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

    private static final String MIGRATED="builtin_groups_v2";
    private static final String TOP_LEVEL="standalone_apps_v1";
    static final String FDROID="F-Droid Apps";
    private static final String WALLET_MODULE="bundle.io.horizontalsystems.bankwallet";
    static final String WALLET="embedded:"+WALLET_MODULE;

    // Explicit resets restore the optional tile. Normal launches still respect removal.
    static void stageWalletReset(Context c,SharedPreferences.Editor edit,boolean resetAll){
        edit.remove("removed_module_"+WALLET_MODULE);
        if(resetAll)return; // HomeActivity reseeds the entire catalog after applying the edit.
        SharedPreferences prefs=c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        LinkedHashSet<String> pins=LauncherFavorites.parse(prefs.getString("pinned",""));
        LinkedHashSet<String> hidden=LauncherFavorites.parse(prefs.getString("hidden",""));
        pins.add(WALLET);
        hidden.remove(WALLET);
        edit.putString("pinned",android.text.TextUtils.join("|",pins))
            .putString("hidden",android.text.TextUtils.join("|",hidden));
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(c);
        if(folders.isEmpty()&&!prefs.getString(KEY,"{}").trim().equals("{}"))return;
        if(!folders.containsKey(FDROID)&&folders.size()>=MAX_FOLDERS)return;
        LinkedHashSet<String> target=folders.computeIfAbsent(FDROID,k->new LinkedHashSet<>());
        if(target.size()>=MAX_MEMBERS&&!target.contains(WALLET))return;
        for(LinkedHashSet<String> members:folders.values())if(members!=target)members.remove(WALLET);
        target.add(WALLET);
        try{edit.putString(KEY,encode(folders));}
        catch(Exception e){android.util.Log.w("DedSecLayout","Keeping existing folders",e);}
    }

    static boolean standalone(String pkg){
        return "com.dedsec.fileexplorer".equals(pkg)||"com.dedsec.butsystem".equals(pkg)
            ||"bundle.org.mozilla.fennec_fdroid".equals(pkg);
    }
    // Move only managed tiles. Custom folders and non-catalog packages are never reset.
    static void seedRepositoryFolders(Context c){
        SharedPreferences p=c.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        if(!p.getBoolean("retired_loading_v1",false)){
            String retired="embedded:script.loadingscreen";
            SharedPreferences.Editor cleanup=p.edit();
            for(String field:new String[]{"pinned","builtin_favorites_seen","hidden"}){
                LinkedHashSet<String> values=LauncherFavorites.parse(p.getString(field,""));
                if(values.remove(retired))cleanup.putString(field,android.text.TextUtils.join("|",values));
            }
            LinkedHashMap<String,LinkedHashSet<String>> prior=read(c);
            boolean changed=false;
            for(LinkedHashSet<String> group:prior.values())changed|=group.remove(retired);
            try{
                if(changed)cleanup.putString(KEY,encode(prior));
                cleanup.putBoolean("retired_loading_v1",true).apply();
            }catch(Exception invalid){android.util.Log.w("DedSecLayout","Keeping original layout",invalid);}
        }
        if(!p.getBoolean(LauncherFavorites.AUTO,true))return;
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(c);
        boolean cleaned=false,upgradeFamily=false;
        for(String name:new String[]{FDROID,"Termux Family","DedSec Tools"}){
            LinkedHashSet<String> members=folders.get(name);
            if(members!=null&&members.removeIf(key->key.startsWith("embedded:bundle.")&&
                    DedSecCatalog.byPackage(key.substring("embedded:".length()))==null)){
                cleaned=true;
                if(members.isEmpty()&&!"DedSec Tools".equals(name))folders.remove(name);
            }
        }
        if(p.getBoolean(MIGRATED,false)){
            if(!p.getBoolean("termux_family_v2",false)){
                LinkedHashSet<String> hidden=LauncherFavorites.parse(p.getString("hidden",""));
                for(RepositoryApp app:RepositoryApp.ALL){
                    if(!app.pkg.startsWith("com.termux"))continue;
                    String key="embedded:bundle."+app.pkg;
                    if(hidden.contains(key)||p.getBoolean("removed_module_bundle."+app.pkg,false))continue;
                    boolean custom=false;
                    for(Map.Entry<String,LinkedHashSet<String>> e:folders.entrySet())
                        if(!FDROID.equals(e.getKey())&&e.getValue().contains(key))custom=true;
                    if(custom||(!folders.containsKey("Termux Family")&&folders.size()>=MAX_FOLDERS))continue;
                    LinkedHashSet<String> family=folders.computeIfAbsent("Termux Family",k->new LinkedHashSet<>());
                    if(family.size()>=MAX_MEMBERS)continue;
                    if(folders.containsKey(FDROID))folders.get(FDROID).remove(key);
                    cleaned|=family.add(key);
                }
                if(folders.containsKey(FDROID)&&folders.get(FDROID).isEmpty())folders.remove(FDROID);
                upgradeFamily=true;
            }
            // Change only seeded groups, once. User-created folders and later manual moves survive.
            boolean upgrade=!p.getBoolean(TOP_LEVEL,false);
            if(upgrade){
                for(String group:new String[]{FDROID,"Termux Family","DedSec Tools","Developer Base","Games","Network Tools","Other Tools"}){
                    LinkedHashSet<String> members=folders.get(group);
                    if(members==null)continue;
                    if(members.removeIf(key->key.startsWith("embedded:")&&standalone(key.substring(9)))){
                        cleaned=true;
                        if(members.isEmpty()&&("Termux Family".equals(group)||FDROID.equals(group)))folders.remove(group);
                    }
                }
            }
            // Restore still-pinned shortcuts left ungrouped by the 3.3.131 upgrade, once.
            if(!p.getBoolean("repository_shortcuts_v1",false)){
                LinkedHashSet<String> pins=LauncherFavorites.parse(p.getString("pinned",""));
                LinkedHashSet<String> hidden=LauncherFavorites.parse(p.getString("hidden",""));
                for(RepositoryApp app:RepositoryApp.ALL){
                    String key="embedded:bundle."+app.pkg;
                    if(!standalone("bundle."+app.pkg)&&pins.contains(key)&&!hidden.contains(key)&&!p.getBoolean("removed_module_bundle."+app.pkg,false))
                        cleaned|=LauncherFavorites.place(folders,key,repositoryFolder("bundle."+app.pkg),MAX_MEMBERS);
                }
            }
            boolean regroup=!p.getBoolean("fdroid_group_v138",false);
            if(regroup){
                LinkedHashSet<String> pins=LauncherFavorites.parse(p.getString("pinned",""));
                LinkedHashSet<String> hidden=LauncherFavorites.parse(p.getString("hidden",""));
                for(String id:new String[]{"net.thunderbird.android","org.fdroid.fdroid","io.horizontalsystems.bankwallet"}){
                    String key="embedded:bundle."+id;
                    if(!pins.contains(key)||hidden.contains(key)||p.getBoolean("removed_module_bundle."+id,false))continue;
                    if(folders.values().stream().anyMatch(group->group.contains(key)))continue;
                    if(!folders.containsKey(FDROID)&&folders.size()>=MAX_FOLDERS)continue;
                    folders.computeIfAbsent(FDROID,k->new LinkedHashSet<>());
                    cleaned|=LauncherFavorites.place(folders,key,FDROID,MAX_MEMBERS);
                }
            }
            if(regroup||cleaned||upgradeFamily||upgrade||!p.getBoolean("repository_shortcuts_v1",false)){
                try{
                    SharedPreferences.Editor edit=p.edit();
                    if(cleaned)edit.putString(KEY,encode(folders));
                    edit.putBoolean("repository_shortcuts_v1",true).putBoolean("termux_family_v2",true).putBoolean("fdroid_group_v138",true).putBoolean(TOP_LEVEL,true).apply();
                }catch(Exception error){android.util.Log.w("DedSecLayout","Preserving existing folder layout",error);}
            }
            return;
        }
        boolean fresh=!p.getBoolean("repository_folders_v1",false);
        LinkedHashSet<String> pins=LauncherFavorites.parse(p.getString("pinned",""));
        LinkedHashSet<String> hidden=LauncherFavorites.parse(p.getString("hidden",""));
        migrate(folders,pins,hidden,fresh);
        try{
            p.edit().putString(KEY,encode(folders)).putBoolean("repository_folders_v1",true)
                .putBoolean("termux_family_v1",true).putBoolean(MIGRATED,true).putBoolean("repository_shortcuts_v1",true).putBoolean("termux_family_v2",true).putBoolean("fdroid_group_v138",true).putBoolean(TOP_LEVEL,true).apply();
        }catch(Exception error){android.util.Log.w("DedSecLayout","Preserving existing folder layout",error);}
    }
    static void migrate(LinkedHashMap<String,LinkedHashSet<String>> folders,LinkedHashSet<String> pins,
                        LinkedHashSet<String> hidden,boolean fresh){
        LinkedHashSet<String> managed=new LinkedHashSet<>(java.util.Arrays.asList(
            "DedSec Tools","Termux Family",FDROID,"Developer Base","Games","Network Tools","Other Tools"));
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            String pkg=item.packageName,key="embedded:"+pkg;
            if(hidden.contains(key))continue;
            String target=repositoryFolder(pkg);
            boolean assigned=false;
            for(Map.Entry<String,LinkedHashSet<String>> group:folders.entrySet()){
                if(!group.getValue().contains(key))continue;
                if(managed.contains(group.getKey()) && (standalone(pkg)||
                        (pkg.startsWith("bundle.")&&!target.equals(group.getKey())&&pins.contains(key))))
                    group.getValue().remove(key);
                else assigned=true;
            }
            if(assigned||standalone(pkg)||!pins.contains(key))continue;
            if(!fresh&&!pkg.startsWith("bundle."))target="DedSec Tools";
            if(!folders.containsKey(target)&&folders.size()>=MAX_FOLDERS)continue;
            LinkedHashSet<String> members=folders.computeIfAbsent(target,k->new LinkedHashSet<>());
            if(members.size()<MAX_MEMBERS)members.add(key);
        }
        LinkedHashSet<String> old=folders.get("Termux Family");
        if(old!=null&&old.isEmpty())folders.remove("Termux Family");
    }
    static String repositoryFolder(String pkg){
        if(pkg.startsWith("bundle.com.termux"))return "Termux Family";
        if(pkg.startsWith("bundle."))return FDROID;
        switch(pkg){
            case "com.dedsec.deadmansswitch":case "com.dedsec.server":case "com.dedsec.devicesfinder":
            case "com.dedsec.webcreator":case "script.fileconverter":case "script.filetype":case "script.smartnotes":case "script.tree":
                return "Developer Base";
            case "script.ctfgod":case "script.detective":case "script.tamagotchi":case "script.buzz":case "script.petfriends":case "script.terminalarcade":
                return "Games";
            case "com.dedsec.network":case "com.dedsec.connections":case "com.dedsec.digitalfootprint":case "script.qr":case "script.linkshield":
                return "Network Tools";
            case "script.password":return "Other Tools";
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
        android.graphics.drawable.Drawable custom=LauncherIconOverrides.load(c,"folder:"+name);
        if(custom!=null){
            android.widget.ImageView image=new android.widget.ImageView(c);
            image.setImageDrawable(custom);
            image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            return image;
        }
        int preset=Math.max(0,Math.min(5,p.getInt("folder_icon_color",0)));
        int shape=Math.max(0,Math.min(2,p.getInt("folder_icon_shape",0)));
        int tint=LauncherAdvanced.iconColor(c,"folder:"+name,LauncherAdvanced.ICON_COLORS[preset]);
        View frame=new View(c){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                super.onDraw(canvas);
                float size=Math.min(getWidth(),getHeight());
                if(size<=0)return;
                canvas.save();
                canvas.translate((getWidth()-size)/2f,(getHeight()-size)/2f);
                canvas.scale(size/100f,size/100f);
                float radius=shape==1?1:shape==2?14:7;
                paint.setStyle(android.graphics.Paint.Style.FILL);
                android.graphics.Path folder=new android.graphics.Path();
                folder.moveTo(10,30);folder.lineTo(10,21);folder.quadTo(10,16,16,16);
                folder.lineTo(38,16);folder.lineTo(48,27);folder.lineTo(90-radius,27);
                folder.quadTo(90,27,90,27+radius);folder.lineTo(90,84-radius);
                folder.quadTo(90,84,90-radius,84);folder.lineTo(10+radius,84);
                folder.quadTo(10,84,10,84-radius);folder.close();
                paint.setColor(tint);canvas.drawPath(folder,paint);
                paint.setColor(0xFF000000);paint.setAlpha(65);
                canvas.drawRoundRect(15,39,85,79,4,4,paint);
                paint.setAlpha(255);paint.setColor(0xFFE8D7FF);
                paint.setStrokeWidth(2.5f);paint.setStyle(android.graphics.Paint.Style.STROKE);
                canvas.drawPath(folder,paint);paint.setStyle(android.graphics.Paint.Style.FILL);
                canvas.restore();
            }
        };
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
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
    // Only touch newly pinned IDs. Deleted/full groups fall back to standalone tiles.
    static void stageAdditions(Context c,SharedPreferences.Editor edit,LinkedHashSet<String> added){
        if(added.isEmpty()||!c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getBoolean("repository_folders_v1",false))return;
        LinkedHashMap<String,LinkedHashSet<String>> folders=read(c);
        boolean changed=false;
        for(String key:added){
            String pkg=key.substring("embedded:".length());
            if(standalone(pkg))continue;
            String group=repositoryFolder(pkg);
            changed|=LauncherFavorites.place(folders,key,group,MAX_MEMBERS);
        }
        if(changed)try{edit.putString(KEY,encode(folders));}
        catch(Exception error){android.util.Log.w("DedSecLayout","Keeping new favorites standalone",error);}
    }
    private static String encode(Map<String,LinkedHashSet<String>> folders)throws Exception{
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
            return json;
    }
    static void save(Context c,Map<String,LinkedHashSet<String>> folders){
        try{
            c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().putString(KEY,encode(folders)).apply();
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
        Map<String,HomeActivity.LaunchEntry> indexed=new LinkedHashMap<>();
        for(HomeActivity.LaunchEntry entry:apps)indexed.put(entry.pkg,entry);
        for(String pkg:members){HomeActivity.LaunchEntry entry=indexed.get(pkg);if(entry!=null)found.add(entry);}
        final android.widget.ScrollView scroll=new android.widget.ScrollView(a);
        LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(a,12),dp(a,10),dp(a,12),dp(a,12));
        scroll.addView(content,new android.widget.ScrollView.LayoutParams(-1,-2));
        LinearLayout header=new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(a,24),dp(a,12),dp(a,12),dp(a,0));
        TextView title=new TextView(a);title.setText(LauncherAdvanced.customLabel(a,"folder:"+name,name));title.setTextSize(20);
        title.setTypeface(null,android.graphics.Typeface.BOLD);
        title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=new TextView(a);close.setText("×");close.setTextSize(28);
        close.setGravity(Gravity.CENTER);close.setFocusable(true);
        close.setContentDescription(t(a,"Close folder","Κλείσιμο φακέλου"));
        android.util.TypedValue selectable=new android.util.TypedValue();
        if(a.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,selectable,true)
            &&selectable.resourceId!=0)close.setBackgroundResource(selectable.resourceId);
        header.addView(close,new LinearLayout.LayoutParams(dp(a,48),dp(a,48)));
        AlertDialog dialog=new AlertDialog.Builder(a).setCustomTitle(header).setView(scroll)
            .setCancelable(true).create();
        dialog.setCanceledOnTouchOutside(true);
        close.setOnClickListener(v->dialog.dismiss());
        if(found.isEmpty()){
            TextView empty=new TextView(a);empty.setText(t(a,"Empty folder","Κενός φάκελος"));
            empty.setGravity(Gravity.CENTER);content.addView(empty);
        }
        for(int i=0;i<found.size();i+=4){
            LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.HORIZONTAL);
            for(int col=0;col<4;col++){
                int index=i+col;
                LinearLayout cell=new LinearLayout(a);cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(a,2),dp(a,8),dp(a,2),dp(a,8));
                row.addView(cell,new LinearLayout.LayoutParams(0,dp(a,104),1));
                if(index>=found.size())continue;
                HomeActivity.LaunchEntry entry=found.get(index);
                String label=LauncherAdvanced.customLabel(a,entry.pkg,entry.label);
                HomeActivity home=(HomeActivity)a;
                View art=home.iconWithBadge(home.folderMemberArtwork(entry),entry.pkg,dp(a,44));
                cell.addView(art,new LinearLayout.LayoutParams(dp(a,44),dp(a,44)));
                TextView caption=new TextView(a);caption.setText(label);caption.setTextSize(11);
                caption.setGravity(Gravity.CENTER);caption.setMaxLines(2);
                caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams labelParams=new LinearLayout.LayoutParams(-1,-2);labelParams.topMargin=dp(a,5);
                cell.addView(caption,labelParams);
                art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                cell.setContentDescription(label);cell.setFocusable(true);
                cell.setOnClickListener(v->{dialog.dismiss();open.accept(entry);});
                cell.setOnLongClickListener(v->{dialog.dismiss();((HomeActivity)a).contextMenu(entry);return true;});
            }
            content.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        dialog.show();
        scroll.setContentDescription(t(a,"Folder app grid","Πλέγμα εφαρμογών φακέλου"));
    }
    private static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static void edit(Activity a,String name,List<HomeActivity.LaunchEntry> apps,Runnable refresh){
        LinkedHashSet<String> members=read(a).get(name);
        if(members!=null)selectMembers(a,apps,name,members,refresh);
    }

    static void remove(Activity a,String name,Runnable refresh){
        new AlertDialog.Builder(a).setTitle(t(a,"Delete Folder","Διαγραφή Φακέλου"))
            .setMessage(t(a,"Delete '"+name+"'? Its apps return to the regular app list. No apps are uninstalled.","Διαγραφή '"+name+"'; Οι εφαρμογές επιστρέφουν στη λίστα χωρίς απεγκατάσταση."))
            .setPositiveButton("Delete",(d,w)->{
                LinkedHashMap<String,LinkedHashSet<String>> folders=read(a);
                folders.remove(name);save(a,folders);
                String key="folder:"+name;
                LauncherAdvanced.prefs(a).edit().remove("label_"+key)
                    .remove("custom_icon_"+key).remove("icon_color_"+key)
                    .remove("swipe_"+key).remove("swipedown_"+key).apply();
                refresh.run();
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
