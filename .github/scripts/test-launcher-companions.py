"""Verify the bundled launcher tiles across real companion installs on Android."""
import re
import runpy
import shlex
import shutil
import sys
import tempfile
import time
import zipfile
from pathlib import Path

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
package = qa["PKG"]
companions = {
    "Termux.apk": "com.termux",
    "TermuxAPI.apk": "com.termux.api",
    "TermuxStyling.apk": "com.termux.styling",
    "TermuxWidget.apk": "com.termux.widget",
    "TermuxFloat.apk": "com.termux.window",
    "FDroid.apk": "org.fdroid.fdroid",
}


def tap(node):
    x, y = qa["visible_center"](node)
    shell(f"input tap {x} {y}")


def search(name, count):
    clear = qa["wait_nodes"](
        lambda nodes: next((n for n in nodes if n.get("content-desc") == "Clear search"), None),
        "Clear drawer search",
    )
    tap(clear)
    tap(qa["wait_nodes"](qa["drawer_search"], "Drawer search"))
    shell("input text " + shlex.quote(name))
    qa["wait_nodes"](
        lambda nodes: any(n.get("class") == "android.widget.EditText" and n.get("text") == name for n in nodes),
        f"Drawer query {name}",
    )
    if "mInputShown=true" in shell("dumpsys input_method"):
        shell("input keyevent KEYCODE_BACK")

    def expected(nodes):
        titles = {n.get("text") for n in nodes if n.get("package") == package}
        return {f"Pre-Installed Apps · {count}", "User Installed Apps · 0"} <= titles

    qa["wait_nodes"](expected, f"{name} must appear only under Pre-Installed Apps")


def check_drawer():
    search("Termux", 5)
    search("F-Droid", 1)


def check_idle_rendering():
    qa["fixture"]()
    butterfly = qa["wait_nodes"](
        lambda nodes: next((n for n in nodes if n.get("content-desc") == "DedSec butterfly"), None),
        "Butterfly on the launcher home screen",
    )

    def rendered_frames():
        stats = shell(f"dumpsys gfxinfo {package}")
        counts = re.findall(r"^Total frames rendered:\s+(\d+)", stats, re.MULTILINE)
        assert counts, "Android did not report rendered frame counts"
        return sum(map(int, counts))

    time.sleep(8)
    start = rendered_frames()
    time.sleep(4)
    idle = rendered_frames() - start
    assert 0 <= idle <= 6, f"Idle home kept redrawing: {idle} frames in 4 seconds"

    tap(butterfly)
    time.sleep(2)
    replayed = rendered_frames() - start - idle
    assert replayed >= 6, f"Tapping the butterfly did not restart animation: {replayed} frames"
    print(f"[PASS] Home rendering settled to {idle} frames in 4 seconds; butterfly tap drew {replayed} frames")


def check_monitor():
    qa["fixture"]()
    qa["open_built_in"]("App Monitor")
    running = qa["wait_nodes"](
        lambda nodes: next((n for n in nodes if n.get("text") == "Show measured apps only"), None),
        "App Monitor live usage filter",
    )
    tap(running)
    qa["wait_nodes"](
        lambda nodes: any("RAM (PSS, this process)" in n.get("text", "") and
                          "CPU" in n.get("text", "") and "%" in n.get("text", "") for n in nodes),
        "No-root monitor must show measured launcher CPU and RAM",
        timeout=40,
    )
    print("[PASS] App Monitor displays measured launcher CPU and RAM without root")


def main(apk):
    qa["wait_android_ready"]()
    check_idle_rendering()
    check_monitor()
    qa["fixture"]()
    qa["open_drawer"]()
    check_drawer()

    with tempfile.TemporaryDirectory() as work, zipfile.ZipFile(apk) as archive:
        for name, pkg in companions.items():
            path = Path(work) / name
            with archive.open("assets/companions/" + name) as source, path.open("wb") as target:
                shutil.copyfileobj(source, target)
            assert "Success" in qa["adb"]("install", "-r", str(path), timeout=180), name
            assert shell("pm path " + pkg).startswith("package:"), pkg

    # Check incremental PACKAGE_ADDED discovery while the drawer stays open.
    check_drawer()
    shell("am force-stop " + package)
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {package}/.HomeActivity")
    qa["open_drawer"]()
    check_drawer()
    button = qa["wait_nodes"](
        lambda nodes: next((n for n in nodes if n.get("class") == "android.widget.Button"
                           and n.get("content-desc") == "F-Droid"), None),
        "Single F-Droid launch action",
    )
    tap(button)
    qa["wait_nodes"](lambda nodes: any(n.get("package") == "org.fdroid.fdroid" for n in nodes),
                     "F-Droid must open from its pre-installed tile", timeout=40)
    print("[PASS] Termux Family and F-Droid stay in Pre-Installed Apps before and after install")


if __name__ == "__main__":
    if sys.argv[1] == "--monitor-only":
        qa["wait_android_ready"]()
        check_monitor()
    else:
        main(sys.argv[1])
