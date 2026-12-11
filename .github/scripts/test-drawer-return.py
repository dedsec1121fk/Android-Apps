"""Exercise a real built-in task switch and both back and HOME return paths."""
import runpy
from pathlib import Path

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
qa["wait_android_ready"]()
shell("setprop log.tag.DedSecIconDecode DEBUG")
qa["fixture"]()
shell("setprop log.tag.DedSecIconBind DEBUG")
shell("logcat -c")
pid = shell("pidof com.dedsec.applauncher")
for key in ("KEYCODE_HOME", "KEYCODE_BACK"):
    qa["open_built_in"]("Phone Specs")
    render_log=shell("logcat -d -s DedSecLayout:I")
    icon_log=shell("logcat -d -s DedSecIconBind:D")
    shell("input keyevent " + key)
    if key=="KEYCODE_BACK":
        qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("text")=="Phone Specs"),None),"Back lost the original drawer search")
        shell("input keyevent KEYCODE_BACK")
    qa["wait_home"]()
    assert shell("logcat -d -s DedSecLayout:I")==render_log,("Launcher rebuilt the app catalog or drawer during module return\nBEFORE:\n"+render_log+"\nAFTER:\n"+shell("logcat -d -s DedSecLayout:I")+"\n"+shell("logcat -d -s DedSecLifecycle:I"))
    assert shell("logcat -d -s DedSecIconBind:D")==icon_log,"Icon views recreated during module return"
    assert shell("pidof com.dedsec.applauncher") == pid, "HOME process restarted"
    if key=="KEYCODE_HOME":
        node=qa["open_drawer"]()
        assert node.get("text")=="Phone Specs","HOME lost the drawer search after a module switch"
        assert shell("logcat -d -s DedSecLayout:I")==render_log,"Reopening the retained drawer after HOME unnecessarily rendered its data"
        shell("input keyevent KEYCODE_BACK")
        qa["wait_home"]()
qa["open_drawer"]()
log = shell("logcat -d -s DedSecDrawer:I")
assert log.count("Created drawer views") == 1, log
assert log.count("Reused drawer views") >= 2, log
print("[PASS] Same drawer used after both HOME and Back")

# Test actual row recycling, not just unchanged HOME/Back render counters.
import re
def scroll_view():
    nodes=list(qa["layout"]().iter("node"))
    candidates=[]
    for n in nodes:
        if n.get("scrollable")!="true" or n.get("package")!=qa["PKG"]:continue
        bounds=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(bounds)!=4:continue
        l,t,r,b=bounds
        if b-t>150 and r-l>150:candidates.append(((r-l)*(b-t),l,t,r,b))
    assert candidates,"Scrollable app list not found"
    return max(candidates)[1:]
def visible_tiles():
    return tuple((n.get("text",""),n.get("content-desc","")) for n in qa["layout"]().iter("node") if n.get("package")==qa["PKG"] and (n.get("text") or n.get("content-desc")))
def swipe_drawer(down):
    l,t,r,b=scroll_view()
    x=(l+r)//2
    a,z=t+25,b-25
    if down:a,z=z,a
    shell(f"input swipe {x} {a} {x} {z} 420")
    return visible_tiles()
clear_scroll=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Clear search"),None),"Clear search before scroll")
x,y=qa["visible_center"](clear_scroll)
shell(f"input tap {x} {y}")
qa["wait_nodes"](lambda ns:True if any(n.get("text","").startswith("Pre-Installed Apps · ") for n in ns) and any(n.get("class")=="android.widget.EditText" and n.get("text") in ("","Search app or package") for n in ns) else None,"Unfiltered drawer with counted section header before scroll")
# UIAutomator waits for idle; at least one viewport change must be observed.
initial=visible_tiles()
decode_log=shell("logcat -d -s DedSecIconDecode:D")
visited={initial}
for _ in range(10):visited.add(swipe_drawer(True))
assert any(any(label.startswith("User Installed Apps · ") for label,desc in screen) for screen in visited),"Scroll never reached external app section"
bottom=visible_tiles()
for _ in range(10):visited.add(swipe_drawer(False))
assert len(visited)>1 and bottom!=initial,"Scroll test did not reach other icon rows"
assert any(label.startswith("Pre-Installed Apps · ") for label,desc in visible_tiles()),"Reverse scroll did not return to first section"
after_decode=shell("logcat -d -s DedSecIconDecode:D")
assert after_decode==decode_log,"Scrolling re-decoded previously preloaded artwork:\nBEFORE:\n"+decode_log+"\nAFTER:\n"+after_decode
qa["sample"]("drawer-after-scroll")
print("[PASS] Full drawer scroll down/up traversed distinct rows without decoding icon artwork")


