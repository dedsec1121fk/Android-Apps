"""Verify the bundled launcher tiles across real companion installs on Android."""
import re
import hashlib
import subprocess
import json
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
    "FDroid.apk": "org.fdroid.fdroid",
}


def installer_done(nodes):
    # The package manager can report installation before the result UI opens.
    installers = {"com.google.android.packageinstaller", "com.android.packageinstaller"}
    success = {n.get("package") for n in nodes if n.get("package") in installers
               and n.get("text", "").strip().casefold() == "app installed."}
    return next((n for n in nodes if n.get("package") in success
                 and n.get("class") == "android.widget.Button"
                 and n.get("enabled") == "true"
                 and n.get("text", "").strip().casefold() == "done"), None)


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
    shell("input text " + shlex.quote(name.replace(" ", "%s")))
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


def check_repository_menu(label="Thunderbird",pkg="net.thunderbird.android"):
    search(label.split()[0],1)
    def option(name):
        return qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").casefold()==name.casefold()),None),name)
    def open_menu():
        tap(qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("class")=="android.widget.Button" and n.get("content-desc")==label),None),label+" shortcut"))
        option("Install From F-Droid Store")
        option("Uninstall")
    open_menu()
    tap(option("Install From Repository"))
    option("Yes")
    tap(option("No"))
    assert not package_present(pkg)
    open_menu()
    tap(option("Install From F-Droid Store"))
    option("Yes")
    shell("input keyevent KEYCODE_BACK")
    assert not package_present("org.fdroid.fdroid")
    open_menu()
    tap(option("Uninstall"))
    option("Remove shortcut for "+label+"?")
    shell("input keyevent KEYCODE_BACK")
    print("[PASS] Repository, store and shortcut confirmations, no install on cancel",flush=True)


def check_drawer():
    search("F-Droid", 1)


def package_present(pkg):
    # pm path exits nonzero for an absent package on Android 11. Listing
    # installed packages succeeds for both present and absent cases, while
    # genuine adb/PackageManager failures still propagate.
    return ("package:" + pkg) in shell("pm list packages --user 0 " + shlex.quote(pkg)).splitlines()


def check_fdroid_offline_install():
    fdroid = companions["FDroid.apk"]
    assert not package_present(fdroid), "F-Droid already installed before offline test"
    wifi = shell("settings get global wifi_on")
    data = shell("settings get global mobile_data")
    try:
        # Changing the install-unknown-apps app-op can kill the Android
        # process. Configure permissions and radios BEFORE starting the
        # offline UI session, never while its drawer is open.
        shell("am force-stop " + package)
        shell("appops set " + package + " REQUEST_INSTALL_PACKAGES allow")
        shell("svc wifi disable")
        shell("svc data disable")
        assert "allow" in shell("appops get " + package + " REQUEST_INSTALL_PACKAGES")
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            if shell("settings get global wifi_on") == "0" and shell("settings get global mobile_data") == "0":
                break
            time.sleep(1)
        else:
            raise AssertionError("Wi-Fi and mobile data did not turn off")
        qa["fixture"]()
        qa["open_drawer"]()
        search("F-Droid", 1)
        print("[OFFLINE] Fresh launcher session with install permission and both radios disabled",flush=True)
        button = qa["wait_nodes"](
            lambda nodes: next((n for n in nodes if n.get("class") == "android.widget.Button"
                               and n.get("content-desc") == "F-Droid"), None),
            "F-Droid offline install tile",
        )
        tap(button)
        install = qa["wait_nodes"](
            lambda nodes: next((n for n in nodes if "packageinstaller" in n.get("package", "")
                               and n.get("text", "").strip().casefold() == "install"
                               and n.get("enabled") == "true"), None),
            "Android package installer must open offline, not browser or store", timeout=60,
        )
        tap(install)
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            if package_present(fdroid):
                assert shell("settings get global wifi_on") == "0" and shell("settings get global mobile_data") == "0"
                print("[PASS] F-Droid installed through launcher with Wi-Fi and mobile data disabled",flush=True)
                return
            time.sleep(2)
        raise AssertionError("Offline fdroid installation did not complete")
    except Exception:
        print("[OFFLINE INSTALL crash log]",shell("logcat -b crash -d -t 200 || true")[-16000:],flush=True)
        print("[OFFLINE INSTALL exit info]",shell("dumpsys activity exit-info " + package + " || true")[-12000:],flush=True)
        raise
    finally:
        if wifi == "1": shell("svc wifi enable")
        if data == "1": shell("svc data enable")
        shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {package}/.HomeActivity")

