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
# The current APK is the same in both modes. External fixtures distinguish the
# signed release integration test from the independent package manager test.
plugins=["Termux","TermuxAPI","TermuxFloat","TermuxWidget","TermuxStyling"]
present=[name for name in plugins if Path(name+".apk").is_file()]
assert present in ([],plugins), "Incomplete Termux fixture set"
standalone=not present
fixtures=present+["DedSec-Terminal-0.13"]
previous=Path("previous-terminal.apk")
if previous.exists():
    assert standalone
    assert "Success" in adb("install","--no-streaming",str(previous),timeout=120)
else:
    for apk in fixtures:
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
    # The emulator can still be applying input when the next UI dump starts.
    # Pace long lines and wait for the full text before any submit action.
    for i in range(0,len(line),40):
        shell("input text "+shlex.quote(line[i:i+40].replace(" ","%s")))
        time.sleep(.25)
def enter_reviewed(line):
    v=field()
    tap(v)
    time.sleep(.5)
    type_line(line)
    find(lambda n:n.get("package")==pkg and n.get("class")=="android.widget.EditText"
         and n.get("text")==line and n.get("focused")=="true",6)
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

def packages():
    assert not shell("pm list packages com.termux")
    start()
    def check(cmd,pattern,attempts=4):
        command(cmd)
        time.sleep(1)
        for _ in range(attempts):
            output="\n".join(n.get("text","") for n in screen() if n.get("package")==pkg)
            if re.search(pattern,output.rsplit("$ "+cmd+"\n",1)[-1],re.M):
                print("PASS",cmd,flush=True)
                return
            if "Fatal Python error" in output or "pkg · " in output.rsplit("$ "+cmd+"\n",1)[-1]:
                break
            if re.search(r"Permission denied|command not found|CANNOT LINK EXECUTABLE",output.split("$ "+cmd+"\n")[-1]):
                break
            time.sleep(.8)
        if "Python path configuration" in output:
            command("ls -l $PREFIX/lib/python*/encodings/__init__.py $PREFIX/lib/python*.zip")
            time.sleep(1)
            print("Interpreter files", "\n".join(n.get("text","") for n in screen() if n.get("package")==pkg)[-1100:],flush=True)
        raise AssertionError((cmd,output[-4400:]))
    if previous.exists():
        check("echo $PREFIX > old-path && echo 73 > kept.txt && echo beforeupgrade",r"^beforeupgrade$")
        shell("am force-stop "+pkg)
        assert "Success" in adb("install","--no-streaming","-r",fixtures[-1]+".apk",timeout=120)
        start()
        check("test -x $(cat old-path)/bin/python && test -L $PREFIX && cat kept.txt",r"^73$",10)
        print("PASS signed Terminal 0.12 upgrade, retained workspace and old interpreter path",flush=True)
    check("echo $PATH | grep -q $PYTHONUSERBASE/bin && echo pipbin",r"^pipbin$")
    check("echo $BASH_VERSION",r"^5\.\d+")
    check("python -c 'import encodings,ssl,sqlite3;print(6*7)'",r"^42$")
    check("pkg show python",r"^python 3\..*\[installed\]")
    try:
        verify_download(check)
    except Exception:
        traceback.print_exc()
        failures.append("online packages")
        shell("am force-stop "+pkg)
        start()
    verify_catalog(check)
    start()
    verify_integrations(check)