# Exercise the launcher entry before installing the standalone package.
search=qa["drawer_search"](list(qa["layout"]().iter("node")))
clear=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="Clear search"),None),"Clear search")
x,y=qa["visible_center"](clear);shell(f"input tap {x} {y}")
x,y=qa["visible_center"](search)
shell(f"input tap {x} {y}")
shell("input text File%sExplorer")
result=qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("content-desc")=="File Explorer" and n.get("class")=="android.widget.Button"),None),"Missing built-in File Explorer result")
def hold_explorer():
    result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="File Explorer" and n.get("class")=="android.widget.Button"),None),"Explorer icon")
    x,y=qa["visible_center"](result)
    shell(f"input swipe {x} {y} {x} {y} 850")
    choices=["Move","App Info","Uninstall","All Options"]
    qa["wait_nodes"](lambda ns:[n.get("text") for n in ns if n.get("text") in choices]==choices or None,"Four ordered quick actions")
def choose_quick(value):
    node=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").casefold()==value.casefold()),None),"Quick action "+value)
    x,y=qa["visible_center"](node);shell(f"input tap {x} {y}")
hold_explorer()
choose_quick("Move")
qa["wait_nodes"](lambda nodes: any(n.get("text")=="Move before" for n in nodes), "Drawer position picker did not open")
qa["wait_nodes"](lambda nodes: any(n.get("text","").casefold()=="move to end" for n in nodes), "Move to end is unavailable")
choose_quick("Move to end")
qa["wait_nodes"](
    lambda nodes: next((n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("text")=="File Explorer"),None),
    "Moving the app lost the current drawer filter",
)
print("[PASS] Drawer move keeps the original drawer and search open",flush=True)
hold_explorer()
choose_quick("App Info")
qa["wait_nodes"](lambda ns:True if any("shares the Launcher package and permissions" in n.get("text","") for n in ns) else None,"Built-in info")
shell("input keyevent KEYCODE_BACK")
hold_explorer()
choose_quick("Uninstall")
qa["wait_nodes"](lambda ns:True if any("keep its data" in n.get("text","") for n in ns) else None,"Built-in removal confirmation")
shell("input keyevent KEYCODE_BACK")
print("[PASS] Built-in long-press menu order, app info, and cancellable data-preserving uninstall")
result=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("content-desc")=="File Explorer" and n.get("class")=="android.widget.Button"),None),"Explorer icon after cancel")
x,y=qa["visible_center"](result)
shell(f"input tap {x} {y}")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")==qa["PKG"] and n.get("text")=="Main storage"),None),"Built-in explorer failed to open")
print("[PASS] File Explorer launched from the drawer inside the launcher package")

# The embedded explorer runs under the launcher's own Android permission.
shell("cmd appops set --uid com.dedsec.applauncher MANAGE_EXTERNAL_STORAGE allow")
tile=qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")==qa["PKG"] and n.get("text")=="Main storage"),None),"Built-in root tile missing")
x,y=qa["visible_center"](tile)
shell(f"input tap {x} {y}")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")==qa["PKG"] and n.get("text")=="Download"),None),"Built-in root did not list shared directories")
print("[PASS] Built-in explorer opened shared storage directly")
# Relaunch from a real subfolder with the existing task retained.
folder=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text")=="Download" and n.get("package")==qa["PKG"]),None),"Downloads folder")
x,y=qa["visible_center"](folder);shell(f"input tap {x} {y}")
shell("input keyevent KEYCODE_HOME")
qa["wait_home"]()
shell(f"am start -n {qa['PKG']}/.HomeActivity --es fk_open_embedded com.dedsec.fileexplorer")
qa["wait_nodes"](lambda ns:True if any(n.get("text")=="Main storage" for n in ns) and any(n.get("text")=="Images" for n in ns) else None,"Relaunch from subfolder must open dashboard")
tile=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text")=="Main storage"),None),"Main storage after relaunch")
x,y=qa["visible_center"](tile);shell(f"input tap {x} {y}")
qa["wait_nodes"](lambda ns:True if any(n.get("text")=="Download" for n in ns) else None,"Storage after dashboard relaunch")
print("[PASS] Reopened File Explorer task starts on dashboard, not previous folder")

