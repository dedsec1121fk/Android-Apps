"""Operate only on unique synthetic files in the disposable Android 13 AVD."""
import os
from pathlib import Path
import runpy
import subprocess
import uuid

qa=runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
pkg="com.dedsec.fileexplorer"
adb,shell,center,tap=map(qa.get,("adb","shell","center_of","tap_text"))
center.__globals__["PKG"]=pkg

def press(label,attr="content-desc",hold=False):
    x,y=center(label,attr)
    shell(f"input swipe {x} {y} {x} {y} 850" if hold else f"input tap {x} {y}")

def screenshot(name):
    data=subprocess.check_output(["adb","exec-out","screencap","-p"],timeout=20)
    assert data.startswith(b"\x89PNG")
    (Path(os.environ["RUNNER_TEMP"])/("explorer-"+name+".png")).write_bytes(data)

assert shell("getprop ro.kernel.qemu")=="1"
assert shell("getprop ro.build.version.sdk")=="33"
apk=Path(os.environ["RUNNER_TEMP"])/"native-apks/File-Explorer-debug.apk"
assert apk.is_file()
assert "Success" in adb("install","--no-streaming",str(apk))
assert "versionName=1.25" in shell("dumpsys package "+pkg)
token=uuid.uuid4().hex[:8]
folder="000QA"+token
root="/sdcard/Download/"+folder
shell("mkdir -p /sdcard/Download && mkdir "+root)
try:
    shell(f"mkdir {root}/Target && printf {token} > {root}/sample.txt")
    shell("appops set --uid "+pkg+" MANAGE_EXTERNAL_STORAGE allow")
    shell("am start -W -n "+pkg+"/.ExplorerActivity")
    center("Main storage","text")
    center("Apps","text")
    screenshot("dashboard")
    tap("Downloads")
    tap(folder)
    center("Actions for sample.txt")
    center("New")
    center("Sort by")
    center("Show by")
    screenshot("folder")
    press("sample.txt","text",True)
    for action in ("Move","Rename","Delete","More","Copy"):
        center(action)
    screenshot("selection")
    press("Copy")
    tap("Target")
    press("Paste (1)")
    center("sample.txt","text")
    assert shell("cat "+root+"/Target/sample.txt")==token
    assert shell("cat "+root+"/sample.txt")==token
    press("sample.txt","text",True)
    press("Delete")
    center("Delete permanently?","text")
    shell("input keyevent KEYCODE_BACK")
    center("Clear selection")
    assert shell("cat "+root+"/Target/sample.txt")==token
    press("Clear selection")
    shell("input keyevent KEYCODE_BACK")
    center("Target","text")
    press("Select all")
    center("2 selected","text")
    press("More")
    center("Calculate total size","text")
    print("[PASS] Standalone Explorer dashboard, Downloads, selection, byte-checked paste, cancelled deletion and batch menu")
finally:
    shell("am force-stop "+pkg)
    shell("rm -rf "+root)
    shell("appops set --uid "+pkg+" MANAGE_EXTERNAL_STORAGE default")
