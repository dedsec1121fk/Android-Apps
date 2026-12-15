#!/usr/bin/env python3
"""Exercise refresh and persisted Show by on a disposable Android emulator."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = "com.dedsec.fileexplorer"
COMPONENT = PKG + "/.ExplorerActivity"
FIXTURE = "/sdcard/00_DedSecRefreshFixture"
DUMP = "/sdcard/dedsec-explorer-test.xml"

def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=30).strip()

def shell(command):
    return adb("shell", command)

def nodes():
    shell("rm -f " + DUMP)
    shell("uiautomator dump " + DUMP)
    return list(ET.fromstring(shell("cat " + DUMP)).iter("node"))

def wait(predicate, label, timeout=40):
    deadline = time.monotonic() + timeout
    latest = []
    while time.monotonic() < deadline:
        try:
            latest = nodes()
            match = next((node for node in latest if predicate(node)), None)
            if match is not None:
                return match
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(0.5)
    raise AssertionError(label + ": " + str([(n.get("text"), n.get("content-desc"), n.get("class")) for n in latest]))

def tap(predicate, label):
    n = wait(predicate, label)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds", "")))
    shell(f"input tap {(x1+x2)//2} {(y1+y2)//2}")

def text(value):
    return lambda n: n.get("text") == value

def desc(value):
    return lambda n: n.get("content-desc") == value

def start():
    shell("am start -W -n " + COMPONENT)
    wait(desc("Refresh"), "Explorer toolbar")

def enter_fixture():
    tap(text("Main storage"), "Main storage dashboard")
    tap(text("00_DedSecRefreshFixture"), "Fixture folder")

def main():
    assert shell("getprop ro.kernel.qemu") == "1", "Disposable emulator required"
    shell("am force-stop " + PKG)
    shell("pm clear " + PKG)
    shell("appops set " + PKG + " MANAGE_EXTERNAL_STORAGE allow")
    shell("mkdir -p " + FIXTURE)
    shell("rm -f " + FIXTURE + "/created-after-open.txt")
    try:
        start()
        enter_fixture()
        wait(text("Empty folder"), "Initially empty folder")
        shell("touch " + FIXTURE + "/created-after-open.txt")
        tap(desc("Refresh"), "Refresh button")
        wait(text("created-after-open.txt"), "File created after initial folder listing")
        tap(desc("Menu"), "Explorer menu")
        tap(lambda n: (n.get("text") or "").startswith("Show by"), "Show by menu")
        tap(text("Grid"), "Grid choice")
        wait(lambda n: n.get("class") == "android.widget.GridView", "Grid applied")
        shell("am force-stop " + PKG)
        start()
        enter_fixture()
        wait(lambda n: n.get("class") == "android.widget.GridView", "Grid persisted across process restart")
        tap(desc("Menu"), "Explorer menu after restart")
        wait(text("Show by · Grid"), "Saved choice shown in menu")
        print("[PASS] Explorer refresh detects new file; Show by Grid survives force-stop")
        # No root grant or simulated authorization. Verify privileged controls
        # are locked by default and the explicit check remains available.
        shell("am force-stop " + PKG)
        shell("am start -W -n " + COMPONENT + " --ez root_tools true")
        check = wait(text("Check root access"), "Explicit root check")
        assert check.get("enabled") == "true", "Cannot request optional root"
        browse = wait(text("Browse system /"), "Privileged filesystem control")
        assert browse.get("enabled") == "false", "Root-only control unlocked without verified UID 0"
        print("[PASS] Root-only Explorer controls locked without root authorization")
    finally:
        shell("rm -f " + FIXTURE + "/created-after-open.txt")
        shell("rmdir " + FIXTURE + " || true")

if __name__ == "__main__":
    main()
