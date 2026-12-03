"""Exercise a real built-in task switch and both back and HOME return paths."""
import runpy
from pathlib import Path

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
qa["wait_android_ready"]()
qa["fixture"]()
shell("logcat -c")
pid = shell("pidof com.dedsec.applauncher")
for key in ("KEYCODE_HOME", "KEYCODE_BACK"):
    qa["open_built_in"]("Phone Specs")
    shell("input keyevent " + key)
    qa["wait_home"]()
    assert shell("pidof com.dedsec.applauncher") == pid, "HOME process restarted"
qa["open_drawer"]()
log = shell("logcat -d -s DedSecDrawer:I")
assert log.count("Created drawer views") == 1, log
assert log.count("Reused drawer views") >= 2, log
print("[PASS] Same drawer used after both HOME and Back")

qa["adb"]("install", "--no-streaming", "/tmp/verify/File-Explorer-debug.apk")
shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package") == "com.dedsec.fileexplorer"
                                      and n.get("text") == "File Explorer"), None), "Standalone File Explorer failed to open")
print("[PASS] Standalone explorer installed and its main screen opened")

def dashboard(nodes):
    labels={n.get("text") for n in nodes if n.get("package")=="com.dedsec.fileexplorer"}
    return True if {"Main storage","SD card","Downloads","Images","Audio","Videos","Documents","Apps","New files","Cloud","Remote","Access from PC"}.issubset(labels) else None

qa["wait_nodes"](dashboard,"Dashboard destinations unavailable")
remote=qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")=="com.dedsec.fileexplorer" and n.get("text")=="Remote"),None),"Remote tile unavailable")
x,y=qa["visible_center"](remote)
shell(f"input tap {x} {y}")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("text")=="WebDAV · HTTPS"),None),"WebDAV connection screen unavailable")
cancel=qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("resource-id")=="android:id/button2"),None),"Cancel button unavailable")
x,y=qa["visible_center"](cancel)
shell(f"input tap {x} {y}")
qa["wait_nodes"](dashboard,"Back did not restore dashboard")
print("[PASS] Three-column explorer dashboard, remote connection screen and return")

import subprocess

def find_control(value, attr="text"):
    return qa["wait_nodes"](lambda nodes: next((n for n in nodes
        if n.get(attr, "").casefold() == value.casefold() and n.get("enabled") == "true"), None),
        f"Missing {value}")

def tap(value, attr="text"):
    x,y=qa["visible_center"](find_control(value,attr))
    shell(f"input tap {x} {y}")

def capture(name):
    with open(f"/tmp/verify/Explorer-{name}.png", "wb") as stream:
        subprocess.run(["adb","exec-out","screencap","-p"], stdout=stream, check=True)

labels=("Main storage","SD card","Downloads","Images","Audio","Videos","Documents","Apps","New files","Cloud","Remote","Access from PC")
nodes=list(qa["layout"]().iter("node"))
centers=[qa["visible_center"](next(n for n in nodes if n.get("text")==label)) for label in labels]
for start in range(0,12,3):
    row=centers[start:start+3]
    assert len({y for x,y in row})==1 and row[0][0]<row[1][0]<row[2][0], row
assert len({y for x,y in centers})==4, centers
capture("Home")
shell("mkdir -p /sdcard/AAA_ExplorerPreview/Music /sdcard/AAA_ExplorerPreview/Pictures /sdcard/AAA_ExplorerPreview/Projects && echo example > /sdcard/AAA_ExplorerPreview/notes.txt")
tap("Main storage")
tap("AAA_ExplorerPreview")
tap("Use this folder")
tap("Allow")
find_control("notes.txt")
capture("List")
tap("Menu","content-desc")
tap("Grid view")
find_control("android.widget.GridView","class")
find_control("notes.txt")
capture("Grid")
print("[PASS] Dashboard geometry, storage permission, folder list and grid with actual files")
