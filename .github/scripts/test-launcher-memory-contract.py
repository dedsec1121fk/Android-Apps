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
assert "pkg,null,activity.activityInfo.name" in home
assert "activity.loadIcon(pm)" not in home
assert "memoryConstrained?20:48" in home
assert "memoryConstrained?12:24" in home
assert "grid.setScrollingCacheEnabled(false)" in home
assert "viewCache.clear()" in home and "grid.setAdapter(null)" in home
assert "onTrimMemory(int level)" in home and "trimArtwork()" in home
assert "2*1024*1024" in art and "allowCoreThreadTimeOut(true)" in art
assert "LruCache<>(32)" in packs and "void trimIcons()" in packs
assert "finally{snapshot=null;}" in vm
assert "buffer.length>60000" in vm
assert "setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND,true)" in activity
assert "body.removeView(web);web.destroy()" in activity
print("[PASS] Launcher RAM source regression contracts")

assert 'if(!changed)return;' in home and 'if(appRefreshRunning||' in home
assert 'installedByPackage.get(key)' in home and 'installedByPackage.get(pkg)' in home
assert 'if(!searching&&refreshDock)renderDock();' in home
assert 'if(!notificationDots)return;' in home
mascot=(java/'ButterflyWidget.java').read_text()
assert 'hasWindowFocus()' in mascot and 'postInvalidateDelayed(frameDelay)' in mascot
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
assert "constrainedDevice()" in activity and "(lowRam&&ram>192)" in vm
print("[PASS] bounded startup icon loading, deferred telemetry and low-RAM VM profiles")
