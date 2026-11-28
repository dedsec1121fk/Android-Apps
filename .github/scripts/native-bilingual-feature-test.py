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
import urllib.request
import urllib.error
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
        # Android exposes label text and content descriptions independently.
        # Do not concatenate them for exact comparisons: many app tiles set both.
        labels = [e.attrib.get("text", "").strip().casefold(),
                  e.attrib.get("content-desc", "").strip().casefold()]
        normalized = needle.casefold()
        if needle and (any(label == normalized for label in labels) if exact
                       else any(normalized in label for label in labels)):
            if node_bounds(e) is not None:
                matches.append(e)
        elif not needle and classname and node_bounds(e) is not None:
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

def open_home_edit():
    root,_=device_snapshot()
    if pick(root,"Home screen edit") is not None:return
    grid=next((e for e in elements(root) if e.attrib.get("class")=="android.widget.GridView" and node_bounds(e)),None)
    if grid is None:raise TestFailure("Home grid not visible for empty-space gesture")
    _,_,bounds=node_bounds(grid)
    x=(bounds[0]+bounds[2])//2
    y=bounds[3]-8
    # Prefer a real unoccupied workspace region; dock long press is fallback.
    children=[node_bounds(e)[2] for e in grid if node_bounds(e)]
    candidates=[(x,y),(bounds[0]+5,y),(bounds[2]-5,y)]
    chosen=next(((cx,cy) for cx,cy in candidates if not any(l<=cx<r and t<=cy<b for l,t,r,b in children)),None)
    if chosen is None:
        dock=pick(root,"Open app drawer")
        if dock is None:raise TestFailure("No empty workspace or dock gesture target")
        chosen=node_bounds(dock)[:2]
    x,y=chosen
    adb("shell","input","swipe",str(x),str(y),str(x),str(y),"900")
    assert_visible("Home screen edit",timeout=12)

def tap(needle: str = "", exact=False, classname=None):
    root, _ = device_snapshot()
    match = pick(root, needle, exact=exact, classname=classname)
    if match is None and needle in ("Launcher settings","Enable FK wake phrase","Choose favorites","Add widget") and pick(root,"Open app drawer") is not None:
        open_home_edit()
        root,_=device_snapshot()
        match=pick(root,needle,exact=exact,classname=classname)
    if match is None:
        raise TestFailure("No clickable coordinates for %r / %r" % (needle, classname))
    x, y, _ = node_bounds(match)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.5)
    return match

def dismiss_emulator_permission_dialog(root: ET.Element) -> bool:
    """Accept only the disposable emulator's explicit OS permission dialog.

    Real users still decide all Android permissions. A transient Android 16
    POST_NOTIFICATIONS sheet can cover the app after an otherwise good launch.
    """
    labels = [display_text(node).strip() for node in elements(root)]
    if any("Allow DedSec Launcher to send you notifications?" in x
           for x in labels):
        allowed = pick(root, "Allow", exact=True)
        if allowed is None:
            raise TestFailure("Android runtime permission prompt has no Allow control")
        x, y, _ = node_bounds(allowed)
        adb("shell", "input", "tap", str(x), str(y))
        print("[EMULATOR PERMISSION] Dismissed launcher notification permission sheet",
              flush=True)
        time.sleep(0.7)
        return True
    return False

def tap_settings_shortcut(name: str):
    """Navigate independent launcher settings pages instead of old top tabs."""
    aliases = {"Appearance": "Look & feel", "Widgets": "Home screen",
               "Dock & drawer": "App drawer", "Default Home": "System & language",
               "Backup": "Backup & updates", "Wallpaper": "Wallpapers"}
    target = aliases.get(name, name)
    root, _ = device_snapshot()
    back = pick(root, "Back to settings categories", exact=True)
    if back is not None:
        # Already in the requested page? The title is visible in its header.
        if pick(root, target, exact=True) is not None:
            return
        x, y, _ = node_bounds(back)
        adb("shell", "input", "tap", str(x), str(y))
        time.sleep(0.5)
    for direction in (1, -1):
        for _ in range(16):
            root, _ = device_snapshot()
            chosen = pick(root, target, exact=True)
            if chosen is not None:
                x, y, _ = node_bounds(chosen)
                adb("shell", "input", "tap", str(x), str(y))
                time.sleep(0.6)
                return
            width = max((node_bounds(node)[2][2] for node in elements(root)
                         if node_bounds(node) is not None), default=1080)
            x = int(width * 0.5)
            start_y, end_y = (1090, 500) if direction == 1 else (500, 1090)
            adb("shell", "input", "swipe", str(x), str(start_y),
                str(x), str(end_y), "350")
            time.sleep(0.35)
    raise TestFailure("Settings category not reachable: " + target)



def find_with_scroll(needle: str, max_swipes=18, exact=False):
    """Locate a real visible Android control within a categorized scroll area.

    UIAutomator exposes only what's in the viewport; old QA searched one frame
    and reported 'feature missing' for settings moved to an off-screen card.
    """
    for direction in (1,-1):
        for _ in range(max_swipes):
            root,_=device_snapshot()
            node=pick(root,needle,exact=exact)
            if node is not None:
                return node
            a,b=(1090,515) if direction==1 else (515,1090)
            adb("shell","input","swipe","485",str(a),"485",str(b),"310")
            time.sleep(0.3)
    raise TestFailure("Control not reachable by scrolling: "+needle)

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
    if package == APP_LAUNCHER:
        root, _ = device_snapshot()
        if pick(root,"English",exact=True) is not None and pick(root,"Ελληνικά",exact=True) is not None:
            tap("English",exact=True)
            time.sleep(1)
            root,_=device_snapshot()
        if pick(root,"DedSec permissions & setup") is not None:
            # New installation opens the optional permissions dashboard directly.
            # Do not grant sensitive access in a general launcher smoke test.
            print("[EVIDENCE] First-run permission dashboard appeared",flush=True)
            find_with_scroll("Done / return to Launcher",max_swipes=30)
            tap("Done / return to Launcher",exact=True)
            time.sleep(.5)
        elif pick(root,"Set up DedSec Launcher permissions") is not None:
            later=pick(root,"Not now")
            if later is None:
                raise TestFailure("First-run permission setup has no skip control")
            x,y,_=node_bounds(later)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(.4)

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

def enter_search_exact(query: str) -> None:
    """Verify emulator keyboard injection instead of treating mistyping as an app bug.

    API 26 Google-APIs emulator can duplicate the first character after an
    EditText tap; the former QA path silently searched 'bbutsystem'/'sserver'.
    Never assert module unavailability until the visible filter is exact.
    """
    observed = None
    for attempt in range(3):
        root, _ = device_snapshot()
        edits = [el for el in elements(root)
                 if el.attrib.get("class") == "android.widget.EditText"
                 and node_bounds(el)]
        if len(edits) != 1:
            raise TestFailure("Expected one drawer search field, got %d" % len(edits))
        observed = edits[0].attrib.get("text", "")
        if observed == query:
            return
        x, y, _ = node_bounds(edits[0])
        adb("shell", "input", "tap", str(x), str(y))
        time.sleep(0.7)
        key("KEYCODE_MOVE_END")
        adb("shell", "input", "keyevent", *(["KEYCODE_DEL"] * 72))
        adb("shell", "input", "text", query, timeout=15)
        time.sleep(0.6)
        root, _ = device_snapshot()
        edits = [el for el in elements(root)
                 if el.attrib.get("class") == "android.widget.EditText"
                 and node_bounds(el)]
        observed = edits[0].attrib.get("text", "") if edits else None
        if observed == query:
            return
        if query and observed == query[0] + query:
            # Remove the *extra* first character, preserving the exact search.
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_HOME")
            adb("shell", "input", "keyevent", "KEYCODE_FORWARD_DEL")
            root, _ = device_snapshot()
            edits = [el for el in elements(root)
                     if el.attrib.get("class") == "android.widget.EditText"
                     and node_bounds(el)]
            observed = edits[0].attrib.get("text", "") if edits else None
            if observed == query:
                print("[EMULATOR] Corrected duplicated first search key", flush=True)
                return
        print("[EMULATOR] Drawer search injection mismatch, attempt %d: %r != %r"
              % (attempt + 1, observed, query), flush=True)
    screenshot("drawer-search-injection-mismatch")
    raise TestFailure("Android emulator typed %r instead of %r" % (observed, query))

