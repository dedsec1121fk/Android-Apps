#!/usr/bin/env bash
set -euo pipefail
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
pkg=com.dedsec.terminal
apks=("$RUNNER_TEMP"/standalones/DedSec-Terminal-*.apk)
test "${#apks[@]}" -eq 1
adb install --no-streaming -r "${apks[0]}"
timeout 90 adb shell am start -W -n "$pkg/.TerminalActivity"
python3 - <<'PY'
import re, shlex, subprocess, time, xml.etree.ElementTree as ET

def shell(command):
    return subprocess.check_output(["adb","shell",command],timeout=30,text=True)

def hierarchy():
    # A null root during a window transition may leave no XML even when
    # uiautomator returned zero. Discard old data and only retry the read.
    path="/data/local/tmp/terminal-check.xml"
    for attempt in range(4):
        try:
            xml=shell(f"rm -f {path}; uiautomator dump {path} >/dev/null && cat {path}")
            ET.fromstring(xml)
            return xml
        except (ET.ParseError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
            if attempt==3:
                print(shell("dumpsys window | grep mCurrentFocus; logcat -d -t 500 | grep -Ei 'chromium|AndroidRuntime|WebView' | tail -35"),flush=True)
                raise
            time.sleep(.5)

def window():
    for attempt in range(10):
        dump=hierarchy()
        try:
            nodes=list(ET.fromstring(dump).iter("node"))
        except ET.ParseError:
            continue
        nodes=[n for n in nodes if n.get("package")=="com.dedsec.terminal"]
        field=next((n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"),None)
        if field is not None:
            return field,"\n".join(n.get("text","") for n in nodes if n is not field)
        time.sleep(1)
    raise AssertionError("Terminal input never became available")

def tap(field):
    l,t,r,b=map(int,re.findall(r"\d+",field.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")

def submit(line):
    # Some emulator IMEs replay the first injected key after an editor focus
    # change. Never execute a malformed input or retry a submitted command.
    field,_=window()
    for attempt in range(3):
        if field.get("focused")!="true":
            tap(field)
            time.sleep(.6)
        value=field.get("text","")
        if value and value not in ("Enter command","Type here"):
            shell("input keyevent 123 "+"67 "*(len(value)+2))
        prefix="" if attempt==0 or line not in ("X=dedsectest", "echo $X", "readlink /proc/self/fd/0", "termux-battery-status") else " "
        shell("input text "+shlex.quote((prefix+line).replace(" ","%s")))
        field,_=window()
        if field.get("text","").strip()==line and field.get("focused")=="true":
            shell("input keyevent 66")
            time.sleep(.6)
            return
        print("Input mismatch before Send",repr(field.get("text")),flush=True)
    raise AssertionError("Keyboard injection failed for "+line)

def live_button(name, attempts=14):
    for attempt in range(attempts):
        xml=hierarchy()
        for node in ET.fromstring(xml).iter("node"):
            if node.get("package")== "com.dedsec.terminal" and name in (node.get("text"),node.get("content-desc")):
                tap(node)
                return
        time.sleep(.5)
    raise AssertionError((name,xml[:1600]))

for attempt in range(35):
    screen=hierarchy()
    if "VT 1 · PTY" in screen and "CTRL" in screen and "PGUP" in screen:break
    time.sleep(.6)
else:
    print([(n.get("class"),n.get("text"),n.get("content-desc")) for n in ET.fromstring(screen).iter("node") if n.get("content-desc") or n.get("text")][:45],flush=True)
    raise AssertionError("Default interactive terminal did not start")
time.sleep(2)
# Send real Android keystrokes to the default WebView, with no command editor.
shell("input text touch%sliveproof; input keyevent KEYCODE_ENTER")
time.sleep(1)
live_button("Sessions")
live_button("Classic console")
submit("ls liveproof")
_,proof=window()
assert re.search(r"(?m)^liveproof$",proof),proof[-1000:]
submit("rm liveproof")
print("PASS direct keyboard input reached the interactive shell",flush=True)
for line in ["X=dedsectest","echo $X","readlink /proc/self/fd/0","termux-battery-status"]:
    submit(line)
_,output=window()
print(output[:1700],flush=True)
assert re.search(r"(?m)^\$ +echo \$X\ndedsectest$",output), "No persistent shell output"
assert re.search(r"(?m)^/dev/pts/\d+$",output), "No PTY"
assert re.search(r'(?m)^\{"percentage":(?:[0-9]+|null),.*"temperature":',output), "No live battery data"
# The same in-app buttons and keyboard as a person would use. No commands from intents.
def button(name):
    for _ in range(6):
        xml=hierarchy()
        try:
            tree=ET.fromstring(xml)
        except ET.ParseError:
            continue
        for n in tree.iter("node"):
            if n.get("text")==name and n.get("package")==pkg and n.get("enabled")=="true":
                tap(n)
                return
    raise AssertionError("Missing "+name)

pkg="com.dedsec.terminal"
submit("pkg --version")
assert "DedSec pkg 0.15" in window()[1]
def expect_output(command, pattern, seconds=60):
    _,before=window()
    submit(command)
    until=time.monotonic()+seconds
    while True:
        _,out=window()
        recent=out[len(before):] if out.startswith(before) else out.rsplit("$ "+command,1)[-1]
        if re.search(pattern,recent,re.M):return
        if time.monotonic()>until or re.search(r"^(pkg · |Unavailable, cancelled or denied|Cannot create storage links)",recent,re.M):
            raise AssertionError((command,out[-1200:]))
        time.sleep(1)

# Require real repository metadata, verified .deb extraction and actual execution.
expect_output("grep liveproof .bash_history",r"^touch liveproof$")
expect_output("dpkg --print-architecture",r"^(x86_64|i686|aarch64|arm)$")
expect_output("dpkg-query -s bash",r"^Status: install ok installed$")
expect_output("termux-reload-settings",r"Terminal settings reloaded")
expect_output("termux-setup-storage",r"~/storage/external-0")
expect_output("termux-setup-storage",r"~/storage/external-0")
expect_output("ls -d storage/external-0/.",r"^storage/external-0/\.$")
expect_output("7zz i | head -4",r"7-Zip")
print("PASS Bash history, package queries, settings reload, storage and 7-Zip",flush=True)
expect_output("pkg update",r"signature verified",120)
expect_output("pkg install hello",r"^hello .*\[installed\]",90)
expect_output("dpkg-query -s hello",r"^Status: install ok installed$")
expect_output("hello",r"^Hello, world!")
expect_output("pkg remove hello",r"^Removed hello")
print("PASS signed online pkg update, install, run and removal",flush=True)
for tool in ("which","bat","micro","ps"):
    submit("command -v "+tool)
    assert "/bin/"+tool in window()[1]
submit("dedsec-api battery-status")
_,api_output=window()
assert '"temperature":' in api_output and '"plugged":' in api_output,api_output[-1200:]
submit("termux-sensor -l")
_,sensors=window()
assert '"sensors":[' in sensors,sensors[-900:]
submit("termux-open-url file:///sdcard")
_,denied=window()
assert "Invalid command or arguments" in denied,denied[-900:]
submit("termux-volume")
_,api_output=window()
assert '"stream":"music"' in api_output and '"max_volume":' in api_output,api_output[-1200:]
print("PASS DedSec API native command transport and Android services",flush=True)
if int(shell("getprop ro.build.version.sdk").strip())==33:
    button("VT")
    live_button("VT 1 · PTY")
    for _ in range(10):
        snapshot=hierarchy()
        if 'VT 1 · PTY' in snapshot and 'Sessions' in snapshot:
            break
        time.sleep(.6)
    else:
        raise AssertionError(snapshot[:1800])
    time.sleep(2)
    assert 'android.webkit.WebView' in snapshot,snapshot[:1800]
    # Use the visible native controls to open the tab chooser. Terminal output
    # itself is allowed to update while the user is switching sessions.
    live_button("Sessions")
    button("+ New session")
    time.sleep(3)
    live_button("Sessions")
    snapshot=hierarchy()
    assert "VT 1 · PTY" in snapshot and "VT 2 · PTY" in snapshot,snapshot[:2300]
    button("VT 1 · PTY")
    live_button("Sessions")
    button("Rename")
    time.sleep(.6)
    shell("input text Work")
    button("OK")
    live_button("Sessions")
    assert "VT 1 · PTY · Work" in hierarchy()
    shell("input keyevent 4")
    live_button("Sessions")
    live_button("Classic console")
    _,original=window()
    assert "dedsectest" in original
    print("PASS offline VT screen, two live sessions, switch and preserved transcript",flush=True)

button("Python")
if int(shell("getprop ro.build.version.sdk").strip()) <= 28:
    # On a fresh disposable emulator use the same storage permission dialog as a phone.
    # Only the standalone Terminal's Python prompt is active at this point.
    for _ in range(10):
        nodes=list(ET.fromstring(hierarchy()).iter("node"))
        allow=next((node for node in nodes if node.get("package") in
            ("com.android.packageinstaller","com.google.android.packageinstaller","com.android.permissioncontroller","com.google.android.permissioncontroller")
            and node.get("resource-id","").endswith(":id/permission_allow_button")),None)
        if allow is not None:
            tap(allow)
            time.sleep(1)
            break
        if any(node.get("package")==pkg and "Python 3.11" in node.get("text","") for node in nodes):
            break
    else:
        raise AssertionError([(n.get("package"),n.get("resource-id"),n.get("text")) for n in nodes])
    print(shell("dumpsys package com.dedsec.terminal | grep EXTERNAL_STORAGE || true"),flush=True)
field,output=window()
assert "Python 3.11" in output,output
submit("123*321")
_,output=window()
assert "39483" in output,output
submit("import qrcode,PIL,requests,rich")
_,output=window()
assert "Error" not in output and "import qrcode" in output,output
submit("import sys")
submit("print(sys.stdin.readline().upper())")
submit("dedsecstdin")
_,output=window()
assert "DEDSECSTDIN" in output,output
def public_file(path, signature):
    import tempfile
    from pathlib import Path
    with tempfile.TemporaryDirectory() as work:
        local=Path(work)/"result"
        # adb pull uses the sync protocol. A remote path is a single literal argument.
        remote="/sdcard/Download/"+path
        result=subprocess.run(["adb","pull",remote,str(local)],capture_output=True,timeout=20)
        if result.returncode:
            print("Download listing",shell("ls -R /sdcard/Download | head -80"),flush=True)
            print("Terminal output",hierarchy()[:4500],flush=True)
            raise AssertionError((remote,result.stderr))
        data=local.read_bytes()
    assert data.startswith(signature), (path, len(data), data[:32])
    print("PASS public Downloads",path,len(data),flush=True)
    return data

submit("pdf(str(42)*5000)")
_,output=window()
assert re.search(r"(?m)^[2-9]$",output) and "Error" not in output,output
if "Saved privately" in output:
    print(shell("ls -ld /sdcard/Download /sdcard/Download/* || true"),flush=True)
    print(shell("logcat -d -t 200 -s AndroidRuntime:E MediaScannerConnection:W || true"),flush=True)
    submit("import os")
    submit("print(os.access('/sdcard/Download',2))")
    print(window()[1][-480:],flush=True)
assert "Downloads/DedSec Terminal/notes.pdf" in output,output
first=public_file("DedSec Terminal/notes.pdf", b"%PDF-")
submit("pdf(str(43)*5000)")
_,output=window()
assert "Downloads/DedSec Terminal/notes (1).pdf" in output,output
second=public_file("DedSec Terminal/notes (1).pdf", b"%PDF-")
assert first!=second and first==public_file("DedSec Terminal/notes.pdf", b"%PDF-")
submit("exit()")
time.sleep(1)
shell("input keyevent 4")
time.sleep(2)
# Dismiss the keyboard if it consumed the first Back event.
if "PythonActivity" in shell("dumpsys window | grep mCurrentFocus || true"):
    shell("input keyevent 4")
    time.sleep(2)
button("Tools")
button("QR Code Generator")
submit("dedsectest")
for _ in range(10):
    report=hierarchy()
    if "Session ended." in report and "Downloads/QR Codes/dedsectest.png" in report:
        break
    time.sleep(.5)
assert "Downloads/QR Codes/dedsectest.png" in report,report[:2500]
public_file("QR Codes/dedsectest.png", b"\x89PNG\r\n\x1a\n")
shell("input keyevent 4")
time.sleep(1)
if "OriginalScriptActivity" in shell("dumpsys window | grep mCurrentFocus || true"):
    shell("input keyevent 4")
    time.sleep(1)
button("Tools")
button("File Type Checker")
for _ in range(10):
    report=hierarchy()
    if "Session ended." in report:
        break
    time.sleep(1)
assert "Session ended." in report and "File Type Checker" in report and "Exception" not in report and "Error:" not in report, report[:2500]
print("PASS Python 3.11, arithmetic, imports and original File Type Checker")
PY
adb shell am force-stop "$pkg"
echo "PASS terminal install, PTY, battery snapshot and shell session state"