# With no standalone File Explorer installed, enter the embedded Root screen.
assert not shell("pm path com.dedsec.fileexplorer || true").strip(), "Standalone Explorer must not be installed for this check"
def embedded_tap(value, attr="text"):
    node=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("package")==qa["PKG"] and n.get(attr,"").casefold()==value.casefold()),None),"Missing embedded control: "+value)
    x,y=qa["visible_center"](node)
    shell(f"input tap {x} {y}")
embedded_tap("Navigation","content-desc")
import re
for _ in range(5):
    nodes=list(qa["layout"]().iter("node"))
    if any(n.get("text")=="Root" and n.get("package")==qa["PKG"] for n in nodes):break
    view=next(n for n in nodes if n.get("scrollable")=="true")
    left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
    shell(f"input swipe {(left+right)//2} {bottom-10} {(left+right)//2} {top+10} 400")
embedded_tap("Root")
qa["wait_nodes"](lambda ns:True if any(n.get("package")==qa["PKG"] and n.get("text")=="Check root access" for n in ns) else None,"Root UI must belong to launcher")
embedded_tap("Request root access")
qa["wait_nodes"](lambda ns:True if any(n.get("package")==qa["PKG"] and n.get("text","").casefold()=="ask magisk" for n in ns) else None,"Explicit root consent missing")
embedded_tap("Ask Magisk")
qa["wait_nodes"](lambda ns:True if any(n.get("package")==qa["PKG"] and n.get("text","").startswith(("Root granted","Root unavailable","Could not complete:")) for n in ns) else None,"Launcher UID root check result",timeout=100)
shell("input keyevent KEYCODE_BACK")
qa["wait_nodes"](lambda ns:True if any(n.get("package")==qa["PKG"] and n.get("text")=="Download" for n in ns) else None,"Built-in root did not return to embedded explorer")
print("[PASS] Embedded File Explorer root tools, explicit consent and root check under launcher UID without standalone APK")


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

def dump_failure(kind,value,tb):
    import sys
    path="/tmp/verify/Failure.png"
    with open(path,"wb") as stream:subprocess.run(["adb","exec-out","screencap","-p"],stdout=stream)
    sys.__excepthook__(kind,value,tb)

import sys
sys.excepthook=dump_failure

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
tap("Main storage")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")=="com.android.settings"),None),"Missing Android storage grant")
shell("input keyevent KEYCODE_BACK")
tap("Choose folder")
# On Android 11 the primary root cannot be granted. Use DocumentsUI's
# supported creation flow to enter a fresh grantable child directory.
tap("CREATE NEW FOLDER")
editor=find_control("android.widget.EditText","class")
x,y=qa["visible_center"](editor)
shell(f"input tap {x} {y}")
shell("input text ExplorerPreview")
tap("OK")
find_control("Use this folder")
shell("mkdir -p /sdcard/ExplorerPreview/Music /sdcard/ExplorerPreview/Pictures /sdcard/ExplorerPreview/Projects && echo example > /sdcard/ExplorerPreview/notes.txt")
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

# Use real local files to verify gallery grouping, media controls, and navigation.
import wave
qa["adb"]("push","/tmp/verify/Explorer-Home.png","/sdcard/ExplorerPreview/Pictures/dashboard.png")
with wave.open("/tmp/verify/preview.wav","wb") as track:
    track.setparams((1,2,8000,0,"NONE","not compressed"))
    track.writeframes(bytes(8000*2*3))
