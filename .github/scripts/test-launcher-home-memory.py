#!/usr/bin/env python3
"""Measure the real HOME process on a disposable Android emulator.
PSS is proportional resident memory, not Java heap size or total phone RAM.
The test fails if any sampled HOME/drawer PSS exceeds 100 decimal MB.
No personal data or permissions are accessed. The fixture is emulator-only.
"""
import json, os, re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path

PKG="com.dedsec.applauncher"
LIMIT_BYTES=100_000_000
RESULT=Path(os.environ.get("RUNNER_TEMP","/tmp"))/"launcher-home-memory.json"
SYSTEM_UI_FAILURE=RESULT.with_name("launcher-system-ui-failure.json")

def catalog_labels():
    # The fresh emulator has no removed or hidden modules. Read the actual
    # source catalog, not a stale release-specific count or the rendered UI.
    catalog = Path(__file__).resolve().parents[2] / (
        "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/"
        "com/dedsec/applauncher/DedSecCatalog.java"
    )
    if not catalog.is_file():
        catalog = Path(os.environ["RUNNER_TEMP"]) / "launcher-validation-catalog.java"
    packages = re.findall(r'^\s*new Item\("[^"\n]+",\s*"([^"]+)"',
                          catalog.read_text(encoding="utf-8"), re.M)
    assert "script.loadingscreen" not in packages
    assert packages, "No built-in packages found in the source catalog"
    assert len(packages) == len(set(packages)), "Duplicate built-in package IDs"
    labels={key:name for name,key in re.findall(r'^\s*new Item\("([^"\n]+)",\s*"([^"]+)"',catalog.read_text(encoding="utf-8"),re.M)}
    assert set(labels)==set(packages) and len(set(labels.values()))==len(packages)
    return labels

def expected_builtin_packages():
    return {"embedded:" + package for package in catalog_labels()}

TOP_LEVEL={"embedded:com.dedsec.fileexplorer","embedded:com.dedsec.butsystem",
           "embedded:bundle.org.mozilla.fennec_fdroid"}

def check_builtin_drawer_count():
    expected = expected_builtin_packages()
    prefs = ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    pins=set(next(n.text for n in prefs if n.get("name")=="pinned").split("|"))
    seen=set(next(n.text for n in prefs if n.get("name")=="builtin_favorites_seen").split("|"))
    assert expected <= pins, f"Missing default favorites: {sorted(expected-pins)}"
    assert expected <= seen, "Built-in favorites catalog history missing"
    print("[PASS] Every fresh built-in belongs to Favorites, including grouped apps",flush=True)
    folders = json.loads(next(n.text for n in prefs if n.get("name") == "folders"))
    members = [pkg for values in folders.values() for pkg in values]
    assert len(members) == len(set(members)), "Duplicate seeded folder membership"
    standalone=TOP_LEVEL
    assert TOP_LEVEL<=expected
    assert set(members)==expected-standalone, (expected-set(members), set(members)-expected)
    assert set(folders["F-Droid Apps"])=={k for k in expected-standalone if k.startswith("embedded:bundle.") and not k.startswith("embedded:bundle.com.termux")}
    assert set(folders["Termux Family"])=={"embedded:bundle.com.termux"+s for s in ("",".api",".styling",".widget",".window")}
    label = f"Pre-Installed Apps · {len(expected)}"
    wait_nodes(lambda nodes: next((n for n in nodes
        if n.get("package") == PKG and n.get("text") == label), None),
        f"Pre-installed app count must include all {len(expected)} catalog entries")
    print(f"[PASS] Drawer count reports {len(expected)} apps across "
          f"{len(folders)} seeded folders and {len(standalone)} standalone favorites", flush=True)

class SystemUiNotResponding(RuntimeError):
    pass

def platform_anr_focus(focus):
    return bool(re.search(r"mCurrentFocus=.*Application Not Responding: com\.android\.systemui(?:[ }]|$)",focus))

def check_system_ui_anr(nodes):
    # Only classify an actual platform System UI ANR, never a launcher ANR
    # or an arbitrary missing control, as eligible for a clean emulator retry.
    if not any(n.get("package")=="android" and n.get("text")=="System UI isn't responding" for n in nodes):return
    focus=shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true")
    if platform_anr_focus(focus):
        print("[PLATFORM ANR]",focus,flush=True)
        raise SystemUiNotResponding(focus)

def test_platform_anr_classifier():
    assert platform_anr_focus("mCurrentFocus=Window{73e9633 u0 Application Not Responding: com.android.systemui}")
    assert not platform_anr_focus("mCurrentFocus=Window{73e9633 u0 Application Not Responding: com.dedsec.applauncher}")
    assert not platform_anr_focus("mCurrentFocus=Window{73e9633 u0 Application Not Responding: com.android.systemui.other}")
    assert not platform_anr_focus("mFocusedApp=Application Not Responding: com.android.systemui")
    print("[PASS] Platform ANR classifier distinguishes System UI from launcher failure",flush=True)

def wait_android_ready():
    deadline=time.monotonic()+120
    consecutive=0
    while time.monotonic()<deadline:
        try:
            boot=shell("getprop sys.boot_completed")
            ui=shell("pidof com.android.systemui || true")
            unlocked=shell("am get-started-user-state 0")
            packages=shell("cmd package path com.android.systemui")
            focus=shell("dumpsys window | grep mCurrentFocus || true")
            if platform_anr_focus(focus):
                raise SystemUiNotResponding(focus)
            if boot=="1" and ui and unlocked=="RUNNING_UNLOCKED" and packages.startswith("package:") and focus and "null" not in focus:
                consecutive+=1
                if consecutive>=3:
                    print("[PASS] Android boot, unlocked user, package manager and System UI ready",flush=True)
                    return
            else:consecutive=0
        except RuntimeError as error:
            if isinstance(error,SystemUiNotResponding):raise
            consecutive=0
        time.sleep(3)
    raise AssertionError("Android platform failed readiness checks")

def adb(*args, data=None, timeout=90):
    p=subprocess.run(["adb",*args],input=data,text=True,capture_output=True,timeout=timeout)
    if p.returncode:raise RuntimeError(f"ADB {args}: {p.stderr or p.stdout}")
    return p.stdout.strip()

def shell(command, data=None):
    return adb("shell",command,data=data)

def fixture(extra=''):
    assert shell("getprop ro.kernel.qemu")=="1","Use only a disposable emulator for seeded preferences"
    if 'removed_module_' in extra:
        # Keep a system activity in front while the default HOME is stopped.
        # Otherwise ActivityManager can recreate it with the previous settings.
        shell("am start -W -a android.settings.SETTINGS")
    expected={}
    shell("am force-stop "+PKG)
    shell(f"run-as {PKG} mkdir -p shared_prefs cache")
    shell(f"run-as {PKG} touch cache/1-dedsec_website_snapshot.zip cache/1-dedsec_survival_snapshot.zip cache/tile-v1-icon-com.dedsec.absentfixture cache/keep-fixture.txt")
    for name, xml in {
        "ui":'<map><string name="language">en</string><boolean name="permission_review_v2_complete" value="true"/></map>',
        "launcher":'<map><boolean name="root_review_v386" value="true"/><boolean name="performance_mode" value="true"/><boolean name="home_refresh_v334" value="true"/><boolean name="drawer" value="true"/><boolean name="show_dock" value="true"/><string name="dock_apps">embedded:com.dedsec.phonespecs</string><boolean name="show_drawer_button" value="true"/><boolean name="dashboard_butterfly" value="true"/>'+extra+'</map>',
    }.items():
        # A force-stop in the middle of SharedPreferences.apply can leave
        # an .xml.bak which Android will restore in preference to our fixture.
        # Replace only the two test files on the disposable emulator.
        expected[name]=ET.fromstring(xml)
        shell(f"run-as {PKG} sh -c 'cd shared_prefs && cat > {name}.seed && mv {name}.seed {name}.xml && rm -f {name}.xml.bak'",data='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>'+xml)
    # Verify the seeded files before the first Activity creates its own
    # SharedPreferences cache. The emulator can still be settling after boot.
    for name in ("ui","launcher"):
        saved=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/{name}.xml"))
        assert saved.tag=="map","Invalid fixture preferences: "+name
        actual={n.get("name"):(n.tag,n.get("value"),n.text) for n in saved}
        for n in expected[name]:
            assert actual.get(n.get("name"))==(n.tag,n.get("value"),n.text),(name,n.get("name"))
    shell("input keyevent KEYCODE_WAKEUP")
    shell("wm dismiss-keyguard")
    assign_emulator_home()
    print("[HOME launch]",shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {PKG}/.HomeActivity"),flush=True)
    wait_nodes(home_ready,"HOME startup did not reach butterfly and drawer",timeout=90)
    verify_emulator_default()

def layout():
    # A failed UIAutomator dump can return success while leaving an old XML
    # file behind. Never inspect the previous window's hierarchy.
    path="/sdcard/dedsec-memory-window.xml"
    for attempt in range(3):
        shell("rm -f "+path)
        try:
            shell("uiautomator dump "+path)
            tree=ET.fromstring(shell("cat "+path))
            check_system_ui_anr(list(tree.iter("node")))
            return tree
        except (RuntimeError, ET.ParseError) as error:
            if isinstance(error,SystemUiNotResponding):raise
            print("[UI dump retry]",attempt+1,str(error),flush=True)
            time.sleep(.5)
    raise AssertionError("Could not capture fresh UI hierarchy")

def tap_description(description):
    for node in layout().iter("node"):
        if node.get("content-desc")==description:
            x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds","")))
            shell(f"input tap {(x1+x2)//2} {(y1+y2)//2}")
            return
    raise AssertionError("Missing launcher control: "+description)

def center_of(label, attribute="content-desc", timeout=25):
    def match(nodes):
        for n in nodes:
            if n.get("package")!=PKG or n.get(attribute)!=label:continue
            coords=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
            if len(coords)==4:
                x1,y1,x2,y2=coords
                if x2>x1 and y2>y1:return (x1+x2)//2,(y1+y2)//2
        return None
    return wait_nodes(match,"Missing visible control: "+label,timeout=timeout)

def tap_text(label):
    x,y=center_of(label,"text")
    shell(f"input tap {x} {y}")
    time.sleep(.5)

def hold_app(label):
    x,y=center_of(label)
    shell(f"input swipe {x} {y} {x} {y} 850")
    time.sleep(.8)
    wait_nodes(lambda nodes: nodes if {"Move","All Options"}<={n.get("text") for n in nodes if n.get("package")==PKG} else None,"Long press must offer Move and All Options")

def workspace_slots():
    xml=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    for node in xml:
        if node.get("name")=="workspace_slots":return json.loads(node.text or "{}")
    return {}

def check_dashboard_resize():
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    x,y=center_of("Resize system information")
    shell(f"input tap {x} {y}")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and (n.get("text") or "").startswith("Width (%):")),None),"Dashboard width resize control missing")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and (n.get("text") or "").startswith("Information height:")),None),"Dashboard height resize control missing")
    shell("input keyevent KEYCODE_BACK")
    wait_home()
    print("[PASS] Dashboard resize controls accessible directly on HOME",flush=True)