def verify_integrations(check):
    def approve(cmd,marker):
        command(cmd+" && echo "+marker)
        click("OK")
        find(lambda v:"\n"+marker in v.get("text",""),8)
    check("termux-keystore list | jq -r type",r"^array$")
    approve("termux-keystore generate example -a EC","keycreated")
    check("termux-keystore list -d | jq -r '.[0].size'",r"^256$")
    approve("printf data | termux-keystore sign example SHA256withECDSA > demo.sig","signok")
    check("printf data | termux-keystore verify example SHA256withECDSA demo.sig",r"^true$")
    check("printf different | termux-keystore verify example SHA256withECDSA demo.sig",r"^false$")
    approve("termux-keystore delete example","removedkey")
    check("termux-keystore list",r"^\[\]$")
    print("PASS Android Keystore EC signature, changed input rejection and deletion",flush=True)
    check("termux-nfc -r invalid || echo badmode",r"^badmode$")
    check("termux-location -r updates || echo nofollow",r"^nofollow$")
    for index,name in enumerate(("location","wifi-scaninfo","telephony-cellinfo")):
        result="denied"+str(index)
        command("termux-"+name+" || echo "+result)
        click("Cancel")
        find(lambda v:"\n"+result in v.get("text",""))
    print("PASS foreground location, Wi-Fi and cell reading cancellations",flush=True)
    check("termux-job-scheduler -p",r"^\[\]$")
    check("termux-job-scheduler -s /system/bin/sh || echo outside",r"^outside$")
    shell("pm grant "+pkg+" android.permission.POST_NOTIFICATIONS")
    check("echo 'echo safejob > output.txt' > task.sh && echo taskok",r"^taskok$")
    approve("termux-job-scheduler -s task.sh --job-id 8 --period-ms 900000 --network none","planok")
    check("termux-job-scheduler --pending | jq -r '.[0].job_id'",r"^8$")
    def trigger():
        shell("cmd jobscheduler run -f "+pkg+" "+str(0x5D000000+8))
        time.sleep(3)
    trigger()
    check("cat output.txt",r"^safejob$")
    check("echo 'echo changed > output.txt' > task.sh && echo edited",r"^edited$")
    trigger()
    check("test $(cat output.txt) = safejob && echo protected",r"^protected$")
    approve("termux-job-scheduler --cancel --job-id 8","cancelok")
    check("termux-job-scheduler -p",r"^\[\]$")
    print("PASS scheduled Bash job, changed script refusal and cancellation",flush=True)

def verify_download(check):
    check("pkg update",r"^Termux Main · x86_64 · [0-9]+ packages · signature verified",22)
    check("pkg install --dry-run hello && test ! -f $DEDSEC_REPOSITORY/current/bin/hello && echo simulated",r"^simulated$",12)
    check("apt-cache show hello",r"^hello [0-9]",12)
    check("pkg install -y hello && hello",r"^Hello, world!$",22)
    shell("am force-stop "+pkg)
    start()
    check("pkg reinstall hello && pkg check && hello",r"^Hello, world!$",22)
    check("hello --version",r"^hello .* [0-9]")
    check("pkg remove hello && test ! -f $DEDSEC_REPOSITORY/current/bin/hello && echo gone",r"^gone$")
    print("PASS signed live package update, install, execution, restart and removal",flush=True)
    check("pkg install python-msgpack",r"^python-msgpack .*\[installed\]",22)
    check("python -c 'import msgpack as m;print(m.unpackb(m.packb(813)))'",r"^813$")
    check("pkg remove python-msgpack && echo removed",r"^removed$")
    print("PASS Termux Main Python extension installation and MessagePack round trip",flush=True)
