"""Exercise Android Files and Package Installer on an isolated CI emulator."""
import hashlib
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.dedsec.applauncher"
APK = Path("phone/DedSec-Launcher-3.3.151-ARM.apk")
DEST = "/sdcard/Download/Launcher151.apk"


def adb(*args, check=True):
    return subprocess.run(["adb", *args], stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, timeout=180, check=check).stdout.strip()


def shell(cmd):
    return adb("shell", cmd, check=False)


def nodes():
    raw = shell("uiautomator dump /data/local/tmp/direct.xml >/dev/null 2>&1 && cat /data/local/tmp/direct.xml")
    return list(ET.fromstring(raw).iter("node")) if raw.startswith("<?xml") else []


def panel(items):
    return [(x.get("package"), x.get("text") or x.get("content-desc")) for x in items
            if x.get("text") or x.get("content-desc")][:18]


def tap(x):
    l, t, r, b = map(int, re.findall(r"-?\d+", x.get("bounds")))
    assert l < r and t < b
    print("Tap", x.get("package"), x.get("text") or x.get("content-desc"), flush=True)
    shell(f"input tap {(l+r)//2} {(t+b)//2}")
    time.sleep(1)


def metadata():
    return shell("dumpsys package " + PKG)


def installed():
    return "package:" in shell("pm path "+PKG)


def fingerprint(info):
    values = {}
    for key in ["userId", "appId", "firstInstallTime", "ceDataInode"]:
        m = re.search(r"\b" + key + r"=([^\r\n]+)" if key=="firstInstallTime"
                      else r"\b" + key + r"=(\d+)", info)
        if m:
            values[key] = m[1].strip()
    assert "firstInstallTime" in values and ("userId" in values or "appId" in values), values
    return values


def install_from_files(mode):
    shell("am force-stop "+files)
    print(shell("am start -W -a android.intent.action.VIEW_DOWNLOADS"), flush=True)
    until = time.monotonic() + 90
    selected = 0
    shell("logcat -c")
    confirmed = False
    last = []
    while time.monotonic() < until:
        items = nodes()
        view = panel(items)
        if view and view != last:
            print(view, flush=True)
            last = view
        for x in items:
            text = x.get("text","").lower()
            pkg = x.get("package","")
            if x.get("enabled") != "true":
                continue
            if pkg == files and text in ("launcher151.apk","launcher151") and selected < 6:
                item=next((a for a in items if a.get("resource-id","").endswith(":id/item_root")),x)
                print("Select", selected, item.attrib, x.attrib, flush=True)
                l,t,r,b=map(int,re.findall(r"-?\d+",item.get("bounds")))
                X,Y=(l+r)//2,(t+b)//2
                if selected==0:
                    shell(f"input touchscreen swipe {X} {Y} {X} {Y} 100")
                elif selected==1:
                    shell(f"input mouse tap {X} {Y}; input mouse tap {X} {Y}")
                elif selected==2:
                    shell("input keyevent KEYCODE_TAB KEYCODE_MOVE_END KEYCODE_DPAD_CENTER")
                elif selected==3:
                    shell("am start -W -a android.intent.action.VIEW -d content://com.android.externalstorage.documents/document/primary%3ADownload -t vnd.android.document/directory")
                elif selected==4:
                    tap(x)
                else:
                    shell(f"input touchscreen swipe {X} {Y} {X} {Y} 100")
                selected += 1
                time.sleep(3)
                print(shell("logcat -d | grep -Ei 'ActivityTaskManager: START|DocumentsUI|PackageInstaller|launcher151|Permission Denial' | grep -vE 'Dumper|AccessibilityNode' | tail -10"))
                break
            if "packageinstaller" not in pkg:
                continue
            if text in ("install", "update") and x.get("class")=="android.widget.Button":
                assert selected, "Must originate in Files"
                tap(x)
                confirmed = True
                break
            if text in ("app not installed.", "app not installed") or "invalid" in text:
                raise RuntimeError(view)
            if text=="done" and confirmed:
                tap(x)
                break
        if confirmed and "versionName=3.3.151" in metadata():
            break
        time.sleep(1)
    info = metadata()
    assert selected and confirmed and "versionName=3.3.151" in info, (mode,last)
    assert "versionCode=171 " in info
    assert "primaryCpuAbi="+abi in info, [s for s in info.splitlines() if "primaryCpuAbi" in s]
    print(mode, "installed", fingerprint(info), flush=True)
    activity = shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "+PKG+"/.HomeActivity")
    print(activity, flush=True)
    assert "Status: ok" in activity
    time.sleep(5)
    assert shell("pidof "+PKG).strip(), "Launcher process exited"
    assert PKG in shell("dumpsys window | grep mCurrentFocus"), panel(nodes())
    print("PASS", mode, "via Files and Android installer, HOME opened", flush=True)


assert shell("getprop ro.kernel.qemu")=="1"
assert not installed(), "Expected an empty emulator"
abis = shell("getprop ro.product.cpu.abilist").split(",")
abi = next((a for a in abis if a in ("arm64-v8a","armeabi-v7a")),None)
print("Android",shell("getprop ro.build.version.sdk"),"ABIs",abis,flush=True)
assert abi, "This emulator does not support ARM"
files = shell("cmd package resolve-activity --brief -a android.intent.action.VIEW_DOWNLOADS").splitlines()[-1].split("/")[0]
assert files in ("com.google.android.documentsui","com.android.documentsui"), files
# Allow only the system Files app as the source on this disposable emulator.
# Both Android confirmation prompts must still be handled by the test.
print(shell("appops set "+files+" REQUEST_INSTALL_PACKAGES allow"))
for attempt in range(5):
    adb("wait-for-device")
    print(shell("df -h /data /sdcard; mkdir -p /sdcard/Download"))
    out=adb("push",str(APK),DEST,check=False)
    print(out,flush=True)
    if shell("stat -c %s "+DEST)==str(APK.stat().st_size):break
    time.sleep(6)
else: raise RuntimeError("Failed to transfer the exact signed APK into Downloads")
assert shell("sha256sum "+DEST).split()[0] == hashlib.sha256(APK.read_bytes()).hexdigest()
shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://"+DEST)
try:
    install_from_files("fresh installation")
    # Reset this isolated emulator to the last release. No removal or reset
    # occurs between recording the older package identity and tapping Update.
    assert "Success" in adb("uninstall",PKG)
    assert "Success" in adb("install","--no-streaming","old.apk")
    before=metadata()
    assert "versionName=3.3.150" in before
    identity=fingerprint(before)
    print("Before upgrade",identity,flush=True)
    time.sleep(2)
    install_from_files("upgrade from 3.3.150")
    assert fingerprint(metadata())==identity
    print("PASS update preserved Android app identity and original install time",flush=True)
except Exception:
    print(shell("dumpsys window | grep mCurrentFocus"))
    print(shell("logcat -d | grep -Ei 'INSTALL_FAILED|FATAL EXCEPTION|PackageInstallerSession|PackageManager:|Permission Denial|AndroidRuntime: .*Exception' | tail -50"))
    raise
