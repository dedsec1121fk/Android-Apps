"""Round-trip the actual settings backup through Android's document picker.
Run only against a disposable emulator with the signed launcher installed."""
import base64, json, os, re, runpy, tempfile, time, zipfile, xml.etree.ElementTree as ET
from pathlib import Path
qa=runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell=qa["shell"]
pkg=qa["PKG"]
qa["wait_android_ready"]()
qa["fixture"]()
assert shell("getprop ro.kernel.qemu")=="1"
name="DedSecLauncher-Layout.zip"
shell("rm -f /sdcard/Download/"+name)
shell("am force-stop "+pkg)
# A real 24x24 PNG in the private restored-icons directory. Using a private
# file also verifies that a backup can be exported a second time after restore.
image=base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAABgAAAAYCAYAAADgdz34AAAAKElEQVR4nGOcGPPhPwMNARMtDR+1YNSCUQtGLRi1YNSCUQtGLaAeAADdaQMMY04hIQAAAABJRU5ErkJggg==")
root="/data/user/0/"+pkg+"/files/layout-icons/fixture"
shell("run-as "+pkg+" mkdir -p "+root)
shell("run-as "+pkg+" sh -c 'echo "+base64.b64encode(image).decode()+" | base64 -d > "+root+"/custom.img'")
spec="embedded:com.dedsec.phonespecs"
explorer="embedded:com.dedsec.fileexplorer"
folder="folder:My test folder"
expected={
    "columns":5,"rows":4,"text":14,"icon_size":64,"drawer_columns":5,
    "drawer_icon_size":52,"drawer_label_size":14,"drawer_sections":True,
    "theme_mode":8,"accent_preset":3,"hardware_tile_frames":False,
    "icon_border_width":3,"app_icon_shape":4,"icon_artwork_style":2,
    "wallpaper":2,"wallpaper_follow_theme":False,"wallpaper_dim":34,
    "wallpaper_scale":1,"wallpaper_scope":1,"wallpaper_match_contrast":False,
    "drawer_wallpaper":False,"hardware_show_logo":True,
    "dashboard_butterfly":True,"dashboard_width_percent":77,
    "dashboard_telemetry_height":180,"dashboard_extended":True,
    "butterfly_height":73,"dashboard_opacity":72,"dashboard_status":True,
    "show_dock_apps":True,"show_fk_bar":False,"show_embedded_notification_dots":False,
    "home_outer_margin":20,"home_vertical_margin":8,"icon_label_gap":7,
    "drawer":True,"free_layout":True,"workspace_pages":2,
    "linux_choose_profile":True,"linux_local_terminal":False,"auto_builtin_favorites":False,"builtin_groups_v2":True,
    "pinned":spec+"|"+explorer,
    "builtin_favorites_seen":"|".join(sorted(qa["expected_builtin_packages"]())),
    "folders":json.dumps({"My test folder":["embedded:com.dedsec.network"]},separators=(",",":")),
    "workspace_slots":json.dumps({spec:7,explorer:22,folder:13},separators=(",",":")),
    "dock_apps":spec,"dock_slots":json.dumps({spec:3},separators=(",",":")),
    "dock_drawer_icon":8,
    "drawer_groups":json.dumps({"Custom tab":[spec]},separators=(",",":")),
    "label_"+spec:"Custom Specs",
    "show_search":False,"show_clock":False,"performance_mode":True,
    "theme_icons_enabled":False,"icon_pack":"","widget_ids":"",
    "custom_icon_"+spec:"file://"+root+"/custom.img",
    "repository_folders_v1":True,"home_refresh_v334":True,
    "theme_wallpaper_default_v1":True,"explorer_visible_v386":True,
    "explorer_favorite_v386":True,"embedded_favorites_v334":True,
    "preservation_favorite_seeded":True,"monitor_favorite_seeded":True,
    "root_review_v386":True,
    "layout_preserve_missing":True,
}
def seed(values):
    tree=ET.Element("map")
    for key,value in values.items():
        if isinstance(value,bool):ET.SubElement(tree,"boolean",name=key,value=str(value).lower())
        elif isinstance(value,int):ET.SubElement(tree,"int",name=key,value=str(value))
        else:ET.SubElement(tree,"string",name=key).text=value
    shell("run-as "+pkg+" sh -c 'cat > shared_prefs/launcher.xml'",data=ET.tostring(tree,encoding="unicode"))
