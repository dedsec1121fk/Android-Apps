package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Portable launcher layout and built-in app files. */
final class LauncherPortableBackup {
    static final int EXPORT=6028, IMPORT=6029;
    private static final long IMAGE_MAX=8L*1024*1024, TOTAL_MAX=64L*1024*1024;
    private static final int MANIFEST_MAX=1024*1024, MAX_ICONS=500;
    private static final String[] BOOLEANS=("linux_choose_profile linux_local_terminal builtin_groups_v2 auto_builtin_favorites drawer drawer_labels show_dock show_dock_apps show_drawer_button show_quick_controls show_notification_dots show_embedded_notification_dots widgets_on_home drawer_show_tabs drawer_show_search drawer_animations continuous_butterfly_animation infinite_home_scroll performance_mode show_page_indicator icon_label_shadows compact_home free_layout lock_layout theme_icons_enabled show_labels show_markers show_clock show_search hardware_skin hardware_tile_frames hardware_show_logo dashboard_butterfly dashboard_extended dashboard_status show_fk_bar drawer_sections drawer_wallpaper wallpaper_follow_theme wallpaper_match_contrast drawer_builtin_tab_1 drawer_builtin_tab_2 drawer_builtin_tab_3 drawer_builtin_tab_4").split(" ");
    private static final String[] INTS=("columns rows text wallpaper drawer_columns drawer_icon_size drawer_label_size theme_mode accent_preset badge_style widget_corner_radius drawer_scroll_mode drawer_gap drawer_animation_duration dock_height dock_bg_opacity gesture_up gesture_down gesture_double_tap gesture_pinch_in gesture_pinch_out gesture_two_finger_down dock_icon_size dock_drawer_icon workspace_pages drawer_sort label_tint wallpaper_dim swipe_down_action folder_icon_color app_icon_shape folder_icon_shape generated_icon_shape home_label_lines drawer_label_lines icon_size grid_gap home_side_padding butterfly_height dashboard_opacity dashboard_style dashboard_telemetry_height dashboard_width_percent dock_page home_outer_margin home_vertical_margin icon_artwork_style icon_border_width icon_label_gap wallpaper_scale wallpaper_scope performance_profile").split(" ");
    private static final String[] STRINGS=("drawer_manual_order dock_apps dock_slots drawer_groups workspace_slots icon_pack folders pinned hidden builtin_favorites_seen").split(" ");
    private static final String[] SEEDS=("home_refresh_v334 theme_wallpaper_default_v1 explorer_visible_v386 explorer_favorite_v386 embedded_favorites_v334 preservation_favorite_seeded monitor_favorite_seeded repository_folders_v1 termux_family_v1 wallpaper_image_sync_v5 wallpaper_system_sync_v4 wallpaper_system_sync_v3 wallpaper_system_sync_v2").split(" ");
    private LauncherPortableBackup(){}
    static String t(Activity a,String en,String el){return "el".equals(a.getSharedPreferences("ui",0).getString("language",""))?el:en;}
    private static boolean contains(String[] values,String key){return Arrays.asList(values).contains(key);}
    private static boolean dynamic(String key,String prefix){return key.startsWith(prefix)&&LauncherWorkspace.validLayoutKey(key.substring(prefix.length()));}
    private static boolean knownKey(String key){
        return contains(BOOLEANS,key)||contains(INTS,key)||contains(STRINGS,key)
            ||dynamic(key,"removed_module_")||dynamic(key,"icon_color_")||dynamic(key,"label_")
            ||dynamic(key,"swipe_")||dynamic(key,"swipedown_");
    }
    private static boolean allowed(String key,Object value){
        if(contains(BOOLEANS,key)||dynamic(key,"removed_module_"))return value instanceof Boolean;
        if("performance_profile".equals(key))return value instanceof Integer&&((Integer)value)>=0&&((Integer)value)<=2;
        if("dock_drawer_icon".equals(key))return value instanceof Integer&&((Integer)value)>=0&&((Integer)value)<=11;
        if(contains(INTS,key))return value instanceof Integer&&((Integer)value)>=-1&&((Integer)value)<=10000;
        if(dynamic(key,"icon_color_"))return value instanceof Integer;
        if(contains(STRINGS,key))return value instanceof String&&((String)value).length()<=100000;
        if(dynamic(key,"label_"))return value instanceof String&&((String)value).length()<=44;
        if(dynamic(key,"swipe_")||dynamic(key,"swipedown_"))return value instanceof String&&(((String)value).isEmpty()||"@info".equals(value)||"@drawer".equals(value)||LauncherWorkspace.validLayoutKey((String)value));
        return false;
    }
    private static final String[] GRID_FIELDS={"page","x","y","w","h"};
    static JSONObject exportWidgetGrid(Map<String,?> snapshot,int widgetId)throws Exception{
        JSONObject grid=new JSONObject();
        for(String field:GRID_FIELDS){
            Object value=snapshot.get("widget_grid_"+widgetId+"_"+field);
            if(value!=null)grid.put(field,value);
        }
        validateWidgetGrid(grid);
        return grid;
    }
    static void validateWidgetGrid(JSONObject grid)throws Exception{
        for(Iterator<String> keys=grid.keys();keys.hasNext();){
            String key=keys.next();
            Object value=grid.get(key);
            if(!(value instanceof Integer))throw new IOException("Invalid widget grid value");
            int n=(Integer)value;
            boolean valid;
            switch(key){
                case "page":valid=n>=0&&n<LauncherWorkspace.MAX_PAGES;break;
                case "x":valid=n>=0&&n<14;break;
                case "y":valid=n>=0&&n<16;break;
                case "w":valid=n>=1&&n<=14;break;
                case "h":valid=n>=1&&n<=16;break;
                default:valid=false;
            }
            if(!valid)throw new IOException("Invalid widget grid field: "+key);
        }
    }
    static void restoreWidgetGrid(SharedPreferences.Editor editor,int widgetId,JSONObject grid)throws JSONException{
        for(String field:GRID_FIELDS){
            String key="widget_grid_"+widgetId+"_"+field;
            if(grid!=null&&grid.has(field))editor.putInt(key,grid.getInt(field));
            else editor.remove(key);
        }
    }
    // Embedded Activity.getPreferences() uses its fully-qualified name because
    // Explorer's Java package differs from the launcher's application ID.
    private static final String EXPLORER_PREF="com.dedsec.fileexplorer.ExplorerActivity";
    private static boolean explorerPreference(String key,Object value){
        if(Arrays.asList("show_by_grid","grid","image_grid","hidden_files","start_in_storage","reverse_sort").contains(key))
            return value instanceof Boolean;
        if(!(value instanceof Integer))return false;
        int n=(Integer)value;
        return ("palette".equals(key)&&n>=0&&n<=2)||("file_sort".equals(key)&&n>=0&&n<=3);
    }
    private static boolean terminalPreference(String key,Object value){
        if(!key.matches("[a-z0-9_]{1,60}_(size|fit|follow|wrap)"))return false;
        if(!key.endsWith("_size"))return value instanceof Boolean;
        if(!(value instanceof Number))return false;
        double size=((Number)value).doubleValue();
        return size>=4&&size<=30;
    }

