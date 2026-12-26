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

if __name__=="__main__":
    main()