def stored():
    result={}
    for entry in ET.fromstring(shell("run-as "+pkg+" cat shared_prefs/launcher.xml")):
        val=entry.get("value")
        result[entry.get("name")]=val=="true" if entry.tag=="boolean" else int(val) if entry.tag=="int" else entry.text or ""
    return result
def node(text):
    return qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").casefold()==text.casefold()),None),text,timeout=30)
def tap(n):
    x,y=qa["visible_center"](n);shell(f"input tap {x} {y}")
def launch_home():
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {pkg}/.HomeActivity")
    qa["wait_home"]()
def backup_page(action):
    def settings_search(nodes):
        return next((n for n in nodes if n.get("class")=="android.widget.EditText"
                     and n.get("package")==pkg),None)
    for attempt in range(3):
        shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {pkg}/.HomeActivity --ez fk_launcher_settings true")
        try:
            search=qa["wait_nodes"](settings_search,"Settings search",timeout=10)
            break
        except AssertionError:
            if attempt==2:
                raise
            qa["wait_home"]()
    tap(search);shell("input text backup")
    if "mInputShown=true" in shell("dumpsys input_method"):shell("input keyevent KEYCODE_BACK")
    tap(node("Backup & updates"))
    for attempt in range(3):
        choice=next((n for n in qa["layout"]().iter("node") if n.get("text","").casefold()==action.casefold()),None)
        if choice is not None:
            tap(choice)
            return
        if attempt<2:
            panel=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("package")==pkg and n.get("scrollable")=="true"),None),"Scrollable settings")
            x1,y1,x2,y2=map(int,re.findall(r"\d+",panel.get("bounds","")))
            shell(f"input swipe {(x1+x2)//2} {y2-45} {(x1+x2)//2} {y1+45} 400")
    raise AssertionError("Missing backup action "+action)
def documents_ui(n):
    return "documentsui" in n.get("package", "")

def in_downloads(nodes):
    return any(documents_ui(n) and n.get("text", "").casefold()=="files in downloads" for n in nodes)

def downloads():
    nodes=list(qa["layout"]().iter("node"))
    if in_downloads(nodes):
        return
    nav=qa["wait_nodes"](
        lambda ns:next((n for n in ns if documents_ui(n) and n.get("content-desc") in
                        ("Show roots","Show navigation drawer","Open navigation drawer")),None),
        "File picker locations",
    )
    tap(nav)
    tap(node("Downloads"))
    qa["wait_nodes"](in_downloads,"Downloads folder opened")

def save_archive():
    for _ in range(3):
        save=qa["wait_nodes"](
            lambda ns:next((n for n in ns if documents_ui(n) and n.get("text","").casefold()=="save"
                            and n.get("enabled")=="true"),None),
            "Android picker Save button",
        )
        tap(save)
        try:
            qa["wait_nodes"](
                lambda ns:any(n.get("text")=="Export complete layout (ZIP)" for n in ns),
                "Return from export",
                timeout=8,
            )
            return
        except AssertionError:
            if not any(documents_ui(n) for n in qa["layout"]().iter("node")):
                raise
    raise AssertionError("Android file picker stayed open after Save")

def pick_restore_archive():
    # Reopen the exact file made by ACTION_CREATE_DOCUMENT via the same provider.
    downloads()
    current=list(qa["layout"]().iter("node"))
    list_view=next((n for n in current if documents_ui(n) and n.get("content-desc")=="List view"),None)
    if list_view is not None:
        tap(list_view)
        qa["wait_nodes"](lambda ns:any(documents_ui(n) and n.get("content-desc")=="Grid view" for n in ns),
                         "File picker switched to list view")
    for _ in range(3):
        file=qa["wait_nodes"](
            lambda ns:next((n for n in ns if documents_ui(n) and n.get("text")==restore_name and n.get("enabled")=="true"),None),
            "Selectable layout ZIP in Android file picker",
        )
        tap(file)
        try:
            return qa["wait_nodes"](
                lambda ns:next((n for n in ns if n.get("text","").casefold()=="ok"),None)
                if any(n.get("text")=="Restore launcher backup?" for n in ns) else None,
                "Launcher restore confirmation",
                timeout=8,
            )
        except AssertionError:
            # Android may switch folders or finish a picker transition during the first tap.
            if not any("documentsui" in n.get("package","") for n in qa["layout"]().iter("node")):
                raise
    raise AssertionError("Android file picker did not return the layout ZIP")