    private static void writeEntry(ZipOutputStream zip,String name,InputStream in,long limit)throws IOException{
        zip.putNextEntry(new ZipEntry(name));copy(in,zip,limit);zip.closeEntry();
    }
    static long copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] buffer=new byte[16384];long size=0;int n;
        while((n=in.read(buffer))!=-1){size+=n;if(size>limit)throw new IOException("Backup entry exceeds size limit");out.write(buffer,0,n);}
        return size;
    }
    private static void checkImage(File file)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(file.getAbsolutePath(),bounds);
        if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>16000||bounds.outHeight>16000)
            throw new IOException("Invalid custom icon image");
    }
    private static void put(SharedPreferences.Editor editor,String key,Object value){
        if(value instanceof String)editor.putString(key,(String)value);
        else if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);
        else if(value instanceof Integer)editor.putInt(key,(Integer)value);
        else throw new IllegalArgumentException("Invalid preference type");
    }
    static void export(Activity a){
        android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);i.setType("application/zip");
        i.putExtra(android.content.Intent.EXTRA_TITLE,"DedSecLauncher-Layout.zip");a.startActivityForResult(i,EXPORT);
    }
    static void importBackup(Activity a){
        android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);i.setType("*/*");
        // Document providers can assign different MIME types to the same backup.
        // The archive reader validates the format before applying any preferences.
        a.startActivityForResult(i,IMPORT);
    }
    static boolean onResult(Activity a,int request,int result,android.content.Intent data){
        if(request!=EXPORT&&request!=IMPORT&&request!=BackupReview.EXPORT_LOCKED)return false;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null)return true;
        Uri uri=data.getData();
        if(request==EXPORT)run(a,true,()->write(a,uri,null));
        else if(request==BackupReview.EXPORT_LOCKED)BackupReview.password(a,uri,true);
        else BackupReview.inspect(a,uri,null);
        return true;
    }
    interface Job{String run()throws Exception;}
    static void run(Activity a,boolean exporting,Job job){
        android.app.ProgressDialog progress=new android.app.ProgressDialog(a);
        progress.setMessage(t(a,"Processing launcher backup…","Επεξεργασία αντιγράφου…"));progress.setCancelable(false);progress.show();
        new Thread(()->{
            try{String report=job.run();a.runOnUiThread(()->{
                progress.dismiss();if(a.isFinishing()||a.isDestroyed())return;
                if(report==null)Toast.makeText(a,t(a,"Launcher backup exported.","Η διάταξη εξήχθη."),Toast.LENGTH_LONG).show();
                else if(exporting){
                    new AlertDialog.Builder(a).setTitle(t(a,"Backup exported","Η διάταξη εξήχθη")).setMessage(report)
                        .setPositiveButton(android.R.string.ok,null).show();
                }else if(!"LEGACY".equals(report)){
                    new AlertDialog.Builder(a).setTitle(t(a,"Layout restored","Η διάταξη επανήλθε")).setMessage(report)
                    .setPositiveButton(android.R.string.ok,(d,w)->{
                            d.dismiss();
                            if(a instanceof HomeActivity)((HomeActivity)a).reloadAfterBackupRestore();
                            else a.recreate();
                        }).setCancelable(false).show();
                }
            });}catch(Exception e){a.runOnUiThread(()->{progress.dismiss();if(!a.isFinishing()&&!a.isDestroyed()){new AlertDialog.Builder(a).setTitle(t(a,"Backup operation failed","Αποτυχία αντιγράφου")).setMessage(String.valueOf(e.getMessage())).setPositiveButton(android.R.string.ok,null).show();}});}
        },"DedSecLayoutBackup").start();
    }
    private static void requireClosedDataModules(Activity a)throws IOException{
        for(Map.Entry<String,ModuleApplication.Status> entry:ModuleApplication.snapshot(a).entrySet()){
            String key=entry.getKey();
            if(entry.getValue().active()&&(key.startsWith("script.")||key.equals("com.dedsec.offlinesurvival")
                ||key.equals("com.dedsec.linuxenvironment")||key.equals("com.dedsec.fileexplorer"))){
                throw new IOException(t(a,"Close Smart Notes, script tools, Offline Survival, File Explorer and Linux workspaces in App Monitor before exporting or restoring.",
                    "Κλείσε τις Σημειώσεις, τα εργαλεία σεναρίων, το Offline Survival, την Εξερεύνηση Αρχείων και το Linux από την Παρακολούθηση εφαρμογών."));
            }
        }
    }
    private static Set<String> bookmarks(JSONArray list)throws Exception{
        Set<String> result=new LinkedHashSet<>();
        if(list.length()>2000)throw new IOException("Too many bookmarks");
        for(int i=0;i<list.length();i++){
            String value=list.getString(i);
            Uri item=Uri.parse(value);
            if(value.length()>4096||!"content".equals(item.getScheme())||item.getAuthority()==null||
                !item.getAuthority().matches("[A-Za-z0-9._-]+")||item.getQuery()!=null||item.getFragment()!=null||
                item.getPathSegments().size()!=4||!"tree".equals(item.getPathSegments().get(0))||
                !"document".equals(item.getPathSegments().get(2)))throw new IOException("Invalid bookmark");
            result.add(value);
        }
        return result;
    }
    static String write(Activity a,Uri target,char[] password)throws Exception{
        requireClosedDataModules(a);
        SharedPreferences p=a.getSharedPreferences("launcher",0);
        Map<String,?> snapshot=p.getAll();JSONObject prefs=new JSONObject(),icons=new JSONObject();JSONArray widgets=new JSONArray();
        for(Map.Entry<String,?> e:snapshot.entrySet()){
            if(!knownKey(e.getKey()))continue;
            if(!allowed(e.getKey(),e.getValue()))throw new IOException("Cannot export setting "+e.getKey());
            prefs.put(e.getKey(),e.getValue());
        }
        int unavailableWidgets=0;
        AppWidgetManager manager=AppWidgetManager.getInstance(a);
        for(String token:p.getString("widget_ids","").split(",")){
            if(token.isEmpty())continue;int id=Integer.parseInt(token);
            AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);
            if(info==null){
                unavailableWidgets++;
                continue;
            }
            widgets.put(new JSONObject().put("provider",info.provider.flattenToString()).put("grid",exportWidgetGrid(snapshot,id)).put("width",p.getInt("widget_width_"+id,250)).put("height",p.getInt("widget_height_"+id,135)));
        }
        // Build a complete local archive before touching the destination.
        File archive=File.createTempFile("layout-",".zip",a.getCacheDir());
        try{
            try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(archive)))){
                long sum=0;int index=0;
                for(Map.Entry<String,?> e:snapshot.entrySet()){
                    if(!dynamic(e.getKey(),"custom_icon_")||!(e.getValue() instanceof String)||((String)e.getValue()).isEmpty())continue;
                    if(index>=MAX_ICONS)throw new IOException("Too many custom icons");
                    Uri uri=Uri.parse((String)e.getValue());String name="icons/"+(++index)+".img";
                    File tmp=File.createTempFile("icon-",".img",a.getCacheDir());
                    try{
                        try(InputStream in=a.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){
                            if(in==null)throw new IOException("Cannot read icon "+e.getKey());sum+=copy(in,out,IMAGE_MAX);
                        }
                        if(sum>TOTAL_MAX)throw new IOException("Custom icons exceed backup size limit");
                        checkImage(tmp);try(InputStream in=new FileInputStream(tmp)){writeEntry(zip,name,in,IMAGE_MAX);}
                        icons.put(e.getKey(),name);
                    }finally{tmp.delete();}
                }
                int dataFiles=BuiltInDataBackup.write(a.getFilesDir(),zip);
                JSONObject terminal=new JSONObject();
                for(Map.Entry<String,?> entry:a.getSharedPreferences("terminal_display",0).getAll().entrySet()){
                    if(terminalPreference(entry.getKey(),entry.getValue()))terminal.put(entry.getKey(),entry.getValue());
                }
                JSONObject explorer=new JSONObject();
                for(Map.Entry<String,?> entry:a.getSharedPreferences(EXPLORER_PREF,0).getAll().entrySet())
                    if(explorerPreference(entry.getKey(),entry.getValue()))explorer.put(entry.getKey(),entry.getValue());
                JSONArray marks=new JSONArray(new TreeSet<>(a.getSharedPreferences(EXPLORER_PREF,0)
                    .getStringSet("bookmarks",Collections.emptySet())));
                bookmarks(marks);
                JSONObject j=new JSONObject().put("explorer_bookmarks",marks).put("format","dedsec-launcher-layout").put("schema",3)
                    .put("explorer_display",explorer)
                    .put("terminal_display",terminal)
                    .put("built_in_files",dataFiles)
                    .put("preferences",prefs).put("icons",icons).put("widgets",widgets)
                    .put("language",a.getSharedPreferences("ui",0).getString("language",""))
                    .put("launcher_icon",LauncherIconChoice.current(a));
                byte[] bytes=j.toString(2).getBytes(StandardCharsets.UTF_8);
                if(bytes.length>MANIFEST_MAX)throw new IOException("Layout manifest too large");
                writeEntry(zip,"layout.json",new ByteArrayInputStream(bytes),MANIFEST_MAX);
            }
            try(InputStream in=new FileInputStream(archive);OutputStream out=a.getContentResolver().openOutputStream(target,"wt")){
                if(out==null)throw new IOException("Cannot open destination");
                if(password==null)copy(in,out,BackupReview.LIMIT);else ProtectedBackup.protect(in,out,password);
                out.flush();
            }
        }finally{archive.delete();}
        if(unavailableWidgets==0)return null;
        return t(a,"Your launcher backup was saved. Unavailable widgets omitted: ","Η διάταξή σου αποθηκεύτηκε. Παραλείφθηκαν μη διαθέσιμα widget: ")+unavailableWidgets;
    }
    static String read(Activity a,File snapshot,boolean[] selection)throws Exception{
        boolean layout=selection[0],filesSelected=selection[1];
        try(BufferedInputStream in=new BufferedInputStream(new FileInputStream(snapshot))){
            File root=new File(a.getFilesDir(),"layout-icons");if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Cannot create icon storage");
            File stage=new File(root,UUID.randomUUID().toString());if(!stage.mkdir())throw new IOException("Cannot stage backup");
            boolean committed=false;
            try(BuiltInDataBackup builtIns=new BuiltInDataBackup(a.getFilesDir())){
                JSONObject manifest=null;HashMap<String,File> images=new HashMap<>();HashSet<String> seen=new HashSet<>();long total=0,skipped=0;int dataCount=0;
                try(ZipInputStream zip=new ZipInputStream(in)){
                    ZipEntry entry;
                    while((entry=zip.getNextEntry())!=null){
                        String name=entry.getName();
                        if(!seen.add(name)||entry.isDirectory()||seen.size()>MAX_ICONS+1+BuiltInDataBackup.MAX_FILES)throw new IOException("Unexpected ZIP entry");
                        if("layout.json".equals(name)){
                            ByteArrayOutputStream bytes=new ByteArrayOutputStream();copy(zip,bytes,MANIFEST_MAX);
                            manifest=new JSONObject(bytes.toString("UTF-8"));
                        }else if(name.matches("icons/[1-9][0-9]{0,2}\\.img")){
                            File file=new File(stage,name.substring(6));
                            try(OutputStream out=new FileOutputStream(file)){total+=copy(zip,out,IMAGE_MAX);}
                            if(total>TOTAL_MAX)throw new IOException("Backup images too large");checkImage(file);images.put(name,file);
                        }else if(name.startsWith(BuiltInDataBackup.PREFIX)){
                            String path=name.substring(BuiltInDataBackup.PREFIX.length());
                            if(!BuiltInDataBackup.allowed(path)||++dataCount>BuiltInDataBackup.MAX_FILES)throw new IOException("Invalid built-in path");
                            if(filesSelected)builtIns.stage(path,zip);
                            else skipped+=copy(zip,new OutputStream(){
                                @Override public void write(int b){}
                                @Override public void write(byte[] b,int off,int len){}
                            },BuiltInDataBackup.MAX_BYTES-skipped);
                        }else throw new IOException("Unexpected ZIP entry");
                        zip.closeEntry();
                    }
                }
                if(manifest==null||(manifest.getInt("schema")!=2&&manifest.getInt("schema")!=3)||!"dedsec-launcher-layout".equals(manifest.getString("format")))throw new IOException("Unsupported launcher backup");
                if((manifest.getInt("schema")==2&&dataCount!=0)
                    ||manifest.optInt("built_in_files",0)!=dataCount)
                    throw new IOException("Built-in file count does not match the manifest");
                JSONObject terminal=selection[3]&&manifest.getInt("schema")==3?manifest.getJSONObject("terminal_display"):null;
                if(terminal!=null){
                    if(terminal.length()>500)throw new IOException("Too many terminal settings");
                    for(Iterator<String> it=terminal.keys();it.hasNext();){
                        String key=it.next();
                        if(!terminalPreference(key,terminal.get(key)))throw new IOException("Invalid terminal setting");
                    }
                    if(terminal.length()>0)requireClosedDataModules(a);
                }
                if(filesSelected)requireClosedDataModules(a);
                Set<String> incoming=selection[2]&&manifest.has("explorer_bookmarks")?
                    bookmarks(manifest.getJSONArray("explorer_bookmarks")):Collections.emptySet();
                JSONObject explorer=selection[2]&&manifest.has("explorer_display")?manifest.getJSONObject("explorer_display"):null;
                if(explorer==null&&!incoming.isEmpty())throw new IOException("Missing Explorer settings");
                if(explorer!=null){
                    if(explorer.length()>8)throw new IOException("Too many Explorer settings");
                    for(Iterator<String> it=explorer.keys();it.hasNext();){
                        String key=it.next();
                        if(!explorerPreference(key,explorer.get(key)))throw new IOException("Invalid Explorer setting");
                    }
                    ModuleApplication.Status explorerStatus=ModuleApplication.snapshot(a).get("com.dedsec.fileexplorer");
                    if(explorerStatus!=null&&explorerStatus.active())
                        throw new IOException(t(a,"Close File Explorer in App Monitor before restoring.","Κλείσε την Εξερεύνηση Αρχείων από την Παρακολούθηση εφαρμογών."));
                }
                JSONObject prefs=manifest.getJSONObject("preferences"),icons=manifest.getJSONObject("icons");
                JSONArray widgets=manifest.getJSONArray("widgets");String language=manifest.getString("language");
                int alias=manifest.getInt("launcher_icon");
                if(!Arrays.asList("en","el","").contains(language)||alias<0||alias>3||prefs.length()>4000||widgets.length()>6||icons.length()!=images.size())throw new IOException("Invalid manifest");
                for(Iterator<String> it=prefs.keys();it.hasNext();){String key=it.next();if(!allowed(key,prefs.get(key)))throw new IOException("Invalid preference: "+key);}
                // Validate compound layout records before touching existing preferences.
                if(prefs.has("workspace_slots"))LauncherWorkspace.safeBackup(prefs.getString("workspace_slots"));
                if(prefs.has("folders"))LauncherLayoutTransfer.safeFolders(prefs.getString("folders"));
                if(prefs.has("drawer_groups"))LauncherLayoutTransfer.safeGroups(prefs.getString("drawer_groups"));
                if(prefs.has("dock_apps"))LauncherLayoutTransfer.safeDock(prefs.getString("dock_apps"));
                if(prefs.has("dock_slots"))LauncherLayoutTransfer.safeDockSlots(prefs.getString("dock_slots"),prefs.optString("dock_apps",""));
                for(String key:new String[]{"pinned","hidden",LauncherFavorites.SEEN})if(prefs.has(key))LauncherLayoutTransfer.safePinned(prefs.getString(key));
                if(prefs.has("icon_pack"))LauncherLayoutTransfer.safeIconPack(prefs.getString("icon_pack"));
                HashSet<String> refs=new HashSet<>();
                for(Iterator<String> it=icons.keys();it.hasNext();){
                    String key=it.next(),name=icons.getString(key);
                    if(!dynamic(key,"custom_icon_")||!images.containsKey(name)||!refs.add(name))throw new IOException("Invalid custom icon reference");
                }
                for(int i=0;i<widgets.length();i++){
                    JSONObject w=widgets.getJSONObject(i);
                    if(w.has("grid"))validateWidgetGrid(w.getJSONObject("grid"));
                    if(ComponentName.unflattenFromString(w.getString("provider"))==null||w.getInt("width")<180||w.getInt("width")>320||w.getInt("height")<110||w.getInt("height")>220)throw new IOException("Invalid widget descriptor");
                }
                SharedPreferences p=a.getSharedPreferences("launcher",0);
                SharedPreferences.Editor editor=p.edit();
                ArrayList<Integer> old=new ArrayList<>(),selected=new ArrayList<>(),allocated=new ArrayList<>();
                ArrayList<String> missing=new ArrayList<>();
                AppWidgetHost host=layout?new AppWidgetHost(a,7843):null;
                if(layout){
                for(Map.Entry<String,?> e:p.getAll().entrySet())if(knownKey(e.getKey())||dynamic(e.getKey(),"custom_icon_"))editor.remove(e.getKey());
                for(Iterator<String> it=prefs.keys();it.hasNext();){String key=it.next();put(editor,key,prefs.get(key));}
                for(Iterator<String> it=icons.keys();it.hasNext();){String key=it.next();editor.putString(key,Uri.fromFile(images.get(icons.getString(key))).toString());}
                for(String seed:SEEDS)editor.putBoolean(seed,true);
                editor.putBoolean("layout_preserve_missing",true);
                editor.remove("wallpaper_applied_choice").remove("wallpaper_system_id").remove("wallpaper_lock_id");
                // Widget IDs belong to the current host. Reuse matching current
                // bindings, otherwise request only bindings already permitted by Android.
                AppWidgetManager manager=AppWidgetManager.getInstance(a);
                for(String token:p.getString("widget_ids","").split(","))try{old.add(Integer.parseInt(token));}catch(NumberFormatException ignored){}
                for(int i=0;i<widgets.length();i++){
                    JSONObject w=widgets.getJSONObject(i);ComponentName provider=ComponentName.unflattenFromString(w.getString("provider"));
                    int id=-1;
                    for(int candidate:old){AppWidgetProviderInfo info=manager.getAppWidgetInfo(candidate);if(!selected.contains(candidate)&&info!=null&&provider.equals(info.provider)){id=candidate;break;}}
                    if(id<0){
                        int fresh=host.allocateAppWidgetId();
                        try{if(manager.bindAppWidgetIdIfAllowed(fresh,provider)){id=fresh;allocated.add(fresh);}else host.deleteAppWidgetId(fresh);}
                        catch(RuntimeException e){host.deleteAppWidgetId(fresh);}
                    }
                    if(id<0){missing.add(provider.getPackageName());continue;}
                    if(w.has("grid"))restoreWidgetGrid(editor,id,w.getJSONObject("grid"));
                    selected.add(id);editor.putInt("widget_width_"+id,w.getInt("width")).putInt("widget_height_"+id,w.getInt("height"));
                }
                for(int id:old)if(!selected.contains(id)){
                    editor.remove("widget_width_"+id).remove("widget_height_"+id);
                    restoreWidgetGrid(editor,id,null);
                }
                editor.putString("widget_ids",android.text.TextUtils.join(",",selected));
                }
                try{
                    if(filesSelected){
                        builtIns.apply();
                        editor.putString(BuiltInDataBackup.COMMIT_KEY,builtIns.transaction());
                    }
                    if(!editor.commit())throw new IOException("Could not save layout settings");
                    builtIns.commit();
                }catch(Exception failure){
                    for(int id:allocated)host.deleteAppWidgetId(id);
                    throw failure;
                }
                committed=layout;
                if(layout)a.getSharedPreferences("ui",0).edit().putString("language",language).commit();
                if(terminal!=null){
                    SharedPreferences.Editor display=a.getSharedPreferences("terminal_display",0).edit();
                    for(Iterator<String> it=terminal.keys();it.hasNext();){
                        String key=it.next();
                        if(key.endsWith("_size"))display.putFloat(key,(float)terminal.getDouble(key));
                        else display.putBoolean(key,terminal.getBoolean(key));
                    }
                    display.apply();
                }
                if(explorer!=null){
                    SharedPreferences.Editor display=a.getSharedPreferences(EXPLORER_PREF,0).edit();
                    for(String key:new String[]{"show_by_grid","grid","image_grid","hidden_files","start_in_storage","reverse_sort","palette","file_sort"})display.remove(key);
                    for(Iterator<String> it=explorer.keys();it.hasNext();){
                        String key=it.next();put(display,key,explorer.get(key));
                    }
                    if(!incoming.isEmpty()){
                        Set<String> merged=new LinkedHashSet<>(a.getSharedPreferences(EXPLORER_PREF,0).getStringSet("bookmarks",Collections.emptySet()));
                        merged.addAll(incoming);display.putStringSet("bookmarks",merged);
                    }
                    // Retain explicit user choice even on a fresh install.
                    display.putBoolean("dashboard_default_v2",true).apply();
                }
                if(!layout)return t(a,"Selected groups restored. Home layout unchanged.","Έγινε επαναφορά των ομάδων χωρίς αλλαγή της αρχικής.");
                LauncherIconOverrides.clearCache();
                String warning="";
                try{LauncherIconChoice.set(a,alias);}catch(RuntimeException e){warning="\n"+t(a,"Launcher app icon could not be changed.","Δεν άλλαξε το εικονίδιο του Launcher.");}
                for(int id:old)if(!selected.contains(id))try{host.deleteAppWidgetId(id);}catch(RuntimeException ignored){}
                return t(a,"Appearance, layout, custom images and launcher settings restored. Android permissions and third-party icon packs must already be available.","Η εμφάνιση, η διάταξη, οι εικόνες και οι ρυθμίσεις επανήλθαν. Απαιτούνται οι άδειες Android και τα εξωτερικά πακέτα εικονιδίων.")+
                    (missing.isEmpty()?"":"\n"+t(a,"Widgets require manual re-add or consent: ","Τα widgets απαιτούν εκ νέου προσθήκη ή άδεια: ")+String.join(", ",missing))+warning
                    +(builtIns.count()==0?"":"\n"+t(a,"Built-in files restored: ","Αρχεία ενσωματωμένων εφαρμογών: ")+builtIns.count());
            }finally{if(!committed){File[] files=stage.listFiles();if(files!=null)for(File file:files)file.delete();stage.delete();}}
        }
    }
}