qa["adb"]("push","/tmp/verify/preview.wav","/sdcard/ExplorerPreview/Music/preview.wav")

def back():
    shell("input keyevent KEYCODE_BACK")

# Select, stage, navigate and paste through the same controls as a phone user.
x,y=qa["visible_center"](find_control("notes.txt"))
shell(f"input swipe {x} {y} {x} {y} 800")
find_control("1 selected")
capture("Selection")
tap("Copy")
tap("Projects")
tap("Paste (1)")
find_control("notes.txt")
assert shell("cat /sdcard/ExplorerPreview/Projects/notes.txt")=="example"
tap("notes.txt")
editor=find_control("android.widget.EditText","class")
x,y=qa["visible_center"](editor)
shell(f"input tap {x} {y}")
shell("input keyevent KEYCODE_MOVE_END")
shell("input text edited")
tap("Save")
find_control("notes.txt")
assert "edited" in shell("cat /sdcard/ExplorerPreview/Projects/notes.txt")
assert shell("cat /sdcard/ExplorerPreview/notes.txt")=="example"

# Search across a nested folder, then navigate to the result's real parent.
back()
shell("mkdir -p /sdcard/ExplorerPreview/Projects/Deep && echo search > /sdcard/ExplorerPreview/Projects/Deep/unique-search-fixture.txt")
tap("Menu","content-desc")
tap("Search subfolders")
editor=find_control("android.widget.EditText","class")
x,y=qa["visible_center"](editor)
shell(f"input tap {x} {y}")
shell("input text unique-search-fixture")
tap("Search")
hit=qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").endswith("/Projects/Deep/unique-search-fixture.txt")),None),"Nested file search result",timeout=60)
x,y=qa["visible_center"](hit)
shell(f"input tap {x} {y}")
find_control("unique-search-fixture.txt")
shell("rm /sdcard/ExplorerPreview/Projects/Deep/unique-search-fixture.txt && rmdir /sdcard/ExplorerPreview/Projects/Deep")
back()
print("[PASS] Recursive file search found nested file and opened its containing folder")

# Copy a populated directory and a file together, then move the copied file.
back()
x,y=qa["visible_center"](find_control("Pictures"))
shell(f"input swipe {x} {y} {x} {y} 800")
tap("notes.txt")
find_control("2 selected")
tap("Copy")
tap("Music")
tap("Paste (2)")
find_control("Pictures")
find_control("notes.txt")
assert shell("cmp /sdcard/ExplorerPreview/Pictures/dashboard.png /sdcard/ExplorerPreview/Music/Pictures/dashboard.png && echo matched")=="matched"
x,y=qa["visible_center"](find_control("notes.txt"))
shell(f"input swipe {x} {y} {x} {y} 800")
tap("Cut")
tap("Pictures")
tap("Paste (1)")
find_control("notes.txt")
assert shell("test ! -e /sdcard/ExplorerPreview/Music/notes.txt && cat /sdcard/ExplorerPreview/Music/Pictures/notes.txt")=="example"
back()
back()
tap("Projects")
tap("Menu","content-desc")
tap("Bookmark this folder")
back()
back()
tap("Menu","content-desc")
tap("Bookmarks")
tap("primary:ExplorerPreview/Projects")
find_control("notes.txt")
back()
back()
tap("Apps")
for attempt in range(12):
    nodes=list(qa["layout"]().iter("node"))
    if any(n.get("text")=="com.dedsec.fileexplorer" for n in nodes):break
    shell("input swipe 500 1450 500 720 450")