def check_placement():
    # Repository folder grouping is seeded on fresh HOME. Test a real folder's persistent position.
    folder_xml=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    folders=json.loads(next(n.text for n in folder_xml if n.get("name")=="folders"))
    assert "embedded:script.petfriends" in folders["Games"]
    assert "embedded:script.fileconverter" in folders["Developer Base"]
    assert "embedded:com.dedsec.network" in folders["Network Tools"]
    assert "embedded:script.password" in folders["Other Tools"]
    x,y=center_of("Developer Base")
    shell(f"input tap {x} {y}")
    center_of("Folder app grid")
    # Real clickable app icon cells, rather than an AlertDialog text list.
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("clickable")=="true" and n.get("content-desc") not in ("","Folder app grid")),None),"Folder icon cells missing")
    x,y=center_of("Close folder")
    shell(f"input tap {x} {y}")
    time.sleep(.5)
    hold_app("Developer Base")
    tap_text("All Options")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("text")=="Edit Group Members"),None),"Full context menu lost")
    shell("input keyevent KEYCODE_BACK")
    time.sleep(.5)
    hold_app("Developer Base")
    tap_text("Move")
    before=workspace_slots()
    assert "folder:Developer Base" in before
    tap_text("Page ›")
    time.sleep(.5)
    # The following page can contain other favorites; navigate to a blank
    # page when necessary, then tap a visible empty cell.
    try:x,y=center_of("Empty home grid slot",timeout=8)
    except AssertionError:
        tap_text("Page ›");time.sleep(.5);x,y=center_of("Empty home grid slot")
    shell(f"input tap {x} {y}")
    time.sleep(1)
    key="folder:Developer Base"
    deadline=time.monotonic()+15
    after=workspace_slots()
    while after.get(key)==before[key] and time.monotonic()<deadline:
        time.sleep(.5)
        after=workspace_slots()
    assert key in after and after[key]!=before[key],"Move did not persist the new slot"
    assert set(after)==set(before),"Move lost another icon"
    assert len(set(after.values()))==len(after),"Overlapping workspace icons"
    print("[PASS] Long press options, explicit placement on another page, persisted positions",flush=True)

def matched_node(value):
    # Keep valid leaf Elements and integer zero. A boolean False is a failed predicate.
    return value is not None and value is not False

