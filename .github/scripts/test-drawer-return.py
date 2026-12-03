"""Exercise a real built-in task switch and both back and HOME return paths."""
import runpy
from pathlib import Path

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
qa["wait_android_ready"]()
qa["fixture"]()
shell("logcat -c")
pid = shell("pidof com.dedsec.applauncher")
for key in ("KEYCODE_HOME", "KEYCODE_BACK"):
    qa["open_built_in"]("Phone Specs")
    shell("input keyevent " + key)
    qa["wait_home"]()
    assert shell("pidof com.dedsec.applauncher") == pid, "HOME process restarted"
qa["open_drawer"]()
log = shell("logcat -d -s DedSecDrawer:I")
assert log.count("Created drawer views") == 1, log
assert log.count("Reused drawer views") >= 2, log
print("[PASS] Same drawer used after both HOME and Back")

qa["adb"]("install", "--no-streaming", "/tmp/verify/File-Explorer-debug.apk")
shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity")
qa["wait_nodes"](lambda nodes: next((n for n in nodes if n.get("package") == "com.dedsec.fileexplorer"
                                      and n.get("text") == "File Explorer"), None), "Standalone File Explorer failed to open")
print("[PASS] Standalone explorer installed and its main screen opened")
