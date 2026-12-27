"""Verify the settings shortcut and timed pause through the visible UI on a clean emulator."""
from pathlib import Path
import runpy
import time

def main():
    ui = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
    shell, layout, center = (ui[k] for k in ("shell", "layout", "visible_center"))
    package = ui["PKG"]
    assert shell("getprop ro.kernel.qemu") == "1"
    ui["fixture"]()
    shell("am start -W -n " + package + "/.LauncherSettingsActivity")

    def tap(label):
        wanted = label.casefold()
        for attempt in range(14):
            nodes = [n for n in layout().iter("node") if n.get("package")==package]
            for n in nodes:
                if n.get("text","").casefold() == wanted or n.get("content-desc","").casefold().startswith(wanted+". "):
                    x,y = center(n)
                    shell(f"input tap {x} {y}")
                    time.sleep(.5)
                    return
            scroll = next((n for n in nodes if n.get("scrollable")=="true"),None)
            if scroll is None:
                time.sleep(.4)
                continue
            x,y = center(scroll)
            shell(f"input swipe {x} {y+230} {x} {y-230} 450")
        raise AssertionError((label, [(n.get("text"),n.get("content-desc")) for n in nodes]))

    tap("System & language")
    tap("Screen time and app pauses")
    tap("Phone Specs (built-in)")
    tap("Pause for 15 minutes")
    time.sleep(1)
    # Discard the process without deleting its data. A pause must survive Home recreation.
    shell("am force-stop " + package)
    shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n " + package + "/.HomeActivity")
    ui["wait_home"]()
    shell("am start -W -n " + package + "/.HomeActivity --es fk_open_embedded com.dedsec.phonespecs")
    ui["wait_nodes"](lambda ns: any(n.get("text","").startswith("Paused for another ") for n in ns),"Missing launch block after restart")
    tap("Manage")
    tap("Resume now")
    ui["wait_home"]()
    ui["open_built_in"]("Phone Specs")
    print("[PASS] Settings icon, pause, Home process restart, blocked launch, resume and drawer launch")
    # Use an independently installed app. Built-ins share the launcher UID.
    shell("am force-stop " + package)
    shell("appops set " + package + " GET_USAGE_STATS allow")
    try:
        ui["fixture"]()
        shell("am start -W -n " + package + "/.LauncherSettingsActivity")
        tap("System & language")
        tap("Screen time and app pauses")
        tap("File Explorer (standalone)")
        tap("Today's usage and daily limit")
        ui["wait_nodes"](lambda ns: any("Today, about " in n.get("text","") for n in ns),
                         "No foreground usage report with access granted")
        tap("15 min/day")
        time.sleep(1)
        shell("am force-stop " + package)
        import xml.etree.ElementTree as ET
        saved = ET.fromstring(shell(f"run-as {package} cat shared_prefs/launch_limits.xml"))
        assert any(n.get("name")=="limit.com.dedsec.fileexplorer" and n.get("value")=="15" for n in saved)
        print("[PASS] Usage report and daily limit persisted for standalone File Explorer")
    finally:
        shell("appops set " + package + " GET_USAGE_STATS default")

    # Launch from the internal tile, so this exercises the launcher APK's
    # interpreter, permissions and workspace separately from standalone Terminal.
    ui["fixture"]()
    shell("am start -W -n " + package + "/.HomeActivity --es fk_open_embedded com.dedsec.terminal")
    tap("Python")
    ui["wait_nodes"](lambda ns: any("Python 3.11" in n.get("text","") for n in ns),
                     "Missing integrated Python prompt", timeout=60)
    editor=ui["wait_nodes"](lambda ns: next((n for n in ns if n.get("package")==package
        and n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"),None),"Missing Python input")
    x,y=center(editor)
    shell(f"input tap {x} {y}")
    shell("input text 915+107")
    ui["wait_nodes"](lambda ns: any(n.get("text")=="915+107" for n in ns),"Keyboard injection failed")
    shell("input keyevent 66")
    ui["wait_nodes"](lambda ns: any("1022" in n.get("text","") for n in ns),"No Python calculation result")
    print("[PASS] Integrated Terminal, Python 3.11 prompt and arithmetic")
    shell("am force-stop " + package)


    # Verify both the public result and the private copy in the built-in tool.
    import subprocess, tempfile
    ui["fixture"]()
    shell("am start -W -n " + package + "/.HomeActivity --es fk_open_embedded script.qr")
    editor=ui["wait_nodes"](lambda ns: next((n for n in ns if n.get("package")==package
        and n.get("class")=="android.widget.EditText" and n.get("enabled")=="true"),None),"Missing QR input", timeout=60)
    x,y=center(editor)
    shell(f"input tap {x} {y}")
    time.sleep(.6)
    shell("input text launchersave")
    ui["wait_nodes"](lambda ns:any(n.get("text")=="launchersave" for n in ns),"QR input mismatch")
    shell("input keyevent 66")
    ui["wait_nodes"](lambda ns:any("Downloads/QR Codes/launchersave.png" in n.get("text","") for n in ns),
                     "Missing public QR output")
    with tempfile.TemporaryDirectory() as work:
        local=Path(work)/"output.png"
        subprocess.run(["adb","pull","/sdcard/Download/QR Codes/launchersave.png",str(local)],check=True,timeout=20)
        assert local.read_bytes().startswith(b"\x89PNG\r\n\x1a\n")
    tap("Export file")
    tap("Downloads/")
    tap("QR Codes/")
    ui["wait_nodes"](lambda ns:any(n.get("text")=="launchersave.png" for n in ns),"Private copy missing in export picker")
    print("[PASS] Built-in QR public PNG and private folder browser")
    shell("am force-stop " + package)

if __name__=="__main__":
    main()
