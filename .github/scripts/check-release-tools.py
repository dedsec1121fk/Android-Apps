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
    # Select each app icon via the real settings UI. The HOME component stays
    # unchanged and precisely one MAIN/LAUNCHER alias is enabled.
    before=shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
    for title,alias in (("Black butterfly","LauncherIconButterflyBlack"),("White butterfly","LauncherIconButterflyWhite"),("Charon","LauncherIconCharon"),("Original","LauncherIconOriginal")):
        tap(text_node("Launcher app icon ·",True))
        tap(text_node(title,True))
        text_node("Launcher app icon · "+title)
        active=shell("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p "+pkg)
        entries=[line.strip() for line in active.splitlines() if pkg+"/" in line]
        assert len(entries)==1 and alias in entries[0],active
        after=shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
        assert before==after,"Default HOME resolution changed after selecting an app icon"
    print("[PASS] All four launcher icon aliases switch without changing default HOME")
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

def root_locked():
    home()
    goto("--ez fk_launcher_settings true")
    node=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("class")=="android.widget.EditText"),None),"settings search")
    tap(node)
    shell("input text root")
    if "mInputShown=true" in shell("dumpsys input_method"):back()
    tap(text_node("System & language"))
    labels={"Root access and device tools","Uninstall system / preinstalled apps","Available Magisk modules","Boot animations"}
    found=set()
    for _ in range(10):
        nodes=list(qa["layout"]().iter("node"))
        for n in nodes:
            if n.get("text") in labels:
                assert n.get("enabled")=="false",n.get("text")+" must be locked before root grant"
                found.add(n.get("text"))
        if found==labels:break
        import re
        view=next(n for n in nodes if n.get("scrollable")=="true")
        left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
        shell(f"input swipe {(left+right)//2} {bottom-12} {(left+right)//2} {top+12} 350")
    assert found==labels,"Missing locked controls: "+str(labels-found)
    back()
    back()
    qa["wait_home"]()

def specs_identity():
    launch("com.dedsec.phonespecs","PhoneSpecsActivity")
    found=set()
    for _ in range(10):
        nodes=list(qa["layout"]().iter("node"))
        for n in nodes:
            for label in ("Root status","System UI"):
                if n.get("text","").startswith(label):found.add(label)
        if len(found)==2:break
        import re
        view=next(n for n in nodes if n.get("scrollable")=="true")
        left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
        shell(f"input swipe {(left+right)//2} {bottom-12} {(left+right)//2} {top+12} 350")
    assert len(found)==2,"Missing system information fields"
    back()

def devices_finder():
    launch("com.dedsec.devicesfinder","com.dedsec.devicesfinder.MainActivity")
    qa["wait_nodes"](lambda ns:True if any("connected private" in n.get("text","").lower() for n in ns) else None,"Connected LAN discovery scope")
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="scan network" for n in ns) else None,"Devices Finder ready")
    back()

def external():
    home()
    drawer=qa["open_drawer"]()
    clear=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Clear search"),None),"Clear search")
    tap(clear);tap(drawer)
    shell("input text Settings")
    result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Settings" and n.get("class") in ("android.widget.Button","android.widget.LinearLayout") and n.get("clickable")=="true"),None),"Settings app result")
    def hold_settings():
        result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Settings" and n.get("class") in ("android.widget.Button","android.widget.LinearLayout") and n.get("clickable")=="true"),None),"Settings app result")
        x,y=qa["visible_center"](result)
        shell(f"input swipe {x} {y} {x} {y} 850")
        labels=["Move","App Info","Uninstall","All Options"]
        qa["wait_nodes"](lambda ns:[n.get("text") for n in ns if n.get("text") in labels]==labels or None,"System app quick actions in order")
    hold_settings()
    tap(text_node("Uninstall"))
    tap(text_node("Root uninstall / disable"))
    foreground("RootToolsActivity")
    text_node("Uninstall for this user")
    back()
    back()
    qa["wait_nodes"](lambda ns:qa["drawer_search"](ns),"Return from system package actions")
    hold_settings()
    tap(text_node("App Info"))
    foreground("com.android.settings")
    back()
    qa["wait_nodes"](lambda ns:qa["drawer_search"](ns),"Return from app info")
    result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Settings" and n.get("class") in ("android.widget.Button","android.widget.LinearLayout") and n.get("clickable")=="true"),None),"Settings icon after quick actions")
    print("[PASS] External system app quick menu, Android app info and root uninstall chooser without changing packages")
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
    assert all(n.get("text")!="Save standalone APK" for n in qa["layout"]().iter("node"))
    tap(text_node("Save individual repository"))
    names={name+".tar.gz" for name in ("dedsec-project-repository-snapshots","dedsec-website-snapshots",
                                      "github-profile-repository-snapshots","praying-project-repository-snapshots")}
    qa["wait_nodes"](lambda ns:{n.get("text","") for n in ns if n.get("text","").endswith(".tar.gz")}==names,
                     "Four repository exports")
    tap(text_node("praying-project-repository-snapshots.tar.gz"))
    qa["wait_nodes"](lambda ns:True if any("documentsui" in n.get("package","") for n in ns) else None, "Android save picker")
    back()
    text_node("Export complete ZIP")

