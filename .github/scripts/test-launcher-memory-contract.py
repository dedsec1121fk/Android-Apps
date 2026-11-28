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
