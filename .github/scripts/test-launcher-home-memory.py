#!/usr/bin/env python3
"""Measure the real HOME process on a disposable Android emulator.
PSS is proportional resident memory, not Java heap size or total phone RAM.
The test fails if any sampled HOME/drawer PSS exceeds 150 decimal MB.
No personal data or permissions are accessed. The fixture is emulator-only.
"""
import json, os, re, subprocess, sys, time, xml.etree.ElementTree as ET
from pathlib import Path

PKG="com.dedsec.applauncher"
LIMIT_BYTES=150_000_000
RESULT=Path(os.environ.get("RUNNER_TEMP","/tmp"))/"launcher-home-memory.json"

def adb(*args, data=None, timeout=90):
    p=subprocess.run(["adb",*args],input=data,text=True,capture_output=True,timeout=timeout)
    if p.returncode:raise RuntimeError(f"ADB {args}: {p.stderr or p.stdout}")
    return p.stdout.strip()

def shell(command, data=None):
    return adb("shell",command,data=data)

def fixture():
    assert shell("getprop ro.kernel.qemu")=="1","Use only a disposable emulator for seeded preferences"
    shell("am force-stop "+PKG)
    shell(f"run-as {PKG} mkdir -p shared_prefs")
    for name, xml in {
        "ui":'<map><string name="language">en</string><boolean name="permission_review_v2_complete" value="true"/></map>',
        "launcher":'<map><boolean name="performance_mode" value="true"/><boolean name="home_refresh_v334" value="true"/><boolean name="drawer" value="true"/><boolean name="show_dock" value="true"/><boolean name="show_drawer_button" value="true"/><boolean name="dashboard_butterfly" value="true"/></map>',
    }.items():
        shell(f"run-as {PKG} sh -c 'cat > shared_prefs/{name}.xml'",data='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>'+xml)
    shell(f"am start -W -n {PKG}/.HomeActivity")
    time.sleep(12)

def layout():
    shell("uiautomator dump /sdcard/dedsec-memory-window.xml")
    return ET.fromstring(shell("cat /sdcard/dedsec-memory-window.xml"))

def tap_description(description):
    for node in layout().iter("node"):
        if node.get("content-desc")==description:
            x1,y1,x2,y2=map(int,re.findall(r"\d+",node.get("bounds","")))
            shell(f"input tap {(x1+x2)//2} {(y1+y2)//2}")
            return
    raise AssertionError("Missing launcher control: "+description)

def center_of(label, attribute="content-desc"):
    for n in layout().iter("node"):
        if n.get(attribute)==label:
            coords=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
            if len(coords)==4:
                x1,y1,x2,y2=coords
                if x2>x1 and y2>y1:return (x1+x2)//2,(y1+y2)//2
    raise AssertionError("Missing visible control: "+label)

def tap_text(label):
    x,y=center_of(label,"text")
    shell(f"input tap {x} {y}")
    time.sleep(.5)

def hold_app(label):
    x,y=center_of(label)
    shell(f"input swipe {x} {y} {x} {y} 850")
    time.sleep(.8)
    labels={n.get("text") for n in layout().iter("node")}
    assert {"Move","All Options"}<=labels,"Long press must offer Move and All Options"

def workspace_slots():
    xml=ET.fromstring(shell(f"run-as {PKG} cat shared_prefs/launcher.xml"))
    for node in xml:
        if node.get("name")=="workspace_slots":return json.loads(node.text or "{}")
    return {}

def check_placement():
    # ButSystem is the first alphabetical built-in on the default HOME.
    hold_app("ButSystem")
    tap_text("All Options")
    assert any(n.get("text")=="Rename app" for n in layout().iter("node")),"Full context menu lost"
    shell("input keyevent KEYCODE_BACK")
    time.sleep(.5)
    hold_app("ButSystem")
    tap_text("Move")
    before=workspace_slots()
    assert "embedded:com.dedsec.butsystem" in before
    tap_text("Page ›")
    time.sleep(.5)
    # The following page can contain other favorites; navigate to a blank
    # page when necessary, then tap a visible empty cell.
    try:x,y=center_of("Empty home grid slot")
    except AssertionError:
        tap_text("Page ›");time.sleep(.5);x,y=center_of("Empty home grid slot")
    shell(f"input tap {x} {y}")
    time.sleep(1)
    after=workspace_slots()
    key="embedded:com.dedsec.butsystem"
    assert after[key]!=before[key],"Move did not persist the new slot"
    assert set(after)==set(before),"Move lost another icon"
    assert len(set(after.values()))==len(after),"Overlapping workspace icons"
    print("[PASS] Long press options, explicit placement on another page, persisted positions",flush=True)