def root_tap(title):
    import re
    # Root tools is a scrollable panel. New options may be below the fold.
    for direction in (1,-1):
        for _ in range(7):
            nodes=list(qa["layout"]().iter("node"))
            found=next((n for n in nodes if n.get("text")==title and n.get("enabled")=="true"),None)
            if found is not None:
                try:
                    tap(found)
                    return
                except AssertionError:pass
            view=next(n for n in nodes if n.get("scrollable")=="true")
            left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
            y1,y2=(top+15,bottom-15) if direction==1 else (bottom-15,top+15)
            shell(f"input swipe {(left+right)//2} {y1} {(left+right)//2} {y2} 350")
    raise AssertionError("Missing root menu entry: "+title)

def root_controls():
    shell("am force-stop com.dedsec.fileexplorer")
    shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity --ez root_tools true")
    tap(text_node("Check root access"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("Root granted","Root unavailable","Could not complete:")) for n in ns) else None,"root check result")
    root_tap("Review optional preinstalled apps")
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("No matching optional","Select apps to disable")) for n in ns) else None,"optional package result")
    if any(n.get("text")=="Select apps to disable" for n in qa["layout"]().iter("node")):back()
    root_tap("Manage any installed package")
    text_node("Installed packages")
    back()
    root_tap("System animation speed")
    text_node("0.5")
    back()
    root_tap("Boot animation (Magisk)")
    text_node("Choose Samsung startup and loop QMG files")
    tap(text_node("Built-in Android boot animations"))
    tap(text_node("DedSec Purple"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="install with magisk" for n in ns) else None,"Built-in boot preset confirmation")
    back()
    root_tap("Boot animation (Magisk)")
    tap(text_node("Samsung QMG animation catalog"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="choose theme" for n in ns) else None,"Samsung QMG theme chooser")
    back()
    root_tap("Uninstall system / preinstalled apps")
    text_node("System and preinstalled apps")
    item=qa["wait_nodes"](lambda ns:next((n for n in ns if "\n" in n.get("text","") and n.get("class")=="android.widget.TextView" and n.get("package")=="com.dedsec.fileexplorer"),None),"System package list row")
    tap(item)
    text_node("Uninstall for this user")
    back()
    root_tap("Available Magisk modules")
    tap(text_node("DedSec Systemless Hosts · Built in"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="save zip" for n in ns) and any(n.get("text","").casefold()=="install with magisk" for n in ns) else None,"Built-in module install and export choices")
    back()
    root_tap("Available Magisk modules")
    tap(text_node("bindhosts 2.1.5 · Bundled ZIP"))
    qa["wait_nodes"](lambda ns:True if any(n.get("text","").casefold()=="save zip" for n in ns) else None,"Offline bindhosts export choice")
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
        root_tap(title)
        qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith(("No disabled system apps found","Restore disabled system apps","No installed modules found","Could not complete:")) and n.get("class")=="android.widget.TextView" for n in ns) else None,"Root management result",timeout=100)
        if any(n.get("text")==title and n.get("class")=="android.widget.TextView" for n in qa["layout"]().iter("node")):back()
    for _ in range(5):
        nodes=list(qa["layout"]().iter("node"))
        if any(n.get("text")=="Pack selected Magisk ZIPs" for n in nodes):break
        view=next(n for n in nodes if n.get("scrollable")=="true")
        import re
        left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
        shell(f"input swipe {(left+right)//2} {bottom-10} {(left+right)//2} {top+10} 400")
    root_tap("Pack selected Magisk ZIPs")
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
check("Root settings locked without verified root",root_locked)
check("Phone Specs root state and System UI",specs_identity)
check("Devices Finder connected-LAN discovery screen",devices_finder)
check("External Settings launch, hardware Back and unchanged drawer render log",external)
check("Save DedSec Project per-item UI and Android save destination",archive)
check("Root request result, package list, optional candidates, speed and Samsung animation choices",root_controls)
for key,activity in [
    ("com.dedsec.phonespecs","PhoneSpecsActivity"),
    ("com.dedsec.network","com.dedsec.network.MainActivity"),
    ("com.dedsec.devicesfinder","com.dedsec.devicesfinder.MainActivity"),
    ("com.dedsec.webcreator","com.dedsec.webcreator.MainActivity"),
    ("com.dedsec.connections","com.dedsec.connections.MainActivity"),
    ("com.dedsec.server","com.dedsec.server.MainActivity"),
    ("com.dedsec.digitalfootprint","com.dedsec.digitalfootprint.MainActivity"),
    ("com.dedsec.deadmansswitch","com.dedsec.deadmansswitch.MainActivity"),
    ("com.dedsec.butsystem","com.dedsec.butsystem.MainActivity"),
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