def verify_catalog(check):
    check("pip --version",r"^pip [0-9.]+ from ")
    check("git init -q sample && git -C sample rev-parse --is-inside-work-tree",r"^true$")
    check("tmux -V",r"^tmux [0-9]")
    check("curl --version",r"^curl [0-9].*libcurl")
    check("pkg remove jq && test ! -e $PREFIX/bin/jq",r"^jq .*\[available\]")
    check("pkg install -y jq && echo 73 | jq '.+2'",r"^75$")
    check("pkg install no-such-pkg || echo rejected",r"^rejected$")
    check("bash -c 'termux-battery-status' | jq '.status'","^\"(FULL|CHARGING|DISCHARGING|NOT_CHARGING|UNKNOWN)\"$")
    check("echo 9+72 | bc",r"^81$")
    check("busybox echo 28 | xxd -p",r"^32380a$")
    check("$PREFIX/bin/termux-battery-status | jq .health",r'^"[A-Z_]+"$')
    check("termux-dialog -l",r"^termux-dialog .*counter.*radio.*time")
    command("termux-dialog sheet -t Pick -v Alpha,Beta")
    click("Beta")
    find(lambda v:'"text":"Beta"' in v.get("text","") and '"index":1' in v.get("text",""))
    check("termux-open /system/bin/sh || echo outside",r"^outside$")
    check("mkdir -p nested && echo workspace > nested/note.txt && echo wrote",r"^wrote$")
    command("cd nested && termux-share --file note.txt || echo cancelledcopy")
    find(lambda v:"~/nested/note.txt" in v.get("text",""))
    click("Cancel")
    find(lambda v:"\ncancelledcopy" in v.get("text",""))
    check("cd .. && cat nested/note.txt",r"^workspace$")
    print("PASS workspace share resolves the tab directory, rejects outside files and respects cancellation",flush=True)
    check("termux-storage-get /system/test || echo blocked",r"^blocked$")
    command("termux-storage-get cancelled.txt")
    find(lambda v:"documentsui" in v.get("package",""))
    shell("input keyevent 4")
    field()
    check("test ! -e cancelled.txt && echo cancelled",r"^cancelled$")
    print("PASS Android choice dialog, picker cancellation and private path check",flush=True)
    check("termux-api-stop && termux-api-start",r"^DedSec API · ready$")
    check("termux-usb -l | jq -r type",r"^array$")
    check("termux-audio-info | jq .AUDIOTRACK_SAMPLE_RATE",r"^[1-9][0-9]{3,5}$")
    check("termux-saf-dirs",r"^\[\]$")
    check("termux-saf-ls content://invalid || echo refused",r"^refused$")
    check("termux-media-player info",r"^No track currently playing$")
    check("termux-brightness auto && echo displayok",r"^displayok$")
    check("termux-camera-info | jq -r type",r"^array$")
    check("termux-wifi-connectioninfo | jq .supplicant_state",r'^"(COMPLETED|DISCONNECTED)"$')
    check("termux-volume music 999 || echo invalid",r"^invalid$")
    command("termux-volume music 1 || echo declined")
    click("Cancel")
    find(lambda v:"\ndeclined" in v.get("text",""))
    print("PASS audio, display, camera and Wi-Fi queries, SAF boundaries and cancelled device action",flush=True)
    scroll_to("Packages")
    click("Packages")
    find(lambda v:v.get("text")=="Offline packages")
    click("Termux Main")
    click("Install")
    assert field().get("text","").strip()=="pkg install"
    print("PASS independent APK package catalog, command review, shell and Android API",flush=True)
    shell("am force-stop "+pkg)

if standalone:
    run_check("packages",packages)