def check_repository_install():
    # Use a verified repository file in the launcher cache. This separates
    # Android installer behavior from emulator DNS and cellular availability.
    assert shell("getprop ro.kernel.qemu")=="1"
    assert not package_present("net.thunderbird.android")
    assert "allow" in shell("appops get "+package+" REQUEST_INSTALL_PACKAGES")
    for repository in ("dedsec1121fk/DedSec-Project","sal-scar/DedSec"):
        result=subprocess.run(["curl","-fsSL","--retry","1","--proto","=https","--proto-redir","=https","--max-filesize","11754721","--max-time","60",
            f"https://media.githubusercontent.com/media/{repository}/main/Apps/F-Droid/Thunderbird.apk"],capture_output=True,timeout=140)
        if result.returncode==0 and hashlib.sha256(result.stdout).hexdigest()=="d1c5e82481cfb1b3506c64da61c8788a94d2549ab6af5e007b8409322743d866":
            break
    else:
        raise AssertionError("Neither repository served the pinned Thunderbird APK")
    qa["fixture"]()
    shell("run-as "+package+" mkdir -p cache/restore")
    subprocess.run(["adb","shell","-T","run-as "+package+" sh -c 'cat > cache/restore/Thunderbird.apk'"],
        input=result.stdout,check=True,timeout=60)
    assert shell("run-as "+package+" sha256sum cache/restore/Thunderbird.apk").split()[0]==hashlib.sha256(result.stdout).hexdigest()
    qa["open_drawer"]()
    search("Thunderbird",1)
    tap(qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("class")=="android.widget.Button" and n.get("content-desc")=="Thunderbird"),None),"Verified Thunderbird shortcut"))
    for label in ("Install From Repository","Yes"):
        tap(qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").casefold()==label.casefold()),None),label))
    install=qa["wait_nodes"](lambda ns:next((n for n in ns if "packageinstaller" in n.get("package","") and n.get("text","").strip().casefold()=="install" and n.get("enabled")=="true"),None),"Android confirmation for Thunderbird",timeout=60)
    tap(install)
    deadline=time.monotonic()+90
    while time.monotonic()<deadline and not package_present("net.thunderbird.android"):
        time.sleep(2)
    assert package_present("net.thunderbird.android")
    done = qa["wait_nodes"](installer_done, "Thunderbird installation success", timeout=60)
    tap(done)
    qa["wait_nodes"](lambda ns: bool(ns) and all(n.get("package") != done.get("package") for n in ns),
                     "Thunderbird installer did not close", timeout=30)
    qa["fixture"]()
    qa["open_drawer"]()
    search("Thunderbird",1)
    print("[PASS] Repository Thunderbird: pinned download, Android confirmation, installation, one drawer entry",flush=True)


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
    check_repository_menu("Unstoppable Wallet","io.horizontalsystems.bankwallet")
    check_repository_menu()
    check_drawer()
    check_fdroid_offline_install()
    qa["wait_home"]()
    qa["open_drawer"]()

    ime=shell("settings get secure default_input_method")
    enabled=shell("settings get secure enabled_input_methods")
    with tempfile.TemporaryDirectory() as work, zipfile.ZipFile(apk) as archive:
        manifest = json.loads(archive.read("assets/companions/manifest.json"))["apps"]
        assert set(manifest) == {Path(name).stem for name in companions}
        for name, pkg in companions.items():
            path = Path(work) / name
            assert archive.getinfo("assets/companion-icons/"+Path(name).stem+".img").file_size > 32
            with archive.open("assets/companions/" + name) as source, path.open("wb") as target:
                shutil.copyfileobj(source, target)
            meta = manifest[Path(name).stem]
            assert meta["minSdk"]<=30
            assert meta["package"] == pkg
            with path.open("rb") as stream:
                assert hashlib.file_digest(stream, "sha256").hexdigest() == meta["sha256"]
            assert "Success" in qa["adb"]("install", "-r", str(path), timeout=180), name
            assert f"versionCode={meta['versionCode']} " in shell("dumpsys package " + pkg), pkg
            assert package_present(pkg), pkg

    assert ime==shell("settings get secure default_input_method"),"Default keyboard changed"
    assert enabled==shell("settings get secure enabled_input_methods"),"Enabled keyboards changed"
    print("[PASS] F-Droid installed without altering enabled or default keyboards")
    # Check incremental PACKAGE_ADDED discovery while the drawer stays open.
    check_drawer()
    shell("am force-stop " + package)
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n {package}/.HomeActivity")
    qa["open_drawer"]()
    check_drawer()
    button = qa["wait_nodes"](
        lambda nodes: next((n for n in nodes if n.get("package") == package
                           and n.get("class") == "android.widget.Button"
                           and n.get("content-desc") == "F-Droid"
                           and n.get("text") == "Launch · F-Droid"), None),
        "Single F-Droid launch action",
    )
    tap(button)
    qa["wait_nodes"](lambda nodes: any(n.get("package") == "org.fdroid.fdroid" for n in nodes),
                     "F-Droid must open from its pre-installed tile", timeout=40)
    print("[PASS] One F-Droid store tile remains in Pre-Installed Apps before and after install")
    check_repository_install()


if __name__ == "__main__":
    if sys.argv[1] == "--monitor-only":
        qa["wait_android_ready"]()
        check_monitor()
    else:
        main(sys.argv[1])