find_control("com.dedsec.fileexplorer")
capture("Apps")
tap("com.dedsec.fileexplorer")
find_control("App info")
back()
back()
tap("Main storage")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package")=="com.android.settings"),None),"Missing all-files settings")
shell("cmd appops set --uid com.dedsec.fileexplorer MANAGE_EXTERNAL_STORAGE allow")
shell("input keyevent KEYCODE_BACK")
find_control("ExplorerPreview")
find_control("Download")
capture("Internal-storage")
tap("ExplorerPreview")
find_control("notes.txt")
# Round-trip real TAR, GZ and XZ archives through the direct-storage provider.
import gzip, io, lzma, tarfile
testbytes=b"archive integrity"
for ext in ("tar","gz","xz"):
    filename=f"fixture.{ext}"
    local="/tmp/verify/"+filename
    if ext=="tar":
        with tarfile.open(local,"w") as archive:
            member=tarfile.TarInfo("folder/result");member.size=len(testbytes)
            archive.addfile(member,io.BytesIO(testbytes))
    else:
        Path(local).write_bytes((gzip.compress if ext=="gz" else lzma.compress)(testbytes))
    qa["adb"]("push",local,"/sdcard/ExplorerPreview/"+filename)
back()
tap("ExplorerPreview")
for ext in ("tar","gz","xz"):
    filename=f"fixture.{ext}"
    node=find_control(filename);x,y=qa["visible_center"](node)
    shell(f"input swipe {x} {y} {x} {y} 850")
    tap("More")
    tap("Extract here")
    find_control(filename+" (extracted)")
    member="folder/result" if ext=="tar" else "fixture"
    assert shell(f"cat '/sdcard/ExplorerPreview/{filename} (extracted)/{member}'")=="archive integrity"
print("[PASS] Direct-storage TAR, GZ and XZ extraction preserved file bytes")
back()
tap("Download")
back()
back()
tap("Main storage")
find_control("ExplorerPreview")
print("[PASS] Storage grant opens the volume root, sibling directories and subsequent access without a picker")
print("[PASS] In-app copy/paste, folder bookmark and installed apps list")
back()
tap("Images")
# Both Music/Pictures and Pictures now contain an image.
tap("Pictures (1)")
tap("dashboard.png")
find_control("1 of 1")
find_control("Info")
capture("Photo")
back()
find_control("dashboard.png")
back()
find_control("Pictures (1)")
capture("Albums")
back()
tap("Audio")
tap("preview.wav")
find_control("0:03")
capture("Audio")
back()
find_control("preview.wav")
back()
tap("Cloud")
tap("＋  Add a cloud location")
find_control("Installed storage providers")
capture("Cloud")
back()
back()
tap("Menu","content-desc")
tap("Storage analysis")
find_control("No files over 10 MB")
capture("Analysis")
print("[PASS] Image albums, photo viewer, music playback, cloud picker and storage analysis")


back()
find_control("Main storage")
shell("settings put system accelerometer_rotation 0")
shell("settings put system user_rotation 1")
def wide_dashboard(nodes):
    own={n.get("text"):n for n in nodes if n.get("package")=="com.dedsec.fileexplorer" and n.get("text") in labels}
    if not all(name in own for name in labels[:4]):return None
    ys=[qa["visible_center"](own[name])[1] for name in labels[:4]]
    return True if len(set(ys))==1 else None
qa["wait_nodes"](wide_dashboard,"Landscape must fit at least four locations per row")
capture("Landscape")
print("[PASS] Dashboard reflows in landscape")

# Verify a cold launch with an existing all-files grant still opens the dashboard, then enter Root through
# the explorer's navigation. These checks require no superuser grant.
shell("settings put system user_rotation 0")
shell("am force-stop com.dedsec.fileexplorer")
shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity")
qa["wait_nodes"](dashboard,"Cold standalone launch must start at dashboard even with all-files grant")
tap("Main storage")
find_control("Download")
tap("Navigation","content-desc")
# If the device is short the final drawer entry is below the fold.
for _ in range(5):
    nodes=list(qa["layout"]().iter("node"))
    if any(n.get("text")=="Root" for n in nodes):break
    view=next(n for n in nodes if n.get("scrollable")=="true")
    import re
    left,top,right,bottom=map(int,re.findall(r"\d+",view.get("bounds")))
    shell(f"input swipe {(left+right)//2} {bottom-10} {(left+right)//2} {top+10} 400")
tap("Root")
find_control("Check root access")
shell("input keyevent KEYCODE_BACK")
find_control("Download")
print("[PASS] Standalone dashboard startup with existing grant, Root menu and hardware Back")