def wait_nodes(predicate, message, timeout=25):
    deadline=time.monotonic()+timeout
    last=[]
    while time.monotonic()<deadline:
        try:
            last=list(layout().iter("node"))
        except AssertionError as error:
            print("[Transient hierarchy unavailable]",str(error),flush=True)
            continue
        found=predicate(last)
        if matched_node(found):return found
        time.sleep(.5)
    print("[UI timeout]",message,[(n.get("package"),n.get("class"),n.get("text"),n.get("content-desc")) for n in last],flush=True)
    print(shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true"),flush=True)
    print(shell("logcat -d -t 1000 -s ActivityTaskManager:I AndroidRuntime:E || true"),flush=True)
    raise AssertionError(message)

def visible_center(node):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds","")))
    assert x2>x1 and y2>y1,"Control has no visible bounds"
    return (x1+x2)//2,(y1+y2)//2

def home_ready(nodes):
    own=[n for n in nodes if n.get("package")==PKG]
    if not any(n.get("content-desc")=="DedSec butterfly" for n in own):return None
    return next((n for n in own if n.get("content-desc")=="Open app drawer" and n.get("enabled")=="true"),None)

def wait_home():
    return wait_nodes(home_ready,"HOME butterfly or drawer button unavailable",timeout=45)

def drawer_search(nodes):
    if not any(n.get("text")=="All Apps" and n.get("package")==PKG for n in nodes):return None
    return next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.EditText"),None)

def open_drawer():
    # Only tap again when a fresh hierarchy confirms HOME is still visible;
    # never tap blindly through a drawer that is in the process of opening.
    for attempt in range(3):
        node=wait_home()
        x,y=visible_center(node)
        shell(f"input tap {x} {y}")
        try:
            return wait_nodes(drawer_search,"Drawer did not acquire focus",timeout=20)
        except AssertionError:
            nodes=list(layout().iter("node"))
            found=drawer_search(nodes)
            if found is not None:return found
            if not any(n.get("package")==PKG and n.get("content-desc")=="Open app drawer" for n in nodes):raise
            print("[Drawer tap retry]",attempt+1,"coordinates",x,y,flush=True)
            print(shell("logcat -d -s DedSecDrawer:I DedSecLifecycle:I WindowManager:W InputDispatcher:W || true")[-18000:],flush=True)
            print(shell("dumpsys input")[-24000:],flush=True)
    raise AssertionError("App drawer not displayed after three confirmed HOME taps")

def open_built_in(name):
    search=open_drawer()
    if search.get("text")!=name:
        clear=wait_nodes(lambda ns:next((n for n in ns if n.get("content-desc")=="Clear search"),None),"Clear search")
        x,y=visible_center(clear);shell(f"input tap {x} {y}")
        x,y=visible_center(search);shell(f"input tap {x} {y}")
        shell("input text "+name.replace(" ","%s"))
    # Use the explicit unique-result launch action, not a possibly obscured tile.
    result=wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.Button" and n.get("content-desc")==name),None),"Search did not yield unique result: "+name)
    expected={"Phone Specs":"PhoneSpecsActivity","App Monitor":"AppMonitorActivity","Pet Friends":"OriginalScriptActivity","Offline Survival Project":"OfflineContentActivity","Smart Notes":"SmartNotesActivity",
              "Ghost-Mode":"GhostModeActivity","Android Savior":"com.dedsec.androidsavior.SaviorActivity",
              "File Explorer":"com.dedsec.fileexplorer.ExplorerActivity",
              "DedSec Scripts Reader":"com.dedsec.scriptsreader.ReaderActivity"}[name]
    def foreground():
        # Android versions differ in how ActivityTaskManager labels the
        # resumed activity. WindowManager also provides the focused window.
        activities=shell("dumpsys activity activities | grep -iE 'topResumedActivity|mResumedActivity|ResumedActivity:' || true")
        windows=shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true")
        target = re.escape(expected) if "." in expected else r"(?:" + re.escape(PKG) + r")?\." + re.escape(expected)
        component = re.compile(re.escape(PKG) + "/" + target + r"(?![\w.$])")
        return bool(component.search(activities) or any(component.search(line) for line in windows.splitlines() if "mCurrentFocus" in line))
    def wait_foreground(seconds):
        deadline=time.monotonic()+seconds
        while time.monotonic()<deadline:
            if foreground():return True
            time.sleep(.5)
        return False
    # Exercise the real unique-result button. If the keyboard swallowed the
    # tap, retry using the drawer's actual Done/Enter listener, not an
    # explicit Activity start (which would bypass the launcher).
    x,y=visible_center(result)
    shell(f"input tap {x} {y}")
    if wait_foreground(8):return
    nodes=list(layout().iter("node"))
    still_open=any(n.get("package")==PKG and n.get("class")=="android.widget.Button" and n.get("content-desc")==name for n in nodes)
    search=next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.EditText"),None)
    if still_open and search is not None:
        x,y=visible_center(search)
        shell(f"input tap {x} {y}")
        shell("input keyevent KEYCODE_ENTER")
    if wait_foreground(30):return
    print("[MODULE launch diagnostics]",name,flush=True)
    print(shell("dumpsys activity activities | grep -iE 'resumed|"+expected+"|HomeActivity' || true"),flush=True)
    print(shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true"),flush=True)
    print(shell("logcat -d -t 1500 -s DedSecDrawer:I ActivityTaskManager:I AndroidRuntime:E || true"),flush=True)
    raise AssertionError("Selected module did not resume: "+name)

def stop_confirmation(nodes):
    # Android's native AlertDialog may capitalize its positive button.
    # Require the correct dialog title and message, then its enabled
    # positive control (never the Stop button in the underlying list).
    if not any(n.get("package")==PKG and n.get("text")=="Phone Specs" for n in nodes):return None
    if not any(n.get("package")==PKG and (n.get("text") or "").startswith("Close this module and its supported background service?") for n in nodes):return None
    return next((n for n in nodes if n.get("package")==PKG and n.get("resource-id")=="android:id/button1" and n.get("class")=="android.widget.Button" and (n.get("text") or "").strip().casefold()=="stop" and n.get("enabled")=="true"),None)

def test_stop_confirmation_selector():
    title=ET.Element("node",{"package":PKG,"text":"Phone Specs"})
    message=ET.Element("node",{"package":PKG,"text":"Close this module and its supported background service? Unsaved work can be lost."})
    button=ET.Element("node",{"package":PKG,"resource-id":"android:id/button1","class":"android.widget.Button","enabled":"true"})
    for label in ("STOP","Stop","stop"):
        button.set("text",label)
        assert stop_confirmation([title,message,button]) is button
    assert stop_confirmation([title,button]) is None
    button.set("resource-id","android:id/button2")
    assert stop_confirmation([title,message,button]) is None
    button.set("resource-id","android:id/button1")
    button.set("enabled","false")
    assert stop_confirmation([title,message,button]) is None
    print("[PASS] Stop confirmation selector handles Android capitalization and rejects wrong controls",flush=True)

def check_drawer_search_updates():
    shell("input keyevent KEYCODE_HOME")
    search=open_drawer()
    tap_description("Clear search")
    x,y=visible_center(search)
    shell(f"input tap {x} {y}")
    shell("input text Specs%sPhone")
    def quick_open(nodes):
        return next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.Button" and n.get("content-desc")=="Phone Specs"),None)
    wait_nodes(quick_open,"Reordered app search did not find Phone Specs")
    # Submit the edit in the same shell call to exercise the debounce window.
    shell("input text zzqq && input keyevent KEYCODE_ENTER")
    def updated(nodes):
        box=drawer_search(nodes)
        if box is None or box.get("text")!="Specs Phonezzqq" or quick_open(nodes) is not None:return None
        return box
    wait_nodes(updated,"Stale quick-open after editing and submitting a unique match")
    tap_description("Clear search")
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    print("[PASS] Reordered drawer search and stale quick-open prevention",flush=True)

def check_monitor():
    # The default HOME role was established before fixture launch, so there
    # is no asynchronous role/wallpaper transition between placement and search.
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    # Back should resume the originating drawer without rebuilding HOME.
    before_pid=shell("pidof "+PKG)
    open_built_in("Phone Specs")
    def draw_counts():
        logs=shell("logcat -d -s DedSecLayout:I DedSecDrawer:I")
        return tuple(logs.count(label) for label in ("Created drawer views","Disposed drawer views","Home layout render","Drawer data render","Catalog changed:"))
    baseline=draw_counts()
    shell("input keyevent KEYCODE_BACK")
    search=wait_nodes(drawer_search,"Back from Phone Specs lost the originating drawer")
    assert search.get("text")=="Phone Specs","Back lost drawer search"
    assert draw_counts()==baseline,"Back caused HOME/drawer reconstruction"
    shell("input keyevent KEYCODE_BACK")
    wait_home()
    open_built_in("Phone Specs")
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    recent=shell("dumpsys activity recents")
    assert re.search(r"dedsec-module:[^\s]*PhoneSpecsActivity",recent) or re.search(r"com\\.dedsec\\.applauncher/\\.PhoneSpecsActivity",recent),"Phone Specs task missing from Android Recents after HOME"
    print("[PASS] Phone Specs remains an Android recent task after HOME",flush=True)
    # Isolate real module-to-HOME input before invoking the platform overview.
    search=open_drawer()
    assert search.get("text")=="Phone Specs","HOME lost drawer query"
    assert shell("pidof "+PKG)==before_pid,"HOME restarted during built-in navigation"
    assert draw_counts()==baseline,"Repeated launch rebuilt HOME or drawer"
    print("[PASS] Two Phone Specs launches, Back and HOME retained drawer query, views and HOME process",flush=True)
    shell("input keyevent KEYCODE_BACK")
    wait_home()
    print("[PASS] Drawer opens after ordinary module-to-HOME return",flush=True)
    # Collect actual overview screen evidence separately from wallpaper setter IDs.
    # OEM System UI controls its own backdrop; do not infer its pixels from setter success.
    shell("input keyevent KEYCODE_APP_SWITCH")
    time.sleep(3)
    overview_focus=shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true")
    print("[Recents window evidence]",overview_focus,flush=True)
    # PNG magic is binary, not the literal characters backslash-x89.
    image=subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True,check=True,timeout=30).stdout
    assert image.startswith(bytes.fromhex("89504e470d0a1a0a")), "Overview screenshot unavailable: "+image[:16].hex()
    RESULT.with_name("launcher-recents-wallpaper.png").write_bytes(image)
    if PKG+"/" in overview_focus:
        print("[LIMITATION] Emulator overview focus remains HOME; screenshot is not proof of OEM Recents appearance",flush=True)
    else:
        print("[EVIDENCE] Overview screenshot captured; physical OEM Recents appearance still unverified",flush=True)
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    # The overview animation may retain its input consumer after the HOME
    # hierarchy becomes visible. Require stable HOME focus before real taps.
    stable=0
    deadline=time.monotonic()+15
    while time.monotonic()<deadline:
        focus=shell("dumpsys window | grep mCurrentFocus || true")
        if re.search(r"mCurrentFocus=.*"+re.escape(PKG)+r"/(?:\.|"+re.escape(PKG)+r"\.)?HomeActivity",focus):
            stable+=1
            if stable>=3:break
        else:stable=0
        time.sleep(1)
    else:raise AssertionError("HOME window focus did not stabilize after overview")
    open_built_in("App Monitor")
    print("[PASS] Drawer opens and launches a module after Recents and HOME",flush=True)
    def phone_row(nodes):
        # Find the smallest subtree for the Phone Specs row so another
        # module's state or Stop control cannot satisfy this assertion.
        for node in reversed(nodes):
            children=list(node.iter("node"))
            labels={child.get("text") for child in children}
            if {"Phone Specs","Background session","Stop"}<=labels:
                buttons=[child for child in children if child.get("text")=="Stop" and child.get("enabled")=="true"]
                if len(buttons)==1:return buttons[0]
        return None
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("text")=="Usage access / refresh"),None),"Installed apps usage view unavailable")
    stop=wait_nodes(phone_row,"Monitor did not list retained Phone Specs background session with enabled Stop")
    home_pid=shell("pidof "+PKG)
    x,y=visible_center(stop)
    shell(f"input tap {x} {y}")
    confirmation=wait_nodes(stop_confirmation,"Stop confirmation unavailable")
    x,y=visible_center(confirmation)
    shell(f"input tap {x} {y}")
    wait_nodes(lambda nodes: nodes if phone_row(nodes) is None and any(n.get("text")=="App Monitor" for n in nodes) else None,"Stopped module remains active",timeout=40)
    wait_nodes(lambda nodes: next((n for n in nodes if re.search(r"\b[1-9]\d* installed apps",n.get("text") or "")),None),"Installed package inventory missing")
    # Independently confirm the session registry no longer contains this
    # module; an empty or filtered monitor list alone is not proof of stop.
    deadline=time.monotonic()+20
    while time.monotonic()<deadline:
        state=shell(f"run-as {PKG} sh -c 'if test -f no_backup/module-sessions/{home_pid}.json; then cat no_backup/module-sessions/{home_pid}.json; else echo {{}}; fi'")
        try:
            if "com.dedsec.phonespecs" not in json.loads(state):break
        except json.JSONDecodeError:
            pass
        time.sleep(.5)
    else:raise AssertionError("Phone Specs session remains registered after Stop")
    assert shell("pidof "+PKG)==home_pid,"HOME process changed during scoped stop"
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    assert shell("pidof "+PKG)==home_pid,"HOME process restarted after returning from monitor"
    print("[PASS] App Monitor lists retained built-in session and stops it without stopping HOME",flush=True)

def terminal_probe():
    """Install a disposable, self-targeted instrumentation outside the launcher.
    Active games can redraw faster than uiautomator dump's idle requirement.
    Read only the three visible toolbar nodes, without waiting for global idle.
    """
    import tempfile, zipfile
    assert shell("getprop ro.kernel.qemu")=="1"
    package="com.dedsec.toolbarqa"
    source=r'''package com.dedsec.toolbarqa;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
public final class Probe extends Instrumentation {
    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){
        UiAutomation ui=getUiAutomation();
        long deadline=SystemClock.elapsedRealtime()+25000;
        while(SystemClock.elapsedRealtime()<deadline){
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null){
                ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();
                q.add(root);
                String minus=null, plus=null, size=null;
                while(!q.isEmpty()){
                    AccessibilityNodeInfo n=q.removeFirst();
                    if(n.isVisibleToUser()&&"com.dedsec.applauncher".contentEquals(String.valueOf(n.getPackageName()))){
                        Rect r=new Rect();n.getBoundsInScreen(r);
                        String d=String.valueOf(n.getContentDescription()), t=String.valueOf(n.getText());
                        if(!r.isEmpty()&&n.isEnabled()&&n.isClickable()){
                            if("Decrease Terminal Size".equals(d))minus=r.centerX()+","+r.centerY();
                            if("Increase Terminal Size".equals(d))plus=r.centerX()+","+r.centerY();
                        }
                        if(t.matches("[0-9]+ sp"))size=t;
                    }
                    for(int i=0;i<n.getChildCount();i++){
                        AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.addLast(c);
                    }
                }
                if(minus!=null&&plus!=null&&size!=null){
                    Bundle out=new Bundle();out.putString("toolbar",minus+","+plus+","+size);
                    finish(-1,out);return;
                }
            }
            SystemClock.sleep(300);
        }
        finish(0,new Bundle());
    }
}'''
    with tempfile.TemporaryDirectory() as tmp:
        base=Path(tmp)
        sdk=Path(os.environ["ANDROID_HOME"])
        tools=sdk/"build-tools/36.0.0"
        jar=sdk/"platforms/android-36/android.jar"
        def run(*cmd):
            subprocess.run(cmd,cwd=base,check=True,timeout=60)
        (base/"Probe.java").write_text(source)
        (base/"AndroidManifest.xml").write_text(
            '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="'+package+'">'
            '<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33"/>'
            '<application/><instrumentation android:name=".Probe" android:targetPackage="'+package+'"/></manifest>')
        run("javac","--release","8","-cp",jar,"Probe.java")
        run(tools/"d8","--min-api","26","--lib",jar,"--output",base,"Probe.class")
        run(tools/"aapt2","link","-I",jar,"--manifest","AndroidManifest.xml","-o","raw.apk")
        with zipfile.ZipFile(base/"raw.apk","a") as z:z.write(base/"classes.dex","classes.dex")
        run(tools/"zipalign","-f","4","raw.apk","probe.apk")
        run("keytool","-genkeypair","-alias","probe","-keyalg","RSA","-keystore","qa.p12",
            "-storepass","temporary","-keypass","temporary","-dname","CN=Disposable emulator QA","-validity","1")
        run(tools/"apksigner","sign","--ks","qa.p12","--ks-pass","pass:temporary","probe.apk")
        adb("install",str(base/"probe.apk"))
    return package