def open_built_in(name):
    tap_description("Open app drawer")
    time.sleep(.6)
    for n in layout().iter("node"):
        if n.get("class")=="android.widget.EditText":
            x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds","")))
            shell(f"input tap {(x1+x2)//2} {(y1+y2)//2}")
            shell("input text "+name.replace(" ","%s"))
            time.sleep(1)
            tap_description(name)
            time.sleep(1)
            return
    raise AssertionError("Drawer search unavailable")

def check_monitor():
    # Only on a disposable emulator: give our HOME its own default role.
    shell(f"cmd package set-home-activity --user 0 {PKG}/.HomeActivity")
    shell("input keyevent KEYCODE_HOME")
    time.sleep(2)
    open_built_in("Phone Specs")
    # HOME must no longer destroy a separately launched built-in task.
    shell("input keyevent KEYCODE_HOME")
    time.sleep(1)
    open_built_in("App Monitor")
    time.sleep(2)
    nodes=list(layout().iter("node"))
    assert any(n.get("text")=="Phone Specs" for n in nodes),"Monitor did not list retained Phone Specs"
    assert any(n.get("text")=="Background session" for n in nodes),"Retained session not identified"
    tap_text("Stop")
    time.sleep(.5)
    tap_text("Stop")
    time.sleep(4)
    assert not any(n.get("text")=="Phone Specs" for n in layout().iter("node")),"Stopped module remains active"
    assert shell("pidof "+PKG),"HOME process terminated during scoped stop"
    shell("input keyevent KEYCODE_BACK")
    print("[PASS] App Monitor lists retained built-in session and stops it without stopping HOME",flush=True)

def sample(label):
    pid=shell("pidof "+PKG)
    assert re.fullmatch(r"\d+",pid),f"HOME process not alive: {pid}"
    info=shell("dumpsys meminfo "+pid)
    m=re.search(r"TOTAL PSS:\s*(\d+)",info)
    if not m:m=re.search(r"^\s*TOTAL\s+(\d+)\s+",info,re.M)
    assert m,"PSS not found in Android meminfo"
    kb=int(m.group(1))
    assert kb>0
    record={"phase":label,"pid":int(pid),"pss_kib":kb,"pss_mb":round(kb*1024/1e6,2)}
    print("[HOME RAM]",json.dumps(record),flush=True)
    return record

def main():
    assert len(sys.argv)==2,"Usage: test-launcher-home-memory.py x86_64-debug.apk"
    assert shell("getprop ro.kernel.qemu")=="1","This test must run on a disposable emulator"
    apk=Path(sys.argv[1])
    assert apk.is_file()
    print(adb("install","--no-streaming","-r",str(apk),timeout=240))
    fixture()
    records=[]
    try:
        assert any(n.get("content-desc")=="DedSec butterfly" for n in layout().iter("node")),"HOME butterfly missing"
        for i in range(3):
            records.append(sample(f"idle-{i+1}"));time.sleep(4)
        for cycle in range(3):
            tap_description("Open app drawer")
            time.sleep(4)
            assert any(n.get("text")=="All apps" for n in layout().iter("node")),"App drawer not displayed"
            records.append(sample(f"drawer-{cycle+1}"))
            shell("input keyevent KEYCODE_BACK")
            time.sleep(5)
            records.append(sample(f"home-after-drawer-{cycle+1}"))
        check_placement()
        records.append(sample("home-after-move"))
        assert len({x["pid"] for x in records})==1,"HOME process restarted during test"
        peak=max(x["pss_kib"]*1024 for x in records)
        assert peak<=LIMIT_BYTES,f"Launcher peak PSS {peak/1e6:.2f} MB exceeds 150 MB"
        print(f"[PASS] Actual emulator HOME/drawer peak PSS {peak/1e6:.2f} MB")
        check_monitor()
    finally:
        RESULT.write_text(json.dumps({"limit_bytes":LIMIT_BYTES,"samples":records,
            "metric":"PSS, default HOME process only", "device":"Android emulator, not physical phone"},indent=2))
        shell("rm -f /sdcard/dedsec-memory-window.xml")
if __name__=="__main__":main()
