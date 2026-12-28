"""Compatibility checks for a clean, temporary GitHub Android emulator only."""
import os, re, shlex, subprocess, time, xml.etree.ElementTree as ET
from pathlib import Path

pkg="com.dedsec.terminal"
def adb(*args,timeout=60):
    return subprocess.check_output(["adb",*args],text=True,timeout=timeout).strip()
def shell(line):
    return adb("shell",line)
assert os.getenv("GITHUB_ACTIONS")=="true"
assert adb("get-serialno").startswith("emulator-")
assert shell("getprop ro.kernel.qemu")=="1"
assert shell("getprop ro.build.version.sdk")=="33"
assert not shell("pm list packages com.termux")
assert not shell("pm list packages "+pkg)
for apk in ["Termux","TermuxAPI","TermuxFloat","TermuxWidget","TermuxStyling","DedSec-Terminal-0.8"]:
    assert "Success" in adb("install","--no-streaming",apk+".apk",timeout=120)

def screen():
    for _ in range(5):
        try:
            root=ET.fromstring(shell("rm -f /sdcard/companion.xml; uiautomator dump /sdcard/companion.xml >/dev/null && cat /sdcard/companion.xml"))
            return list(root.iter('node'))
        except (ET.ParseError,subprocess.CalledProcessError):
            time.sleep(.5)
    raise RuntimeError("Missing window hierarchy")
def summary(nodes):
    return [(v.get("text","")[:270],v.get("content-desc","")[:64]) for v in nodes if v.get("text") or v.get("content-desc")][:18]
def find(predicate,attempts=5):
    for _ in range(attempts):
        nodes=screen()
        for v in nodes:
            if predicate(v):return v
        time.sleep(.5)
    raise AssertionError(summary(nodes))
def tap(v):
    l,t,r,b=map(int,re.findall(r"-?\d+",v.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")
def click(label):
    tap(find(lambda v:v.get("package")==pkg and label.casefold() in (v.get("text","").casefold(),v.get("content-desc","").casefold())))
def field():
    return find(lambda v:v.get("package")==pkg and v.get("class")=="android.widget.EditText" and v.get("enabled")=="true")
def type_line(line):
    shell("input text "+shlex.quote(line.replace(" ","%s")))
def command(line):
    v=field()
    if v.get("focused")!="true":tap(v)
    type_line(line)
    assert field().get("text")==line,summary(screen())
    shell("input keyevent 66")
def start():
    shell(f"am start -W -n {pkg}/.TerminalActivity")
    field()
def scroll_to(name):
    for _ in range(5):
        nodes=screen()
        if any(v.get("text")==name and v.get("package")==pkg for v in nodes):return
        bar=next(v for v in nodes if v.get("class")=="android.widget.HorizontalScrollView" and v.get("package")==pkg)
        l,t,r,b=map(int,re.findall(r"\d+",bar.get("bounds")))
        shell(f"input swipe {r-65} {(t+b)//2} {l+90} {(t+b)//2} 520")
    raise AssertionError(summary(nodes))

import traceback
failures=[]
def run_check(name,task):
    try:
        task()
    except Exception:
        traceback.print_exc()
        print(name,summary(screen()),flush=True)
        failures.append(name)
    finally:
        shell("am force-stop "+pkg)

def shortcuts():
    start()
    command("mkdir -p .shortcuts")
    command("echo date > .shortcuts/date.sh")
    command("pwd; ls -la .shortcuts")
    print("Local shell",summary(screen()),flush=True)
    scroll_to("Shortcuts")
    click("Shortcuts")
    click("date.sh")
    find(lambda v:"Review shell script" in v.get("text",""))
    click("Prepare command")
    assert "review-" in field().get("text","")
    print("PASS shortcut review stops before execution",flush=True)
run_check("shortcuts",shortcuts)

def overlay():
    shell("appops set "+pkg+" SYSTEM_ALERT_WINDOW allow")
    try:
        start()
        click("Float")
        click("Interactive")
        find(lambda v:"DedSec Float" in v.get("text","") and "⠿" in v.get("text",""))
        command("echo 731")
        find(lambda v:"\n731" in v.get("text",""))
        click("Minimize window")
        start()
        find(lambda v:"\n731" in v.get("text",""))
        click("Float")
        click("Interactive")
        click("Return to terminal")
        find(lambda v:"\n731" in v.get("text",""))
        print("PASS floating input, output and session return",flush=True)
    finally:
        shell("am force-stop "+pkg)
        shell("appops set "+pkg+" SYSTEM_ALERT_WINDOW default")
run_check("overlay",overlay)

def bridge():
    start()
    scroll_to("Termux")
    click("Termux")
    click("Companion apps")
    check=screen()
    for label in ("Termux","Termux:API","Termux:Float","Termux:Widget","Termux:Styling"):
        assert any(v.get("text")==label+" · Installed" for v in check),summary(check)
    print("PASS F-Droid Termux, API, Float, Styling and Widget installation and signature detection",flush=True)
    shell("input keyevent 4")
    click("Termux")
    click("Run a command")
    find(lambda v:"RUN_COMMAND" in v.get("text",""))
    print("PASS no command dispatch before explicit permission",flush=True)

    # Only the disposable GitHub emulator with the fresh packages installed above.
run_check("bridge",bridge)

def callback():
    shell("am start -W -n com.termux/.app.TermuxActivity")
    for _ in range(20):
        nodes=screen()
        notification=next((v for v in nodes if v.get("resource-id","").endswith(":id/permission_allow_button") and
                           v.get("package") in ("com.google.android.permissioncontroller","com.android.permissioncontroller")),None)
        if notification is not None:
            tap(notification)
            continue
        if {"ESC","CTRL","HOME"}.issubset({v.get("text") for v in nodes if v.get("package")=="com.termux"}):
            break
        time.sleep(1)
    else:
        raise AssertionError(summary(nodes))
    time.sleep(10)
    def in_termux(cmd):
        assert 'com.termux/' in shell("dumpsys window | grep mCurrentFocus")
        type_line(cmd)
        shell("input keyevent 66")
        time.sleep(1)
    in_termux("mkdir -p .termux")
    in_termux("echo allow-external-apps=true >> .termux/termux.properties")
    in_termux("termux-reload-settings")
    try:
        shell("pm grant "+pkg+" com.termux.permission.RUN_COMMAND")
        start()
        scroll_to("Termux")
        click("Termux")
        click("Run a command")
        tap(field())
        type_line("command -v pkg")
        assert field().get("text")=="command -v pkg",summary(screen())
        click("Capture")
        find(lambda v:v.get("text")=="command -v pkg")
        click("Run")
        find(lambda v:"/data/data/com.termux/files/usr/bin/pkg" in v.get("text","") and "Termux · exit 0" in v.get("text",""),10)
        print("PASS approved Termux command and package manager path via real callback",flush=True)
    finally:
        shell("pm revoke "+pkg+" com.termux.permission.RUN_COMMAND")
        shell("am force-stop com.termux")

run_check("callback",callback)

assert not failures,failures