def probe_toolbar(package):
    result=shell("am instrument -w -r "+package+"/.Probe")
    match=re.search(r"toolbar=(\d+),(\d+),(\d+),(\d+),(\d+) sp",result)
    assert match, "Live Pet Friends toolbar unavailable: "+result[-1000:]
    x,y,u,v,size=map(int,match.groups())
    assert min(x,y,u,v,size)>0 and (x,y)!=(u,v)
    return (x,y),(u,v)

def check_terminal_resize():
    package=terminal_probe()
    try:
        open_built_in("Pet Friends")
        resize_and_check(*probe_toolbar(package))
    finally:
        adb("uninstall",package)

def resize_and_check(minus,plus):
    previous=None
    for (x,y),delta in ((minus,-1),(plus,1),(plus,1)):
        expected=None if previous is None else min(30,previous+delta)
        shell(f"input tap {x} {y}")
        deadline=time.monotonic()+15
        while time.monotonic()<deadline:
            try:
                xml=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/terminal_display.xml"))
                current=next((float(n.get("value","0")) for n in xml if n.get("name")=="petfriends_size"),None)
                manual=any(n.get("name")=="petfriends_fit" and n.get("value")=="false" for n in xml)
                if manual and current is not None and (expected is None or abs(current-expected)<.01):
                    previous=current;break
            except (RuntimeError,ET.ParseError):pass
            time.sleep(.4)
        else:raise AssertionError("Real terminal toolbar tap did not persist size "+str(expected))
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    print("[PASS] Pet Friends terminal resizing controls and each persisted size",flush=True)

def check_smart_notes():
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    open_built_in("Smart Notes")
    notes_nodes=list(layout().iter("node"))
    assert not any(n.get("class")=="android.widget.Button" and n.get("text") in ("EL","EN") for n in notes_nodes)
    tap_text("+ New note")
    def fields(nodes):
        editors=[n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.EditText"]
        return editors if len(editors)==2 else None
    editors=wait_nodes(fields,"Smart Notes native editor must expose title and multiline content")
    x,y=visible_center(editors[0])
    shell(f"input tap {x} {y}")
    shell("input text CI_Note")
    editors=wait_nodes(fields,"Smart Notes title editor disappeared")
    x,y=visible_center(editors[1])
    shell(f"input tap {x} {y}")
    shell("input text Mobile_test")
    folder="files/original_scripts/smartnotes/en"
    time.sleep(2)
    draft_names=shell(f"run-as {PKG} ls -a {folder}").splitlines()
    drafts=[n.strip() for n in draft_names if re.fullmatch(r"[.]draft-[0-9a-f-]{36}[.]json",n.strip())]
    assert any(json.loads(shell(f"run-as {PKG} cat {folder}/{n}")).get("body")=="Mobile_test" for n in drafts),"Missing autosaved draft"
    tap_text("Save")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("text")=="CI_Note"),None),"Saved Smart Notes card not visible")
    data=json.loads(shell(f"run-as {PKG} cat files/original_scripts/smartnotes/en/.smart_notes.json"))
    assert not set(drafts).intersection(shell(f"run-as {PKG} ls -a {folder}").splitlines()),"Saved draft not retired"
    print("[PASS] Smart Notes draft autosave and retirement",flush=True)
    assert data.get("CI_Note")=="Mobile_test", "Native note not persisted in legacy storage format"
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    open_built_in("Smart Notes")
    tap_text("CI_Note")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("text")=="Mobile_test"),None),"Reopened note content differs")
    # Editor-local history must work before saving and be distinct from the
    # list-level persistent undo for a saved/deleted note.
    def has_edit(value):
        return lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.EditText" and n.get("text")==value),None)
    def editor_action(name,enabled):
        return lambda nodes: next((n for n in nodes if n.get("package")==PKG and n.get("content-desc")==name and n.get("enabled")==enabled),None)
    wait_nodes(editor_action("Undo edit","false"),"Fresh editor undo must be disabled")
    wait_nodes(editor_action("Redo edit","false"),"Fresh editor redo must be disabled")
    body=wait_nodes(has_edit("Mobile_test"),"Missing note content")
    x,y=visible_center(body);shell(f"input tap {x} {y}")
    shell("input keyevent KEYCODE_MOVE_END")
    shell("input text X")
    wait_nodes(has_edit("Mobile_testX"),"New editor text not entered")
    tap_description("Undo edit")
    wait_nodes(has_edit("Mobile_test"),"Editor undo did not reverse insertion")
    tap_description("Redo edit")
    wait_nodes(has_edit("Mobile_testX"),"Editor redo did not restore insertion")
    tap_description("Undo edit")
    wait_nodes(has_edit("Mobile_test"),"Second editor undo did not reverse insertion")
    shell("input keyevent KEYCODE_MOVE_END")
    shell("input keyevent KEYCODE_DEL")
    wait_nodes(has_edit("Mobile_tes"),"Editor deletion not applied")
    wait_nodes(editor_action("Redo edit","false"),"New edit must invalidate redo")
    tap_description("Undo edit")
    wait_nodes(has_edit("Mobile_test"),"Editor undo did not restore deleted character")
    for expected in ("[ ] Mobile_test","[x] Mobile_test","Mobile_test"):
        tap_description("Toggle checklist item")
        wait_nodes(has_edit(expected),"Checklist toggle failed: "+expected)
    # Leave existing note text unchanged; editor undo has not changed disk.
    assert json.loads(shell(f"run-as {PKG} cat files/original_scripts/smartnotes/en/.smart_notes.json"))["CI_Note"]=="Mobile_test"
    print("[PASS] Smart Notes in-editor undo/redo, insertion, deletion and redo invalidation",flush=True)
    tap_text("Delete")
    wait_nodes(lambda nodes: any(n.get("text")=="Delete this note?" for n in nodes),"Delete note confirmation")
    confirmation=wait_nodes(lambda nodes: next((n for n in nodes if n.get("package")==PKG
        and n.get("resource-id")=="android:id/button1" and n.get("class")=="android.widget.Button"
        and (n.get("text") or "").casefold()=="delete" and n.get("enabled")=="true"),None),"Confirm note deletion")
    x,y=visible_center(confirmation)
    shell(f"input tap {x} {y}")
    wait_nodes(lambda nodes: next((n for n in nodes if n.get("text")=="Undo" and n.get("enabled")=="true"),None),"Undo enabled after delete")
    assert "CI_Note" not in json.loads(shell(f"run-as {PKG} cat files/original_scripts/smartnotes/en/.smart_notes.json"))
    tap_description("Back")
    returned=wait_nodes(drawer_search,"Smart Notes Back failed to restore the drawer")
    assert returned.get("text")=="Smart Notes","Smart Notes Back lost the active search"
    shell("input keyevent KEYCODE_BACK")
    wait_home()
    print("[PASS] Smart Notes Back restored search, second Back reached HOME",flush=True)
    open_built_in("Smart Notes")
    wait_nodes(lambda nodes: any(n.get("text")=="Undo" and n.get("enabled")=="true" for n in nodes),"Undo survives closing and reopening Notes")
    tap_text("Undo")
    wait_nodes(lambda nodes: any(n.get("text")=="CI_Note" for n in nodes),"Undo restored note")
    assert json.loads(shell(f"run-as {PKG} cat files/original_scripts/smartnotes/en/.smart_notes.json"))["CI_Note"]=="Mobile_test"
    x,y=center_of("CI_Note","text")
    shell(f"input swipe {x} {y} {x} {y} 850")
    tap_text("Pin to top")
    apply_button=wait_nodes(lambda nodes: next((n for n in nodes if n.get("resource-id")=="android:id/button1"),None),"Apply pin")
    x,y=visible_center(apply_button)
    shell(f"input tap {x} {y}")
    wait_nodes(lambda nodes:any("★" in (n.get("text") or "") for n in nodes),"Pinned note badge")
    tap_text("CI_Note")
    tap_text("Delete")
    confirm=wait_nodes(lambda nodes: next((n for n in nodes if n.get("resource-id")=="android:id/button1"),None),"Confirm move to trash")
    x,y=visible_center(confirm)
    shell(f"input tap {x} {y}")
    tap_text("Trash")
    tap_text("CI_Note")
    restore=wait_nodes(lambda nodes: next((n for n in nodes if n.get("resource-id")=="android:id/button1" and (n.get("text") or "").casefold()=="restore"),None),"Restore note")
    x,y=visible_center(restore)
    shell(f"input tap {x} {y}")
    wait_nodes(lambda nodes:any("★" in (n.get("text") or "") for n in nodes),"Restored pin")
    restored=json.loads(shell(f"run-as {PKG} cat files/original_scripts/smartnotes/en/.smart_notes.json"))
    assert restored["CI_Note"]=="Mobile_test"
    print("[PASS] Smart Notes checklist, pin and trash restore",flush=True)
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    print("[PASS] Smart Notes native editing, persisted delete and undo, launcher-only language",flush=True)

