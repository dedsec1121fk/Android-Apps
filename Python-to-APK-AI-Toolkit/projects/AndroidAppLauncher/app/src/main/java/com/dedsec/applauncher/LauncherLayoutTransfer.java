package com.dedsec.applauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Explicit, small, portable launcher-layout backup through Android SAF.
 * Does NOT read app databases, credentials, tokens, emergency data or keys.
 * This lets users retain launcher preferences when moving from an ephemeral
 * debug signature to their first persistently signed production installation.
 */
final class LauncherLayoutTransfer {
    static final int EXPORT=6018, IMPORT=6019;
    private static final int MAX_BACKUP=8*1024*1024;
    private static final int MAX_ICON=512*1024;
    private static final int MAX_ICONS=400;
    private LauncherLayoutTransfer(){}

    static void export(Activity a){
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,"DedSecLauncher-Layout.json");
        a.startActivityForResult(intent,EXPORT);
    }
    static void importBackup(Activity a){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        a.startActivityForResult(intent,IMPORT);
    }
    static boolean onResult(Activity a,int requestCode,int resultCode,Intent result){
        if(requestCode!=EXPORT && requestCode!=IMPORT)return false;
        if(resultCode!=Activity.RESULT_OK || result==null || result.getData()==null)return true;
        Uri selected=result.getData();
        try{
            if(requestCode==EXPORT){
                SharedPreferences p=a.getSharedPreferences("launcher",Activity.MODE_PRIVATE);
                JSONObject j=new JSONObject();
                j.put("format","dedsec-launcher-layout");
                j.put("schema",2);
                j.put("columns",bounded(p.getInt("columns",4),3,7,"columns"));
                j.put("rows",bounded(p.getInt("rows",5),3,8,"rows"));
                j.put("text",bounded(p.getInt("text",12),10,20,"text"));
                j.put("wallpaper",bounded(p.getInt("wallpaper",0),0,5,"wallpaper"));
                j.put("drawer",p.getBoolean("drawer",true));
                j.put("drawer_columns",bounded(p.getInt("drawer_columns",4),3,7,"drawer columns"));
                j.put("drawer_icon_size",bounded(p.getInt("drawer_icon_size",54),32,76,"drawer icon size"));
                j.put("drawer_label_size",bounded(p.getInt("drawer_label_size",12),10,20,"drawer label size"));
                j.put("drawer_labels",p.getBoolean("drawer_labels",true));
                j.put("show_dock",p.getBoolean("show_dock",true));
                j.put("show_drawer_button",p.getBoolean("show_drawer_button",true));
                j.put("show_quick_controls",p.getBoolean("show_quick_controls",true));
                j.put("show_notification_dots",p.getBoolean("show_notification_dots",false));
                j.put("theme_mode",bounded(p.getInt("theme_mode",0),0,LauncherPersonalization.themeCount()-1,"theme"));
                j.put("accent_preset",bounded(p.getInt("accent_preset",0),0,7,"accent"));
                j.put("badge_style",bounded(p.getInt("badge_style",0),0,1,"badge"));
                j.put("widget_corner_radius",bounded(p.getInt("widget_corner_radius",12),0,28,"widget radius"));
                j.put("widgets_on_home",p.getBoolean("widgets_on_home",true));
                j.put("drawer_scroll_mode",bounded(p.getInt("drawer_scroll_mode",0),0,1,"drawer scroll"));
                j.put("drawer_gap",bounded(p.getInt("drawer_gap",5),0,24,"drawer spacing"));
                j.put("drawer_show_tabs",p.getBoolean("drawer_show_tabs",true));
                j.put("drawer_show_search",p.getBoolean("drawer_show_search",true));
                j.put("drawer_animations",p.getBoolean("drawer_animations",true));
                j.put("drawer_animation_duration",bounded(p.getInt(
                    "drawer_animation_duration",115),0,300,"drawer animation"));
                j.put("dock_height",bounded(p.getInt("dock_height",58),48,90,"dock height"));
                j.put("dock_bg_opacity",bounded(p.getInt("dock_bg_opacity",0),0,95,"dock opacity"));
                j.put("infinite_home_scroll",p.getBoolean("infinite_home_scroll",false));
                j.put("performance_mode",p.getBoolean("performance_mode",false));
                j.put("show_page_indicator",p.getBoolean("show_page_indicator",true));
                j.put("icon_label_shadows",p.getBoolean("icon_label_shadows",false));
                for(String gesture:new String[]{"gesture_up","gesture_down","gesture_double_tap",
                    "gesture_pinch_in","gesture_pinch_out","gesture_two_finger_down"}){
                    int fallback="gesture_up".equals(gesture)?LauncherPersonalization.DRAWER:0;
                    j.put(gesture,bounded(p.getInt(gesture,fallback),0,
                        LauncherPersonalization.COUNT-1,gesture));
                }
                j.put("dock_apps",safeDock(p.getString("dock_apps","")));
                j.put("dock_slots",safeDockSlots(p.getString("dock_slots","{}"),p.getString("dock_apps","")));
                j.put("dock_icon_size",bounded(p.getInt("dock_icon_size",42),28,56,"dock icons"));
                j.put("drawer_groups",safeGroups(p.getString("drawer_groups","{}")));
                for(int i=1;i<=4;i++)j.put("drawer_builtin_tab_"+i,p.getBoolean("drawer_builtin_tab_"+i,true));
                j.put("custom_labels",safeMappings(exportMappings(p,"label_"),false));
                JSONObject iconColors=new JSONObject();
                for(java.util.Map.Entry<String,?> entry:p.getAll().entrySet())
                    if(entry.getKey().startsWith("icon_color_")&&entry.getValue() instanceof Integer)
                        iconColors.put(entry.getKey().substring("icon_color_".length()),entry.getValue());
                j.put("custom_icon_colors",safeIconColors(iconColors));
                j.put("icon_swipes",safeMappings(exportMappings(p,"swipe_"),true));
                j.put("icon_swipes_down",safeMappings(exportMappings(p,"swipedown_"),true));
                j.put("compact_home",p.getBoolean("compact_home",false));
                j.put("free_layout",p.getBoolean("free_layout",false));
                j.put("lock_layout",p.getBoolean("lock_layout",false));
                j.put("workspace_pages",bounded(p.getInt("workspace_pages",1),1,8,"workspace pages"));
                j.put("workspace_slots",LauncherWorkspace.safeBackup(
                    p.getString("workspace_slots","{}")));
                j.put("drawer_sort",bounded(p.getInt("drawer_sort",0),0,6,"drawer sort"));
                j.put("label_tint",bounded(p.getInt("label_tint",0),0,3,"label color"));
                j.put("wallpaper_dim",bounded(p.getInt("wallpaper_dim",52),0,85,"wallpaper dim"));
                j.put("swipe_down_action",bounded(p.getInt("swipe_down_action",0),0,2,"swipe action"));
                j.put("icon_pack",safeIconPack(p.getString("icon_pack","")));
                j.put("theme_icons_enabled",p.getBoolean(LauncherThemeIconGenerator.ENABLED,true));
                j.put("folders",safeFolders(p.getString("folders","{}")));
                j.put("folder_icon_color",bounded(p.getInt("folder_icon_color",0),0,5,"folder color"));
                j.put("app_icon_shape",bounded(p.getInt("app_icon_shape",0),0,5,"app icon shape"));
                j.put("folder_icon_shape",bounded(p.getInt("folder_icon_shape",0),0,2,"folder shape"));
                j.put("generated_icon_shape",bounded(p.getInt("generated_icon_shape",-1),-1,4,"generated icon shape"));
                j.put("home_label_lines",bounded(p.getInt("home_label_lines",2),1,3,"home label lines"));
                j.put("drawer_label_lines",bounded(p.getInt("drawer_label_lines",2),1,3,"drawer label lines"));
                j.put("pinned",safePinned(p.getString("pinned","")));
                j.put("builtin_groups_v2",p.getBoolean("builtin_groups_v2",false));
                j.put(LauncherFavorites.AUTO,p.getBoolean(LauncherFavorites.AUTO,true));
                if(p.contains(LauncherFavorites.SEEN))j.put(LauncherFavorites.SEEN,safePinned(p.getString(LauncherFavorites.SEEN,"")));
                j.put("icon_size",bounded(p.getInt("icon_size",54),32,76,"icon size"));
                j.put("grid_gap",bounded(p.getInt("grid_gap",5),2,16,"grid gap"));
                j.put("home_side_padding",bounded(
                    p.getInt("home_side_padding",6),0,24,"home side padding"));
                j.put("show_labels",p.getBoolean("show_labels",true));
                j.put("show_markers",p.getBoolean("show_markers",true));
                j.put("show_clock",p.getBoolean("show_clock",true));
                j.put("show_search",p.getBoolean("show_search",true));
                j.put("hidden",safePinned(p.getString("hidden","")));
                String locale=a.getSharedPreferences("ui",Activity.MODE_PRIVATE)
                    .getString("language","");
                j.put("language",language(locale));
                j.put("appearance",exportAppearance(p));
                j.put("icon_images",exportIcons(a,p));
                byte[] data=(j.toString(2)+"\n").getBytes(StandardCharsets.UTF_8);
                if(data.length>MAX_BACKUP)throw new IllegalArgumentException("Backup too large");
                try(OutputStream output=a.getContentResolver().openOutputStream(selected,"w")){
                    if(output==null)throw new IllegalStateException("No backup destination");
                    output.write(data);
                    output.flush();
                }
                Toast.makeText(a,R.string.layout_exported,Toast.LENGTH_LONG).show();
            }else{
                ByteArrayOutputStream output=new ByteArrayOutputStream();
                try(InputStream in=a.getContentResolver().openInputStream(selected)){
                    if(in==null)throw new IllegalStateException("Cannot open backup");
                    byte[] buf=new byte[2048];int n;
                    while((n=in.read(buf))!=-1){
                        if(output.size()+n>MAX_BACKUP)
                            throw new SecurityException("Backup size limit exceeded");
                        output.write(buf,0,n);
                    }
                }
                JSONObject j=new JSONObject(new String(output.toByteArray(),StandardCharsets.UTF_8));
                if(!"dedsec-launcher-layout".equals(j.getString("format"))
                    || (j.getInt("schema")!=1 && j.getInt("schema")!=2))
                    throw new IllegalArgumentException("Not a DedSec launcher layout backup");
                // Validate the COMPLETE backup before writing any preferences.
                int columns=bounded(j.getInt("columns"),3,7,"columns");
                int rows=bounded(j.getInt("rows"),3,8,"rows");
                int size=bounded(j.getInt("text"),10,20,"text");
                int wall=bounded(j.getInt("wallpaper"),0,5,"wallpaper");
                boolean drawer=j.getBoolean("drawer");
                int drawerColumns=bounded(j.optInt("drawer_columns",columns),3,7,"drawer columns");
                int drawerIconSize=bounded(j.optInt("drawer_icon_size",54),32,76,"drawer icon size");
                int drawerLabelSize=bounded(j.optInt("drawer_label_size",12),10,20,"drawer label size");
                boolean drawerLabels=j.optBoolean("drawer_labels",true);
                boolean showDock=j.optBoolean("show_dock",true);
                boolean showDrawerButton=j.optBoolean("show_drawer_button",true);
                boolean showQuickControls=j.optBoolean("show_quick_controls",true);
                boolean notificationDots=j.optBoolean("show_notification_dots",false);
                int themeMode=bounded(j.optInt("theme_mode",0),0,LauncherPersonalization.themeCount()-1,"theme");
                int accentPreset=bounded(j.optInt("accent_preset",0),0,7,"accent");
                int badgeStyle=bounded(j.optInt("badge_style",0),0,1,"badge");
                int widgetCornerRadius=bounded(j.optInt("widget_corner_radius",12),0,28,"widget radius");
                boolean widgetsOnHome=j.optBoolean("widgets_on_home",false);
                int drawerScrollMode=bounded(j.optInt("drawer_scroll_mode",0),0,1,"drawer scroll");
                int drawerGap=bounded(j.optInt("drawer_gap",5),0,24,"drawer spacing");
                boolean drawerTabs=j.optBoolean("drawer_show_tabs",true);
                boolean drawerSearch=j.optBoolean("drawer_show_search",true);
                boolean drawerAnimations=j.optBoolean("drawer_animations",true);
                int drawerAnimDuration=bounded(j.optInt("drawer_animation_duration",115),
                    0,300,"drawer animation");
                int dockHeight=bounded(j.optInt("dock_height",58),48,90,"dock height");
                int dockBgOpacity=bounded(j.optInt("dock_bg_opacity",0),0,95,"dock opacity");
                boolean infiniteHome=j.optBoolean("infinite_home_scroll",false);
                boolean performanceMode=j.optBoolean("performance_mode",false);
                boolean pageIndicator=j.optBoolean("show_page_indicator",true);
                boolean labelShadows=j.optBoolean("icon_label_shadows",false);
                java.util.LinkedHashMap<String,Integer> gestures=new java.util.LinkedHashMap<>();
                for(String gesture:new String[]{"gesture_up","gesture_down","gesture_double_tap",
                    "gesture_pinch_in","gesture_pinch_out","gesture_two_finger_down"}){
                    int fallback="gesture_up".equals(gesture)?LauncherPersonalization.DRAWER:0;
                    gestures.put(gesture,bounded(j.optInt(gesture,fallback),0,
                        LauncherPersonalization.COUNT-1,gesture));
                }
                String dockApps=safeDock(j.optString("dock_apps",""));
                String dockSlots=safeDockSlots(j.optString("dock_slots","{}"),dockApps);
                int dockIcons=bounded(j.optInt("dock_icon_size",42),28,56,"dock icon size");
                String drawerGroups=safeGroups(j.optString("drawer_groups","{}"));
                JSONObject customLabels=safeMappings(j.optJSONObject("custom_labels"),false);
                JSONObject iconColors=safeIconColors(j.optJSONObject("custom_icon_colors"));
                JSONObject swipes=safeMappings(j.optJSONObject("icon_swipes"),true);
                JSONObject downSwipes=safeMappings(j.optJSONObject("icon_swipes_down"),true);
                boolean compactHome=j.optBoolean("compact_home",false);
                boolean freeLayout=j.optBoolean("free_layout",false);
                boolean layoutLocked=j.optBoolean("lock_layout",false);
                int workspacePages=bounded(j.optInt("workspace_pages",1),1,8,"workspace pages");
                String workspaceSlots=LauncherWorkspace.safeBackup(
                    j.optString("workspace_slots","{}"));
                int drawerSort=bounded(j.optInt("drawer_sort",0),0,6,"drawer sort");
                int tint=bounded(j.optInt("label_tint",0),0,3,"label color");
                int dim=bounded(j.optInt("wallpaper_dim",52),0,85,"wallpaper dim");
                int swipe=bounded(j.optInt("swipe_down_action",0),0,2,"swipe action");
                String iconPack=safeIconPack(j.optString("icon_pack",""));
                boolean autoThemeIcons=j.optBoolean("theme_icons_enabled",true);
                String folders=safeFolders(j.optString("folders","{}"));
                int folderColor=bounded(j.optInt("folder_icon_color",0),0,5,"folder color");
                int folderShape=bounded(j.optInt("folder_icon_shape",0),0,2,"folder shape");
                int generatedShape=bounded(j.optInt("generated_icon_shape",-1),-1,4,"generated icon shape");
                int homeLabelLines=bounded(j.optInt("home_label_lines",2),1,3,"home label lines");
                int drawerLabelLines=bounded(j.optInt("drawer_label_lines",2),1,3,"drawer label lines");
                String pinned=safePinned(j.getString("pinned"));
                Boolean autoFavorites=j.has(LauncherFavorites.AUTO)?j.getBoolean(LauncherFavorites.AUTO):null;
                String seen=j.has(LauncherFavorites.SEEN)?safePinned(j.getString(LauncherFavorites.SEEN)):null;
                int iconSize=bounded(j.optInt("icon_size",54),32,76,"icon size");
                int gridGap=bounded(j.optInt("grid_gap",5),2,16,"grid gap");
                int homeSidePadding=bounded(j.optInt("home_side_padding",6),
                    0,24,"home side padding");
                boolean labels=j.optBoolean("show_labels",true);
                boolean markers=j.optBoolean("show_markers",true);
                boolean clock=j.optBoolean("show_clock",true);
                boolean search=j.optBoolean("show_search",true);
                String hidden=safePinned(j.optString("hidden",""));
                String locale=language(j.getString("language"));
                JSONObject appearance=j.getInt("schema")==2?validateAppearance(j.getJSONObject("appearance")):null;
                int appIconShape=bounded(j.optInt("app_icon_shape",0),0,5,"app icon shape");
                java.util.Map<String,String> restoredIcons=j.getInt("schema")==2?restoreIconFiles(a,j.getJSONObject("icon_images")):null;
                a.getSharedPreferences("launcher",Activity.MODE_PRIVATE).edit()
                    .putInt("columns",columns).putInt("rows",rows)
                    .putInt("text",size).putInt("wallpaper",wall)
                    .putBoolean("drawer",drawer).putString("pinned",pinned)
                    .putBoolean("show_notification_dots",notificationDots)
                    .putInt("theme_mode",themeMode).putInt("accent_preset",accentPreset)
                    .putInt("badge_style",badgeStyle).putInt("widget_corner_radius",widgetCornerRadius)
                    .putBoolean("widgets_on_home",widgetsOnHome)
                    .putInt("drawer_scroll_mode",drawerScrollMode)
                    .putInt("drawer_gap",drawerGap)
                    .putBoolean("drawer_show_tabs",drawerTabs)
                    .putBoolean("drawer_show_search",drawerSearch)
                    .putBoolean("drawer_animations",drawerAnimations)
                    .putInt("drawer_animation_duration",drawerAnimDuration)
                    .putInt("dock_height",dockHeight)
                    .putInt("dock_bg_opacity",dockBgOpacity)
                    .putBoolean("infinite_home_scroll",infiniteHome)
                    .putBoolean("performance_mode",performanceMode)
                    .putBoolean("show_page_indicator",pageIndicator)
                    .putBoolean("icon_label_shadows",labelShadows)
                    .putString("dock_apps",dockApps).putString("dock_slots",dockSlots).putInt("dock_icon_size",dockIcons)
                    .putString("drawer_groups",drawerGroups)
                    .putBoolean("drawer_builtin_tab_1",j.optBoolean("drawer_builtin_tab_1",true))
                    .putBoolean("drawer_builtin_tab_2",j.optBoolean("drawer_builtin_tab_2",true))
                    .putBoolean("drawer_builtin_tab_3",j.optBoolean("drawer_builtin_tab_3",true))
                    .putBoolean("drawer_builtin_tab_4",j.optBoolean("drawer_builtin_tab_4",true))
                    .putInt("drawer_columns",drawerColumns)
                    .putInt("drawer_icon_size",drawerIconSize)
                    .putInt("drawer_label_size",drawerLabelSize)
                    .putBoolean("drawer_labels",drawerLabels)
                    .putBoolean("show_dock",showDock)
                    .putBoolean("show_drawer_button",showDrawerButton)
                    .putBoolean("show_quick_controls",showQuickControls)
                    .putBoolean("compact_home",compactHome)
                    .putBoolean("free_layout",freeLayout)
                    .putBoolean("lock_layout",layoutLocked)
                    .putInt("workspace_pages",workspacePages)
                    .putString("workspace_slots",workspaceSlots)
                    .putInt("drawer_sort",drawerSort).putInt("label_tint",tint)
                    .putInt("wallpaper_dim",dim).putInt("swipe_down_action",swipe)
                    .putString("icon_pack",iconPack)
                    .putBoolean(LauncherThemeIconGenerator.ENABLED,autoThemeIcons)
                    .putString("folders",folders)
                    .putBoolean("builtin_groups_v2",j.optBoolean("builtin_groups_v2",false))
                    .putBoolean("repository_folders_v1",true).putBoolean("termux_family_v1",true)
                    .putBoolean("home_refresh_v334",true).putBoolean("theme_wallpaper_default_v1",true)
                    .putBoolean("explorer_visible_v386",true).putBoolean("explorer_favorite_v386",true)
                    .putBoolean("embedded_favorites_v334",true).putBoolean("preservation_favorite_seeded",true).putBoolean("monitor_favorite_seeded",true)
                    .remove("wallpaper_applied_choice").remove("wallpaper_system_id").remove("wallpaper_lock_id")
                    .putInt("folder_icon_color",folderColor)
                    .putInt("folder_icon_shape",folderShape)
                    .putInt("app_icon_shape",appIconShape)
                    .putBoolean("layout_preserve_missing",true)
                    .putInt("generated_icon_shape",generatedShape)
                    .putInt("home_label_lines",homeLabelLines)
                    .putInt("drawer_label_lines",drawerLabelLines)
                    .putInt("icon_size",iconSize).putInt("grid_gap",gridGap)
                    .putInt("home_side_padding",homeSidePadding)
                    .putBoolean("show_labels",labels).putBoolean("show_markers",markers)
                    .putBoolean("show_clock",clock).putBoolean("show_search",search)
                    .putString("hidden",hidden).apply();
                SharedPreferences.Editor gestureEditor=
                    a.getSharedPreferences("launcher",Activity.MODE_PRIVATE).edit();
                if(autoFavorites!=null)gestureEditor.putBoolean(LauncherFavorites.AUTO,autoFavorites);
                if(seen==null)gestureEditor.remove(LauncherFavorites.SEEN);else gestureEditor.putString(LauncherFavorites.SEEN,seen);
                for(java.util.Map.Entry<String,Integer> gesture:gestures.entrySet())
                    gestureEditor.putInt(gesture.getKey(),gesture.getValue());
                gestureEditor.apply();
                SharedPreferences settings=a.getSharedPreferences("launcher",Activity.MODE_PRIVATE);
                SharedPreferences.Editor extra=settings.edit();
                for(java.util.Map.Entry<String,?> entry:settings.getAll().entrySet()){
                    String key=entry.getKey();
                    if((entry.getValue() instanceof String&&(key.startsWith("label_")||key.startsWith("swipe_")||key.startsWith("swipedown_")))
                            ||key.startsWith("icon_color_"))extra.remove(key);
                }
                for(java.util.Iterator<String> keys=customLabels.keys();keys.hasNext();){
                    String key=keys.next();
                    extra.putString("label_"+key,customLabels.optString(key,""));
                }
                for(java.util.Iterator<String> keys=swipes.keys();keys.hasNext();){
                    String key=keys.next();
                    extra.putString("swipe_"+key,swipes.optString(key,""));
                }
                for(java.util.Iterator<String> keys=downSwipes.keys();keys.hasNext();){
                    String key=keys.next();
                    extra.putString("swipedown_"+key,downSwipes.optString(key,""));
                }
                for(java.util.Iterator<String> keys=iconColors.keys();keys.hasNext();){
                    String key=keys.next();
                    extra.putInt("icon_color_"+key,iconColors.getInt(key));
                }
                if(appearance!=null){
                    for(String key:EXTRA_BOOL)extra.remove(key);
                    for(String key:EXTRA_INT.keySet())extra.remove(key);
                    for(java.util.Iterator<String> keys=appearance.keys();keys.hasNext();){
                        String key=keys.next();Object value=appearance.get(key);
                        if(value instanceof Boolean)extra.putBoolean(key,(Boolean)value);
                        else extra.putInt(key,((Number)value).intValue());
                    }
                }
                if(restoredIcons!=null){
                    for(String key:settings.getAll().keySet())if(key.startsWith("custom_icon_"))extra.remove(key);
                    for(java.util.Map.Entry<String,String> icon:restoredIcons.entrySet())extra.putString("custom_icon_"+icon.getKey(),icon.getValue());
                    LauncherIconOverrides.clearCache();
                }
                extra.apply();
                a.getSharedPreferences("ui",Activity.MODE_PRIVATE)
                    .edit().putString("language",locale).apply();
                Toast.makeText(a,R.string.layout_imported,Toast.LENGTH_LONG).show();
                a.recreate();
            }
        }catch(Exception e){
            Toast.makeText(a,a.getString(R.string.error,e.getMessage()),
                Toast.LENGTH_LONG).show();
        }
        return true;
    }

    // Explicit cosmetic keys: never export security credentials or device-bound IDs.
    private static final String[] EXTRA_BOOL={"drawer_sections","drawer_wallpaper","wallpaper_follow_theme",
        "wallpaper_match_contrast","hardware_skin","hardware_tile_frames","hardware_show_logo",
        "dashboard_butterfly","dashboard_bottom","dashboard_extended","dashboard_status","show_dock_apps",
        "show_embedded_notification_dots","show_fk_bar"};
    private static final java.util.Map<String,int[]> EXTRA_INT=new java.util.LinkedHashMap<>();
    static {
        EXTRA_INT.put("butterfly_height",new int[]{32,120});
        EXTRA_INT.put("dashboard_opacity",new int[]{30,100});
        EXTRA_INT.put("dashboard_style",new int[]{0,3});
        EXTRA_INT.put("dashboard_telemetry_height",new int[]{84,240});
        EXTRA_INT.put("dashboard_width_percent",new int[]{60,100});
        EXTRA_INT.put("home_outer_margin",new int[]{0,28});
        EXTRA_INT.put("home_vertical_margin",new int[]{0,28});
        EXTRA_INT.put("icon_artwork_style",new int[]{0,4});
        EXTRA_INT.put("icon_border_width",new int[]{1,4});
        EXTRA_INT.put("icon_label_gap",new int[]{0,12});
        EXTRA_INT.put("wallpaper_scale",new int[]{0,2});
        EXTRA_INT.put("wallpaper_scope",new int[]{1,2});
        EXTRA_INT.put("gesture_left",new int[]{0,LauncherPersonalization.COUNT-1});
        EXTRA_INT.put("gesture_right",new int[]{0,LauncherPersonalization.COUNT-1});
        EXTRA_INT.put("dock_page",new int[]{0,32});
        EXTRA_INT.put("dock_drawer_icon",new int[]{0,11});
    }
    private static JSONObject exportAppearance(SharedPreferences p)throws Exception{
        JSONObject out=new JSONObject();
        for(String key:EXTRA_BOOL)if(p.contains(key))out.put(key,p.getBoolean(key,false));
        for(String key:EXTRA_INT.keySet())if(p.contains(key))out.put(key,p.getInt(key,0));
        return validateAppearance(out);
    }
    private static JSONObject validateAppearance(JSONObject object)throws Exception{
        for(java.util.Iterator<String> keys=object.keys();keys.hasNext();){
            String key=keys.next();Object value=object.get(key);
            if(java.util.Arrays.asList(EXTRA_BOOL).contains(key)){
                if(!(value instanceof Boolean))throw new IllegalArgumentException("Invalid "+key);
            }else if(EXTRA_INT.containsKey(key)){
                int[] range=EXTRA_INT.get(key);
                if(!(value instanceof Integer))throw new IllegalArgumentException("Invalid "+key);
                bounded((Integer)value,range[0],range[1],key);
            }else throw new IllegalArgumentException("Unknown appearance key");
        }
        return object;
    }
    private static JSONObject exportIcons(Activity a,SharedPreferences p)throws Exception{
        JSONObject out=new JSONObject();
        long total=0;
        for(String key:p.getAll().keySet()){
            if(!key.startsWith("custom_icon_"))continue;
            String id=key.substring("custom_icon_".length());
            if(!LauncherWorkspace.validLayoutKey(id)||out.length()>=MAX_ICONS)
                throw new IllegalArgumentException("Invalid custom icon "+id);
            if(p.getString(key,"").isEmpty())continue;
            android.graphics.drawable.Drawable drawable=LauncherIconOverrides.load(a,id);
            if(!(drawable instanceof android.graphics.drawable.BitmapDrawable))
                throw new IllegalStateException("Cannot read custom icon: "+id);
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            if(!((android.graphics.drawable.BitmapDrawable)drawable).getBitmap().compress(
                    android.graphics.Bitmap.CompressFormat.PNG,100,data)||data.size()>MAX_ICON)
                throw new IllegalArgumentException("Custom icon too large: "+id);
            total+=data.size();
            if(total>5*1024*1024)throw new IllegalArgumentException("Custom icon backup too large");
            out.put(id,android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP));
        }
        return out;
    }
    private static java.util.Map<String,String> restoreIconFiles(Activity a,JSONObject object)throws Exception{
        if(object.length()>MAX_ICONS)throw new IllegalArgumentException("Too many custom icons");
        java.io.File root=new java.io.File(a.getFilesDir(),"layout-icons");
        if(!root.isDirectory()&&!root.mkdirs())throw new java.io.IOException("Cannot create icon folder");
        java.util.Map<String,String> result=new java.util.LinkedHashMap<>();
        java.util.ArrayList<java.io.File> created=new java.util.ArrayList<>();
        long total=0;
        try{
            for(java.util.Iterator<String> keys=object.keys();keys.hasNext();){
                String id=keys.next();
                if(!LauncherWorkspace.validLayoutKey(id))throw new IllegalArgumentException("Invalid custom icon ID");
                String encoded=object.getString(id);
                if(encoded.length()>MAX_ICON*2)throw new IllegalArgumentException("Custom icon too large");
                byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
                total+=bytes.length;
                if(bytes.length>MAX_ICON||total>5*1024*1024)throw new IllegalArgumentException("Custom icon backup too large");
                android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds=true;
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>384||bounds.outHeight>384
                    ||!"image/png".equals(bounds.outMimeType))throw new IllegalArgumentException("Invalid icon image");
                java.io.File file=java.io.File.createTempFile("icon-",".png",root);
                created.add(file);
                try(java.io.FileOutputStream stream=new java.io.FileOutputStream(file)){stream.write(bytes);}
                result.put(id,Uri.fromFile(file).toString());
            }
            return result;
        }catch(Exception e){for(java.io.File file:created)file.delete();throw e;}
    }

    private static int bounded(int value,int min,int max,String label){
        if(value<min || value>max)throw new IllegalArgumentException("Invalid "+label);
        return value;
    }
    private static String language(String locale){
        if("en".equals(locale) || "el".equals(locale) || "".equals(locale))
            return locale;
        throw new IllegalArgumentException("Invalid language");
    }
    static String safeIconPack(String pkg){
        if(pkg==null || pkg.length()>160 ||
            (!pkg.isEmpty() && !pkg.matches("[a-zA-Z0-9._]{1,160}") &&
              LauncherBuiltInIconStyles.style(pkg)==0))
            throw new IllegalArgumentException("Invalid icon-pack package");
        return pkg;
    }
    static String safeFolders(String text){
        if(text==null || text.length()>24000)
            throw new IllegalArgumentException("Invalid folder backup");
        try{
            org.json.JSONObject obj=new org.json.JSONObject(text);
            if(obj.length()>20)throw new IllegalArgumentException("Too many folders");
            java.util.Iterator<String> names=obj.keys();
            while(names.hasNext()){
                String name=names.next();
                if(name.isEmpty() || name.length()>32 || name.contains("|"))
                    throw new IllegalArgumentException("Invalid folder name");
                org.json.JSONArray list=obj.getJSONArray(name);
                if(list.length()>100)throw new IllegalArgumentException("Too many folder members");
                for(int n=0;n<list.length();n++){
                    String pkg=list.getString(n);
                    if(!pkg.matches("[a-zA-Z0-9._:-]{1,160}"))
                        throw new IllegalArgumentException("Invalid folder member");
                }
            }
        }catch(org.json.JSONException e){
            throw new IllegalArgumentException("Invalid folder JSON",e);
        }
        return text;
    }

    private static JSONObject exportMappings(SharedPreferences p,String prefix)throws Exception{
        JSONObject result=new JSONObject();
        for(java.util.Map.Entry<String,?> item:p.getAll().entrySet()){
            String key=item.getKey();
            if(!key.startsWith(prefix)||!(item.getValue() instanceof String))continue;
            result.put(key.substring(prefix.length()),(String)item.getValue());
        }
        return result;
    }
    private static JSONObject safeMappings(JSONObject object,boolean swipe){
        JSONObject clean=object==null?new JSONObject():object;
        if(clean.length()>400)throw new IllegalArgumentException("Too many app actions");
        java.util.Iterator<String> keys=clean.keys();
        while(keys.hasNext()){
            String key=keys.next();
            if(!LauncherWorkspace.validLayoutKey(key))
                throw new IllegalArgumentException("Invalid app ID");
            String value=clean.optString(key,"");
            if(swipe){
                if(!value.isEmpty() && !"@info".equals(value) && !"@drawer".equals(value)
                    && !value.matches("[a-zA-Z0-9._:-]{1,160}"))
                    throw new IllegalArgumentException("Invalid icon swipe");
            }else if(value.length()>44)
                throw new IllegalArgumentException("Invalid custom label");
        }
        return clean;
    }
    private static JSONObject safeIconColors(JSONObject values)throws org.json.JSONException{
        if(values==null)return new JSONObject();
        if(values.length()>400)throw new IllegalArgumentException("Too many icon colors");
        for(java.util.Iterator<String> keys=values.keys();keys.hasNext();){
            String key=keys.next();
            int color=values.getInt(key);
            if(!LauncherWorkspace.validLayoutKey(key)||java.util.Arrays.stream(LauncherAdvanced.ICON_COLORS)
                    .noneMatch(allowed->allowed==color))throw new IllegalArgumentException("Invalid icon color");
        }
        return values;
    }
    static String safeDockSlots(String raw,String apps){
        if(raw==null||raw.length()>6500)throw new IllegalArgumentException("Invalid dock positions");
        try{
            JSONObject positions=new JSONObject(raw);
            java.util.HashSet<String> members=new java.util.HashSet<>(java.util.Arrays.asList(safeDock(apps).split("\\|")));
            java.util.HashSet<Integer> used=new java.util.HashSet<>();
            java.util.Iterator<String> keys=positions.keys();
            while(keys.hasNext()){
                String key=keys.next();int slot=positions.getInt(key);
                if(!members.contains(key)||!LauncherWorkspace.validLayoutKey(key)||slot<0||slot>=32||!used.add(slot))
                    throw new IllegalArgumentException("Invalid dock position");
            }
            return positions.toString();
        }catch(org.json.JSONException error){throw new IllegalArgumentException("Invalid dock positions",error);}
    }
    static String safeDock(String text){
        if(text==null||text.length()>6500)return "";
        StringBuilder out=new StringBuilder();
        java.util.LinkedHashSet<String> seen=new java.util.LinkedHashSet<>();
        for(String token:text.split("\\|")){
            if(token.isEmpty())continue;
            if(!LauncherWorkspace.validLayoutKey(token)||seen.size()>=32)
                throw new IllegalArgumentException("Invalid dock layout");
            seen.add(token);
        }
        for(String key:seen){
            if(out.length()>0)out.append("|");
            out.append(key);
        }
        return out.toString();
    }
    static String safeGroups(String text){
        if(text==null||text.length()>36000)
            throw new IllegalArgumentException("Invalid drawer groups");
        try{
            JSONObject groups=new JSONObject(text);
            if(groups.length()>12)throw new IllegalArgumentException("Too many drawer tabs");
            java.util.Iterator<String> keys=groups.keys();
            while(keys.hasNext()){
                String key=keys.next();
                if(key.trim().isEmpty()||key.length()>32||key.contains("|"))
                    throw new IllegalArgumentException("Invalid drawer tab");
                org.json.JSONArray members=groups.getJSONArray(key);
                if(members.length()>180)throw new IllegalArgumentException("Drawer tab too large");
                for(int i=0;i<members.length();i++){
                    if(!members.getString(i).matches("[a-zA-Z0-9._:-]{1,160}"))
                        throw new IllegalArgumentException("Invalid drawer member");
                }
            }
        }catch(org.json.JSONException error){
            throw new IllegalArgumentException("Invalid drawer group JSON",error);
        }
        return text;
    }

    static String safePinned(String items){
        if(items==null || items.length()>4096)
            throw new IllegalArgumentException("Invalid favorites");
        if(items.isEmpty())return "";
        String[] tokens=items.split("\\|",-1);
        if(tokens.length>80)throw new IllegalArgumentException("Too many favorites");
        StringBuilder validated=new StringBuilder();
        for(String token:tokens){
            if(!LauncherWorkspace.validLayoutKey(token))
                throw new IllegalArgumentException("Invalid favorite package");
            if(validated.length()>0)validated.append("|");
            validated.append(token);
        }
        return validated.toString();
    }
}