notes_path="files/original_scripts/smartnotes/en/.smart_notes.json"
notes=json.dumps({"Offline note":"Saved without root"},ensure_ascii=False)
shell(f"run-as {pkg} mkdir -p files/original_scripts/smartnotes/en")
shell(f"run-as {pkg} sh -c 'cat > {notes_path}'",data=notes)
loading_path="files/dedsec-os/loading-screen.json"
loading=json.dumps({"art":"DedSec backup fixture","delay":7})
linux_path="files/linux-vm-custom.img"
# Byte fixture only: exercises portable image preservation, not guest boot.
linux_image=bytearray(32768)
linux_image[510:512]=b"\x55\xaa"
linux_image[1024:1040]=b"DedSecBackupTest"
linux_image=bytes(linux_image)
shell(f"run-as {pkg} mkdir -p files/dedsec-os")
shell(f"run-as {pkg} sh -c 'cat > {loading_path}'",data=loading)
shell(f"run-as {pkg} sh -c 'base64 -d > {linux_path}'",data=base64.b64encode(linux_image).decode())
explorer_prefs="shared_prefs/com.dedsec.fileexplorer.ExplorerActivity.xml"
bookmark="content://com.android.externalstorage.documents/tree/primary%3A/document/primary%3ADownload"
explorer_xml='<map><set name="bookmarks"><string>'+bookmark+'</string></set><boolean name="show_by_grid" value="true"/><int name="file_sort" value="2"/><boolean name="reverse_sort" value="true"/></map>'
shell(f"run-as {pkg} sh -c 'cat > {explorer_prefs}'",data=explorer_xml)
seed(expected)
launch_home()
# Snapshot the effective persisted layout after startup has settled.
time.sleep(2)
before=stored()
backup_page("Export complete layout (ZIP)")
tap(node("Export ZIP"))
downloads()
save_archive()
for _ in range(30):
    if shell("test -s /sdcard/Download/"+name+" && echo ready || true")=="ready":
        try:
            with tempfile.TemporaryDirectory() as d:
                local=Path(d)/name
                qa["adb"]("pull","/sdcard/Download/"+name,str(local))
                with zipfile.ZipFile(local) as z:
                    manifest=json.loads(z.read("layout.json"))
                    assert manifest["schema"]==3
                    assert json.loads(z.read("built-in/original_scripts/smartnotes/en/.smart_notes.json"))==json.loads(notes)
                    assert z.read(manifest["icons"]["custom_icon_"+spec])==image
                    assert json.loads(z.read("built-in/dedsec-os/loading-screen.json"))==json.loads(loading)
                    assert z.read("built-in/linux-vm-custom.img")==linux_image
                    assert manifest["explorer_bookmarks"]==[bookmark]
                    assert manifest["explorer_display"]=={"show_by_grid":True,"file_sort":2,"reverse_sort":True}
                break
        except (OSError,zipfile.BadZipFile):pass
    time.sleep(1)
else:raise AssertionError("Export archive not completed")
for key,value in expected.items():
    if key.endswith("_v334") or key.endswith("_v386") or key.endswith("_seeded") or key in ("repository_folders_v1","theme_wallpaper_default_v1","layout_preserve_missing","widget_ids","custom_icon_"+spec):continue
    assert manifest["preferences"].get(key)==before.get(key),(key,manifest["preferences"].get(key),before.get(key))