def check_survival_navigation():
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    open_built_in("Offline Survival Project")
    deadline=time.monotonic()+150
    while time.monotonic()<deadline:
        logs=shell("logcat -d -s DedSecOffline:I")
        if "SURVIVAL_NAVIGATION_READY actual search navigation click passed" in logs:break
        if "SURVIVAL_NAVIGATION_FAILED" in logs or "OFFLINE_PREPARATION_FAILED" in logs:
            raise AssertionError("Offline Survival failed to initialize: "+logs[-3000:])
        time.sleep(2)
    else:
        print(shell("logcat -d -b crash -t 350 || true"),flush=True)
        print(shell("logcat -d -b events -t 2500 | grep -E 'am_(crash|anr|kill|proc_died|finish_activity).*com.dedsec.applauncher' || true"),flush=True)
        print(shell("logcat -d -t 2000 -s DedSecOffline:V AndroidRuntime:E python:V chromium:W || true"),flush=True)
        print(shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true"),flush=True)
        raise AssertionError("Offline Survival navigation did not become ready")
    assert not any(n.endswith("-dedsec_survival_snapshot.zip") for n in shell(f"run-as {PKG} ls cache").splitlines()),"Unnecessary Survival ZIP copy"
    print("[PASS] Offline Survival streamed without a cached ZIP",flush=True)
    # Actual screen tap: verify the Search page becomes active using its input.
    x,y=center_of("Search everything","text",timeout=60)
    shell(f"input tap {x} {y}")
    # Android WebView exposes an empty text and content-desc for the input
    # even when its HTML placeholder is populated. Require the Search screen
    # and its unique visible editor together, rather than assuming a label.
    def search_field(nodes):
        own=[n for n in nodes if n.get("package")==PKG]
        if not any(n.get("text")=="Search results" for n in own):return None
        if not any(n.get("class")=="android.widget.Button" and n.get("text")=="Search" for n in own):return None
        fields=[n for n in own if n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"]
        return fields[0] if len(fields)==1 else None
    field=wait_nodes(search_field,"Survival screen tap did not open Search",timeout=40)
    x,y=visible_center(field)
    shell(f"input tap {x} {y}")

    def focused_search_field(nodes):
        field=search_field(nodes)
        return field if field is not None and field.get("focused")=="true" else None

    wait_nodes(focused_search_field,"Survival search editor did not gain focus",timeout=20)
    # Wait for WebView to commit each character before sending the next one.
    # A burst of adb events during IME startup entered 'aterw' on Android 13.
    query="water"
    for index, character in enumerate(query, 1):
        shell("input text "+character)
        expected=query[:index]
        def entered(nodes):
            field=focused_search_field(nodes)
            return field if field is not None and field.get("text")==expected else None
        wait_nodes(entered,f"Survival search editor did not enter {expected!r}",timeout=15)
    # Submit using the actual visible Search button; confirm the real database
    # produced a nonzero result count rather than only checking screen presence.
    def search_button(nodes):
        return next((n for n in nodes if n.get("package")==PKG and n.get("class")=="android.widget.Button" and n.get("text")=="Search" and n.get("enabled")=="true"),None)
    btn=wait_nodes(search_button,"Survival Search button unavailable",timeout=25)
    x,y=visible_center(btn)
    shell(f"input tap {x} {y}")
    def result_count(nodes):
        for n in nodes:
            if n.get("package")!=PKG:continue
            if re.fullmatch(r"[1-9][0-9,. ]* results",(n.get("text") or "").strip()):return n
        return None
    try:
        count=wait_nodes(result_count,"Survival search did not return records",timeout=15)
    except AssertionError:
        # If the IME consumed the first tap, submit using the original HTML
        # Enter handler. Do not bypass the real WebView or server.
        shell("input keyevent KEYCODE_ENTER")
        count=wait_nodes(result_count,"Survival query returned no database results",timeout=60)
    print("[PASS] Offline Survival actual Android WebView screen tap and database search:",count.get("text"),flush=True)
    # Browser tests independently verify result/category clicks and modal content.
    shell("input keyevent KEYCODE_HOME")
    wait_home()

def dock_move_control(nodes):
    own = [n for n in nodes if n.get("package") == PKG]
    # Distinguish the actual dock menu from a regular HOME icon menu.
    if not any(n.get("text") == "Remove from Dock" for n in own):
        return None
    return next((n for n in own if n.get("text") == "Move in Dock"
                 and n.get("enabled") == "true"), None)

def terminal_title(nodes):
    return next((n for n in nodes if n.get("package")==PKG and n.get("text")=="DEDSEC OS / LOCAL TERMINAL"),None)

def test_dock_move_selector():
    move = ET.Element("node", package=PKG, text="Move in Dock", enabled="true")
    remove = ET.Element("node", package=PKG, text="Remove from Dock", enabled="true")
    assert dock_move_control([move, remove]) is move
    assert dock_move_control([move]) is None
    move.set("enabled", "false")
    assert dock_move_control([move, remove]) is None
    print("[PASS] Dock movement selector requires the actual enabled dock menu action", flush=True)

def check_dock_move():
    shell("input keyevent KEYCODE_HOME")
    wait_home()
    x,y=center_of("Phone Specs")
    shell(f"input swipe {x} {y} {x} {y} 850")
    move=wait_nodes(dock_move_control,"Dock-specific move menu missing")
    x,y=visible_center(move)
    shell(f"input tap {x} {y}")
    x,y=center_of("Next dock page")
    shell(f"input tap {x} {y}")
    x,y=center_of("Dock slot 7")
    shell(f"input tap {x} {y}")
    deadline=time.monotonic()+15
    while time.monotonic()<deadline:
        xml=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
        positions=next((json.loads(n.text or "{}") for n in xml if n.get("name")=="dock_slots"),{})
        if positions.get("embedded:com.dedsec.phonespecs")==6:break
        time.sleep(.5)
    else:raise AssertionError("Dock exact slot not persisted")
    center_of("Phone Specs")
    print("[PASS] Dock-specific long press moved icon into empty slot on another page",flush=True)

def apk_mapping_breakdown(pid):
    # Diagnostic only, after recording the actual PSS. Android may deny smaps
    # access on some images; do not require root or change the measured process.
    try:
        raw = shell(f"run-as {PKG} cat /proc/{pid}/smaps")
    except (RuntimeError, subprocess.SubprocessError) as error:
        print("[HOME APK mapping detail unavailable]",str(error)[:300],flush=True)
        return
    totals = {}
    path = None
    for line in raw.splitlines():
        if re.match(r"^[0-9a-f]+-[0-9a-f]+\s",line):
            cols=line.split(None,5)
            path=cols[5] if len(cols)==6 and ".apk" in cols[5] else None
        elif path and line.startswith("Pss:"):
            totals[path]=totals.get(path,0)+int(line.split()[1])
    print("[HOME APK mapping detail]",json.dumps(sorted(totals.items(),key=lambda item:-item[1])[:20]),flush=True)

def sample(label):
    pid=shell("pidof "+PKG)
    assert re.fullmatch(r"\d+",pid),f"HOME process not alive: {pid}"
    info=shell("dumpsys meminfo "+pid)
    m=re.search(r"TOTAL PSS:\s*(\d+)",info)
    if not m:m=re.search(r"^\s*TOTAL\s+(\d+)\s+",info,re.M)
    assert m,"PSS not found in Android meminfo"
    kb=int(m.group(1))
    assert kb>0
    record={"phase":label,"pid":int(pid),"pss_kib":kb,"pss_mb":round(kb*1024/1e6,2)}
    print("[HOME RAM]",json.dumps(record),flush=True)
    if kb*1024>80_000_000:
        print("[HOME RAM breakdown]",label,info,flush=True)
        apk_mapping_breakdown(pid)
        print("[HOME lifecycle evidence]",shell("logcat -d -t 2000 -s DedSecLifecycle:I DedSecWallpaper:I DedSecDrawer:I || true")[-10000:],flush=True)
        print("[HOME activity records]",shell("dumpsys activity activities | grep -E 'com.dedsec.applauncher|mResumedActivity' | tail -n 40 || true"),flush=True)
    return record

def is_home_chooser(nodes):
    labels = {n.get("text") for n in nodes if n.get("package") == "android"}
    return {"Select a Home app", "DedSec Launcher", "Just once", "Always"} <= labels

def test_home_chooser():
    nodes = [{"package":"android", "text":label} for label in
             ("Select a Home app", "DedSec Launcher", "Just once", "Always")]
    assert is_home_chooser(nodes) and not is_home_chooser(nodes[1:])
    assert not is_home_chooser([dict(n, package=PKG) for n in nodes])
    print("[PASS] System HOME chooser distinguished from launcher and other dialogs")

def assign_emulator_home():
    # RoleManager may still be processing PACKAGE_ADDED after ADB reports success.
    # Retry only this transient assignment error. Never retry an app or a sample.
    assert shell("getprop ro.kernel.qemu")=="1"
    for attempt in range(5):
        try:
            result = shell(f"cmd package set-home-activity --user 0 {PKG}/.HomeActivity")
        except RuntimeError as error:
            if "Failed to set default home" not in str(error) or attempt == 4:
                raise
            print("[HOME role] Waiting for Android RoleManager:", error, flush=True)
            time.sleep(3)
            continue
        assert "Success" in result, result
        print("[HOME role]", result, flush=True)
        return

def verify_emulator_default():
    assert shell("getprop ro.kernel.qemu")=="1"
    command = "cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME"
    def resolved():
        value = shell(command)
        return value.splitlines()[-1].strip() if value else ""
    target = {PKG+"/.HomeActivity", PKG+"/"+PKG+".HomeActivity"}
    current = resolved()
    if current in target:
        return
    print("[Emulator HOME role] resolver before assignment:",current,flush=True)
    assign_emulator_home()
    for _ in range(20):
        if resolved() in target:
            return
        time.sleep(.5)
    raise AssertionError("Emulator default HOME did not resolve to DedSec: "+resolved())

def return_from_module(pid, name):
    shell("input keyevent KEYCODE_HOME")
    result = wait_nodes(lambda ns: "chooser" if is_home_chooser(ns) else home_ready(ns),
                        "HOME missing after "+name, timeout=45)
    if result == "chooser":
        assert shell("getprop ro.kernel.qemu")=="1"
        assert shell("pidof "+PKG)==pid, "HOME restarted before chooser"
        focus=shell("dumpsys window | grep mCurrentFocus || true")
        assert "android/com.android.internal.app.ResolverActivity" in focus, focus
        print("[Emulator HOME role] Android chooser on return from", name,flush=True)
        shell("input keyevent KEYCODE_BACK")
        verify_emulator_default()
        shell("input keyevent KEYCODE_HOME")
        wait_home()
    assert shell("pidof "+PKG)==pid, "HOME restarted on return from "+name

def check_reader_savior_ghost():
    pid = shell("pidof " + PKG)
    shell("setprop log.tag.DedSecRecents DEBUG")
    for name in ("File Explorer", "DedSec Scripts Reader", "Android Savior", "Ghost-Mode"):
        verify_emulator_default()
        open_built_in(name)
        def content(nodes):
            return next((n for n in nodes if n.get("package")==PKG and
                         (n.get("class")=="android.webkit.WebView" if name=="DedSec Scripts Reader"
                          else bool(n.get("text")))), None)
        wait_nodes(content, "Missing module content: " + name, timeout=45)
        if name=="File Explorer":
            x,y=center_of("Menu")
            shell(f"input tap {x} {y}")
            tap_text("Bookmarks")
            center_of("Use the folder menu to save a bookmark.","text")
            shell("input keyevent KEYCODE_BACK")
            center_of("Refresh")
            print("[PASS] File Explorer bookmark dialog and dashboard return",flush=True)
            tap_text("Apps")
            def size_toggle(checked):
                return wait_nodes(lambda nodes:next((n for n in nodes if n.get("package")==PKG
                    and n.get("text")=="Largest APKs first" and n.get("enabled")=="true"
                    and n.get("checked")==checked),None),"File Explorer APK sort state "+checked)
            size_toggle("false")
            tap_text("Largest APKs first")
            size_toggle("true")
            wait_nodes(lambda nodes:next((n for n in nodes if n.get("package")==PKG
                and "APK · " in (n.get("text") or "")),None),"Explorer APK size not displayed")
            shell("input keyevent KEYCODE_BACK")
            tap_text("Apps")
            size_toggle("true")
            tap_text("Largest APKs first")
            size_toggle("false")
            shell("input keyevent KEYCODE_BACK")
            center_of("Refresh")
            print("[PASS] File Explorer APK sizes and persisted sort order",flush=True)
            evidence=shell("logcat -d -s DedSecRecents:D")
            print("[Recents task readback]",evidence,flush=True)
            assert "Task label=File Explorer icon=32 size=" in evidence, "File Explorer task identity missing"
        return_from_module(pid, name)
        print("[PASS] Opened module and returned to existing HOME:", name, flush=True)

def check_favorite_upgrade():
    all_keys=expected_builtin_packages()
    manual="embedded:script.smartnotes"
    unpinned="embedded:com.dedsec.phonespecs"
    hidden="embedded:script.tree"
    removed="embedded:script.qr"
    outside="embedded:com.dedsec.fileexplorer"
    termux="embedded:bundle.com.termux"
    game="embedded:script.petfriends"
    old=["external.one",manual]
    groups={"Custom":[manual],"Games":[],"Termux Family":[termux],"DedSec Tools":["embedded:com.dedsec.butsystem","embedded:bundle.io.horizontalsystems.bankwallet"]}
    def install(enabled):
        extra=(f'<boolean name="auto_builtin_favorites" value="{enabled}"/>'
               '<boolean name="repository_folders_v1" value="true"/><boolean name="termux_family_v1" value="true"/>'
               '<boolean name="embedded_favorites_v334" value="true"/><boolean name="removed_module_script.qr" value="true"/>'
               f'<string name="hidden">{hidden}</string><string name="folders">{json.dumps(groups)}</string>'
               f'<string name="pinned">{"|".join(old)}</string><string name="builtin_favorites_seen">{manual}|{unpinned}</string>')
        fixture(extra)
        wait_home()
        prefs=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
        data={n.get("name"):n.text for n in prefs}
        return data["pinned"].split("|"),data["builtin_favorites_seen"].split("|"),json.loads(data["folders"])
    assert install("false")== (old,[manual,unpinned],groups), "Disabled sync changed the layout"
    pins,seen,folders=install("true")
    assert pins[:2]==old and len(set(pins))==len(pins)
    assert set(pins)==(all_keys-{unpinned,hidden,removed})|set(old),pins
    assert set(seen)==all_keys-{hidden,removed}
    assert folders["Custom"]==[manual]
    assert game in folders["Games"] and set(folders["F-Droid Apps"])=={k for k in all_keys-TOP_LEVEL if k.startswith("embedded:bundle.") and not k.startswith("embedded:bundle.com.termux")}
    assert termux in folders["Termux Family"] and len(folders["Termux Family"])==5 and len(folders["F-Droid Apps"])==4
    assert "embedded:com.dedsec.androidsavior" in folders["DedSec Tools"]
    assert "embedded:com.dedsec.butsystem" not in folders["DedSec Tools"]
    assert "embedded:bundle.io.horizontalsystems.bankwallet" not in folders["DedSec Tools"]
    members=[key for values in folders.values() for key in values]
    assert len(set(members))==len(members) and outside in pins and outside not in members
    assert TOP_LEVEL.isdisjoint(members)
    # A previous release may already have completed default folder migration.
    previous={"F-Droid Apps":sorted(k for k in all_keys if k.startswith("embedded:bundle.")),
              "DedSec Tools":["embedded:com.dedsec.butsystem"],"Custom":[manual]}
    fixture('<boolean name="builtin_groups_v2" value="true"/><boolean name="repository_folders_v1" value="true"/>'
            '<boolean name="repository_shortcuts_v1" value="true"/>'
            f'<string name="folders">{json.dumps(previous)}</string><string name="pinned">{"|".join(sorted(all_keys))}</string>')
    wait_home()
    data=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    moved=json.loads(next(n.text for n in data if n.get("name")=="folders"))
    assert moved["Custom"]==[manual] and TOP_LEVEL.isdisjoint(k for group in moved.values() for k in group)
    assert set(moved["F-Droid Apps"])=={k for k in all_keys-TOP_LEVEL if k.startswith("embedded:bundle.") and not k.startswith("embedded:bundle.com.termux")}
    assert set(moved["Termux Family"])=={"embedded:bundle.com.termux"+s for s in ("",".api",".styling",".widget",".window")}
    print("[PASS] Favorites upgrade across",len(all_keys),"IDs: off/on, standalone, groups, custom order, hidden, removed and unpinned",flush=True)

def check_module_visibility():
    keys=sorted(expected_builtin_packages())
    # Exercise every removal flag, even a malformed restore asking to remove the protected archive.
    fixture("".join(f'<boolean name="removed_module_{key[9:]}" value="true"/>' for key in keys))
    seeded=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    active={n.get("name") for n in seeded if n.get("value")=="true"}
    assert all("removed_module_"+key[9:] in active for key in keys),active
    open_drawer()
    wait_nodes(lambda ns: next((n for n in ns if n.get("package")==PKG and n.get("text")=="Pre-Installed Apps · 1"),None),"Expected only the protected archive")
    prefs=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    pins=next(n.text for n in prefs if n.get("name")=="pinned")
    assert pins=="embedded:com.dedsec.archive",pins
    fixture()
    open_drawer()
    check_builtin_drawer_count()
    shell("input keyevent KEYCODE_BACK")
    wait_home()
    print("[PASS] Only Save DedSec survived removal flags; full catalog returned on restore",flush=True)

def linux_readings(phase,run):
    # Both #335 and #336 crashed in the sandbox's ApplicationThread.dumpMemInfo.
    # Ask system_server for PSS without invoking code in the measured processes.
    readings={}
    renderers={}
    seen=set()
    for line in run("ps -A -o PID,ARGS").splitlines():
        fields=line.split()
        if len(fields)<2 or not fields[0].isdecimal():continue
        pid,name=fields[:2]
        renderer="sandboxed_process" in name and "webview" in name.lower()
        if not renderer and name!=PKG and not name.startswith(PKG+":"):continue
        if pid in seen:continue
        seen.add(pid)
        data=run(f"dumpsys meminfo --local {pid}")
        m=re.search(r"TOTAL PSS:\s*(\d+)",data) or re.search(r"^\s*TOTAL\s+(\d+)\s+",data,re.M)
        if not m or int(m.group(1))<=0:
            raise AssertionError(("Missing Linux PSS",phase,pid,name,data[:240]))
        if renderer:renderers[pid]=int(m.group(1))*1024
        else:readings[name]=int(m.group(1))*1024
    if phase!="background" and not renderers:
        raise AssertionError(("Missing foreground WebView renderer",phase))
    return readings,renderers

def test_linux_readings():
    hosts=f"PID ARGS\n10 {PKG}\n11 {PKG}:workspace\n12 unrelated\n"
    sandbox="13 com.google.android.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0\n"
    replies={"ps -A -o PID,ARGS":hosts+sandbox+sandbox,
             "dumpsys meminfo --local 10":"TOTAL PSS: 50000",
             "dumpsys meminfo --local 11":"  TOTAL 90000 100 200",
             "dumpsys meminfo --local 13":"TOTAL PSS: 110000"}
    calls=[]
    def fake(cmd):
        calls.append(cmd)
        return replies[cmd]
    hosts_pss,web=linux_readings("foreground-1",fake)
    assert calls==list(replies) and web=={"13":110000*1024}
    assert sum(hosts_pss.values())+sum(web.values())==250000*1024
    for output in ("No process found", "TOTAL PSS: 0", None):
        if output is None:replies["ps -A -o PID,ARGS"]=hosts
        else:replies["dumpsys meminfo --local 13"]=output
        try:linux_readings("foreground-2",fake)
        except AssertionError as error:assert "Missing" in str(error)
        else:raise AssertionError("Incomplete renderer sample accepted")
    assert linux_readings("background",fake)==(hosts_pss,{})
    print("[PASS] System-side PSS includes isolated WebView and rejects missing foreground data")

def linux_sample(phase):
    readings,renderers=linux_readings(phase,shell)
    if renderers:
        print("[LINUX PSS]",phase,"launcher plus all detected WebView renderers on emulator (may include unrelated pages)",sum(readings.values())+sum(renderers.values()),renderers,flush=True)
    assert PKG in readings and (phase=="background" or PKG+":workspace" in readings),(phase,readings)
    print("[LINUX PSS]",phase,"launcher processes only",sum(readings.values()),readings,flush=True)

def check_other_modules():
    # The other nine have dedicated interactive checks above. Companion APKs
    # run through separate installation checks on the signed ARM64 build.
    covered={"com.dedsec."+k for k in ("phonespecs","monitor","offlinesurvival","fileexplorer",
             "scriptsreader","androidsavior","ghostmode")}|{"script.smartnotes","script.petfriends"}
    targets={k[9:] for k in expected_builtin_packages() if not k.startswith("embedded:bundle.")}
    assert covered<=targets
    shell("setprop log.tag.DedSecRecents DEBUG")
    labels=catalog_labels()
    for key in sorted(targets-covered,key=lambda k:(k!="com.dedsec.projectwebsite",k)):
        assert re.fullmatch(r"[a-z0-9._]+",key)
        # Each launch gets an isolated process on this disposable AVD. Keep
        # preferences and app data. Verify the same HOME instance on return.
        shell(f"am force-stop {PKG}")
        shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {PKG}/.HomeActivity")
        wait_home()
        pid=shell("pidof "+PKG)
        assert pid.isdecimal(),(key,pid)
        print("[Device QA] Launching",key,flush=True)
        shell(f"am start -W -n {PKG}/.HomeActivity --es fk_open_embedded {key}")
        label=labels[key]
        deadline=time.monotonic()+35
        while time.monotonic()<deadline:
            evidence=shell("logcat -d -s DedSecRecents:D")
            if "Task label="+label+" icon=" in evidence:break
            time.sleep(.6)
        else:
            print(shell("dumpsys window | grep mCurrentFocus || true"),evidence,flush=True)
            raise AssertionError("Missing Recents identity for "+key)
        time.sleep(1)
        if key=="com.dedsec.projectwebsite":
            deadline=time.monotonic()+60
            while time.monotonic()<deadline:
                if "WEBSITE_PAGE_READY" in shell("logcat -d -s DedSecOffline:I"):break
                time.sleep(1)
            else:raise AssertionError("Offline website homepage did not load")
            print("[PASS] Offline website homepage ready",flush=True)
        for attempt in range(20):
            resumed=shell("dumpsys activity activities | grep -iE 'topResumedActivity|mResumedActivity|ResumedActivity:' || true")
            focus=shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true")
            if "GrantPermissionsActivity" in focus:
                if any("mCurrentFocus" in line and "GrantPermissionsActivity" in line for line in focus.splitlines()):
                    print("[Device QA] Dismissing permission prompt for",key,flush=True)
                    shell("input keyevent KEYCODE_BACK")
                time.sleep(.8)
                continue
            if any(PKG+"/" in line and ".HomeActivity" not in line for line in (resumed+"\n"+focus).splitlines()):break
            time.sleep(.5)
        else:raise AssertionError((key,resumed,focus))
        if key=="com.dedsec.terminal":
            # Use the visible command line in the actual launcher process before
            # installing the separate Terminal APK. No shell commands via Intent.
            def terminal_button(label):
                node=wait_nodes(lambda nodes:next((n for n in nodes if n.get("package")==PKG and
                    label in (n.get("text"),n.get("content-desc"))),None),"Missing Terminal "+label,timeout=60)
                x,y=visible_center(node)
                shell(f"input tap {x} {y}")
            wait_nodes(lambda nodes: any(n.get("package")==PKG and "VT 1 · PTY" in n.get("content-desc","")
                                         for n in nodes),"Integrated interactive Bash startup failed",timeout=75)
            terminal_button("Sessions")
            terminal_button("Classic console")
            def ready_terminal(nodes):
                if not any(n.get("package")==PKG and "DedSec Terminal 0.14" in n.get("text","") for n in nodes):
                    return None
                return next((n for n in nodes if n.get("package")==PKG and
                             n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"),None)
            field=wait_nodes(ready_terminal,"Integrated Terminal package startup failed",timeout=60)
            for attempt in range(3):
                x,y=visible_center(field)
                shell(f"input tap {x} {y}")
                time.sleep(.6)
                shell("input keyevent 123 "+"67 "*20+"; input text git%s--version")
                field=wait_nodes(ready_terminal,"Integrated command field missing")
                if field.get("text","").strip()=="git --version":break
            else:raise AssertionError("Terminal input mismatch")
            shell("input keyevent KEYCODE_ENTER")
            wait_nodes(lambda nodes:any(n.get("package")==PKG and "git version " in n.get("text","")
                                       for n in nodes),"Bundled Git did not run")
            print("[PASS] Launcher Terminal 0.14 started and ran bundled Git",flush=True)
        if key=="com.dedsec.linuxenvironment":
            # Require the actual guest reservation from this workspace process,
            # not a previous VM log or an activity that only shows a warning.
            until=time.monotonic()+35
            evidence=""
            while time.monotonic()<until:
                workspace=shell("pidof "+PKG+":workspace").strip()
                if workspace.isdecimal():
                    evidence=shell("logcat -d --pid="+workspace+" -s DedSecLinuxBudget:I")
                    assert "Renderer lost" not in evidence,evidence
                    if "Guest profile MiB=160 monitored bytes=300000000" in evidence and "DEDSEC_VM_STARTED:" in evidence:break
                time.sleep(.5)
            else:raise AssertionError("Compact desktop reservation or guest startup not observed: "+evidence)
            for i,pressure in enumerate((None,"RUNNING_LOW","RUNNING_CRITICAL",None,None)):
                if pressure:
                    before=evidence.count("Memory pressure foreground=true")
                    shell("am send-trim-memory "+PKG+":workspace "+pressure)
                time.sleep(2)
                linux_sample("foreground-"+str(i+1))
                assert shell("pidof "+PKG+":workspace").strip()==workspace,"Linux workspace restarted"
                evidence=shell("logcat -d --pid="+workspace+" -s DedSecLinuxBudget:I")
                assert "Stopping VM:" not in evidence and "Renderer lost" not in evidence,evidence
                if pressure:
                    deadline=time.monotonic()+8
                    while evidence.count("Memory pressure foreground=true")<=before and time.monotonic()<deadline:
                        time.sleep(.4)
                        evidence=shell("logcat -d --pid="+workspace+" -s DedSecLinuxBudget:I")
                        assert "Stopping VM:" not in evidence and "Renderer lost" not in evidence,evidence
                    assert evidence.count("Memory pressure foreground=true")>before,(pressure,evidence)
                    print("[PASS] Linux survived simulated Android pressure",pressure,flush=True)
            print("[PASS] 160 MiB desktop admitted on low-RAM Android emulator",flush=True)
        return_from_module(pid,label)
        if key=="com.dedsec.linuxenvironment":
            time.sleep(2)
            linux_sample("background")
        print("[PASS] Module launch, Recents identity and HOME return:",label,flush=True)

def idle_cpu():
    # Android /proc uses USER_HZ. Record raw ticks for comparison, never infer battery percentage.
    pid = shell("pidof " + PKG)
    assert pid.isdecimal()
    def ticks():
        stat = shell(f"run-as {PKG} cat /proc/{pid}/stat")
        fields = stat.rsplit(") ", 1)[1].split()
        return int(fields[11]) + int(fields[12])
    start = ticks()
    before = time.monotonic()
    time.sleep(10)
    end = ticks()
    elapsed = time.monotonic() - before
    assert end >= start and shell("pidof " + PKG)==pid
    print("[IDLE CPU] HOME emulator user + kernel ticks",end-start,"seconds",round(elapsed,2),flush=True)
    return {"pid": int(pid), "ticks": end-start, "seconds": round(elapsed,2)}

def main():
    assert not matched_node(False) and not matched_node(None)
    assert matched_node(True) and matched_node(0) and matched_node(ET.Element("node"))
    test_stop_confirmation_selector()
    test_home_chooser()
    test_platform_anr_classifier()
    assert terminal_title([]) is None
    title={"package":PKG,"text":"DEDSEC OS / LOCAL TERMINAL"}
    assert terminal_title([dict(title,package="other"),dict(title,text="HOME")]) is None
    assert terminal_title([title]) is title
    test_dock_move_selector()
    test_linux_readings()
    if sys.argv[1:]==["--self-test"]:
        print(f"[PASS] Source catalog contains {len(expected_builtin_packages())} unique built-ins", flush=True)
        return
    focused_checks=sys.argv[1:2]==["--module-checks"]
    assert len(sys.argv)==(3 if focused_checks else 2),"Usage: test-launcher-home-memory.py [--module-checks] launcher.apk"
    assert shell("getprop ro.kernel.qemu")=="1","This test must run on a disposable emulator"
    apk=Path(sys.argv[-1])
    assert apk.is_file()
    import zipfile
    with zipfile.ZipFile(apk) as archive:
        dex=[entry for entry in archive.infolist() if re.fullmatch(r"classes(?:[0-9]+)?\.dex",entry.filename)]
        assert dex and all(entry.compress_type==zipfile.ZIP_STORED for entry in dex), "Expected direct-mapped uncompressed APK DEX packaging"
        import struct
        with apk.open("rb") as raw:
            for entry in dex:
                raw.seek(entry.header_offset)
                header=raw.read(30)
                assert len(header)==30 and header[:4]==b"PK\x03\x04", "Invalid DEX ZIP local header"
                name_length,extra_length=struct.unpack_from("<HH",header,26)
                offset=entry.header_offset+30+name_length+extra_length
                assert offset%4==0, "DEX data must be aligned for direct mapping"
                assert entry.file_size==entry.compress_size and entry.file_size>0, "Invalid stored DEX size"
        print("[PASS] All launcher DEX entries stored and aligned; total bytes="+str(sum(entry.file_size for entry in dex)),flush=True)
    records=[]
    idle=None
    SYSTEM_UI_FAILURE.unlink(missing_ok=True)
    capture=None
    evidence_path=RESULT.with_name("home-navigation.log")
    def navigation_log(tag):
        assert capture.poll() is None, "Lost emulator log stream"
        return "\n".join(line for line in evidence_path.read_text(errors="replace").splitlines() if tag in line)
    try:
        wait_android_ready()
        # Android's circular log can drop the first navigation cycles and the
        # wallpaper event before the final assertion. Stream only our tags.
        with evidence_path.open("wb") as stream:
            capture=subprocess.Popen(["adb","logcat","-b","main","-T","1","-s",
                                      "DedSecDrawer:I","DedSecLayout:I","DedSecWallpaper:I"],stdout=stream)
        print(adb("install","--no-streaming","-r",str(apk),timeout=240))
        fixture()
        wait_home()
        if focused_checks:
            check_smart_notes()
            check_survival_navigation()
            return
        for i in range(3):
            wait_home()
            records.append(sample(f"idle-{i+1}"));time.sleep(4)
        baseline=None
        for cycle in range(3):
            open_drawer()
            time.sleep(4)
            wait_nodes(drawer_search,"App drawer lost before memory sample")
            if cycle==0:
                check_builtin_drawer_count()
            if cycle==0:
                baseline=navigation_log("DedSecLayout").count("Catalog changed:")
            records.append(sample(f"drawer-{cycle+1}"))
            shell("input keyevent KEYCODE_BACK")
            wait_home()
            time.sleep(5)
            wait_home()
            records.append(sample(f"home-after-drawer-{cycle+1}"))
        cache=set(shell(f"run-as {PKG} ls cache").splitlines())
        assert 'keep-fixture.txt' in cache and not cache.intersection({'1-dedsec_website_snapshot.zip','1-dedsec_survival_snapshot.zip','tile-v1-icon-com.dedsec.absentfixture'}),"Cache cleanup missed stale entries or removed unrelated data"
        print("[PASS] Scoped launcher cache cleanup",flush=True)
        layout_logs=navigation_log("DedSecLayout")
        print("[Catalog refresh evidence]",layout_logs,flush=True)
        assert baseline is not None and layout_logs.count("Catalog changed:")==baseline,"Catalog refreshed without installed-app changes during navigation"
        print("[PASS] No catalog reload during unchanged HOME/drawer cycles",flush=True)
        logs=navigation_log("DedSecDrawer")
        print("[Drawer lifecycle evidence]",logs,flush=True)
        assert logs.count("Reused drawer views")>=2,"Drawer views rebuilt during ordinary navigation"
        check_dashboard_resize()
        # Actual wallpaper service success, not merely the launcher image.
        wallpaper_log=navigation_log("DedSecWallpaper")
        print("[System wallpaper evidence]",wallpaper_log,flush=True)
        assert re.search(r"Applied Android system wallpaper id=[1-9][0-9]*",wallpaper_log),"Android system wallpaper was not applied successfully"
        assert "HOME wallpaper surface=system" in wallpaper_log,"HOME is still drawing only local wallpaper"
        check_placement()
        records.append(sample("home-after-move"))
        assert len({x["pid"] for x in records})==1,"HOME process restarted during test"
        # Repeat cold process starts on the same APK, not retries that
        # discard an unfavorable result. The first run keeps all existing
        # navigation, placement, and wallpaper checks.
        previous_pids={records[0]["pid"]}
        print(f"[COLD RAM] Trial 1 peak {max(row['pss_kib']*1024 for row in records)/1e6:.2f} MB",flush=True)
        for trial in (2,3):
            fixture()
            wait_home()
            cold=[]
            for i in range(3):
                wait_home()
                row=sample(f"cold-{trial}-idle-{i+1}")
                cold.append(row);records.append(row)
                time.sleep(4)
            open_drawer()
            time.sleep(4)
            wait_nodes(drawer_search,"Repeated cold-start drawer lost focus")
            row=sample(f"cold-{trial}-drawer")
            cold.append(row);records.append(row)
            shell("input keyevent KEYCODE_BACK")
            wait_home()
            time.sleep(5)
            row=sample(f"cold-{trial}-home-after-drawer")
            cold.append(row);records.append(row)
            pids={row["pid"] for row in cold}
            assert len(pids)==1 and not (pids & previous_pids),"Expected independent cold HOME process without mid-test restart"
            previous_pids.update(pids)
            print(f"[COLD RAM] Trial {trial} peak {max(row['pss_kib']*1024 for row in cold)/1e6:.2f} MB",flush=True)
        assert len(previous_pids)==3,"All three cold starts must have distinct process IDs"
        peak=max(x["pss_kib"]*1024 for x in records)
        assert peak<=LIMIT_BYTES,f"Launcher peak PSS {peak/1e6:.2f} MB exceeds {LIMIT_BYTES/1e6:.0f} MB"
        print(f"[PASS] Actual emulator HOME/drawer peak PSS {peak/1e6:.2f} MB")
        idle=idle_cpu()
        check_drawer_search_updates()
        check_monitor()
        check_terminal_resize()
        check_smart_notes()
        check_dock_move()
        check_survival_navigation()
        try:
            check_reader_savior_ghost()
            check_favorite_upgrade()
            # The migration fixture intentionally removed QR and hid Tree.
            # Re-enable the complete catalog before testing each entry point.
            check_module_visibility()
            check_other_modules()
            fixture('<boolean name="linux_local_terminal" value="true"/>')
            pid=shell("pidof "+PKG)
            shell(f"am start -W -n {PKG}/.HomeActivity --es fk_open_embedded com.dedsec.linuxenvironment")
            wait_nodes(terminal_title,"Android terminal missing")
            return_from_module(pid,"Android terminal")
            print("[PASS] Direct Android terminal startup and HOME return",flush=True)
        except Exception:
            print(shell("logcat -b crash -d -t 100 || true"), flush=True)
            print(shell("logcat -b events -d -t 2000 | grep -E 'am_crash|am_kill|am_proc_died|am_anr' | tail -40 || true"), flush=True)
            raise
    except SystemUiNotResponding as error:
        if all(record["pss_kib"]*1024<=LIMIT_BYTES for record in records):
            SYSTEM_UI_FAILURE.write_text(json.dumps({"reason":str(error),"samples":records},indent=2))
        print(shell("logcat -b events -d -t 1500 | grep -E 'am_anr|am_crash' || true"),flush=True)
        raise
    finally:
        if capture is not None:
            capture.terminate()
            try:capture.wait(timeout=5)
            except subprocess.TimeoutExpired:
                capture.kill()
                capture.wait()
            evidence_path.unlink(missing_ok=True)
        RESULT.write_text(json.dumps({"limit_bytes":LIMIT_BYTES,"samples":records,"idle_cpu":idle,
            "cold_start_trials":3,"metric":"PSS, default HOME process only", "device":"Android emulator, not physical phone"},indent=2))
        shell("rm -f /sdcard/dedsec-memory-window.xml")
if __name__=="__main__":main()
