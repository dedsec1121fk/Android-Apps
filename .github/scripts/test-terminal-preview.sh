#!/usr/bin/env bash
set -euo pipefail
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
pkg=com.dedsec.terminal
adb install --no-streaming -r "$RUNNER_TEMP/standalones/DedSec-Terminal-0.2.apk"
timeout 90 adb shell am start -W -n "$pkg/.TerminalActivity"
python3 - <<'PY'
import re, shlex, subprocess, time, xml.etree.ElementTree as ET

def shell(command):
    return subprocess.check_output(["adb","shell",command],timeout=30,text=True)

def window():
    path="/sdcard/terminal-check.xml"
    for attempt in range(5):
        dump=shell(f"rm -f {path}; uiautomator dump {path} >/dev/null && cat {path}")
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
        if value and value!="Enter command":
            shell("input keyevent 123 "+"67 "*(len(value)+2))
        prefix="" if attempt==0 else " "
        shell("input text "+shlex.quote((prefix+line).replace(" ","%s")))
        field,_=window()
        if field.get("text","").strip()==line and field.get("focused")=="true":
            shell("input keyevent 66")
            time.sleep(.6)
            return
        print("Input mismatch before Send",repr(field.get("text")),flush=True)
    raise AssertionError("Keyboard injection failed for "+line)

for line in ["X=dedsectest","echo $X","readlink /proc/self/fd/0","termux-battery-status"]:
    submit(line)
_,output=window()
print(output[:1700],flush=True)
assert re.search(r"(?m)^\$ +echo \$X\ndedsectest$",output), "No persistent shell output"
assert re.search(r"(?m)^/dev/pts/\d+$",output), "No PTY"
assert re.search(r'(?m)^\{"percentage":(?:[0-9]+|null)\}$',output), "No battery snapshot"
PY
adb shell am force-stop "$pkg"
echo "PASS terminal install, PTY, battery snapshot and shell session state"