assert json.loads(manifest["preferences"]["workspace_slots"])[spec]==7
restore_name=name
# Simulate a fresh configuration without uninstalling the signed APK.
shell("am force-stop "+pkg)
seed({"home_refresh_v334":True,"theme_wallpaper_default_v1":True,"columns":3,"rows":6,"theme_mode":0,"wallpaper":0,"wallpaper_follow_theme":True,"root_review_v386":True,"performance_mode":True})
shell("run-as "+pkg+" rm -rf "+root)
shell(f"run-as {pkg} rm {notes_path} {explorer_prefs} {loading_path} {linux_path}")
launch_home()
backup_page("Restore backup (.dsb, ZIP or JSON)")
qa["wait_nodes"](lambda ns:any("documentsui" in n.get("package","") for n in ns),"Android restore picker")
proceed=pick_restore_archive()
choices=[n.get("text","") for n in qa["layout"]().iter("node") if n.get("class")=="android.widget.CheckBox" and n.get("checked")=="true"]
assert any("Home layout" in label for label in choices) and any("Built-in files" in label for label in choices),choices
tap(proceed)
tap(qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").casefold()=="ok"),None) if any(n.get("text")=="Layout restored" for n in ns) else None,"Restore completion",timeout=60))
assert json.loads(shell(f"run-as {pkg} cat {notes_path}"))==json.loads(notes)
print("[PASS] Built-in Smart Notes file restored without root",flush=True)
assert json.loads(shell(f"run-as {pkg} cat {loading_path}"))==json.loads(loading)
assert base64.b64decode(shell(f"run-as {pkg} base64 {linux_path}"))==linux_image
print("[PASS] Terminal loading screen and custom Linux image restored byte-for-byte without root",flush=True)
restored_explorer={n.get("name"):n.get("value") for n in ET.fromstring(shell(f"run-as {pkg} cat {explorer_prefs}"))}
assert restored_explorer.get("show_by_grid")=="true" and restored_explorer.get("file_sort")=="2" and restored_explorer.get("reverse_sort")=="true"
assert bookmark in shell(f"run-as {pkg} cat {explorer_prefs}")
print("[PASS] File Explorer bookmarks and display settings restored without root",flush=True)
qa["wait_home"]()
time.sleep(2)
after=stored()
for key,value in manifest["preferences"].items():
    assert after.get(key)==value,(key,value,after.get(key))
path=after["custom_icon_"+spec]
assert path.startswith("file://") and path!="file://"+root+"/custom.img"
assert base64.b64decode(shell("run-as "+pkg+" base64 "+path[7:]))==image
print("[PASS] Actual ZIP export, fresh-layout restore, custom image bytes, theme, wallpaper, icon borders, folders, dock, and exact home slots")

# Verify the protected path with disposable data and restore Explorer only.
locked="DedSec-Backup.dsb"
shell("rm -f /sdcard/Download/"+locked)
def fill_password(count):
    fields=qa["wait_nodes"](lambda ns:([n for n in ns if n.get("class")=="android.widget.EditText" and n.get("package")==pkg] or None) if any(n.get("text")=="Protected backup" for n in ns) else None,"Protected backup fields",timeout=30)
    assert len(fields)==count,len(fields)
    for index in range(count):
        fields=[n for n in qa["layout"]().iter("node") if n.get("class")=="android.widget.EditText" and n.get("package")==pkg]
        tap(fields[index])
        shell("input text LauncherFixture95")
        if "mInputShown=true" in shell("dumpsys input_method"):shell("input keyevent KEYCODE_BACK")
    tap(node("OK"))
backup_page("Export password-protected backup (.dsb)")
downloads()
tap(qa["wait_nodes"](lambda ns:next((n for n in ns if documents_ui(n) and n.get("text","").casefold()=="save" and n.get("enabled")=="true"),None),"Save protected file"))
fill_password(2)
for _ in range(45):
    if shell("test -s /sdcard/Download/"+locked+" && echo ready || true")=="ready":
        with tempfile.TemporaryDirectory() as d:
            local=Path(d)/locked
            qa["adb"]("pull","/sdcard/Download/"+locked,str(local))
            data=local.read_bytes()
            if data.startswith(b"DSB1") and len(data)>48:
                assert b"Saved without root" not in data and b"layout.json" not in data
                break
    time.sleep(1)
else:raise AssertionError("Protected export not completed")
time.sleep(2)
shell("am force-stop "+pkg)
changed=json.dumps({"Do not replace":"newer note"})
shell(f"run-as {pkg} sh -c 'cat > {notes_path}'",data=changed)
shell(f"run-as {pkg} rm {explorer_prefs}")
seed(dict(expected,columns=3,rows=6,**{"custom_icon_"+spec:path}))
launch_home()
backup_page("Restore backup (.dsb, ZIP or JSON)")
qa["wait_nodes"](lambda ns:any(documents_ui(n) for n in ns),"Protected restore picker")
downloads()
tap(qa["wait_nodes"](lambda ns:next((n for n in ns if documents_ui(n) and n.get("text")==locked and n.get("enabled")=="true"),None),"Choose protected file"))
fill_password(1)
node("Restore launcher backup?")
for label in ("Home layout","Built-in files","Terminal display"):
    item=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("class")=="android.widget.CheckBox" and label in n.get("text","") and n.get("checked")=="true"),None),label)
    tap(item)
tap(node("OK"))
node("Layout restored")
tap(node("OK"))
qa["wait_home"]()
assert json.loads(shell(f"run-as {pkg} cat {notes_path}"))==json.loads(changed)
assert stored()["rows"]==6 and stored()["columns"]==3
assert bookmark in shell(f"run-as {pkg} cat {explorer_prefs}")
print("[PASS] Protected archive Android round trip and Explorer-only restore retained newer notes and grid",flush=True)