run_check("shortcuts",shortcuts)
run_check("overlay",overlay)
if standalone:
    assert not shell("pm list packages com.termux")
    assert not failures,failures
    raise SystemExit(0)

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
    click("Live Termux session")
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
    # Use the stock Termux keyring and repository. No third-party install scripts.
    in_termux("export DEBIAN_FRONTEND=noninteractive")
    in_termux("export opts='-y -o Dpkg::Options::=--force-confold --no-install-recommends'")
    in_termux("(apt-get update && apt-get $opts install python tmux termux-api) > setup.log 2>&1; echo $? > setup.rc")
    try:
        shell("pm grant "+pkg+" com.termux.permission.RUN_COMMAND")
        start()
        scroll_to("Termux")
        click("Termux")
        click("Run a command")
        enter_reviewed("command -v pkg")
        click("Capture")
        find(lambda v:v.get("text")=="command -v pkg")
        click("Run")
        find(lambda v:"/data/data/com.termux/files/usr/bin/pkg" in v.get("text","") and "Termux · exit 0" in v.get("text",""),10)
        print("PASS approved Termux command and package manager path via real callback",flush=True)
        def capture(line,marker):
            scroll_to("Termux")
            click("Termux")
            click("Run a command")
            enter_reviewed(line)
            click("Capture")
            find(lambda v:v.get("text")==line)
            click("Run")
            return find(lambda v:marker in v.get("text",""),45).get("text")
        status=capture("timeout 85 bash -c 'until test -e setup.rc; do sleep 1; done'; echo INSTALL_RESULT; tail -c 500 setup.log; tmux -V; python --version","INSTALL_RESULT")
        print(status[-1200:],flush=True)
        if "Python 3." not in status:
            status=capture("for i in {1..90}; do test -e setup.rc && break; sleep 1; done; tail -c 850 setup.log; echo SECOND_RESULT; cat setup.rc; tmux -V; python --version","SECOND_RESULT")
            assert "Python 3." in status,status[-1300:]
        scroll_to("Termux")
        click("Termux")
        click("Live Termux session")
        click("Start session")
        state=find(lambda v:v.get("text") in ("Termux · PTY","Termux did not connect"),12)
        if state.get("text")!="Termux · PTY":
            print(summary(screen()),flush=True)
            raise AssertionError("Termux session failed")
        def vt_line(value):
            scroll_to("Line")
            click("Line")
            enter_reviewed(value)
            click("Send")
            time.sleep(.6)
        vt_line("test -t 0 && test -t 1 && cd $HOME && export VTCHECK=Ready")
        vt_line("mkdir -p dedsec-check && cd dedsec-check")
        vt_line("echo $VTCHECK > result; pwd >> result; stty size >> result")
        vt_line("dpkg-query -W python >> result; command -v pkg >> result")
        vt_line("python -c 'print(454*321)' >> result")
        vt_line("read answer; echo $answer >> result")
        vt_line("interactive7342")
        time.sleep(2)
        shell("am force-stop "+pkg)
        start()
        scroll_to("Termux")
        click("Termux")
        click("Live Termux session")
        click("Start session")
        find(lambda v:v.get("text")=="Termux · PTY",12)
        vt_line("echo RESUMED-$VTCHECK >> result")
        vt_line("timeout 25 termux-battery-status > battery.json; echo $? >> result")
        vt_line("grep percentage battery.json >> result")
        time.sleep(3)
        bar=find(lambda v:v.get("class")=="android.widget.HorizontalScrollView" and v.get("package")==pkg)
        l,t,r,b=map(int,re.findall(r"\d+",bar.get("bounds")))
        shell(f"input swipe {l+20} {(t+b)//2} {r-20} {(t+b)//2} 450")
        click("Back")
        check=capture("cat dedsec-check/result; tmux -L dedsec has-session -t terminal && echo LIVE_SHELL; echo CHECK_COMPLETE","CHECK_COMPLETE")
        assert "LIVE_SHELL" in check,check[-850:]
        assert "Ready\n/data/data/com.termux/files/home/dedsec-check" in check,check[-850:]
        assert re.search(r'dedsec-check\n[1-9]\d* [1-9]\d*\npython\s+3\.',check),check[-850:]
        assert "/data/data/com.termux/files/usr/bin/pkg\n145734\ninteractive7342" in check,check[-850:]
        print("Termux output",check[-720:],flush=True)
        assert "RESUMED-Ready" in check,check[-850:]
        print("PASS Termux working directory and environment after DedSec force-stop and reattach",flush=True)
        assert re.search(r'RESUMED-Ready\n0\n\s*"percentage"\s*:\s*\d+',check),check[-850:]
        print("PASS official Termux:API battery command from live tab",flush=True)
        print("PASS live Termux PTY in DedSec, package database, working directory, Python, resize and stdin",flush=True)
    finally:
        shell("pm revoke "+pkg+" com.termux.permission.RUN_COMMAND")
        shell("am force-stop com.termux")

run_check("callback",callback)

assert not failures,failures