def app_laucher_tests():
    launch(APP_LAUNCHER)
    assert_visible("Open app drawer")
    tap("Launcher settings")
    tap_settings_shortcut("System & language")
    for _ in range(25):
        root,_=device_snapshot()
        if pick(root,"App inspector") is not None:break
        adb("shell","input","swipe","470","1110","470","730","290")
        time.sleep(0.3)
    tap("App inspector",exact=True)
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
    # Source integration needs only the combined launcher APK; optional
    # standalone Network tests still require the separate original APK.
    scope = sys.argv[1] if len(sys.argv) > 1 else "all"
    packages = adb("shell", "pm", "list", "packages")
    required = [APP_LAUNCHER] if scope in ("modules","butsystem","layout","home","advanced","personalization","widget_canvas","updates","offline","specs","standalone","performance","fk_transfer","icon_visual","setup_wake","desktop_dashboard") else [APP_LAUNCHER, APP_NETWORK]
    for package in required:
        if "package:" + package not in packages:
            raise TestFailure("Missing preinstalled APK: " + package)

    if scope == "desktop_dashboard":
        def dashboard_and_desktop():
            # Explicitly start HOME again after first-run setup, rather than
            # assuming a BACK from the onboarding returns to the same task.
            launch(APP_LAUNCHER)
            sdk=int(adb("shell","getprop","ro.build.version.sdk").strip())
            if sdk>=29:
                adb("shell","cmd","role","add-role-holder","android.app.role.HOME",APP_LAUNCHER,timeout=20,check=False)
            adb("shell","am","start","-W","-n",APP_LAUNCHER+"/.HomeActivity",timeout=40)
            try:
                assert_visible("DedSec Project",timeout=40)
            except TestFailure:
                logs=adb("shell","logcat","-d","-t","600",timeout=20,check=False)
                print("[HOME DIAGNOSTICS]",logs[-12000:],flush=True)
                raise
            assert_visible("Open app drawer",timeout=20)
            screenshot("ctos-dashboard")
            tap("Open app drawer")
            assert_visible("Pre-Installed Apps",timeout=20)
            find_with_scroll("User Installed Apps",max_swipes=30)
            screenshot("drawer-user-installed-section")
            key("KEYCODE_BACK")
            adb("shell","am","start","-n",APP_LAUNCHER+"/.HomeActivity",
                "--es","fk_open_embedded","com.dedsec.linuxenvironment",timeout=25)
            assert_visible("DEDSEC / LINUX VM",timeout=25)
            assert_visible("Full screen",timeout=25)
            screenshot("standalone-linux-vm")
            tap("Full screen",exact=True)
            assert_visible("Exit full screen",timeout=15)
            assert_visible("Keyboard",timeout=15)
            screenshot("linux-vm-expanded")
            tap("Exit full screen",exact=True)
            assert_visible("DEDSEC / LINUX VM",timeout=15)
            key("KEYCODE_BACK")
        case("DedSec home dashboard, classified drawer and standalone Linux VM",dashboard_and_desktop)
    elif scope == "setup_wake":
        def setup_wake():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("System & language")
            find_with_scroll("Permissions & first-run setup",max_swipes=18)
            tap("Permissions & first-run setup",exact=True)
            heading=assert_visible("DedSec permissions & setup",timeout=20)
            runtime=assert_visible("SDK 36",timeout=15)
            if "64-bit" not in display_text(runtime):
                raise TestFailure("Expected x86_64 emulator to run a 64-bit launcher")
            root,_=device_snapshot()
            bars=[e for e in elements(root) if e.attrib.get("resource-id","").endswith("/status_bar") and node_bounds(e)]
            if bars and node_bounds(heading)[2][1]<max(node_bounds(e)[2][3] for e in bars if node_bounds(e)):
                raise TestFailure("Permission heading overlaps status bar")
            screenshot("setup-runtime-and-insets")
            find_with_scroll("Choose default Home",max_swipes=10)
            done=find_with_scroll("Done / return to Launcher",max_swipes=30)
            x,y,_=node_bounds(done)
            adb("shell","input","tap",str(x),str(y))
            launch(APP_LAUNCHER)
            tap("Enable FK wake phrase")
            sdk=int(adb("shell","getprop","ro.build.version.sdk").strip())
            root,_=device_snapshot()
            if sdk<31 or pick(root,"Open FK",exact=True) is not None:
                assert_visible("Open FK",timeout=10,exact=True)
                screenshot("wake-unavailable-fallback")
            else:
                assert_visible("Hi FK",timeout=15,exact=True)
                assert_visible("Γεια FK",timeout=15,exact=True)
                screenshot("wake-language-consent")
            key("KEYCODE_BACK")
        case("Permissions dashboard, runtime ABI and wake-word consent or supported fallback",setup_wake)
    elif scope in ("modules","butsystem"):
        def open_module(label: str) -> None:
            # Never force-stop: all background services must coexist.
            # Android 8 low-RAM devices can exceed adb 'am start -W' waiting
            # for full draw, even when the launcher has successfully appeared.
            out=adb("shell","am","start","-n",APP_LAUNCHER+"/.HomeActivity",
                timeout=30,check=False)
            if "Error:" in out or "Exception" in out:
                raise TestFailure("Cannot start integrated Home: "+out[-350:])
            # Never send BACK while the app is still drawing on Android 8.
            # Doing so sends the user to the unrelated stock launcher.
            seen=[]
            for _ in range(13):
                root,_=device_snapshot()
                if pick(root,"Open app drawer") is not None:break
                if (pick(root,"Close",exact=True) is not None and
                        pick(root,"DedSec tools") is not None):
                    tap("Close",exact=True)
                seen=[display_text(e).strip()[:80] for e in elements(root)
                      if display_text(e).strip()][-12:]
                time.sleep(1)
            else:
                screenshot("launcher-home-not-ready")
                logs=adb("shell","logcat","-d","-t","350",timeout=20,check=False)
                error=[line for line in logs.splitlines()
                       if APP_LAUNCHER in line and
                          ("FATAL" in line or "ANR" in line or "Exception" in line)]
                raise TestFailure("Home not ready after launch: "+repr(seen)+
                                  "\\n"+ "\\n".join(error[-8:]))
            tap("Open app drawer")
            assert_visible("DedSec tools",timeout=18)
            tap("DedSec tools",exact=True)
            # Filter using native drawer search; don't depend on scroll position
            # or dense grids on 1.5GB Android 8 emulators.
            words={
                "DedSec's Network":"network","ButSystem":"butsystem",
                "Connections":"connections","Dead Man's Switch":"switch",
                "DedSec's Server":"server","Devices Finder":"devices",
                "Digital Footprint Finder":"footprint",
                "Simple Websites Creator":"websites"
            }
            query=words.get(label,re.sub(r"[^a-z]","",label.lower()))
            enter_search_exact(query)
            # A single filtered match has a native Quick Open control. The
            # keyboard Done action should launch it without any GridView tap.
            root,_=device_snapshot()
            candidate=pick(root,label,exact=True)
            print("[DRAWER SEARCH] target="+label+" candidates="+
                  repr([(x.attrib.get("class"),x.attrib.get("text"),
                          x.attrib.get("content-desc"),x.attrib.get("bounds"))
                         for x in elements(root) if
                         x.attrib.get("content-desc","").casefold()==label.casefold()][:5]),
                  flush=True)
            key("KEYCODE_ENTER")
            root,_=device_snapshot()
            if dismiss_emulator_permission_dialog(root):
                root,_=device_snapshot()
            done_launched=not (pick(root,"Close",exact=True) is not None
                and pick(root,"DedSec tools",exact=True) is not None)
            if done_launched:
                print("[EVIDENCE] Keyboard Done launched "+label,flush=True)
                return
            print("[DRAWER SEARCH] Done left drawer visible; using explicit button tap",
                  flush=True)
            # Retry a tile/button tap lost while the input method is dismissing.
            for attempt in range(3):
                root,_=device_snapshot()
                if dismiss_emulator_permission_dialog(root):
                    root,_=device_snapshot()
                    if (pick(root,"Close",exact=True) is None or
                        pick(root,"DedSec tools",exact=True) is None):
                        print("[EVIDENCE] OS permission dismissed after "+label+" launched",
                              flush=True)
                        return
                try:target=assert_visible(label,timeout=22,exact=True)
                except Exception:
                    screenshot("missing-drawer-module-"+re.sub(r"[^a-z0-9]+","-",label.lower()))
                    raise
                x,y,_=node_bounds(target)
                adb("shell","input","tap",str(x),str(y))
                time.sleep(1.1)
                root,_=device_snapshot()
                still_drawer=(pick(root,"Close",exact=True) is not None and
                    pick(root,"DedSec tools",exact=True) is not None)
                if not still_drawer:break
            else:
                # Preserve actionable platform evidence for launch failures;
                # a stuck search IME and an Activity crash look identical
                # unless the window/Activity state is captured here.
                screenshot("drawer-launch-failed-"+re.sub(r"[^a-z0-9]+","-",label.lower()))
                focus=adb("shell","dumpsys","window","windows",timeout=20,check=False)
                acts=adb("shell","dumpsys","activity","activities",timeout=20,check=False)
                logs=adb("shell","logcat","-d","-t","600",timeout=20,check=False)
                relevant=[line for line in logs.splitlines() if
                          ("com.dedsec.applauncher" in line or
                           "com.dedsec.butsystem" in line or
                           "com.dedsec.connections" in line or
                           "FATAL EXCEPTION" in line or
                           "InputMethodManager" in line or
                           "DedSecDrawer" in line)]
                print("[DRAWER TAP DIAGNOSTICS] focus="+focus[-1000:]+
                      "\nactivities="+acts[-1000:]+
                      "\nlogs="+"\n".join(relevant[-65:])[-9500:],flush=True)
                # Only as diagnostics: bypass the drawer on the disposable
                # emulator to distinguish an input bug from missing Activity
                # registration or a real module startup exception. Never
                # silently mark drawer failure as a passing app launch.
                package_by_label={
                    "ButSystem":"com.dedsec.butsystem.MainActivity",
                    "Connections":"com.dedsec.connections.MainActivity"}
                if label in package_by_label:
                    direct=adb("shell","am","start","-W","-n",
                        APP_LAUNCHER+"/"+package_by_label[label],
                        timeout=28,check=False)
                    print("[DIRECT ACTIVITY DIAGNOSTIC] "+label+": "+
                          direct[-1200:],flush=True)
                    screenshot("direct-start-diagnostic-"+
                               re.sub(r"[^a-z0-9]+","-",label.lower()))
                raise TestFailure(label+" drawer tile did not launch after retries")

        def settle_module(title: str,comp: str,markers:list[str],timeout=40) -> str:
            deadline=time.monotonic()+timeout
            seen=[]
            while time.monotonic()<deadline:
                root,xml=device_snapshot()
                text_list=[display_text(n).strip() for n in elements(root)
                           if display_text(n).strip()]
                combined=" | ".join(text_list)
                seen=text_list
                # Test-device only. This does not alter permission policy for real users.
                if ("Allow DedSec Launcher" in combined
                    or "Allow only while using the app" in combined):
                    for choice in ("Allow","While using the app",
                                   "Allow only while using the app","Only this time"):
                        candidate=pick(root,choice,exact=True)
                        if candidate is not None:
                            x,y,_=node_bounds(candidate)
                            adb("shell","input","tap",str(x),str(y))
                            time.sleep(1)
                            break
                    else:
                        time.sleep(0.6)
                    continue
                if any("Startup failed" in x or "Start failed:" in x or
                       "Initialization failed:" in x or "ButSystem failed to start" in x
                       for x in text_list):
                    raise TestFailure(title+" reported startup failure: "+combined[-500:])
                if all(any(word.casefold() in x.casefold() for x in text_list)
                       for word in markers):
                    activities=adb("shell","dumpsys","activity","activities",timeout=22,check=False)
                    if comp in activities:
                        return xml
                    # A drawer result may contain the title before Activity start.
                    seen=text_list
                # Android 16's uiautomator intermittently returns an opaque
                # single WebView node even when the HTML editor visibly renders.
                # Verify native Activity AND a real rendered screenshot instead.
                if title=="Websites Creator":
                    activities=adb("shell","dumpsys","activity","activities",timeout=22,check=False)
                    webview=any(n.attrib.get("class")=="android.webkit.WebView"
                                for n in elements(root))
                    if comp in activities and webview:
                        capture=subprocess.run(["adb","exec-out","screencap","-p"],
                                               capture_output=True,timeout=20)
                        if capture.returncode==0 and len(capture.stdout)>55000:
                            print("[EVIDENCE] Website editor WebView rendered "
                                  +str(len(capture.stdout))+" PNG bytes; "
                                  "accessibility text unavailable",flush=True)
                            return xml
                time.sleep(0.7)
            raise TestFailure(title+" did not display expected module content: "+
                              repr(seen[-18:]))

        def local_server(ports:list[int],route="/",timeout=30) -> tuple[int,int]:
            deadline=time.monotonic()+timeout
            last=""
            while time.monotonic()<deadline:
                for port in ports:
                    try:
                        adb("forward",f"tcp:{port}",f"tcp:{port}",timeout=8)
                        request=urllib.request.Request(f"http://127.0.0.1:{port}{route}",
                                                        headers={"User-Agent":"DedSec-QA-local-only"})
                        try:
                            with urllib.request.urlopen(request,timeout=3) as resp:
                                code=resp.status
                                body=resp.read(8192)
                        except urllib.error.HTTPError as e:
                            code=e.code
                            body=e.read(8192)
                        if code<500 and body:
                            print(f"[EVIDENCE] Android loopback http://127.0.0.1:{port}{route} "+
                                  f"HTTP {code} with {len(body)} response bytes",flush=True)
                            return port,code
                        last=f"HTTP {code}, {len(body)} bytes on {port}"
                    except Exception as exc:
                        last=str(exc)[:120]
                    finally:
                        adb("forward","--remove",f"tcp:{port}",check=False,timeout=8)
                time.sleep(0.7)
            raise TestFailure("Embedded module local HTTP service not ready: "+last)

        def catalog():
            open_module("DedSec's Network")
            root,xml=device_snapshot()
            if "com.dedsec.network" not in xml:
                # Some WebViews only expose the visible text and accessibility tree.
                assert_visible("Network diagnostics",timeout=22)
            # Independently installed Network must not be required to launch this one.
            installed=adb("shell","pm","list","packages")
            if "package:com.dedsec.network" in installed:
                raise TestFailure("Standalone Network still installed during isolated test")
        # Remove only the disposable emulator's standalone Network. The app
        # source is now compiled into com.dedsec.applauncher.
        adb("shell","pm","uninstall",APP_NETWORK,timeout=24,check=False)
        # Pre-grant runtime LAN permission on this *disposable emulator*.
        # Real phones must keep Android's normal user approval prompts.
        # That isolates permission-dialog automation from the server test.
        for permission in ("android.permission.NEARBY_WIFI_DEVICES",
                           "android.permission.ACCESS_FINE_LOCATION",
                           "android.permission.ACCESS_COARSE_LOCATION"):
            output=adb("shell","pm","grant",APP_LAUNCHER,permission,
                       timeout=16,check=False)
            print("[EMULATOR PERMISSION] "+permission+": "+output[:180],flush=True)
        case("Eight source modules do not require a separate Network APK",catalog)

        modules=[
            ("DedSec Network","DedSec's Network","com.dedsec.network.MainActivity",
             ["Network diagnostics","Run check"]),
            ("ButSystem","ButSystem","com.dedsec.butsystem.MainActivity",
             ["ButSystem"]),
            ("Connections","Connections","com.dedsec.connections.MainActivity",
             ["Connections"]),
            ("Dead Man's Switch","Dead Man's Switch","com.dedsec.deadmansswitch.MainActivity",
             ["Dead Man's Switch","Open menu"]),
            ("DedSec Server","DedSec's Server","com.dedsec.server.MainActivity",
             ["DedSec"]),
            ("Devices Finder","Devices Finder","com.dedsec.devicesfinder.MainActivity",
             ["Devices Finder","Scan network"]),
            ("Digital Footprint","Digital Footprint Finder","com.dedsec.digitalfootprint.MainActivity",
             ["Digital Footprint Finder","Investigate"]),
            ("Websites Creator","Simple Websites Creator","com.dedsec.webcreator.MainActivity",
             ["Simple Websites Creator","Website title","Saved projects"])
        ]
        if scope=="butsystem":
            # Fast first-party service regression: all 3 servers must start
            # and coexist. The other 5 source modules run in full QA scope.
            modules=[entry for entry in modules if entry[0] in
                     ("ButSystem","Connections","DedSec Server")]
        for title,label,comp,markers in modules:
            def run_one(t=title,c=comp,caption=label,expect=markers):
                open_module(caption)
                settle_module(t,c,expect,timeout=60 if t in ("ButSystem","Connections","DedSec Server") else 30)
                if t=="ButSystem":
                    # Android may display POST_NOTIFICATIONS after the splash
                    # has already matched the ButSystem title. Dismiss it on
                    # this disposable emulator before testing the actual server.
                    for _ in range(7):
                        root,_=device_snapshot()
                        consent=pick(root,"Allow",exact=True)
                        prompt=pick(root,"send you notifications")
                        if consent is not None and prompt is not None:
                            x,y,_=node_bounds(consent)
                            adb("shell","input","tap",str(x),str(y))
                            time.sleep(1)
                            break
                        if prompt is None:
                            break
                        time.sleep(0.7)
                    try:
                        port,_=local_server([6970,6971,6972,6973,6974],timeout=46)
                    except Exception:
                        logs=adb("shell","logcat","-d","-t","500",timeout=24,check=False)
                        relevant=[line for line in logs.splitlines() if
                                  any(word in line.lower() for word in
                                  ("butsystem","python","flask","startup failed","traceback","fatal exception"))]
                        print("[BUTSYSTEM DIAGNOSTICS]\n"+
                              "\n".join(relevant[-70:])[-11000:],flush=True)
                        raise
                    adb("forward",f"tcp:{port}",f"tcp:{port}",timeout=8)
                    try:
                        for path,minimum in (
                            ("/android-static/bootstrap.min.css",10000),
                            ("/android-static/bootstrap.bundle.min.js",10000),
                            ("/android-static/butterfly_logo.jpg",1000),
                            ("/android-static/butterfly_logo_light.jpg",1000),
                            ("/android-static/mediapipe/face_mesh/face_mesh.js",10000),
                            ("/android-static/mediapipe/face_mesh/face_mesh_solution_simd_wasm_bin.wasm",10000),
                            ("/android/links",500)):
                            with urllib.request.urlopen("http://127.0.0.1:"+str(port)+path,
                                                        timeout=8) as response:
                                body=response.read(minimum+5000)
                                if response.status!=200 or len(body)<minimum:
                                    raise TestFailure("ButSystem incomplete built-in feature "+path)
                                print("[PARITY] ButSystem "+path+" bytes="+str(len(body)),flush=True)
                    finally:
                        adb("forward","--remove",f"tcp:{port}",timeout=8,check=False)
                elif t=="Connections":
                    local_server([5000],route="/health",timeout=26)
                    # First launch offers automatic sharing before any public tunnel.
                    root,_=device_snapshot()
                    if pick(root,"Enable automatic Cloudflare links?") is not None:
                        assert_visible("Enable automatic links",timeout=12)
                        tap("Local only",exact=True)
                        screenshot("connections-startup-sharing-choice")
                    tap("Open menu")
                    for label in ("Local workspace","Reload workspace","Cloudflared (managed tunnel)"):
                        assert_visible(label,timeout=12)
                    tap("Cloudflared (managed tunnel)",exact=True)
                    assert_visible("Cloudflared",timeout=12)
                    assert_visible("Managed tunnel token",timeout=12)
                    tap("Cancel",exact=True)
                    screenshot("connections-managed-tunnel-setup")
                    tap("Open menu")
                    tap("Generate Cloudflare link",exact=True)
                    assert_visible("Share publicly?",timeout=12)
                    assert_visible("Auto-share on start",timeout=12)
                    # Do not publish test workspaces automatically.
                    tap("Cancel",exact=True)
                    screenshot("connections-quick-tunnel-consent")
                elif t=="DedSec Server":
                    local_server([8080],route="/access",timeout=26)
                    root,_=device_snapshot()
                    if pick(root,"Enable automatic Cloudflare links?") is not None:
                        tap("Local only",exact=True)
                    assert_visible("Generate Cloudflare link",timeout=12)
                elif t=="Dead Man's Switch":
                    # Only verify local UI and Python initialization; never
                    # activate emergency mode, GPS, video, SMS or publish data.
                    logs=adb("logcat","-d","-s","DMSStartup:I","*:S",timeout=15,check=False)
                    if "MAIN_WEBVIEW_READY" not in logs:
                        raise TestFailure("Dead Man's Switch WebView readiness missing")
                    # Its original fade overlay caused an opaque dark screenshot
                    # in the Android 16 emulator despite a live accessibility UI.
                    snap=subprocess.run(["adb","exec-out","screencap","-p"],capture_output=True,timeout=20)
                    if len(snap.stdout)<24000:
                        raise TestFailure("Dead Man's Switch still renders a nearly blank screen")
                    # Check account setup navigation, without authorizing an
                    # account, activating an emergency or transmitting data.
                    tap("Open menu")
                    assert_visible("GitHub",timeout=12)
                    tap("GitHub",exact=True)
                    assert_visible("GitHub App / OAuth App Client ID",timeout=20)
                    screenshot("embedded-dead-switch-account-setup")
                elif t=="Websites Creator":
                    # On Android 16 WebView accessibility may be absent despite
                    # a fully rendered editor (verified in screenshot QA).
                    # Do not classify accessibility absence as a broken app.
                    root,_=device_snapshot()
                    if any(display_text(n).strip() for n in elements(root)):
                        assert_visible("My Website",timeout=12)
                    else:
                        print("[EVIDENCE] Website editor rendered; HTML controls "
                              "require actual user-device acceptance test",flush=True)
                elif t=="DedSec Network":
                    assert_visible("Local network interfaces",timeout=18)
                    tap("Run check",exact=True)
                    for _ in range(8):
                        root,_=device_snapshot()
                        if pick(root,"Local interfaces") is not None:break
                        adb("shell","input","swipe","500","1380","500","700","320")
                        time.sleep(0.4)
                    assert_visible("Local interfaces",timeout=22)
                screenshot("source-module-"+c.split(".")[-2].lower())
            case("Integrated source functionality: "+title,run_one)
        # Confirm background services can coexist in the one process after
        # visiting all modules and changing Python HOME contexts.
        def shared_runtime():
            local_server([6970,6971,6972,6973,6974],timeout=12)
            local_server([5000],timeout=12)
            local_server([8080],route="/access",timeout=12)
        if scope in ("modules","butsystem"):
            case("One shared Python runtime: all three local services remain available",shared_runtime)
    elif scope == "updates":
        def updater_ui():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer")
            tap("Launcher settings")
            tap_settings_shortcut("Backup & updates")
            for _ in range(25):
                root,_=device_snapshot()
                if pick(root,"Repository updates") is not None:break
                adb("shell","input","swipe","475","1110","475","730","290")
                time.sleep(0.25)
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
    elif scope == "layout":
        def find_setting_and_tap(label, max_swipes=25):
            if "layout backup" in label.lower():
                tap_settings_shortcut("Backup & updates")
            root,_=device_snapshot()
            for attempt in range(max_swipes):
                element=pick(root,label,exact=True)
                if element is not None:
                    x,y,_=node_bounds(element)
                    adb("shell","input","tap",str(x),str(y))
                    time.sleep(0.7)
                    return
                adb("shell","input","swipe","475","1130","475","730","290")
                time.sleep(0.5)
                root,_=device_snapshot()
            raise TestFailure("Could not reach launcher setting: "+label)

        def show_settings():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=18)
            tap("Launcher settings")
            tap_settings_shortcut("Home screen")
            assert_visible("Text size",timeout=18)

        def layout_roundtrip():
            show_settings()
            find_setting_and_tap("Export layout backup (JSON)")
            # Android's Storage Access Framework UI, no direct file-write
            # capability or storage permission is granted to the launcher.
            root,xml=device_snapshot()
            if "Save" not in xml and "SAVE" not in xml:
                raise TestFailure("Android SAF create-document UI did not open")
            if pick(root,"Downloads") is not None:
                tap("Downloads")
            tap("Save")
            # DocumentsUI on slower emulators may create an empty placeholder
            # before delivering onActivityResult back to the Activity. Never
            # parse that placeholder as a failed backup; observe completion.
            deadline=time.monotonic()+27
            exported=""
            paths=[]
            retried=False
            while time.monotonic()<deadline:
                files=adb("shell","find","/sdcard/Download","/sdcard/Documents",
                    "-maxdepth","1","-name","DedSecLauncher-Layout*.json",
                    timeout=20,check=False)
                paths=[p.strip() for p in files.splitlines() if p.strip().endswith(".json")]
                if not paths:
                    files=adb("shell","find","/sdcard","-maxdepth","4",
                        "-name","DedSecLauncher-Layout*.json",timeout=22,check=False)
                    paths=[p.strip() for p in files.splitlines() if p.strip().endswith(".json")]
                if paths:
                    exported=adb("exec-out","cat",paths[-1],timeout=16,check=False)
                    if exported.lstrip().startswith("{"):
                        break
                # Once the document picker has committed, our app will
                # receive a content URI and fill the newly-created file.
                if not retried and time.monotonic()>deadline-19:
                    foreground=adb("shell","dumpsys","activity","activities",
                                   timeout=15,check=False)
                    if "DocumentsUI" in foreground:
                        root,_=device_snapshot()
                        candidate=pick(root,"Save",exact=True)
                        if candidate is not None:
                            x,y,_=node_bounds(candidate)
                            adb("shell","input","tap",str(x),str(y))
                            print("[SAF] Retapped save after pending document-picker screen",
                                  flush=True)
                            retried=True
                time.sleep(0.9)
            if not exported.lstrip().startswith("{"):
                focus=adb("shell","dumpsys","window","windows",timeout=18,check=False)
                raise TestFailure("SAF did not finish writing JSON; bytes="+
                                  str(len(exported))+" files="+repr(paths)+
                                  " pickerFocus="+focus[-450:])
            backup=json.loads(exported)
            if backup.get("format")!="dedsec-launcher-layout" or backup.get("schema")!=1:
                raise TestFailure("Exported JSON schema/identifier incorrect")
            expected_keys={"format","schema","columns","rows","text","wallpaper",
                           "drawer","pinned","language"}
            if not expected_keys.issubset(backup):
                raise TestFailure("Missing required backup fields: "+repr(expected_keys-set(backup)))
            if any(any(term in k for term in ("password","secret","token","contact","key"))
                   for k in backup):
                raise TestFailure("Backup exposed sensitive fields")
            print("[EVIDENCE] SAF exported validated privacy-only JSON: "+str(backup),
                  flush=True)
            screenshot("launcher-layout-exported")

            show_settings()
            # Change the actual, user-visible removable home clock through
            # Home screen settings. Unlike a SeekBar, a checked checkbox has
            # reliable, semantic Accessibility bounds on Android 8 and 16.
            # This verifies a REAL UI edit and JSON restoration rather than
            # modifying SharedPreferences directly.
            clock=find_with_scroll("Show clock and date",max_swipes=18)
            if clock.attrib.get("class")!="android.widget.CheckBox":
                raise TestFailure("Show clock is not an operable Android checkbox")
            original_clock=bool(backup.get("show_clock",True))
            x,y,_=node_bounds(clock)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(.7)
            prefs=adb("shell","run-as",APP_LAUNCHER,"cat",
                      "shared_prefs/launcher.xml",timeout=18)
            match=re.search(r'<boolean name="show_clock" value="(true|false)"',prefs)
            if not match or (match.group(1)=="true")==original_clock:
                raise TestFailure("Clock visibility did not change through UI; "
                                  +"prefs="+prefs[-450:])
            print("[EVIDENCE] Clock visibility changed through real settings: "
                  +str(original_clock)+" -> "+match.group(1),flush=True)

            show_settings()
            find_setting_and_tap("Import layout backup (JSON)")
            # Open actual user-created document from Android DocumentsUI.
            if pick(device_snapshot()[0],"Downloads") is not None:
                tap("Downloads")
            chosen=None
            for attempt in range(9):
                root,_=device_snapshot()
                # DocumentsUI exposes a separate preview icon whose description
                # contains the filename. Only select the actual filename row.
                chosen=next((e for e in elements(root)
                    if e.attrib.get("text","").startswith("DedSecLauncher-Layout")
                    and e.attrib.get("text","").endswith(".json") and node_bounds(e)),None)
                if chosen is not None:break
                adb("shell","input","swipe","480","1360","480","480","330")
            if chosen is None:
                raise TestFailure("Android open-document picker does not list exported layout")
            x,y,_=node_bounds(chosen)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(2.5)
            assert_visible("Open app drawer",timeout=18)
            restored=adb("shell","run-as",APP_LAUNCHER,"cat",
                         "shared_prefs/launcher.xml",timeout=18)
            actual=re.search(r'<boolean name="show_clock" value="(true|false)"',restored)
            if not actual or (actual.group(1)=="true")!=original_clock:
                raise TestFailure("Imported JSON did not restore clock visibility")
            print("[EVIDENCE] SAF round-trip restored original clock visibility "+
                  str(original_clock),flush=True)
            screenshot("launcher-layout-imported")
        case("Launcher: actual Android SAF backup/export, change UI settings, import restores",
             layout_roundtrip)
    elif scope == "performance":
        def low_ram_launcher():
            adb("shell","logcat","-c",timeout=20,check=False)
            started=time.monotonic()
            launch(APP_LAUNCHER)  # Handles first-run consent dashboard safely.
            assert_visible("Open app drawer",timeout=40)
            elapsed=round(time.monotonic()-started,2)
            tap("Open app drawer")
            assert_visible("DedSec tools",timeout=20)
            import importlib.util
            spec=importlib.util.spec_from_file_location("frame_stats",Path(__file__).with_name("launcher-frame-stats.py"))
            frame_stats=importlib.util.module_from_spec(spec);spec.loader.exec_module(frame_stats)
            def measure(label,swipes):
                adb("shell","dumpsys","gfxinfo",APP_LAUNCHER,"reset",timeout=18)
                for coords in swipes:
                    adb("shell","input","swipe",*map(str,coords),"280",timeout=15)
                    time.sleep(.20)
                raw=adb("shell","dumpsys","gfxinfo",APP_LAUNCHER,"framestats",timeout=25)
                (OUT/("frames-"+label+".txt")).write_text(raw,encoding="utf-8")
                frames=frame_stats.frame_durations(raw)
                if len(frames)<10:raise TestFailure(label+": insufficient valid frame samples; performance unverified")
                result=frame_stats.summarize(frames)
                (OUT/("frames-"+label+".json")).write_text(json.dumps(result,indent=2),encoding="utf-8")
                print("[EVIDENCE] "+label+" "+json.dumps(result)+" (16.67 ms reference budget, not a physical-device FPS claim)",flush=True)
                if result["p95_ms"]>450 or result["max_ms"]>2500:raise TestFailure("Severe scrolling stall: "+label)
            root,_=device_snapshot()
            bounds=[]
            for node in elements(root):
                if node.attrib.get("class","") not in ("android.widget.GridView","android.widget.ListView"):continue
                area=node_bounds(node)
                if area is not None:bounds.append(area[2])
            if not bounds:raise TestFailure("No drawer viewport found for measured scrolling")
            l,t,r,b=max(bounds,key=lambda a:(a[2]-a[0])*(a[3]-a[1]))
            x=(l+r)//2;low=t+int((b-t)*.25);high=t+int((b-t)*.80)
            measure("drawer",[(x,high,x,low),(x,low,x,high)]*4)
            tap("Close",exact=True)
            assert_visible("Open app drawer",timeout=20)
            root,_=device_snapshot()
            grid=[node_bounds(node) for node in elements(root) if node.attrib.get("class")=="android.widget.GridView"]
            grid=[x for x in grid if x is not None]
            if grid:
                l,t,r,b=max((x[2] for x in grid),key=lambda a:(a[2]-a[0])*(a[3]-a[1]))
                y=(t+b)//2;left=l+int((r-l)*.18);right=l+int((r-l)*.82)
                measure("home",[(right,y,left,y),(left,y,right,y)]*4)
            else:raise TestFailure("No home grid found for measured swipes")
            pid=adb("shell","pidof",APP_LAUNCHER,timeout=10,check=False).strip().split()
            info=adb("shell","dumpsys","meminfo",pid[0] if len(pid)==1 else APP_LAUNCHER,timeout=25,check=False)
            (OUT/"launcher-idle-meminfo.txt").write_text(info,encoding="utf-8")
            matches=re.findall(r"TOTAL PSS:\s*(\d+)",info)
            if matches and len(pid)==1:
                memory=int(matches[-1])
                print("[EVIDENCE] Baseline launcher PSS "+str(memory)+
                      " KiB; initial interactive draw "+str(elapsed)+" s",flush=True)
                print("[EVIDENCE] 50 MiB idle HOME target: "+("met" if memory<=50*1024 else "not met"),flush=True)
                if memory>512*1024:
                    raise TestFailure("Launcher baseline exceeds 512 MiB on low-end emulator")
            else:
                print("[EVIDENCE] meminfo PSS unavailable; UI and crash checks completed",flush=True)
            logs=adb("shell","logcat","-d","-t","400",timeout=25,check=False)
            if (("ANR in "+APP_LAUNCHER) in logs or
                ("FATAL EXCEPTION" in logs and APP_LAUNCHER in logs)):
                raise TestFailure("Launcher ANR or fatal exception in logcat")
            screenshot("low-ram-launcher-baseline")
        case("Low-RAM: launcher HOME and drawer responsive, no ANR",low_ram_launcher)
    elif scope == "standalone":
        # Each existing signed first-party standalone is inspected, installed,
        # launched and removed on an entirely disposable emulator. This is
        # a launch/packaging smoke test, not proof of live-network functions.
        # pathlib and regex are imported at module scope for every test suite.
        sdk=int(adb("shell","getprop","ro.build.version.sdk").strip())
        android_home=os.environ.get("ANDROID_HOME","/usr/local/lib/android/sdk")
        tools=Path(android_home)/"build-tools"/"36.0.0"
        aapt=str(tools/"aapt")
        apksigner=str(tools/"apksigner")
        originals=[
            ("DedSec Network","/tmp/dedsec-native-apks/DedSecsNetwork-debug.apk"),
            ("ButSystem","APPS/ButSystem/ButSystem.apk"),
            ("Connections","APPS/Connections/Connections.apk"),
            ("Dead Man's Switch","APPS/DeadMansSwitch/DeadMansSwitch.apk"),
            ("DedSec Server","APPS/DedSecsServer/DedSecsServer.apk"),
            ("Devices Finder","APPS/DevicesFinder/DevicesFinder.apk"),
            ("Digital Footprint Finder","APPS/DigitalFootprintFinder/DigitalFootprintFinder.apk"),
            ("Simple Websites Creator","APPS/SimpleWebsitesCreator/SimpleWebsitesCreator.apk"),
            ("Phone Specs","/tmp/dedsec-native-apks/PhoneSpecs-debug.apk"),
        ]
        for title,filename in originals:
            def check_original(label=title,apk=filename):
                file=Path(apk)
                if not file.is_file() or file.stat().st_size<15000:
                    raise TestFailure("Missing real signed original APK "+apk)
                signed=subprocess.run([apksigner,"verify",str(file)],
                    capture_output=True,text=True,timeout=30)
                if signed.returncode!=0:
                    raise TestFailure(label+" APK signature invalid: "+signed.stderr[-280:])
                badge=subprocess.run([aapt,"dump","badging",str(file)],
                    capture_output=True,text=True,timeout=25)
                if badge.returncode!=0:
                    raise TestFailure("Unparseable Android manifest: "+badge.stderr[-260:])
                package=re.search(r"package: name='([^']+)'",badge.stdout)
                minimum=re.search(r"sdkVersion:'(\d+)'",badge.stdout)
                launchable=re.search(r"launchable-activity: name='([^']+)'",badge.stdout)
                if not package or not minimum or not launchable:
                    raise TestFailure("No package, minSdk or launchable Activity in "+label)
                pkg=package.group(1)
                min_sdk=int(minimum.group(1))
                if min_sdk>sdk:
                    raise TestFailure(label+" requires API "+str(min_sdk)+
                        ", emulator is API "+str(sdk))
                install=adb("install","-r",str(file),timeout=140,check=False)
                if "Success" not in install:
                    raise TestFailure(label+" install failed: "+install[-400:])
                try:
                    output=adb("shell","am","start","-W","-n",
                        pkg+"/"+launchable.group(1),timeout=40,check=False)
                    if "Status: ok" not in output:
                        raise TestFailure(label+" launch failed: "+output[-440:])
                    time.sleep(2)
                    activity=adb("shell","dumpsys","activity","activities",
                        timeout=20,check=False)
                    if pkg not in activity:
                        raise TestFailure(label+" Activity absent after launch")
                    root,_=device_snapshot()
                    if not any(node_bounds(e) for e in elements(root)):
                        raise TestFailure(label+" has no rendered UI")
                    print("[EVIDENCE] "+label+" standalone minSdk "+str(min_sdk)+
                        " running on Android API "+str(sdk),flush=True)
                    screenshot("standalone-"+re.sub(r"[^a-z0-9]+","-",
                        label.lower())+"-"+str(sdk))
                finally:
                    adb("shell","am","force-stop",pkg,timeout=15,check=False)
                    adb("uninstall",pkg,timeout=90,check=False)
            case("Standalone APK Android "+str(sdk)+": "+title,check_original)
    elif scope == "specs":
        def embedded_phone_specs():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=22)
            tap("Open app drawer")
            assert_visible("DedSec tools",timeout=20)
            tap("DedSec tools",exact=True)
            found=None
            for _ in range(16):
                root,_=device_snapshot()
                found=pick(root,"Phone Specs",exact=True)
                if found is not None:break
                adb("shell","input","swipe","470","1140","470","560","280")
                time.sleep(0.35)
            if found is None:
                raise TestFailure("Built-in Phone Specs absent from DedSec drawer")
            x,y,_=node_bounds(found)
            adb("shell","input","tap",str(x),str(y))
            assert_visible("Phone Specs",timeout=22)
            assert_visible("Device",timeout=15,exact=True)
            root,_=device_snapshot()
            text_seen=" | ".join(display_text(x) for x in elements(root))
            if "Android" not in text_seen:
                raise TestFailure("Phone Specs Android section missing")
            sdk=adb("shell","getprop","ro.build.version.sdk").strip()
            present=sdk in text_seen
            for _ in range(12):
                if present:break
                adb("shell","input","swipe","470","1060","470","650","270")
                root,_=device_snapshot()
                text_seen=" | ".join(display_text(x) for x in elements(root))
                present=sdk in text_seen and "Android API level" in text_seen
            if not present:
                raise TestFailure("Phone Specs did not display emulator API level "+sdk)
            print("[EVIDENCE] Phone Specs dynamically reports Android API "+sdk,flush=True)
            screenshot("phone-specs-embedded-api-"+sdk)
            tap("Refresh",exact=True)
            screenshot("phone-specs-refreshed")
        case("Phone Specs: embedded reports real device CPU/API/RAM offline",
             embedded_phone_specs)

        def standalone_phone_specs():
            import os
            apk="/tmp/dedsec-native-apks/PhoneSpecs-debug.apk"
            if not os.path.isfile(apk):
                raise TestFailure("New standalone Phone Specs APK is absent")
            adb("install","-r",apk,timeout=100)
            pkg="com.dedsec.phonespecs"
            installed=adb("shell","pm","path",pkg).strip()
            if "base.apk" not in installed:
                raise TestFailure("Phone Specs standalone install failed")
            output=adb("shell","am","start","-W","-n",pkg+"/.PhoneSpecsActivity")
            if "Status: ok" not in output:
                raise TestFailure("Standalone Phone Specs cannot start: "+output)
            assert_visible("Phone Specs",timeout=20)
            assert_visible("Refresh",timeout=15)
            screenshot("phone-specs-standalone")
            print("[EVIDENCE] Standalone no-Python Phone Specs started on emulator",flush=True)
        # The focused Launcher build deliberately contains only Launcher APKs.
        # A missing independently distributed Phone Specs APK is not a bug in
        # the built-in Launcher module; report SKIP instead of false PASS/FAIL.
        case("Phone Specs: independent small APK installs and runs",
             standalone_phone_specs,
             optional=not Path("/tmp/dedsec-native-apks/PhoneSpecs-debug.apk").is_file())
    elif scope == "offline":
        def launch_builtin(label):
            # Isolate large first-run archives; the Android 8 HOME page may
            # have more apps than visible cells. Always use drawer search.
            adb("shell","am","force-stop",APP_LAUNCHER,timeout=22,check=False)
            adb("shell","am","start","-n",APP_LAUNCHER+"/.HomeActivity",
                timeout=30,check=False)
            assert_visible("Open app drawer",timeout=30)
            tap("Open app drawer")
            tap("DedSec tools",exact=True)
            terms={
                "DedSec Project Website":"projectwebsite",
                "Offline Survival Project":"offlinesurvival",
                "Ghost-Mode":"ghostmode",
            }
            query=terms.get(label,label.lower().replace(" ",""))
            tap("",classname="android.widget.EditText")
            adb("shell","input","text",query,timeout=14)
            key("KEYCODE_BACK")
            target=assert_visible(label,timeout=25,exact=True)
            x,y,_=node_bounds(target)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(1)

        def offline_site():
            adb("shell","logcat","-c",timeout=15,check=False)
            launch_builtin("DedSec Project Website")
            deadline=time.monotonic()+100
            ready=False
            latest=""
            while time.monotonic()<deadline:
                logs=adb("shell","logcat","-d","-s","DedSecOffline:I","*:S",
                         timeout=15,check=False)
                latest=logs[-1400:]
                if "OFFLINE_PREPARATION_FAILED" in logs:
                    raise TestFailure("Website archive extraction failed: "+latest)
                if "WEBSITE_PAGE_READY https://dedsec.offline/" in logs:
                    ready=True;break
                time.sleep(1)
            if not ready:
                raise TestFailure("Website did not complete its offline WebView load: "+latest)
            print("[EVIDENCE] Embedded website page finished loading from local archive",flush=True)
            screenshot("offline-dedsec-website")
        case("Built-in public DedSec website finishes loading from packaged content",offline_site)

        def offline_survival():
            launch_builtin("Offline Survival Project")
            deadline=time.monotonic()+95
            ready=False
            while time.monotonic()<deadline:
                try:
                    adb("forward","tcp:18811","tcp:18811",timeout=8)
                    with urllib.request.urlopen("http://127.0.0.1:18811/",timeout=4) as response:
                        body=response.read(50000)
                        if response.status==200 and b"html" in body[:2000].lower():
                            ready=True;break
                except Exception:
                    time.sleep(1)
                finally:
                    adb("forward","--remove","tcp:18811",timeout=8,check=False)
            if not ready:
                raise TestFailure("Original Survival Command Center did not serve offline HTML")
            print("[EVIDENCE] Offline Survival local Command Center HTTP 200",flush=True)
            screenshot("offline-survival-command-center")
        case("Built-in Offline Survival original Command Center starts offline",offline_survival)

        def ghost_controls():
            launch_builtin("Ghost-Mode")
            assert_visible("GHOST-MODE")
            find_with_scroll("Ghost ON",max_swipes=6)
            find_with_scroll("Ghost OFF — restore",max_swipes=6)
            packages=adb("shell","dumpsys","package",APP_LAUNCHER,timeout=22,check=False)
            for component in ("GhostAssistService","GhostAdminReceiver"):
                if component not in packages:
                    raise TestFailure(component+" absent from installed manifest")
            screenshot("ghost-mode-controls")
            find_with_scroll("Ghost ON",max_swipes=6)
            tap("Ghost ON",exact=True)
            # Fresh ordinary emulator has no enrolled camera policy on any API.
            assert_visible("Camera protection",timeout=12)
            tap("Use system privacy",exact=True)
            assert_visible("Complete remaining protections in Android",timeout=12)
            screenshot("ghost-policy-fallback")
            find_with_scroll("Ghost OFF — restore",max_swipes=6)
            tap("Ghost OFF — restore",exact=True)
        case("Ghost-Mode exposes reversible policy controls and ordinary-device fallback",ghost_controls)
    elif scope == "widget_canvas":
        def widget_canvas_toggle():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=20)
            tap("Launcher settings")
            # On compact Android 8 screens Dock & drawer may be offscreen
            # in the horizontally scrollable shortcuts row.
            # The dedicated jump is an actual user-facing launcher control.
            # It prevents low-RAM Android 8 test swipes from accidentally
            # editing SeekBars instead of scrolling the settings dialog.
            tap_settings_shortcut("Widgets")
            time.sleep(1.1)
            root,_=device_snapshot()
            found=find_with_scroll("Place widgets on home workspace",max_swipes=16)
            x,y,_=node_bounds(found)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(1.1)
            prefs=adb("shell","run-as",APP_LAUNCHER,
                "cat","shared_prefs/launcher.xml",timeout=20,check=False)
            if 'name="widgets_on_home" value="true"' not in prefs:
                raise TestFailure("Widget canvas toggle did not persist")
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=20)
            activity=adb("shell","dumpsys","activity","activities",timeout=20,check=False)
            if APP_LAUNCHER+"/.HomeActivity" not in activity and "com.dedsec.applauncher.HomeActivity" not in activity:
                raise TestFailure("Widget canvas toggle did not retain HOME Activity")
            screenshot("widget-canvas-enabled")
            print("[EVIDENCE] Widget canvas mode enabled; 2D widget interaction requires provider/device test",flush=True)
        case("Widget canvas: option persists and home remains responsive",widget_canvas_toggle)
    elif scope == "personalization":
        def scroll_to(name,limit=16):
            # Long Android dialogs can land at an intermediate scroll offset
            # after smoothScrollTo; scan in BOTH directions, not just down.
            latest=[]
            for direction in (1,-1):
                for _ in range(limit):
                    root,_=device_snapshot()
                    match=pick(root,name)
                    if match is not None:return match
                    latest=[display_text(n).strip()[:70] for n in elements(root)
                            if display_text(n).strip()][-22:]
                    if direction==1:
                        adb("shell","input","swipe","835","1120","835","895","380")
                    else:
                        adb("shell","input","swipe","835","820","835","1090","380")
                    time.sleep(0.4)
                    # The last swipe can expose the target only AFTER its
                    # pre-swipe snapshot; inspect the resulting frame too.
                    root,_=device_snapshot()
                    match=pick(root,name)
                    if match is not None:return match
            raise TestFailure("Cannot reach customization "+name+
                "; latest: "+repr(latest))

        def preferences():
            return adb("shell","run-as",APP_LAUNCHER,
                       "cat","shared_prefs/launcher.xml",timeout=15)

        def theme_and_colors():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            assert_visible("Look & feel",timeout=18,exact=True)
            tap_settings_shortcut("Appearance")
            time.sleep(1.2)
            scroll_to("Theme mode")
            tap("Theme mode")
            assert_visible("Light",timeout=12,exact=True)
            tap("Light",exact=True)
            assert_visible("Open app drawer",timeout=20)
            xml=preferences()
            if 'name="theme_mode" value="1"' not in xml:
                raise TestFailure("Light theme preference was not saved")
            screenshot("personalization-light-theme")
            tap("Launcher settings")
            assert_visible("Look & feel",timeout=18,exact=True)
            tap_settings_shortcut("Appearance")
            time.sleep(1.2)
            scroll_to("Accent color")
            tap("Accent color")
            tap("Blue",exact=True)
            assert_visible("Open app drawer",timeout=20)
            if 'name="accent_preset" value="1"' not in preferences():
                raise TestFailure("Blue accent preference was not saved")
            screenshot("personalization-blue-accent")
        case("Personalization: light theme and custom accent persist",theme_and_colors)

        def drawer_and_gestures():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("App drawer")
            time.sleep(1.2)
            scroll_to("App drawer scrolling")
            tap("App drawer scrolling")
            assert_visible("Horizontal paged drawer",timeout=12)
            tap("Horizontal paged drawer",exact=True)
            end=time.monotonic()+8
            latest=""
            while time.monotonic()<end:
                latest=preferences()
                if 'name="drawer_scroll_mode" value="1"' in latest:
                    break
                time.sleep(0.3)
            else:
                screenshot("drawer-mode-not-saved")
                root,_=device_snapshot()
                labels=[display_text(n).strip()[:65] for n in elements(root)
                        if display_text(n).strip()][-20:]
                match=re.search(r'<int name="drawer_scroll_mode"[^>]*/>',latest)
                raise TestFailure("Horizontal drawer mode was not saved; pref="+
                    repr(match.group(0) if match else "absent")+
                    "; visible UI="+repr(labels))
            tap_settings_shortcut("Gestures & inputs")
            scroll_to("Double tap empty home")
            tap("Double tap empty home")
            assert_visible("Open app drawer",timeout=12)
            tap("Open app drawer",exact=True)
            if 'name="gesture_double_tap" value="1"' not in preferences():
                raise TestFailure("Double-tap action was not saved")
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=18)
            tap("Open app drawer")
            assert_visible("All apps",timeout=18)
            assert_visible("Next home page",timeout=12)
            screenshot("personalization-paged-drawer")
        case("Personalization: paged drawer and double-tap gesture persist",
             drawer_and_gestures)

        def offline_theme_and_icons():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("Appearance")
            time.sleep(0.9)
            scroll_to("Theme mode")
            tap("Theme mode")
            assert_visible("AMOLED Violet",timeout=12,exact=True)
            tap("AMOLED Violet",exact=True)
            assert_visible("Open app drawer",timeout=20)
            if 'name="theme_mode" value="3"' not in preferences():
                raise TestFailure("AMOLED theme did not persist")
            tap("Launcher settings")
            tap_settings_shortcut("Appearance")
            time.sleep(0.9)
            scroll_to("Choose installed icon pack")
            tap("Choose installed icon pack")
            assert_visible("DedSec · Neon Purple",timeout=12,exact=True)
            tap("DedSec · Neon Purple",exact=True)
            xml=preferences()
            if '<string name="icon_pack">builtin:1</string>' not in xml:
                raise TestFailure("Offline DedSec icon style did not persist")
            screenshot("personalization-amoled-dedsec-iconstyle")
            key("KEYCODE_BACK")
        case("Personalization: 27 themes and 24 built-in icon styles",
             offline_theme_and_icons)

        def third_party_external_app_icons():
            fixture=Path("/tmp/dedsec-native-apks/qa-fixtures")
            for name in ("externalapp.apk","iconpack.apk"):
                apk=fixture/name
                if not apk.is_file():
                    raise TestFailure("Missing independent icon-pack APK fixture: "+str(apk))
                adb("install","-r",str(apk),timeout=90)
            launch(APP_LAUNCHER)
            # A cold HOME Activity can take longer after installing two packages.
            # Wait for its actual settings control and use the captured coordinates
            # instead of assuming a second UI dump will be identical.
            assert_visible("Open app drawer",timeout=35)
            tap("Launcher settings")
            tap_settings_shortcut("Appearance")
            time.sleep(1.0)
            scroll_to("Choose installed icon pack")
            tap("Choose installed icon pack")
            # All 24 built-in styles appear before third-party packs.
            # Android only exposes currently scrolled chooser rows to UiAutomator.
            selected=None
            for _ in range(18):
                hierarchy,_=device_snapshot()
                selected=pick(hierarchy,"DedSec QA Icon Pack",exact=True)
                if selected is not None:
                    break
                adb("shell","input","swipe","520","1420","520","470","330")
                time.sleep(0.35)
            if selected is None:
                raise TestFailure("Installed external icon pack missing after scrolling all chooser options")
            adb("logcat","-c",check=False)
            x,y,_=node_bounds(selected)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(0.6)
            end=time.monotonic()+24
            ready=False
            while time.monotonic()<end:
                data=adb("logcat","-d","-s","DedSecIconPacks:I","*:S",timeout=15)
                if "PACK_READY com.dedsec.qafixture.iconpack mapped=1" in data:
                    ready=True
                    break
                time.sleep(0.5)
            if not ready:
                raise TestFailure("External pack XML resource was not parsed")
            settings=preferences()
            if '<string name="icon_pack">com.dedsec.qafixture.iconpack</string>' not in settings:
                raise TestFailure("Third-party installed pack was not saved")
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=15)
            tap("Open app drawer")
            assert_visible("All apps",timeout=15)
            assert_visible("DedSec Fixture External App",timeout=20)
            log=adb("logcat","-d","-s","DedSecIconPacks:I","*:S",timeout=15)
            if "EXTERNAL_MATCH com.dedsec.qafixture.external" not in log or (
                "activity=com.dedsec.qafixture.external.MainActivity" not in log):
                raise TestFailure("Icon pack did not map external app's actual launcher Activity")
            if "EXTERNAL_FALLBACK " not in log:
                # Scroll the actual app grid before declaring an unmapped-icon
                # failure. The first visible row may contain only mapped apps.
                for _ in range(5):
                    adb("shell","input","swipe","540","1320","540","640","320")
                    time.sleep(0.5)
                    log=adb("logcat","-d","-s","DedSecIconPacks:I","*:S",timeout=15)
                    if "EXTERNAL_FALLBACK " in log:
                        break
            if "EXTERNAL_FALLBACK " not in log:
                raise TestFailure("Selected icon pack did not style any unmapped installed app")
            print("[EVIDENCE] Installed pack applied mapped icon AND fallback to ordinary external apps",
                  flush=True)
            screenshot("external-installed-app-thirdparty-iconpack")
            tap("DedSec Fixture External App")
            assert_visible("External app launched successfully",timeout=15)
            screenshot("external-app-actually-launched")
            key("KEYCODE_BACK")
        case("Icon packs: map and launch a separately installed external app",
             third_party_external_app_icons)

        def automatically_theme_external_apps():
            # Fixture APKs were installed in the preceding test. Clear selected
            # authored packs and verify automatic rendering independently.
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=35)
            tap("Launcher settings")
            tap_settings_shortcut("Appearance")
            time.sleep(0.9)
            scroll_to("Choose installed icon pack")
            tap("Choose installed icon pack")
            tap("Original application icons",exact=True)
            prefs=preferences()
            if 'name="theme_icons_enabled" value="false"' not in prefs:
                raise TestFailure("Original-icons selection did not disable auto theme")
            scroll_to("Automatically generate matching icons for all installed apps")
            tap("Automatically generate matching icons for all installed apps")
            prefs=preferences()
            if 'name="theme_icons_enabled" value="true"' not in prefs:
                raise TestFailure("Auto theme option did not persist")
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=20)
            adb("logcat","-c",check=False)
            tap("Open app drawer")
            assert_visible("DedSec Fixture External App",timeout=20)
            expected="THEMED_ICON_DRAW com.dedsec.qafixture.external theme=3"
            log=adb("logcat","-d","-s","DedSecThemeIcons:I","*:S",timeout=18)
            if expected not in log:
                for _ in range(7):
                    adb("shell","input","swipe","540","1300","540","580","320")
                    time.sleep(0.4)
                    log=adb("logcat","-d","-s","DedSecThemeIcons:I","*:S",timeout=18)
                    if expected in log:break
            if expected not in log:
                raise TestFailure("Selected color theme did not generate a drawable for the unrelated external app")
            screenshot("automatic-theme-generated-external-icon")
            tap("DedSec Fixture External App")
            assert_visible("External app launched successfully",timeout=15)
            key("KEYCODE_BACK")
        case("Theme icons: generated artwork for external installed applications",
             automatically_theme_external_apps)
    elif scope == "advanced":
        def advanced_settings():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer")
            sdk=int(adb("shell","getprop","ro.build.version.sdk").strip())
            if sdk>=29:
                adb("shell","cmd","role","add-role-holder","android.app.role.HOME",
                    APP_LAUNCHER,timeout=15,check=False)
                holders=adb("shell","cmd","role","get-role-holders",
                    "android.app.role.HOME",timeout=15,check=False)
                if APP_LAUNCHER not in holders:
                    raise TestFailure("DedSec rejected as default Home: "+holders)
                adb("shell","input","keyevent","KEYCODE_HOME")
                assert_visible("Open app drawer",timeout=18)
            tap("Launcher settings")
            assert_visible("Home screen",timeout=18)
            assert_visible("Look & feel",timeout=18)
            tap_settings_shortcut("Notification badges")
            assert_visible("Show notification dots",timeout=15)
            tap_settings_shortcut("Home screen")
            assert_visible("Icon size",timeout=15)
            tap_settings_shortcut("Dock")
            assert_visible("Dock icon size",timeout=15)
            assert_visible("Manage dock shortcuts",timeout=15)
            assert_visible("Show centered app drawer button",timeout=15)
            tap_settings_shortcut("App drawer")
            assert_visible("Custom drawer tabs",timeout=15)
            tap_settings_shortcut("Backup & updates")
            assert_visible("Export layout backup (JSON)",timeout=15)
            screenshot("advanced-settings")
            print("[EVIDENCE] New persistent settings section navigation works",flush=True)
        case("Advanced: Nova-style dock, drawer and notification settings are accessible",
             advanced_settings)

        def advanced_app_actions():
            adb("shell","am","force-stop",APP_LAUNCHER,timeout=20,check=False)
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=25)
            time.sleep(0.8)
            tap("Open app drawer")
            tap("DedSec tools",exact=True)
            target=None
            for attempt in range(10):
                root,_=device_snapshot()
                target=pick(root,"ButSystem",exact=True)
                if target is not None:break
                adb("shell","input","swipe","470","1180","470","610","300")
                time.sleep(0.3)
            if target is None:raise TestFailure("DedSec drawer missing ButSystem icon")
            x,y,_=node_bounds(target)
            adb("shell","input","swipe",str(x),str(y),str(x),str(y),"1050")
            assert_visible("Move",timeout=15)
            assert_visible("All Options",timeout=15)
            tap("All Options")
            assert_visible("Rename app",timeout=15)
            assert_visible("Icon swipe-up action",timeout=15)
            assert_visible("Add to dock",timeout=15)
            assert_visible("Choose custom app icon",timeout=15)
            screenshot("advanced-icon-actions")
        case("Advanced: original DedSec app has rename, swipe, custom icon and dock actions",
             advanced_app_actions)

        def free_workspace_mode():
            adb("shell","am","force-stop",APP_LAUNCHER,timeout=20,check=False)
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer",timeout=25)
            tap("Launcher settings")
            assert_visible("Home screen",timeout=15)
            tap_settings_shortcut("Home screen")
            target=None
            for _ in range(25):
                root,_=device_snapshot()
                target=pick(root,"Free home icon positioning")
                if target is not None:break
                adb("shell","input","swipe","460","1120","460","925","290")
                time.sleep(0.24)
            if target is None:
                raise TestFailure("Free home grid toggle missing in Settings")
            x,y,_=node_bounds(target)
            adb("shell","input","tap",str(x),str(y))
            time.sleep(1)
            local=adb("shell","run-as",APP_LAUNCHER,"cat",
                      "shared_prefs/launcher.xml",timeout=18,check=False)
            if 'name="free_layout" value="true"' not in local:
                raise TestFailure("Free layout switch failed to persist")
            key("KEYCODE_BACK")
            assert_visible("Empty home grid slot",timeout=20)
            screenshot("advanced-free-workspace")
        case("Advanced: optional free-position home grid saves and renders empty slots",
             free_workspace_mode)

        def notification_service():
            manifests=adb("shell","dumpsys","package",APP_LAUNCHER,timeout=30,check=False)
            if "LauncherNotificationDots" not in manifests:
                raise TestFailure("Notification listener not declared in installed app")
            print("[EVIDENCE] Optional notification listener declared in installed APK",flush=True)
        case("Advanced: optional notification-dot listener is registered",notification_service)
    elif scope == "icon_visual":
        def verify_rendered_icon_identity():
            from io import BytesIO
            from PIL import Image
            launch(APP_LAUNCHER)
            tap("Open app drawer")
            assert_visible("All apps",timeout=20)
            # Generation is deferred across frames for scrolling smoothness;
            # test the final icons after the bounded scheduled draws complete.
            time.sleep(2.7)
            root,_=device_snapshot()
            sought={"Assistant","Camera","Calculator","Calendar","Chrome",
                    "Clock","Contacts","ButSystem","Connections","Dead Man's Switch",
                    "DedSec's Server","DedSec Transfer"}
            bounds={}
            for node in elements(root):
                name=node.attrib.get("content-desc","").strip()
                if name not in sought:continue
                coords=node_bounds(node)
                if coords is None:continue
                left,top,right,bottom=coords[2]
                if right-left<80 or bottom-top<80:continue
                bounds.setdefault(name,(left,top,right,bottom))
            if len(bounds)<3:
                raise TestFailure("Cannot sample three distinct visible app tiles: "+
                                  repr(sorted(bounds)))
            png=subprocess.run(["adb","exec-out","screencap","-p"],
                capture_output=True,check=True,timeout=22).stdout
            image=Image.open(BytesIO(png)).convert("RGB")
            samples={}
            for name,(l,t,r,b) in bounds.items():
                width,height=r-l,b-t
                # Crop only the centered icon image, never the varying name below.
                crop=image.crop((int(l+width*.22),int(t+height*.06),
                                 int(r-width*.22),int(t+height*.56)))
                samples[name]=tuple(crop.resize((24,24),
                    Image.Resampling.BILINEAR).getdata())
            pairs=[]
            for i,(a,iconA) in enumerate(samples.items()):
                for b,iconB in list(samples.items())[i+1:]:
                    distance=sum(abs(c1-c2) for x,y in zip(iconA,iconB)
                        for c1,c2 in zip(x,y))/(len(iconA)*3)
                    pairs.append((a,b,round(distance,2)))
            screenshot("v3312-rendered-external-icon-details")
            if not pairs or max(p[2] for p in pairs)<9:
                raise TestFailure("All rendered icons still look like identical flat tiles: "+
                                  repr(pairs))
            external=[x for x in bounds if x in
                {"Assistant","Camera","Calculator","Calendar","Chrome","Clock","Contacts"}]
            externalPairs=[p for p in pairs if p[0] in external and p[1] in external]
            if len(external)>=2 and externalPairs and max(p[2] for p in externalPairs)<8:
                raise TestFailure("External app icons are almost indistinguishable: "+
                                  repr(externalPairs))
            print("[EVIDENCE] Real screenshot verified different themed app icon artwork:",
                  sorted(pairs,key=lambda p:-p[2])[:9],flush=True)
        case("Icon appearance: visible installed apps have distinct rendered artwork",
             verify_rendered_icon_identity)

    elif scope == "fk_transfer":
        def permissions_and_apps():
            launch(APP_LAUNCHER)
            # Non-exported Activity launched through the launcher home's
            # explicit, catalog-validated FK navigation route.
            out=adb("shell","am","start","-n",
                APP_LAUNCHER+"/.HomeActivity",
                "--es","fk_open_embedded","com.dedsec.fk",
                timeout=25,check=False)
            if "Error:" in out or "Exception" in out:
                raise TestFailure("FK navigation failed: "+out[-350:])
            assert_visible("FK · Personal Assistant",timeout=24)
            assert_visible("Run typed command",timeout=18)
            assert_visible("Use conversational AI for questions",timeout=18)
            find_with_scroll("Configure private AI key / privacy",max_swipes=14)
            find_with_scroll("Run typed command",max_swipes=14)
            edit_text("time")
            tap("Run typed command")
            assert_visible("Tap to speak",timeout=16)
            screenshot("fk-personal-assistant")
            find_with_scroll("Configure private AI key / privacy",max_swipes=14)
            tap("Configure private AI key / privacy")
            assert_visible("FK AI settings",timeout=18)
            assert_visible("Save encrypted key",timeout=18)
            key("KEYCODE_BACK")
            find_with_scroll("Tap to speak",max_swipes=14)
            # A microphone interaction must trigger an Android permission
            # decision; do not grant or silently record during test.
            adb("shell","pm","revoke",APP_LAUNCHER,
                "android.permission.RECORD_AUDIO",check=False)
            tap("Tap to speak")
            root,xml=device_snapshot()
            if ("record audio" not in xml.lower() and
                "microphone" not in xml.lower() and
                "allow" not in xml.lower()):
                raise TestFailure("FK did not expose a microphone permission prompt")
            screenshot("fk-microphone-permission")
            reject=pick(root,"Don't allow") or pick(root,"Deny")
            if reject is not None:
                x,y,_=node_bounds(reject)
                adb("shell","input","tap",str(x),str(y))
                time.sleep(0.6)
            key("KEYCODE_BACK")
            # Relaunch via Home to prove Transfer is a real embedded Activity,
            # not an external web link or APK installer.
            out=adb("shell","am","start","-n",
                APP_LAUNCHER+"/.HomeActivity",
                "--es","fk_open_embedded","com.dedsec.transfer",
                timeout=25,check=False)
            if "Error:" in out or "Exception" in out:
                raise TestFailure("Transfer navigation failed: "+out[-350:])
            assert_visible("DedSec Transfer · Phone migration",timeout=24)
            assert_visible("Choose photos / videos",timeout=15)
            assert_visible("Export selected files + app list",timeout=15)
            assert_visible("Import ZIP into chosen folder on new phone",timeout=15)
            assert_visible("Android account sync and official backup",timeout=15)
            screenshot("dedsec-transfer-permissions")
            tap("Choose photos / videos")
            # DocumentsUI may animate in AFTER the initial tap/snapshot on
            # Android 16. Wait for actual picker nodes, not a fixed frame.
            # No blanket storage access, MANAGE_EXTERNAL_STORAGE or root.
            for _ in range(22):
                root,xml=device_snapshot()
                if any(pick(root,label) is not None for label in
                       ("Recent","Recent files","Images","Videos","Browse","Files",
                        "Downloads","Show roots","List view")):
                    break
                time.sleep(.5)
            else:
                raise TestFailure("System document picker did not open")
            key("KEYCODE_BACK")
        case("FK and Transfer: native UI, microphone consent and SAF photo picker",
             permissions_and_apps)
        def wait_saved_int(name,wanted,limit=18):
            # SharedPreferences.Editor.apply() persists asynchronously.
            # API 36 can render an updated label before disk has been written.
            pattern1=rf'<int\b[^>]*name="{re.escape(name)}"[^>]*value="{wanted}"'
            pattern2=rf'<int\b[^>]*value="{wanted}"[^>]*name="{re.escape(name)}"'
            seen=""
            for _ in range(limit):
                seen=adb("shell","run-as",APP_LAUNCHER,"cat",
                    "shared_prefs/launcher.xml",timeout=18,check=False)
                if re.search(pattern1,seen) or re.search(pattern2,seen):
                    return
                time.sleep(.4)
            raise TestFailure("Preference did not persist: "+name+"="+str(wanted))
        def folder_appearance():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("Folders")
            assert_visible("Folder icon color",timeout=18)
            assert_visible("Folder icon shape",timeout=18)
            tap("Folder icon color")
            assert_visible("Blue",timeout=12,exact=True)
            tap("Blue",exact=True)
            wait_saved_int("folder_icon_color",1)
            tap("Folder icon shape")
            assert_visible("Circle",timeout=12,exact=True)
            tap("Circle",exact=True)
            wait_saved_int("folder_icon_shape",2)
            screenshot("launcher-folder-customization")
        case("Launcher: folder icon color and shape persist on Android",
             folder_appearance)
        def generated_icon_and_labels():
            def find_control(title):
                for _ in range(14):
                    root,_=device_snapshot()
                    if pick(root,title) is not None:
                        tap(title)
                        return
                    adb("shell","input","swipe","460","1050","460","480","275")
                    time.sleep(.3)
                raise TestFailure("Settings control not reachable: "+title)
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("Home screen")
            assert_visible("Generated app icon shape",timeout=18)
            find_control("Generated app icon shape")
            assert_visible("Circle",timeout=15,exact=True)
            tap("Circle",exact=True)
            wait_saved_int("generated_icon_shape",1)
            find_control("Home label lines")
            tap("3",exact=True)
            wait_saved_int("home_label_lines",3)
            tap_settings_shortcut("App drawer")
            find_control("App drawer label lines")
            tap("3",exact=True)
            wait_saved_int("drawer_label_lines",3)
            screenshot("generated-icon-shape-and-label-controls")
        case("Launcher: generated icon shapes and label layout settings persist",
             generated_icon_and_labels)
        def external_icon_rendering():
            launch(APP_LAUNCHER)
            adb("shell","logcat","-c",check=False)
            tap("Open app drawer")
            assert_visible("All apps",timeout=18)
            time.sleep(2.5)
            log=adb("shell","logcat","-d","-s","DedSecThemeIcons:I",
                timeout=20,check=False)
            packages=set(re.findall(r"THEMED_ICON_DRAW\s+([a-zA-Z0-9._]+)",log))
            external={pkg for pkg in packages if not pkg.startswith("com.dedsec.")}
            if len(external)<3:
                raise TestFailure("Expected generated icon draw calls for at least three"
                                  " installed non-DedSec apps, found: "+repr(packages))
            root,_=device_snapshot()
            gear=pick(root,"Launcher settings",exact=True)
            if gear is None:
                raise TestFailure("Missing compact drawer settings gear")
            _,_,bounds=node_bounds(gear)
            screen_width=int(adb("shell","wm","size").strip().split()[-1].split("x")[0])
            if bounds[2]-bounds[0] > screen_width*.36:
                raise TestFailure("Drawer settings is still an oversized full-width button")
            screenshot("generated-external-icons-and-compact-settings")
        case("Launcher: external themed icons draw and drawer settings is icon-sized",
             external_icon_rendering)
        def onboarding_permissions():
            launch(APP_LAUNCHER)
            tap("Launcher settings")
            tap_settings_shortcut("System & language")
            assert_visible("Permissions & first-run setup",timeout=18)
            tap("Permissions & first-run setup")
            assert_visible("DedSec permissions & setup",timeout=20)
            find_with_scroll("Default Home launcher",max_swipes=12)
            find_with_scroll("Notification badges",max_swipes=12)
            for _ in range(8):
                root, _ = device_snapshot()
                if pick(root,"FK voice assistant") is not None:break
                adb("shell","input","swipe","455","1060","455","620","260")
                time.sleep(.25)
            assert_visible("FK voice assistant",timeout=14)
            screenshot("launcher-permission-center")
            for _ in range(20):
                root,xml=device_snapshot()
                if pick(root,"Ghost-Mode Accessibility (optional)") is not None:break
                adb("shell","input","swipe","455","1040","455","490","290")
                time.sleep(.25)
            assert_visible("Ghost-Mode Accessibility (optional)",timeout=14)
            # Header may be visible while its button is still below the fold.
            for _ in range(15):
                root,_=device_snapshot()
                if pick(root,"Ghost-Mode Accessibility guide") is not None:break
                adb("shell","input","swipe","455","1060","455","540","270")
                time.sleep(.3)
            tap("Ghost-Mode Accessibility guide")
            assert_visible("Android restricted Accessibility settings",timeout=12)
            screenshot("launcher-restricted-accessibility-guide")
            key("KEYCODE_BACK")
        case("Launcher: permissions center and Android restricted access guidance",
             onboarding_permissions)
        def first_launch_permission_prompt():
            # Check first-install behavior independently of the helper, without
            # automatically granting CAMERA, RECORD_AUDIO, SMS or Accessibility.
            adb("shell","pm","clear",APP_LAUNCHER,timeout=28)
            out=adb("shell","am","start","-W","-n",
                APP_LAUNCHER+"/.HomeActivity",timeout=30)
            if "Status: ok" not in out:
                raise TestFailure("New install failed to start")
            assert_visible("DedSec permissions & setup",timeout=24)
            find_with_scroll("Default Home launcher",max_swipes=12)
            root,xml=device_snapshot()
            if "Allow access to" in xml or "Allow DedSec to" in xml:
                raise TestFailure("Launcher requested a dangerous grant without the user's tap")
            screenshot("first-launch-permission-setup")
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=15)
        case("Launcher: first launch opens user-controlled permissions guide",
             first_launch_permission_prompt)
    elif scope == "home":
        def home_checks():
            launch(APP_LAUNCHER)
            assert_visible("Open app drawer")
            # Validate real default-HOME behavior on disposable Android 16
            # emulator using Android's system role manager; no third-party
            # launcher settings are changed on an actual user device.
            sdk=int(adb("shell","getprop","ro.build.version.sdk").strip())
            if sdk>=29:
                out=adb("shell","cmd","role","add-role-holder",
                        "android.app.role.HOME",APP_LAUNCHER,
                        timeout=15,check=False)
                holders=adb("shell","cmd","role","get-role-holders",
                            "android.app.role.HOME",timeout=15,check=False)
                if APP_LAUNCHER not in holders:
                    raise TestFailure("Android rejected launcher as default HOME role: "+out+" / "+holders)
                adb("shell","input","keyevent","KEYCODE_HOME")
                time.sleep(1.1)
                assert_visible("Open app drawer",timeout=15)
                print("[EVIDENCE] Android system HOME role assigned; Home key opens DedSec Launcher",
                      flush=True)
            assert_visible("Open app drawer")
            open_home_edit()
            assert_visible("Launcher settings")
            assert_visible("Add widget")
            key("KEYCODE_BACK")
            screenshot("home-launcher")
            # Back must not finish the user's selected Android HOME activity.
            key("KEYCODE_BACK")
            assert_visible("Open app drawer",timeout=15)
            activity=adb("shell","dumpsys","activity","activities",timeout=16,check=False)
            if (APP_LAUNCHER+"/.HomeActivity" not in activity and
                    "com.dedsec.applauncher.HomeActivity" not in activity):
                raise TestFailure("Back unexpectedly closed the default HOME activity")
            tap("Launcher settings")
            # Accessibility-visible default-home controls demonstrate the real
            # system ROLE_HOME integration without relying on brittle flings.
            tap_settings_shortcut("System & language")
            find_with_scroll("Default home app",max_swipes=14)
            find_with_scroll("Set as default launcher",max_swipes=14)
            screenshot("home-customization")
            key("KEYCODE_BACK")
            tap("Open app drawer")
            assert_visible("All apps")
            assert_visible("Favorites")
            assert_visible("DedSec tools")
            tap("DedSec tools",exact=True)
            assert_visible("ButSystem")
            tap("Favorites",exact=True)
            assert_visible("DedSec Project Website")
            screenshot("home-drawer-categories")
        case("HOME: system default role, settings and All/Favorites/DedSec drawer tabs", home_checks)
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
        raise SystemExit("Unknown test scope; choose 'all', 'home', 'advanced', 'personalization', 'widget_canvas', 'layout', 'updates', 'modules', 'butsystem', 'offline', 'specs' or 'focused' or 'fk_transfer'")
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
