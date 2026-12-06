"""Non-destructive interaction checks against the signed APKs on a disposable Android emulator."""
from pathlib import Path
import runpy
import time

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
pkg = qa["PKG"]
errors = []

def check(label, action):
    try:
        action()
        print("[PASS]", label, flush=True)
    except Exception as error:
        print("[FAIL]", label, error, flush=True)
        errors.append(label)
        print(shell("logcat -b crash -d | tail -160"),flush=True)
        print(shell("dumpsys window | grep mCurrentFocus; logcat -d -s DedSecOffline:V AndroidRuntime:E python.stderr:V chromium:E libc:F | tail -100"),flush=True)
        print([(n.get("text") or n.get("content-desc") or "")[:130] for n in qa["layout"]().iter("node")][:35],flush=True)
        # Discard this failed case's dialog/task before starting an independent check.
        shell("am force-stop "+pkg)
        shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {pkg}/.HomeActivity")

def text_node(text, starts=False):
    return qa["wait_nodes"](lambda nodes: next((node for node in nodes
        if (node.get("text", "").startswith(text) if starts else node.get("text", "") == text)), None), text, timeout=12)

def tap(node):
    x, y = qa["visible_center"](node)
    shell(f"input tap {x} {y}")

def home():
    shell("input keyevent KEYCODE_HOME")
    qa["wait_home"]()

def goto(extra):
    shell(f"am start -n {pkg}/.HomeActivity {extra}")

def back():
    shell("input keyevent KEYCODE_BACK")

def foreground(component):
    for _ in range(90):
        if component in shell("dumpsys window | grep mCurrentFocus"):return
        time.sleep(.4)
    print(shell("dumpsys window | grep mCurrentFocus; dumpsys activity activities | grep mResumedActivity; logcat -d -t 1500 -s AndroidRuntime:E DedSecOffline:I"),flush=True)
    raise AssertionError("Foreground activity missing: " + component)

def launch(key, component):
    goto("--es fk_open_embedded " + key)
    foreground(component)

def settings():
    home()
    goto("--ez fk_launcher_settings true")
    # Filter the category list using the app's own settings search.
    node = qa["wait_nodes"](lambda ns: next((n for n in ns if n.get("class")=="android.widget.EditText"),None),"settings search")
    tap(node)
    shell("input text borders")
    if "mInputShown=true" in shell("dumpsys input_method"):back()
    tap(text_node("Look & feel"))
    tap(text_node("App icon shape",True))
    tap(text_node("Hexagon"))
    text_node("App icon shape · Hexagon")
    tap(text_node("Show icon borders"))
    text_node("Icon border width",True)
    if "mInputShown=true" in shell("dumpsys input_method"):back()
    back()
    text_node("Launcher settings")
    back()
    qa["wait_home"]()

def external():
    home()
    drawer=qa["open_drawer"]()
    tap(drawer)
    shell("input text Settings")
    result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Settings" and n.get("class") in ("android.widget.Button","android.widget.LinearLayout") and n.get("clickable")=="true"),None),"Settings app result")
    original=shell("logcat -d -s DedSecLayout:I")
    tap(result)
    foreground("com.android.settings")
    back()
    qa["wait_nodes"](lambda ns:True if any(n.get("class")=="android.widget.EditText" and n.get("text")=="Settings" for n in ns) else None,"drawer search after external app")
    assert original==shell("logcat -d -s DedSecLayout:I"), "Home or drawer layout rebuilt"
    back()

def archive():
    launch("com.dedsec.archive", "PreservationArchiveActivity")
    text_node("Export complete ZIP")
    tap(text_node("Save individual repository"))
    text_node("offline-survival-project-repository-snapshots.tar.gz")
    back()
    tap(text_node("Save standalone APK"))
    tap(text_node("F-Droid.apk"))
    qa["wait_nodes"](lambda ns:True if any("documentsui" in n.get("package","") for n in ns) else None, "Android save picker")
    back()
    text_node("Export complete ZIP")

def root_controls():
    shell("am force-stop com.dedsec.fileexplorer")
    shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity --ez root_tools true")
    tap(text_node("Check root access"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("Root granted","Root unavailable","Could not complete:")) for n in ns) else None,"root check result")
    tap(text_node("Review optional preinstalled apps"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("No matching optional","Select apps to disable")) for n in ns) else None,"optional package result")
    if any(n.get("text")=="Select apps to disable" for n in qa["layout"]().iter("node")):back()
    tap(text_node("Manage any installed package"))
    text_node("Installed packages")
    back()
    tap(text_node("System animation speed"))
    text_node("0.5")
    back()
    tap(text_node("Boot animation (Magisk)"))
    text_node("Choose Samsung startup and loop QMG files")
    back()
    for title in ("Restore disabled system apps","Installed Magisk modules"):
        for _ in range(5):
            nodes=list(qa["layout"]().iter("node"))
            found=next((n for n in nodes if n.get("text")==title and n.get("enabled")=="true"),None)
            if found is not None:break
            view=next(n for n in nodes if n.get("scrollable")=="true")
            import re
            left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
            shell(f"input swipe {(left+right)//2} {bottom-10} {(left+right)//2} {top+10} 400")
        tap(text_node(title))
        qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("No disabled system apps found","Restore disabled system apps","No installed modules found","Could not complete:")) and n.get("class")=="android.widget.TextView" for n in ns) else None,"Root management result",timeout=100)
        if any(n.get("text")==title and n.get("class")=="android.widget.TextView" for n in qa["layout"]().iter("node")):back()
    for _ in range(5):
        nodes=list(qa["layout"]().iter("node"))
        if any(n.get("text")=="Pack selected Magisk ZIPs" for n in nodes):break
        view=next(n for n in nodes if n.get("scrollable")=="true")
        import re
        left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
        shell(f"input swipe {(left+right)//2} {bottom-10} {(left+right)//2} {top+10} 400")
    tap(text_node("Pack selected Magisk ZIPs"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="choose zips" for n in ns) else None,"Module pack consent dialog")
    back()

qa["wait_android_ready"]()
qa["fixture"]()
import sys
if "--translated-arm64" in sys.argv:
    assert shell("getprop ro.product.cpu.abi").strip()=="x86_64"
    assert shell("getprop ro.dalvik.vm.native.bridge").strip() not in ("","0")
    print("[SEPARATE TEST] Offline Survival uses the native Android device-check workflow because the emulator cannot translate its ARM runtime.",flush=True)
else:
    check("Offline Survival navigation and database search",qa["check_survival_navigation"])
check("Icon shape selection, border switch, width and Settings Back",settings)
check("External Settings launch, hardware Back and unchanged drawer render log",external)
check("Save DedSec Project per-item UI and Android save destination",archive)
check("Root request result, package list, optional candidates, speed and Samsung animation choices",root_controls)
for key,activity in [
    ("com.dedsec.phonespecs","PhoneSpecsActivity"),
    ("com.dedsec.monitor","AppMonitorActivity"),
    ("com.dedsec.fileexplorer","ExplorerActivity"),
    ("com.dedsec.projectwebsite","OfflineContentActivity"),
    ("com.dedsec.ghostmode","GhostModeActivity"),
    ("com.dedsec.fk","FKAssistantActivity"),
    ("com.dedsec.transfer","DedSecTransferActivity"),
    ("com.dedsec.linuxenvironment","LinuxVirtualMachineActivity"),
]:
    check(key+" launcher entry",lambda k=key,c=activity:launch(k,c))
if errors:raise SystemExit("Failed checks: "+", ".join(errors))
