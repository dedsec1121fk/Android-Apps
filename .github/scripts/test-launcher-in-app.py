"""Run the QA Launcher's settings UI against the public preview feed."""
import re, subprocess, time, urllib.request, json
import xml.etree.ElementTree as ET

pkg="com.dedsec.applauncher"
def adb(*args):
    return subprocess.check_output(["adb",*args],text=True,timeout=240).strip()
def shell(s):
    return adb("shell",s)
def read():
    raw=shell("rm -f /data/local/tmp/update.xml; uiautomator dump /data/local/tmp/update.xml >/dev/null 2>&1 && cat /data/local/tmp/update.xml || true")
    if not raw.startswith("<?xml"):return []
    return [(n.get("package"),n.get("text") or n.get("content-desc") or "",n.get("bounds"),n.get("enabled")) for n in ET.fromstring(raw).iter("node")]
def pick(text,scroll=0,timeout=42,android=False,observe=False):
    end=time.monotonic()+timeout
    previous=None
    while time.monotonic()<end:
        items=read()
        visible=[t[:155] for _,t,_,_ in items if t]
        if visible and previous!=visible:
            print("Visible",visible[-15:],flush=True)
            previous=visible
        for owner,label,box,enabled in items:
            if android and "packageinstaller" not in owner:continue
            if not android and owner!=pkg:continue
            if observe and text.lower() in label.lower():
                print("PASS",text,flush=True)
                return
            if label.lower()!=text.lower() or enabled!="true" or observe:continue
            x,y,r,b=map(int,re.findall(r"-?\d+",box))
            if r>x and b-y>15:
                print("Tap",label,box,flush=True)
                shell(f"input tap {(x+r)//2} {(y+b)//2}")
                time.sleep(1)
                return
        if scroll and items:
            w,h=map(int,re.findall(r"(\d+)x(\d+)",shell("wm size"))[-1])
            y1,y2=int(h*.73),int(h*.38)
            if scroll<0:y1,y2=y2,y1
            shell(f"input swipe {w//2} {y1} {w//2} {y2} 520")
        time.sleep(1 if timeout<=90 else 4)
    raise RuntimeError("Missing "+text)
def metadata():
    return shell("dumpsys package "+pkg)
def identity(details):
    return re.search("firstInstallTime=([^\\r\\n]+)",details)[1].strip(),re.search(r"(?:userId|appId)=(\d+)",details)[1]

with urllib.request.urlopen("https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/main/launcher-updates/preview.json", timeout=30) as resp:
    feed=json.load(resp)
assert feed["available"] and feed["packageName"]==pkg and feed["channel"]=="preview"
version=feed["versionName"]
code=feed["versionCode"]
assert re.fullmatch(r"[0-9]+[.][0-9]+[.][0-9]+",version) and isinstance(code,int) and code>172
assert shell("getprop ro.kernel.qemu")=="1"
assert "arm64-v8a" in shell("getprop ro.product.cpu.abilist")
assert "Success" in adb("install","--no-streaming","updater-qa.apk")
before=metadata()
assert "versionName=3.3.152-qa" in before
try:
    shell("appops set "+pkg+" REQUEST_INSTALL_PACKAGES allow")
    shell("am start -W -n "+pkg+"/.HomeActivity")
    pick("English")
    time.sleep(2)
    for _ in range(5):shell("input swipe 545 1560 545 295 120")
    pick("Done / return to Launcher",1,timeout=100)
    time.sleep(4)
    shell("am start -W -n "+pkg+"/.HomeActivity --ez fk_launcher_settings true")
    time.sleep(4)
    pick("Backup & updates",1)
    pick("Check repository now",1)
    pick("Update available.",timeout=85,observe=True)
    pick("Review pending downloads",-1)
    pick("DedSec Launcher")
    pick("Download")
    pick(f"Downloaded, ready to install: {version}",timeout=330,observe=True)
    pick("Install downloaded update",1)
    pick("Install update")
    pick("Update",timeout=120,android=True)
    for _ in range(65):
        after=metadata()
        if f"versionName={version}" in after and f"versionCode={code} " in after:break
        time.sleep(1)
    else:raise RuntimeError("Version did not change")
    assert identity(before)==identity(after)
    print(f"PASS updater fixture 3.3.152-qa updated to {version} via the public feed and Android confirmation with original identity")
except Exception:
    print(shell("logcat -d | grep -Ei 'INSTALL_FAILED|Background activity|LauncherInstallResult|DedSecUpdates|PackageInstaller|LauncherUpdate|Permission Denial|FATAL EXCEPTION' | tail -35"))
    raise
