#!/usr/bin/env python3
"""Real Android UI/feature checks against installed bilingual debug APKs.

Uses adb and Android's own accessibility hierarchy; no app test hooks, secrets,
private devices, automated exploitation, or external scanners. All network tests
are read-only and bounded; TCP checks target emulator loopback port 1 only.
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path("/tmp/native-android-feature-qa")
OUT.mkdir(parents=True, exist_ok=True)
RESULTS = []
APP_LAUNCHER = "com.dedsec.applauncher"
APP_NETWORK = "com.dedsec.network"
CHECK_TIMEOUT = 24
DUMP_COUNTER = 0

class TestFailure(RuntimeError):
    pass

def adb(*args: str, timeout=45, check=True) -> str:
    command = ["adb", *map(str, args)]
    p = subprocess.run(command, capture_output=True, timeout=timeout)
    output = p.stdout.decode("utf-8", errors="replace")
    if check and p.returncode:
        raise TestFailure(
            "adb returned %d for %s: %s"
            % (p.returncode, " ".join(command[:5]), p.stderr.decode("utf-8", errors="replace")[-450:])
        )
    return output

def device_snapshot() -> tuple[ET.Element, str]:
    global DUMP_COUNTER
    DUMP_COUNTER += 1
    error = None
    for _ in range(6):
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/window.xml", timeout=32)
            xml = adb("exec-out", "cat", "/sdcard/window.xml", timeout=20)
            root = ET.fromstring(xml)
            if root.tag != "hierarchy":
                raise ValueError("Unexpected Android UI hierarchy")
            # Android 16 Google-APIs emulator occasionally shows an ANR from
            # com.android.systemui immediately after boot. Retry its own UI
            # instead of treating that unrelated system process as our app.
            if "System UI isn't responding" in xml or "System UI is not responding" in xml:
                choices=[n for n in root.iter("node")
                         if n.attrib.get("text","").casefold().strip()=="wait"]
                if choices:
                    where=node_bounds(choices[0])
                    if where:
                        adb("shell","input","tap",str(where[0]),str(where[1]))
                        print("[EMULATOR] Dismissed transient System UI ANR with Wait",flush=True)
                        time.sleep(3)
                        continue
            return root, xml
        except (ValueError, ET.ParseError, TestFailure, subprocess.TimeoutExpired) as exc:
            error = exc
            time.sleep(1)
    raise TestFailure("Unable to inspect Android screen: %s" % error)

def elements(root: ET.Element):
    return list(root.iter("node"))

def display_text(el: ET.Element) -> str:
    return el.attrib.get("text", "") + " " + el.attrib.get("content-desc", "")

def node_bounds(el: ET.Element):
    coords = list(map(int, re.findall(r"\d+", el.attrib.get("bounds", ""))))
    if len(coords) != 4:
        return None
    left, top, right, bottom = coords
    if right <= left or bottom <= top:
        return None
    return (left + right) // 2, (top + bottom) // 2, coords

def pick(root: ET.Element, needle: str, exact=False, classname=None):
    matches = []
    for e in elements(root):
        if classname and e.attrib.get("class") != classname:
            continue
        text = display_text(e).strip().casefold()
        normalized = needle.casefold()
        if needle and (text == normalized if exact else normalized in text):
            if node_bounds(e):
                matches.append(e)
        elif not needle and classname and node_bounds(e):
            matches.append(e)
    return matches[0] if matches else None

def assert_visible(needle: str, timeout=CHECK_TIMEOUT, exact=False):
    end = time.monotonic() + timeout
    observed = []
    while time.monotonic() < end:
        root, _ = device_snapshot()
        match = pick(root, needle, exact)
        if match is not None:
            return match
        observed = [display_text(n).strip()[:65] for n in elements(root) if display_text(n).strip()][:30]
        time.sleep(0.5)
    raise TestFailure("Text not visible %r. Screen: %s" % (needle, observed))

def tap(needle: str = "", exact=False, classname=None):
    root, _ = device_snapshot()
    match = pick(root, needle, exact=exact, classname=classname)
    if match is None:
        raise TestFailure("No clickable coordinates for %r / %r" % (needle, classname))
    x, y, _ = node_bounds(match)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.5)
    return match

def long_tap(needle: str):
    e = assert_visible(needle)
    x, y, _ = node_bounds(e)
    adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
    time.sleep(0.7)

def key(*names: str):
    adb("shell", "input", "keyevent", *names)
    time.sleep(0.3)

def launch(package: str):
    adb("shell", "am", "force-stop", package)
    activity = ".HomeActivity" if package == APP_LAUNCHER else ".MainActivity"
    output = adb("shell", "am", "start", "-W", "-n", package + "/" + activity)
    if "Status: ok" not in output:
        raise TestFailure("Launch failed: " + output[-400:])
    time.sleep(1.3)

def screenshot(name: str):
    try:
        content = subprocess.run(["adb", "exec-out", "screencap", "-p"],
                                 capture_output=True, timeout=20, check=True).stdout
        (OUT / (name + ".png")).write_bytes(content)
        root, xml = device_snapshot()
        (OUT / (name + ".xml")).write_text(xml, encoding="utf-8")
    except Exception as exc:
        print("[SCREENSHOT] unavailable %s: %s" % (name, exc), flush=True)

def case(name, fn, optional=False):
    print("[TEST] " + name, flush=True)
    try:
        fn()
        RESULTS.append({"name": name, "status": "PASS"})
        print("[PASS] " + name, flush=True)
    except Exception as exc:
        status = "SKIP" if optional else "FAIL"
        RESULTS.append({"name": name, "status": status, "reason": str(exc)[:500]})
        print("[%s] %s: %s" % (status, name, exc), flush=True)
        screenshot("failed-" + str(len(RESULTS)).zfill(2))

def edit_text(new_text: str, position=0):
    root, _ = device_snapshot()
    edits = [e for e in elements(root) if e.attrib.get("class") == "android.widget.EditText"
             and node_bounds(e)]
    if len(edits) <= position:
        raise TestFailure("Expected text field %d, found %d" % (position, len(edits)))
    x, y, _ = node_bounds(edits[position])
    adb("shell", "input", "tap", str(x), str(y))
    # Delete old text with Android key events. No shell clipboard injection.
    key("KEYCODE_MOVE_END")
    adb("shell", "input", "keyevent", *(["KEYCODE_DEL"] * 72))
    if new_text:
        adb("shell", "input", "text", new_text)
    key("KEYCODE_BACK")
    time.sleep(0.3)

def app_laucher_tests():
    launch(APP_LAUNCHER)
    assert_visible("DedSec apps")
    tap("App inspector", exact=True)
    assert_visible("Launch, inspect and manage your apps")
    assert_visible("Ελληνικά")
    screenshot("launcher-english")
    tap("Ελληνικά", exact=True)
    assert_visible("Εκκίνηση, έλεγχος και διαχείριση εφαρμογών")
    assert_visible("Ανανέωση")
    screenshot("launcher-greek")
    tap("English", exact=True)
    assert_visible("Launch, inspect and manage your apps")
    edit_text(APP_NETWORK)
    assert_visible(APP_NETWORK, timeout=18)

    tap("DedSec's Network", exact=True)
    assert_visible("Detailed app report")
    tap("Detailed app report")
    assert_visible("APPLICATION REPORT", timeout=25)
    assert_visible("Signing SHA-256", timeout=12)
    screenshot("launcher-report")
    tap("Close", exact=True)

    # Re-open on the same installed test app and exercise the real document UI.
    tap("DedSec's Network", exact=True)
    tap("Export APK / split ZIP")
    assert_visible("SAVE", timeout=25, exact=True)  # File picker may animate in slowly.
    screenshot("launcher-export-picker")
    tap("Save", exact=True)
    assert_visible("Android App Launcher", timeout=16)
    apk_name = APP_NETWORK + ".apk"
    saved_apk = subprocess.run(
        ["adb", "exec-out", "cat", "/sdcard/Download/" + apk_name],
        capture_output=True, timeout=25)
    if saved_apk.returncode != 0 or len(saved_apk.stdout) < 1024 or not saved_apk.stdout.startswith(b"PK\x03\x04"):
        raise TestFailure("APK export did not produce a valid-looking ZIP/APK in Downloads")
    print("[EVIDENCE] Saved full APK: %s, %d bytes" % (apk_name, len(saved_apk.stdout)), flush=True)

def network_spinner(choice: str):
    """Select a tool by visible native dropdown item, scrolling the list if needed."""
    root, _ = device_snapshot()
    spinner = pick(root, "", classname="android.widget.Spinner")
    if spinner is None:
        raise TestFailure("Spinner not present")
    x, y, _ = node_bounds(spinner)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.4)
    for attempt in range(7):
        root, _ = device_snapshot()
        item = pick(root, choice, exact=True)
        if item is not None:
            x, y, _ = node_bounds(item)
            adb("shell", "input", "tap", str(x), str(y))
            time.sleep(0.4)
            assert_visible(choice, timeout=8, exact=True)
            return
        adb("shell", "input", "swipe", "580", "1310", "580", "530", "370")
        time.sleep(0.2)
    key("KEYCODE_BACK")
    raise TestFailure("Could not select tool from Android spinner: " + choice)

def current_network_result(root: ET.Element):
    """Read output text specifically from the TextView inside the scroll panel."""
    for node in elements(root):
        if node.attrib.get("class") == "android.widget.ScrollView":
            for child in node.iter("node"):
                if child is not node and child.attrib.get("class") == "android.widget.TextView":
                    return child.attrib.get("text", "")
    return ""

def wait_network_result(required: str, timeout=25):
    deadline = time.monotonic() + timeout
    latest = ""
    while time.monotonic() < deadline:
        root, _ = device_snapshot()
        latest = current_network_result(root)
        if "Check failed:" in latest or "Αποτυχία ελέγχου:" in latest:
            raise TestFailure("Diagnostic returned an error: " + latest[:230])
        if required.casefold() in latest.casefold():
            return latest
        time.sleep(0.4)
    raise TestFailure("Expected actual output %r, got %r" % (required, latest[:230]))

def run_diagnostic(choice: str, target: str, required: str, requires_confirmation=False, timeout=22):
    network_spinner(choice)
    if target is not None:
        edit_text(target, 0)
    tap("Run check", exact=True)
    if requires_confirmation:
        assert_visible("Continue", timeout=8, exact=True)
        tap("Continue", exact=True)
    return wait_network_result(required, timeout)

def network_tests():
    launch(APP_NETWORK)
    assert_visible("Network diagnostics for systems you own or administer")
    assert_visible("Local network interfaces")
    screenshot("network-english")
    tap("Ελληνικά", exact=True)
    assert_visible("Διαγνωστικά δικτύου για συστήματα που διαχειρίζεσαι")
    assert_visible("Αποθήκευση TXT")
    screenshot("network-greek")
    tap("English", exact=True)
    assert_visible("Network diagnostics for systems you own or administer")

    run_diagnostic("Local network interfaces", None, "Local interfaces")
    run_diagnostic("IPv4 subnet calculator", "192.168.10.42/24", "Network: 192.168.10.0")
    assert_visible("Broadcast: 192.168.10.255")
    screenshot("network-subnet")

    tap("Save as TXT", exact=True)
    time.sleep(1.5)
    root, _ = device_snapshot()
    texts = [display_text(e).strip() for e in elements(root)]
    if not any(any(t in text.casefold() for t in ["save", "documents", "downloads", "recent"])
               for text in texts):
        raise TestFailure("TXT document picker did not appear: " + str(texts[:25]))
    screenshot("network-save-picker")
    tap("Save", exact=True)
    assert_visible("Run check", timeout=18)
    names = adb("shell", "ls", "-1", "/sdcard/Download")
    report_files = [x.strip() for x in names.splitlines() if x.strip().startswith("DedSecNetwork-")
                    and x.strip().endswith(".txt")]
    if not report_files:
        raise TestFailure("TXT report missing from Downloads after save")
    result_txt = adb("exec-out", "cat", "/sdcard/Download/" + report_files[-1])
    if "Network: 192.168.10.0" not in result_txt:
        raise TestFailure("Saved TXT is missing calculated subnet content")
    print("[EVIDENCE] Saved TXT report contains subnet: " + report_files[-1], flush=True)

    run_diagnostic("DNS lookup (A / AAAA)", "localhost", "DNS: localhost")
    run_diagnostic("Reverse DNS", "127.0.0.1", "PTR:")
    run_diagnostic("TCP port reachability", "127.0.0.1", "TCP reachability on",
                   requires_confirmation=True)

    # Reachability of outside services varies by the hosted Android emulator;
    # the tests below record that limitation separately from offline features.
    online = [
        ("HTTP response headers", "example.com", "HTTP "),
        ("TLS certificate", "example.com", "TLS: "),
        ("Public IP (ipify)", None, "Public IPv4:"),
        ("Domain registration (RDAP)", "example.com", "RDAP: "),
        ("Website title and CMS hints", "example.com", "CMS hints"),
        ("HTTPS security headers", "example.com", "HSTS ("),
        ("robots.txt viewer", "example.com", "GET https://example.com/robots.txt"),
        ("Same-site homepage links", "example.com", "Same-site links (homepage only)"),
    ]
    for choice, target, expected in online:
        case("Network online: " + choice,
             lambda c=choice, t=target, e=expected: run_diagnostic(c, t, e, timeout=24),
             optional=True)

    def data_sample():
        network_spinner("Small download sample (512 KiB)")
        tap("Run check", exact=True)
        assert_visible("Mobile data usage", timeout=8)
        tap("Continue", exact=True)
        wait_network_result("Estimated throughput:", timeout=22)
        screenshot("network-download-sample")
    case("Network optional download sample (512 KiB)", data_sample, optional=True)

def main():
    # Verify clean install was done by the preceding smoke script.
    packages = adb("shell", "pm", "list", "packages")
    for package in [APP_LAUNCHER, APP_NETWORK]:
        if "package:" + package not in packages:
            raise TestFailure("Missing preinstalled APK: " + package)

    scope = sys.argv[1] if len(sys.argv) > 1 else "all"
    if scope == "modules":
        def launcher_integrated_catalog():
            launch(APP_LAUNCHER)
            assert_visible("DedSec apps")
            tap("DedSec apps", exact=True)
            assert_visible("DedSec's Network")
            assert_visible("Devices Finder")
            assert_visible("Simple Websites Creator")
            screenshot("integrated-module-catalog")
            # A combined launcher must NOT require or trigger an APK installer.
            # Android package activities are compiled directly into this APK.
            packages=adb("shell","pm","list","packages")
            print("[INTEGRATION] Standalone packages may also exist, but are not needed",flush=True)
        case("Integrated launcher: original source-module catalog visible",launcher_integrated_catalog)
        modules=[
            ("DedSec Network","DedSec's Network","com.dedsec.network.MainActivity"),
            ("ButSystem","ButSystem","com.dedsec.butsystem.MainActivity"),
            ("Connections","Connections","com.dedsec.connections.MainActivity"),
            ("Dead Man's Switch","Dead Man's Switch","com.dedsec.deadmansswitch.MainActivity"),
            ("DedSec Server","DedSec's Server","com.dedsec.server.MainActivity"),
            ("Devices Finder","Devices Finder","com.dedsec.devicesfinder.MainActivity"),
            ("Digital Footprint","Digital Footprint Finder","com.dedsec.digitalfootprint.MainActivity"),
            ("Websites Creator","Simple Websites Creator","com.dedsec.webcreator.MainActivity"),
        ]
        for title,label,activity in modules:
            def run_module(comp=activity,key=title,caption=label):
                # Source activities are intentionally NOT exported. Only their own
                # launcher process can open them, never the adb shell UID.
                launch(APP_LAUNCHER)
                assert_visible("DedSec apps")
                tap("DedSec apps",exact=True)
                chosen=None
                for attempt in range(9):
                    root,xml=device_snapshot()
                    chosen=pick(root,caption,classname="android.widget.Button")
                    if chosen:break
                    adb("shell","input","swipe","460","1250","460","540","350")
                    time.sleep(0.3)
                if chosen is None:
                    raise TestFailure("No embedded module button visible: "+caption)
                x,y,_=node_bounds(chosen)
                adb("shell","input","tap",str(x),str(y))
                time.sleep(7 if key in ("ButSystem","Dead Man's Switch") else 4)
                pid=adb("shell","pidof",APP_LAUNCHER,check=False).strip()
                if not pid:
                    raise TestFailure("Integrated app process terminated opening "+key)
                activities=adb("shell","dumpsys","activity","activities",timeout=22,check=False)
                if comp not in activities:
                    raise TestFailure("Requested source Activity did not open: "+key)
                root,xml=device_snapshot()
                texts=[display_text(n).strip() for n in elements(root) if display_text(n).strip()]
                bad=("Start failed:", "Initialization failed:", "FATAL EXCEPTION")
                if any(any(marker in value for marker in bad) for value in texts):
                    raise TestFailure("Embedded module initialization error: "+str(texts[-10:]))
                if not texts:
                    raise TestFailure("No usable UI after opening "+key)
                screenshot("source-module-"+comp.split(".")[-2].lower())
            case("Source integrated, opened from launcher UI: "+title,run_module)
    elif scope == "updates":
        def updater_ui():
            launch(APP_LAUNCHER)
            assert_visible("DedSec apps")
            tap("Customize", exact=True)
            assert_visible("Repository updates", timeout=18)
            assert_visible("Automatic daily update checks (local midnight)")
            assert_visible("Wi-Fi only: ON")
            assert_visible("Check repository now")
            screenshot("launcher-updates-default")
            tap("Check repository now")
            assert_visible("Last checked:",timeout=30)
            screen,xml=device_snapshot()
            if "No new version published" not in xml and "latest published" not in xml:
                # The public feed might not be reachable inside an emulator;
                # a clear network failure must not crash the launcher.
                if "Update check failed" not in xml:
                    raise TestFailure("Unexpected updater state: "+xml[-350:])
            screenshot("launcher-repository-check")
            jobs=adb("shell","dumpsys","jobscheduler",timeout=22,check=False)
            if "com.dedsec.applauncher" not in jobs:
                raise TestFailure("No launcher background update job registered")
        case("Updater: auto midnight scheduling, Wi-Fi policy, manual public feed check and settings status",updater_ui)
    elif scope == "home":
        def home_checks():
            launch(APP_LAUNCHER)
            assert_visible("DedSec apps")
            assert_visible("Customize")
            assert_visible("All apps")
            screenshot("home-launcher")
            tap("Customize", exact=True)
            assert_visible("Text size")
            assert_visible("Grid columns")
            assert_visible("Grid rows")
            assert_visible("Black butterfly wallpaper")
            assert_visible("White butterfly wallpaper")
            adb("shell","input","swipe","470","1200","470","460","390")
            assert_visible("Set as default launcher",timeout=25)
            screenshot("home-customization")
        case("HOME: grid, drawer, settings, wallpaper options and default role entry", home_checks)
    elif scope == "focused":
        case("Launcher: bilingual UI, offline report and completed APK file export",
             app_laucher_tests)
        def validate_rdap():
            launch(APP_NETWORK)
            assert_visible("Network diagnostics for systems you own or administer")
            result = run_diagnostic("Domain registration (RDAP)", "example.com",
                                    "RDAP: example.com", timeout=32)
            if "example.com" not in result.lower():
                raise TestFailure("RDAP result did not identify the requested domain")
            screenshot("network-rdap")
        case("Network RDAP redirect and JSON parsing", validate_rdap, optional=True)
    elif scope == "all":
        case("Launcher: bilingual UI, offline permission report and export picker", app_laucher_tests)
        case("Network: bilingual UI, local IP/subnet, TXT picker, DNS and loopback TCP",
             network_tests)
    else:
        raise SystemExit("Unknown test scope; choose 'all', 'home', 'updates', 'modules' or 'focused'")
    (OUT / "results.json").write_text(json.dumps(RESULTS, ensure_ascii=False, indent=2), encoding="utf-8")
    passes = sum(x["status"] == "PASS" for x in RESULTS)
    fails = sum(x["status"] == "FAIL" for x in RESULTS)
    skips = sum(x["status"] == "SKIP" for x in RESULTS)
    print("[FEATURE SUMMARY] PASS=%d FAIL=%d UNVERIFIED=%d" % (passes, fails, skips), flush=True)
    # Skipped online tests are not claimed as verified.
    if fails:
        raise SystemExit(1)

if __name__ == "__main__":
    main()
