#!/usr/bin/env python3
"""Source regression gate. Does not claim measured physical-device RAM."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
main=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main"
java=main/"java/com/dedsec/applauncher"
home=(java/"HomeActivity.java").read_text()
art=(java/"LauncherThemeIconGenerator.java").read_text()
packs=(java/"LauncherIconPacks.java").read_text()
vm=(main/"assets/linux-vm/vm.js").read_text()
activity=(java/"LinuxVirtualMachineActivity.java").read_text()
assert "pkg,null,result.activityInfo.name" in home
assert "activity.loadIcon(pm)" not in home
assert "ORIGINAL_ICON_BUDGET=6*1024*1024" in home and "icon.getAllocationByteCount()" in home
assert "MAX_ICON_EDGE=104" in home and "compactIcon(entry,key)" in home
assert "sampledLogo(" in home and "Math.min(192,dp(35)*2)" in home
assert "LauncherIconOverrides.clearCache()" in home
assert "2*1024*1024" in (java/"LauncherIconOverrides.java").read_text()
assert "memoryConstrained?12:24" in home and "memoryConstrained?7:10" in home
assert "homeTileCache.put(binding,result)" in home and "size()>(memoryConstrained?16:32)" in home
assert "LOW_RAM_ICON_BUDGET=1536*1024" in home and "LOW_RAM_ICON_EDGE=64" in home
assert "logoPreviews.get(key)" in home and "logoPreviews.evictAll()" in home
assert "bitmap.recycle();bitmap=null;" in home
assert "geometryHandler.postDelayed(stableHomeGeometry,300)" in home
assert "Math.abs(next-homeCellHeight)>dp(12)" in home
assert "activityTransition=activityTransition.catch" in vm and "desktop-active" in vm
assert "grid.setScrollingCacheEnabled(false)" in home
assert "viewCache.clear()" in home and "grid.setAdapter(null)" in home
assert "onTrimMemory(int level)" in home and "trimArtwork()" in home
assert "2*1024*1024" in art and "allowCoreThreadTimeOut(true)" in art
assert "LruCache<>(32)" in packs and "void trimIcons()" in packs
assert "finally{snapshot=null;}" in vm
assert "buffer.length>60000" in vm
assert "setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,true)" in activity
assert "body.removeView(web);web.destroy()" in activity
print("[PASS] Launcher RAM source regression contracts")

assert 'if(!changed)return;' in home and 'if(appRefreshRunning||' in home
assert 'installedByPackage.get(key)' in home and 'installedByPackage.get(pkg)' in home
assert 'if(!searching&&refreshDock)renderDock();' in home
assert 'LauncherNotificationDots.refreshOwn(this)' in home
assert 'embeddedNotificationDots:notificationDots' in home
assert 'drawerResetSearch.run()' not in home
assert 'Clear search' in home
mascot=(java/'ButterflyWidget.java').read_text()
assert 'postDelayed(nextFrame,' in mascot and 'onDetachedFromWindow()' in mascot
assert 'hasWindowFocus()' in mascot and 'if(focused)playPreview();else stopFrames();' in mascot
assert 'onVisibilityAggregated' in mascot and 'now<animationUntil' in mascot
assert 'continuous_butterfly_animation",false' in home
print('[PASS] launcher redundant refresh and animation work source guards')

assert 'import java.util.HashMap;' in home
assert 'homeRenderVersion' in home and 'binding.equals(old.getTag())' in home
assert 'homePage=next;\n        showHomeApps(false);' in home

assert 'sectionCache.clear()' in home and 'sectionCache.get(binding)' in home
assert 'sectionList.setScrollingCacheEnabled(false)' in home
assert 'boolean lowRam=memoryConstrained' in home

assert 'drawerSearchHandler.postDelayed(refreshFiltered,90)' in home
assert 'drawerSearchHandler.removeCallbacksAndMessages(null)' in home
console=(java/'OriginalScriptActivity.java').read_text()
assert 'boolean continuous=isTimedGame()&&timeout>0&&!secret;' in console
assert 'inputGeneration==generation' in console
reminders=(java/'SmartNotesReminderReceiver.java').read_text()
assert 'Intent.ACTION_BOOT_COMPLETED' in reminders and 'Intent.ACTION_MY_PACKAGE_REPLACED' in reminders
assert 'valid.contains(id)' in reminders and 'if(at<=now)' in reminders
assert 'writeAlarm(c,lang,id,at)' in reminders
print('[PASS] debounced drawer, timed input and persistent reminder source contracts')

telemetry=(java/"LauncherStatusStrip.java").read_text()
assert "launcher-icon-loader" in home and "ArrayBlockingQueue<>(64)" in home and "iconLoader.shutdownNow()" in home
assert "launcher-telemetry" in telemetry and "postDelayed(tick,800)" in telemetry
assert "constrainedDevice()" in activity and "ram>maxGuestRam" in vm
print("[PASS] bounded startup icon loading, deferred telemetry and low-RAM VM profiles")

# HOME no longer initializes the source-integrated Python and WebView activities.
import xml.etree.ElementTree as ET
manifest=ET.parse(main/"AndroidManifest.xml")
ns="{http://schemas.android.com/apk/res/android}"
application=manifest.getroot().find("application")
components={node.get(ns+"name"):node for node in application}
for name in ("com.dedsec.scriptsreader.ReaderActivity",".OfflineContentActivity",".LinuxVirtualMachineActivity",
             "com.dedsec.network.MainActivity","com.dedsec.devicesfinder.MainActivity",
             "com.dedsec.webcreator.MainActivity","com.dedsec.connections.MainActivity",
             "com.dedsec.server.MainActivity","com.dedsec.digitalfootprint.MainActivity",
             "com.dedsec.deadmansswitch.MainActivity","com.dedsec.butsystem.MainActivity",
             "com.dedsec.butsystem.ServerService","com.dedsec.deadmansswitch.EmergencyService",
             "com.dedsec.deadmansswitch.DeadSwitchWidget"):
    assert components[name].get(ns+"process")==":workspace",name
assert components[".HomeActivity"].get(ns+"process") is None
assert components[".LauncherLanguageProvider"].get(ns+"exported")=="false"
assert 'setClassName(getPackageName(),packageName+".MainActivity")' in home
assert 'final boolean pageOnly=!refreshDock&&!searching;' in home
new_intent=home.split('protected void onNewIntent(Intent intent)',1)[1].split('public void onBackPressed()',1)[0]
assert 'homeGrid.setSelection(0)' not in new_intent
assert 'homePageCount>1&&config.getBoolean("show_page_indicator",true)' in home
assert 'if(!dockVisible)return;' in home and 'show_dock_apps' in home
for gesture in ("gesture_left","gesture_right","gesture_two_finger_up"):
    assert gesture in home
assert 'setOnClickListener(v->playPreview())' in mascot
print("[PASS] isolated heavy workspaces, page-only rendering, low-memory mascot and configurable gestures/dock")

# Package discovery must be driven by actual package changes, not navigation or
# notification churn. Badges update their individual views without grid resets.
resume=home.split('protected void onResume(){',1)[1].split('private void refreshFkWakeButton()',1)[0]
assert 'refreshApps()' not in resume
assert 'observePackages();' in home and 'unregisterReceiver(packageReceiver)' in home
for event in ('ACTION_PACKAGE_ADDED','ACTION_PACKAGE_REMOVED','ACTION_PACKAGE_REPLACED','ACTION_PACKAGE_CHANGED'):
    assert event in home
assert 'dirtyPackages.isEmpty()' in home and 'packageHandler.postDelayed(discoverChangedApps,350)' in home
assert 'refreshVisibleBadges();' in home and 'class BadgeFrame extends FrameLayout' in home
dots=(java/'LauncherNotificationDots.java').read_text()
assert 'if(changedExternal||changedOwn)notifyLauncher();' in dots
assert 'if(own.equals(changed))return false;' in dots
fk_service=(java/'FKBackgroundWakeService.java').read_text()
assert 'Intent.ACTION_SCREEN_OFF' in fk_service and 'power.isInteractive()' in fk_service
assert 'handler.removeCallbacks(listenTask);\n            closeRecognizer();' in fk_service
assert 'getActiveNotifications()' in dots and 'embeddedKey(n.getChannelId())' in dots
workspace=(java/'LauncherWorkspace.java').read_text()
assert 'if(removed&&!preserve)result=compact(result);' in workspace
assert 'if(preserve&&record!=null)' in workspace
assert 'occupied.add(slot)' in workspace
assert 'if(changed)save(preferences,result);' in workspace
assert 'ordered.sort(Map.Entry.comparingByValue());' in workspace
# Execute the actual pure Java compaction method from production code.
import subprocess,tempfile
method=workspace[workspace.index('    static LinkedHashMap<String,Integer> compact('):workspace.index('    static void save(')]
with tempfile.TemporaryDirectory() as tmp:
    source=Path(tmp)/'SlotTest.java'
    source.write_text('import java.util.*; class SlotTest {\n'+method+'''
    public static void main(String[] args){
        Map<String,Integer> positions=new LinkedHashMap<>();
        positions.put("third",7);positions.put("first",0);positions.put("fourth",9);
        Map<String,Integer> packed=compact(positions);
        if(!new ArrayList<>(packed.keySet()).equals(List.of("first","third","fourth")))
            throw new AssertionError("Visual order changed");
        if(!new ArrayList<>(packed.values()).equals(List.of(0,1,2)))
            throw new AssertionError("Removal gap remained");
        if(!compact(Collections.emptyMap()).isEmpty())throw new AssertionError("Empty grid");
    }
}''')
    subprocess.run(['java',str(source)],check=True,timeout=20)
print('[PASS] visible butterfly, package-event discovery, in-place badges and executable workspace compaction regression')

assert "closeForMemory" not in activity
assert "handleMemoryPressure()" in activity and "DEDSEC_VM_ROTATE" in activity
assert "onConfigurationChanged(" in activity and "SCREEN_ORIENTATION_SENSOR_LANDSCAPE" in activity
assert 'vm.screen_set_scale(1,1)' in vm and 'screen.style.transform="scale("+fit.scale+")"' in vm
print("[PASS] Linux VM single display transform, rotation lifecycle and advisory memory trim handling")

assert 'greek()?"Μετακίνηση":"Move",greek()?"Όλες οι επιλογές":"All Options"' in home
assert 'if(index==0)startPlacement(app);else contextMenu(app);' in home
assert 'if(routePlacementTouch(event))return true;' in home
assert 'LauncherWorkspace.move(config,allHome,app.pkg,absolute)' in home
assert 'beginWorkspaceDrag(' not in home and 'routeWorkspaceDrag(' not in home
assert 'if(movingApp!=null){cancelPlacement();return;}' in home
print("[PASS] Explicit long-press move mode and preserved full icon actions")

# Module monitoring is private, lifecycle driven, and never force-stops HOME.
registry=(java/"ModuleApplication.java").read_text()
monitor=(java/"AppMonitorActivity.java").read_text()
assert application.get(ns+"name")==".ModuleApplication"
assert components[".AppMonitorActivity"].get(ns+"exported")=="false"
for name in (".PhoneSpecsActivity",".OriginalScriptActivity",".LinuxVirtualMachineActivity","com.dedsec.butsystem.MainActivity"):
    assert components[name].get(ns+"taskAffinity"),name
assert "registerActivityLifecycleCallbacks(this)" in registry and "getRunningServices(100)" in registry
assert "a.finish()" in registry and "context.stopService(" in registry
assert "killProcess(" not in registry and "forceStopPackage" not in registry
assert "CONTROL_PERMISSION" in registry and "Context.RECEIVER_NOT_EXPORTED" in registry
assert 'if(!"com.dedsec.monitor".equals(item.packageName))' in registry
assert "handler.removeCallbacks(tick)" in monitor and "if(!visible||measuring)return;" in monitor
assert "com.dedsec.applauncher.AppMonitorActivity" in home and "Intent.FLAG_ACTIVITY_NEW_TASK" in home
assert 'if(config.getBoolean("wallpaper_follow_theme",true))wallpaper=lightTheme?1:0;' in home
assert "manager.setStream(in,null,true,WallpaperManager.FLAG_SYSTEM)" in home
assert "manager.setStream(in,null,true,WallpaperManager.FLAG_LOCK)" in home
assert "manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)" in home
assert "drawerLogo.setImageBitmap" in home and "wallpaper_applied_choice" in home
assert 'if(!explicit&&!defaultHomeActive())return;' in home
print("[PASS] Private built-in monitor, scoped stop, independent tasks and theme-aware system/drawer wallpaper")

# Resizable terminals, explicit Android usage access, original artwork and
# wallpaper choices must remain wired to actual UI and persistent preferences.
assert 'terminalPrefs=getSharedPreferences("terminal_display",MODE_PRIVATE)' in console
assert 'output.setTextSize(terminalSize)' in console and 'ScaleGestureDetector' in console
assert 'setHorizontallyScrolling(!wrapTerminal)' in console
assert 'putFloat(key+"_size",terminalSize)' in console
assert 'if(autoFollow)scroll.post' in console
assert 'android.permission.PACKAGE_USAGE_STATS' in {n.get(ns+"name") for n in manifest.getroot().findall("uses-permission")}
assert 'if(!usageAllowed())' in monitor and 'ACTION_USAGE_ACCESS_SETTINGS' in monitor
assert 'queryAndAggregateUsageStats(now-86400000L,now)' in monitor
assert 'ACTION_APPLICATION_DETAILS_SETTINGS' in monitor and 'forceStopPackage' not in monitor
assert 'R.drawable.dedsec_wall_charon' in home and 'wallpaperResource(wallpaper)' in home
assert 'wallpaper_scope' in home and 'drawer_wallpaper' in home and 'wallpaper_scale' in home
assert 'home_outer_margin' in home and 'home_vertical_margin' in home
assert 'Launcher only' not in home
assert 'final int scope=clamp(config.getInt("wallpaper_scope",2),1,2);' in home
assert 'config.getInt("wallpaper_scope",2)<1' in home
assert 'putInt("wallpaper_scope",index+1)' in home
build=(main.parents[1]/"build.gradle").read_text()
assert '1db0a32ae82bd217db9fc7c254ed6b258b64dbb1' in build
assert 'charonOutput.bytes = art' in build
print("[PASS] Adjustable terminal display, optional installed app usage, wallpaper and margin settings")

folders=(java/"LauncherFolders.java").read_text()
assert 'repository_folders_v1' in folders and 'seedRepositoryFolders(this)' in home
for category in ("Developer Base","Games","Network Tools","Other Tools","DedSec Tools"):
    assert 'return "'+category+'"' in folders
assert 'if(folders.isEmpty()){createForApp(a,pkg,refresh);return;}' in folders
assert 'folders.remove(name);save(a,folders);' in folders and '.remove("custom_icon_"+key)' in folders
assert 'LauncherFolders.grouped(this)' in home and 'LauncherFolders.detach(this,app.pkg)' in home
assert 'firstInstallTime' in home and 'last_opened_' in home and 'drawerSortOptions()' in home
assert 'sortButton.setOnClickListener' in home and 'drawer_builtin_tab_' in home
hold=home.split('private void showIconHoldMenu(',1)[1].split('private void bindTileGesture(',1)[0]
assert 'drawer.dismiss()' not in hold
assert 'if(index==0)startPlacement(app);else contextMenu(app);' in hold
assert 'new String[]{"Move","App Info","Uninstall","All Options"}' in hold
assert 'case 1:quickAppInfo(app);break;' in hold and 'case 2:quickUninstall(app);break;' in hold
assert 'case 3:contextMenu(app);break;' in hold
assert 'static boolean validLayoutKey(String key)' in workspace and 'key.startsWith("folder:")' in workspace
print("[PASS] Repository folder defaults, move-out and create-on-add, persistent drawer sorting and category controls")

# Dock preserves explicit positions, not only dense ordering; offline updater
# must keep signed executable content separate from validated database data.
advanced=(java/"LauncherAdvanced.java").read_text()
offline=(java/"OfflineContentActivity.java").read_text()
content_updates=(java/"OfflineContentUpdates.java").read_text()
updater=(java/"LauncherUpdateManager.java").read_text()
assert 'dockSlots(Context c)' in advanced and 'positions.put(displaced,from)' in advanced
assert 'showDockHoldMenu(app)' in home and 'items.containsKey(index)' in home
assert 'dedsec1121fk/DedSec-Project/main/launcher-updates/stable.json' in updater
assert 'certificateHash(proposed).equals(certificateHash(current))' in updater
assert 'https://ded-sec.space/startup-manifest.json' in content_updates
assert 'https://raw.githubusercontent.com/dedsec1121fk/' in content_updates
assert 'AtomicFile' in content_updates and 'blob(bytes).equals(update.blob)' in content_updates
assert 'getJSONObject("languages")' in content_updates
assert 'offline_check_launcher_update' in home and 'offline_check_launcher_update' in offline
assert 'callAttr("restart"' in offline and '86400000L' in offline
print("[PASS] Exact dock slots, public signed update feed and bounded verified offline database updates")

# Default icon cold loads must be off the UI thread; no generic flash.
bind=home.split("private void bindDefaultIcon(",1)[1].split("private Drawable originalIcon(",1)[0]
assert "compactIcon(entry,key)" in bind and "iconLoader.execute" in bind
assert "runOnUiThread" in bind and "loadDefaultIcon(view,entry,key,0)" in bind
assert "routeDockPlacement(event)" in home and "LauncherAdvanced.moveDock(this,movingDockApp.pkg,slot)" in home
assert "dockTargets.put(index,slot)" in home
assert "Folder app grid" in folders and "folderMemberArtwork(entry)" in folders
assert "canvas.drawPath(folder,paint)" in folders
lock=(java/"GhostAppLock.java").read_text()
mock=(java/"GhostMockLocationService.java").read_text()
ghost=(java/"GhostModeActivity.java").read_text()
assert "PBKDF2WithHmacSHA256" in lock and "MessageDigest.isEqual" in lock
assert "SecureRandom" in lock and "blockedUntil" in lock
assert 'GhostAppLock.protect(this,e.pkg' in home
assert 'GhostAppLock.protect(this,"embedded:"+packageName' in home
assert 'GhostAppLock.protect(this,shortcut.getPackage()' in home
assert 'GhostAppLock.settings(this)' in ghost
assert "GhostMockLocationService.mockAllowed(this)" in ghost and "ACTION_APPLICATION_DEVELOPMENT_SETTINGS" in ghost
assert "OPSTR_MOCK_LOCATION" in mock
assert "android.permission.ACCESS_MOCK_LOCATION" in {node.get(ns+"name") for node in manifest.getroot().findall("uses-permission")}
assert "getLastKnownLocation(LocationManager.GPS_PROVIDER)" in mock and "isFromMockProvider()" in mock
assert "addTestProvider" in mock and "removeTestProvider" in mock
assert "START_NOT_STICKY" in mock and "SecureRandom" in mock
assert components[".GhostMockLocationService"].get(ns+"exported")=="false"
assert components[".GhostMockLocationService"].get(ns+"foregroundServiceType")=="location"
assert "downloadWebsite(this,revision)" in offline and "isActiveNetworkMetered()" in offline
assert "StandardCopyOption.ATOMIC_MOVE" in content_updates and "Website snapshot digest mismatch" in content_updates
assert "offline-site-" in content_updates and "allowedAssetHost" in content_updates
prepare=(root/".github/scripts/prepare-offline-firstparty.py").read_text()
assert "embedded-zip" in prepare and "adapt_offline_boot(publish)" in prepare
print("[PASS] Stable icon bindings, opt-in PIN gate, explicit mock GPS cleanup and verified offline website refresh source contracts")

# All six wallpaper choices in quick picker, actual package inventory, viewport geometry and reusable drawer.
assert 'case 4:showWallpaperPicker();break;' in home
picker=home.split('private void showWallpaperPicker()',1)[1].split('private ImageView.ScaleType',1)[0]
for choice in ('Charon (original artwork)','Dark grey','Pure white','Pure black'):
    assert choice in picker
assert 'getInstalledApplications(0)' in monitor and 'for(Row row:inventory)' in monitor
assert 'next.addAll(runningRows)' in monitor and 'next.addAll(otherRows)' in monitor
assert 'AppMonitorCommands.stop(' in monitor and 'AppMonitorCommands.battery()' in monitor
assert 'android.permission.QUERY_ALL_PACKAGES' in {n.get(ns+'name') for n in manifest.getroot().findall('uses-permission')}
assert 'terminalColumns()' in console and 'terminalRows()' in console and 'updateTerminalGeometry()' in console
curses=(main/'python/dedsec_curses_compat.py').read_text()
assert 'console._bridge.terminalRows()' in curses and 'console._bridge.terminalColumns()' in curses
assert 'drawer.hide()' in home and 'Reused drawer views' in home
assert 'detachWindow()' not in home
assert 'if(nextSignature.equals(displayedSignature[0]))return;' in home
assert 'quickOpen.setOnLongClickListener' in home
assert 'RootEntry.rootVerified()' in home and 'control.setEnabled(allowed)' in home
print('[PASS] Full wallpaper picker, installed-app inventory, adaptive terminal geometry and retained drawer')

# OEM-independent widget provider picker and explicit bind approval; dashboard resize and real home rows.
assert 'widgetManager.getInstalledProviders()' in home and 'bindAppWidgetIdIfAllowed' in home
assert 'AppWidgetManager.ACTION_APPWIDGET_BIND' in home and 'requestCode==BIND_WIDGET' in home
assert 'state.putInt("pending_widget",pendingWidget)' in home
assert 'showDashboardResize()' in home and 'dashboard_width_percent' in home and 'dashboard_telemetry_height' in home
assert 'homeContentRows>3' in home and 'setVerticalScrollBarEnabled(homeCanScroll())' in home
assert 'while(!visible.isEmpty()&&visible.get(visible.size()-1).placeholder)' in home
print('[PASS] OEM-independent widget binding, resizable system information and three-row scroll threshold')

# Real system wallpaper IDs, independent retained module tasks, and HOME excluded.
assert 'wallpaper_system_sync_v2' in home and 'wallpaperIsCurrent()' in home
assert 'Intent.FLAG_ACTIVITY_RETAIN_IN_RECENTS' in home and 'intent.setAction(Intent.ACTION_VIEW)' in home
assert components['.HomeActivity'].get(ns+'excludeFromRecents')=='true'
for name,component in components.items():
    if component.get(ns+'taskAffinity'):
        assert component.get(ns+'excludeFromRecents')=='false',name
        assert component.get(ns+'noHistory')=='false',name
print('[PASS] Verified system wallpaper setter and retained independent module tasks')

# Background package events cannot invalidate unchanged app icons or layouts.
discovery=home.split('private void refreshApps()',1)[1].split('private boolean hasInstalled',1)[0]
assert 'old.sameCatalogEntry(entry)' in discovery and 'metadata.lastUpdateTime' in discovery
assert 'if(!changed)return;' in discovery and 'if(changed){' in discovery
assert 'if(affected.contains(entry.pkg)){changed=true;break;}' not in discovery
assert 'warmArtwork(found,changedPackages,initial||resize,artworkStyleSignature())' in discovery
assert 'warmed>=12' not in discovery
assert 'iconCacheKey(entry,artworkStyleSignature())' in home
assert 'if(style.equals(warmedArtworkSignature))return;' in home
assert 'DedSecIconDecode' in home
start=home.index("    static int chooseArtworkEdge(")
end=home.index("    private String artworkStyleSignature()",start)
with tempfile.TemporaryDirectory() as tmp:
    source=Path(tmp)/"ArtworkBudgetTest.java"
    source.write_text("class ArtworkBudgetTest {\n"+home[start:end]+"""
    public static void main(String[] args) {
        for(int budget:new int[]{6*1024*1024,12*1024*1024})
            for(int count:new int[]{20,100,300,500,1000,2000}){
                int edge=chooseArtworkEdge(budget,count,104);
                if(edge<24||edge>104||4L*edge*edge*count>budget)
                    throw new AssertionError("Artwork budget exceeded: "+count+" @ "+edge);
            }
    }
}""")
    subprocess.run(["java",str(source)],check=True,timeout=20)
print("[PASS] Adaptive full-catalog icon budget for 20 to 2000 apps")
assert 'entry.artworkBinding()' in home
print('[PASS] Unchanged package metadata does not trigger home/drawer refresh or artwork decoding')

# HOME must expose the OS wallpaper surface instead of hiding it behind an opaque window.
assert components['.HomeActivity'].get(ns+'theme')=='@style/HomeWallpaperTheme'
styles=ET.parse(main/'res/values/styles.xml').getroot()
wallpaper_themes=[style for style in styles.findall('style') if style.get('name')=='HomeWallpaperTheme']
assert len(wallpaper_themes)==1, 'Duplicate or missing HomeWallpaperTheme'
wallpaper_theme=wallpaper_themes[0]
attributes={item.get('name'):item.text for item in wallpaper_theme.findall('item')}
assert attributes['android:windowShowWallpaper']=='true'
assert attributes['android:windowBackground']=='@android:color/transparent'
assert 'FLAG_SHOW_WALLPAPER' in home and 'updateHomeWallpaperSurface()' in home
assert 'system?Color.TRANSPARENT' in home and 'wallpaperPreview.setImageDrawable(null)' in home
print('[PASS] System wallpaper-backed HOME window with transparent surface and local fallback')

# Folder tap is navigation only; edit remains in the long-press context menu.
folder_popup=folders.split("static void show(",1)[1].split("private static int dp(",1)[0]
assert "setCustomTitle(header)" in folder_popup and "setCanceledOnTouchOutside(true)" in folder_popup
assert "Close folder" in folder_popup and "close.setOnClickListener(v->dialog.dismiss())" in folder_popup
assert ".setPositiveButton(" not in folder_popup and ".setNegativeButton(" not in folder_popup
assert "systemWallpaperChoice()" in home and "&& !wallpaperIsCurrent()".replace("&& ","&&") in home
assert "lightTheme?4:3" in home

# Native PNG wallpaper route uses a single, private read-only image URI.
assert "Bitmap.CompressFormat.PNG" in home and "getCropAndSetWallpaperIntent(uri)" in home
assert "Intent.FLAG_GRANT_READ_URI_PERMISSION" in home
image_provider=(java/"WallpaperImageProvider.java").read_text()
assert 'ParcelFileDescriptor.MODE_READ_ONLY' in image_provider and 'image/png' in image_provider
providers={n.get(ns+"name"):n for n in manifest.getroot().find("application").findall("provider")}
assert providers[".WallpaperImageProvider"].get(ns+"exported")=="false"
assert providers[".WallpaperImageProvider"].get(ns+"grantUriPermissions")=="true"

# Preserve actual 100 MB HOME runtime gate while optimizing bytecode and placement work.
memory_test=(root/'.github/scripts/test-launcher-home-memory.py').read_text()
assert 'LIMIT_BYTES=100_000_000' in memory_test
workflow=(root/'.github/workflows/native-bilingual-android.yml').read_text()
assert 'data["limit_bytes"]==100_000_000' in workflow
assert '0<s["pss_kib"]*1024<=data["limit_bytes"]' in workflow
assert 'dex {' in build and 'useLegacyPackaging = false' in build
catalog_entry=home.split("private LaunchEntry embeddedEntry(",1)[1].split("private Drawable companionArtwork(",1)[0]
assert "getApplicationIcon" not in catalog_entry and "BitmapFactory" not in catalog_entry
assert "bindDefaultIcon(image,app)" in home and "return companionArtwork(getPackageManager()," in home
assert 'private void collectHomeEntries(String needle,boolean searching)' in home
placement=home.split('private void commitPlacement(int slot)',1)[1].split('private boolean routePlacementTouch',1)[0]
assert 'collectHomeEntries("",false);' in placement
assert placement.count('showHomeApps();') == 1, 'Placement must render once after saving'
assert 'homeGrid.post(()->{if(movingApp!=null)updateHomeGridSizing();});' in home
print("[PASS] Direct DEX mapping and single-render workspace placement source guards")


# Compile the actual pure Java reconciliation logic, not a duplicate implementation.
with tempfile.TemporaryDirectory() as tmp:
    test=Path(tmp)/"FavoritesTest.java"
    test.write_text('''package com.dedsec.applauncher;
import java.util.*;
class FavoritesTest {
    public static void main(String[] args) {
        var pins=LauncherFavorites.parse("external.one");
        var seen=LauncherFavorites.parse("");
        var catalog=List.of("embedded:a","embedded:b");
        LauncherFavorites.reconcile(pins,seen,catalog,false);
        if(!new ArrayList<>(pins).equals(List.of("external.one","embedded:a","embedded:b")))throw new AssertionError("fresh defaults");
        pins.remove("embedded:a");
        LauncherFavorites.reconcile(pins,seen,catalog,false);
        if(pins.contains("embedded:a"))throw new AssertionError("unpin lost");
        LauncherFavorites.reconcile(pins,seen,List.of("embedded:a","embedded:b","embedded:c"),false);
        if(!pins.contains("embedded:c")||pins.contains("embedded:a"))throw new AssertionError("upgrade defaults");
        var folders=new LinkedHashMap<String,LinkedHashSet<String>>();
        folders.put("Custom",LauncherFavorites.parse("embedded:moved"));
        folders.put("Games",LauncherFavorites.parse("embedded:old"));
        if(LauncherFavorites.place(folders,"embedded:moved","Games",2))throw new AssertionError("manual move lost");
        if(LauncherFavorites.place(folders,"embedded:c","Deleted",2))throw new AssertionError("deleted group recreated");
        if(!LauncherFavorites.place(folders,"embedded:c","Games",2))throw new AssertionError("new group entry");
        if(LauncherFavorites.place(folders,"embedded:d","Games",2))throw new AssertionError("capacity");
        if(!LauncherFavorites.reconcile(pins,seen,catalog,false).isEmpty())throw new AssertionError("repeated upgrade");
        var legacy=LauncherFavorites.parse("embedded:b");
        var oldSeen=LauncherFavorites.parse("");
        LauncherFavorites.reconcile(legacy,oldSeen,catalog,true);
        if(legacy.contains("embedded:a")||!oldSeen.containsAll(catalog))throw new AssertionError("legacy user choice lost");
    }
}
''')
    subprocess.run(["javac","-d",tmp,str(java/"LauncherFavorites.java"),str(test)],check=True,timeout=30)
    subprocess.run(["java","-cp",tmp,"com.dedsec.applauncher.FavoritesTest"],check=True,timeout=20)
assert "LauncherFavorites.reconcile(pinned,seen,catalog,legacy)" in home
portable=(java/"LauncherPortableBackup.java").read_text()
assert "builtin_favorites_seen" in portable and "LauncherFavorites.SEEN" in portable
roottools=(main.parents[1].parent/"explorer/src/main/java/com/dedsec/fileexplorer/RootToolsActivity.java").read_text()
assert "b.setEnabled(RootEntry.rootVerified())" in roottools
assert "RootEntry.recordRootCheck(true)" in roottools
assert 'button(t("Available Magisk modules"' in roottools
print("[PASS] Built-in favorites defaults, persistent unpin and root-optional controls")


# Cold HOME must not run automatic TLS alongside wallpaper rendering.
update_jobs=(java/"LauncherUpdateJobs.java").read_text()
update_manager=(java/"LauncherUpdateManager.java").read_text()
assert 'builder.setExtras(extras).setRequiresDeviceIdle(true)' in update_jobs
assert 'pending.getExtras().getBoolean("catch_up",false)' in update_jobs
assert 'checkOnce(a.getApplicationContext(),true)' in update_manager
assert 'updateHandler.removeCallbacks(bootstrapUpdates)' in home
wallpaper_worker=home.split('private void applySystemWallpaper(boolean explicit,boolean nativePicker)',1)[1]
assert 'logo=decodeLogo(res,Math.max(width,height))' in wallpaper_worker
assert 'dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)' in home
assert 'logo.recycle();logo=null;' in wallpaper_worker
assert wallpaper_worker.index('logo.recycle();logo=null;')<wallpaper_worker.index('bitmap.compress(Bitmap.CompressFormat.PNG')
assert 'canvas.setBitmap(null)' in wallpaper_worker
print("[PASS] Device-idle automatic updates and single-pass bounded wallpaper rendering")


# Android wallpaper palette changes should update HOME in place; do not
# opt out of density, language, rotation, or other resource restarts.
assert components['.HomeActivity'].get(ns+'configChanges')=='assetsPaths'
config_callback=home.split('public void onConfigurationChanged(Configuration configuration)',1)[1].split('@Override protected void onResume()',1)[0]
assert 'super.onConfigurationChanged(configuration)' in config_callback
assert 'updateHomeWallpaperSurface()' in config_callback and 'scheduleHomeGeometry()' in config_callback
assert 'buildHome()' not in config_callback and 'recreate()' not in config_callback and 'refreshApps()' not in config_callback
print("[PASS] HOME handles wallpaper asset changes without rebuilding the launcher")


# Every external companion must install its physical APK from launcher assets.
# A browser/F-Droid/Play Store redirect cannot substitute for an installer.
companion_policy=__import__("json").loads((main.parents[2]/"companion-apks.json").read_text())
companion_routes=home.split("private static String companionInstaller(String packageName)",1)[1].split("private void openCompanion(",1)[0]
assert set(companion_policy)=={"FDroid"} and companion_routes.count('return "')==1
for alias, metadata in companion_policy.items():
    pkg=metadata["package"]
    case='case "'+pkg+'":'
    assert case+'return "'+alias+'.apk";' in companion_routes, pkg
companion_open=home.split("private void openCompanion(String pkg)",1)[1].split("private void manageModules()",1)[0]
assert 'installBundledApk("companions",installer)' in companion_open
assert 'f-droid.org' not in companion_open and 'market://' not in companion_open and 'https://' not in companion_open
assert 'getAssets().open(area+"/"+name)' in home
print("[PASS] The F-Droid tile installs actual embedded APK bytes without a store redirect")

# Verify lazy activity routes are still explicit and declared in the manifest.
import re
assert not re.search(r'new Intent\(this,[\w.]+Activity\.class\)',home)
assert 'return new Intent().setClassName(getPackageName(),className);' in home
for target in re.findall(r'localActivity\("([\w.]+)"\)',home):
    short=target.removeprefix('com.dedsec.applauncher')
    assert target in components or short in components, target
print("[PASS] Explicit manifest-backed built-in routes without eager HOME class resolution")

# Never pass a single favorable run when three independent cold-start trials were requested.
assert 'for trial in (2,3):' in memory_test
assert 'len(previous_pids)==3' in memory_test
assert 'peak=max(x["pss_kib"]*1024 for x in records)' in memory_test
assert 'data["cold_start_trials"]==3' in workflow
assert 'len(set(pids))==3' in workflow
assert 'assert all(0<s["pss_kib"]*1024<=data["limit_bytes"] for s in samples)' in workflow
print("[PASS] Three independent cold-start trials with worst-sample RAM enforcement")

assert 'dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);' in home
assert 'dialog.getWindow().setWindowAnimations(0);' in home
print("[PASS] Constrained drawer avoids redundant dim and transition effects")

# Root status is passed only from verified in-process authorization; the VM is
# private and defaults to the lower budget. Never label the watchdog a hard
# renderer cap. Preserve guest profile checks before allocation and restore.
assert 'UNROOTED_BUDGET=300_000_000L,ROOTED_BUDGET=400_000_000L' in activity
assert 'getBooleanExtra("root_budget_verified",false)' in activity
assert 'putExtra("root_budget_verified",com.dedsec.fileexplorer.RootEntry.rootVerified())' in home
assert components[".LinuxVirtualMachineActivity"].get(ns+"exported")=="false"
assert 'maxGuestRam=rootBudget&&!lowRam?256:192' in vm
assert vm.index('ram>maxGuestRam')<vm.index('new V86(options)')
assert vm.index('console.log("DEDSEC_VM_RAM:"+ram)')<vm.index('let snapshot=saved?await getState():null')
assert 'host+guestReservation+RENDERER_RESERVE' in activity
assert 'estimate>=linuxBudget' in activity and 'host<=0' in activity
assert 'stopBudgetSession()' in activity and 'budgetMonitor.shutdownNow()' in activity
assert 'not a kernel cap' in vm
print("[PASS] Fixed root-aware guest profiles and fail-closed estimated Linux memory safeguard")

# Exercise the exact editor delta history on the JVM before emulator UI tests.
notes=(java/"SmartNotesActivity.java").read_text()
assert 'new SmartNotesEditHistory()' in notes and 'new RuledNoteField()' in notes
assert 'undo.setContentDescription(t("Undo edit","Αναίρεση επεξεργασίας"))' in notes
assert 'redo.setContentDescription(t("Redo edit","Επανάληψη επεξεργασίας"))' in notes
assert 'text.replace(edit.start,end,replacement)' in notes
assert 'if(applying[0])return;' in notes
assert 'undoLastAction()' in notes and 'undoFile()' in notes
with tempfile.TemporaryDirectory() as tmp:
    test=Path(tmp)/"NotesHistoryTest.java"
    test.write_text('''package com.dedsec.applauncher;
class NotesHistoryTest {
    static SmartNotesEditHistory.Edit e(int field,int start,String removed,String inserted,long time){
        return new SmartNotesEditHistory.Edit(field,start,removed,inserted,start,start+removed.length(),time);
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        SmartNotesEditHistory h=new SmartNotesEditHistory();
        check(!h.canUndo()&&!h.canRedo());
        h.record(e(1,0,"","a",0));h.record(e(1,1,"","b",100));
        SmartNotesEditHistory.Edit merged=h.takeUndo();
        check(merged.field==1&&merged.start==0&&merged.inserted.equals("ab")&&merged.removed.isEmpty());
        check(!h.canUndo()&&h.canRedo()&&h.takeRedo()==merged);
        h.record(e(0,0,"","Title",200));h.record(e(1,0,"ab","replacement",300));
        SmartNotesEditHistory.Edit replacement=h.takeUndo();
        check(replacement.removed.equals("ab")&&replacement.inserted.equals("replacement"));
        check(h.takeUndo().field==0&&h.canRedo());
        h.record(e(1,1,"b","",500));
        check(!h.canRedo()&&h.takeUndo().removed.equals("b"));
        h.clear();
        for(int i=0;i<105;i++)h.record(e(1,i,"","x",i*1000L));
        int count=0;while(h.takeUndo()!=null)count++;
        check(count==100);
        h.clear();h.record(e(1,0,"","first",0));h.breakGroup();
        h.record(e(1,5,"","second",1));check(h.takeUndo().inserted.equals("second")&&h.takeUndo().inserted.equals("first"));
        h.clear();h.record(e(1,0,"","abc",0));
        h.record(e(1,3,"","z".repeat(600000),1000));
        check(h.takeUndo().inserted.length()==600000&&!h.canUndo());
        System.out.println("[PASS] Editor history grouping, field switching, replacement, deletion, redo invalidation and bounded history");
    }
}
''')
    subprocess.run(["javac","-d",tmp,str(java/"SmartNotesEditHistory.java"),str(test)],check=True,timeout=30)
    subprocess.run(["java","-cp",tmp,"com.dedsec.applauncher.NotesHistoryTest"],check=True,timeout=20)

# Reliability batch: retain signed update checks and streaming offline installer.
assert 'MAX_BYTES=1536L*1024*1024' in updater
assert '2*bytes+128L*1024*1024' in updater
assert 'BUNDLED_INSTALL_BUSY.compareAndSet(false,true)' in home
assert 'cleanOldInstallerCache(dir)' in home
assert 'INSTALL_CACHE_AGE=24L*60*60*1000' in home
assert 'copied!=required||!expectedHash.equals(hash.toString())' in home
assert 'progress.setProgress(percent)' in home
assert 'showLauncherHealth()' in home and 'android.os.Debug.getPss()' in home
assert 'showCompanionVersions()' in home and 'Newer bundled APK' in home
assert 'showPerformanceProfiles()' in home and 'index==0||memoryConstrained' in home
assert 'performance_profile' in portable and 'continuous_butterfly_animation' in portable
# Both export actions must enter the same guarded writer before touching app data.
review=(java/"BackupReview.java").read_text()
assert 'static String write(Activity a,Uri target,char[] password)throws Exception{\n        requireClosedDataModules(a);' in portable
assert 'run(a,true,()->write(a,uri,null))' in portable
assert 'LauncherPortableBackup.write(a,uri,pass)' in review
assert 'if(password==null)copy(in,out,BackupReview.LIMIT);else ProtectedBackup.protect(in,out,password);' in portable
assert 'if(filesSelected)requireClosedDataModules(a);' in portable
assert 'if(!packageName.startsWith("bundle."))recordOpened(key);' in home
assert 'if(!config.getBoolean(HISTORY,true))return;' in home
assert 'LauncherAdvanced.customLabel(this,item.pkg,item.label)' in home
assert 'state.putBundle("drawer_position_v1",position)' in home and 'list.setSelectionFromTop(Math.min(row,list.getCount()-1)' in home
assert 'undoPoint=layoutBaseline' in home and 'config.unregisterOnSharedPreferenceChangeListener(layoutWatcher)' in home
print("[PASS] Large signed update storage guard, offline APK integrity and progress, diagnostics, profiles and backup settings")
