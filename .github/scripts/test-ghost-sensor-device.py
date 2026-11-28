#!/usr/bin/env python3
"""Validate actual Android 13 sensor privacy shell commands on a disposable emulator.
Does not claim to test the embedded wireless-debugging connection or physical hardware."""
from pathlib import Path
import subprocess
import tempfile
import time

root=Path(__file__).resolve().parents[2]
src=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher/GhostLocalPrivacy.java"
source=src.read_text(encoding="utf-8")
parser=source[source.index("    static Boolean parseSensor("):source.index("    private Boolean state(")]
def adb(*args):
    r=subprocess.run(["adb",*args],check=True,capture_output=True,text=True,timeout=30)
    return r.stdout.strip()
assert adb("shell","getprop","ro.kernel.qemu")=="1", "Refusing to change a non-emulator device"
assert adb("shell","getprop","ro.build.version.sdk")=="33", "Android 13 required"
assert adb("shell","am","get-current-user")=="0", "Primary user required"
assert adb("shell","id","-u")=="2000", "Use ordinary Android shell, not root"
adb("shell","input","keyevent","82")
with tempfile.TemporaryDirectory() as directory:
    java=Path(directory)/"GhostDeviceParser.java"
    java.write_text("""public class GhostDeviceParser {
"""+parser+"""
    public static void main(String[] args) throws Exception {
        String dump=new String(System.in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        System.out.print(parseSensor(dump,Integer.parseInt(args[0])));
    }
}
""",encoding="utf-8")
    subprocess.run(["javac",str(java)],check=True)
    def read(sensor):
        dump=adb("shell","dumpsys","sensor_privacy")
        parsed=subprocess.run(["java","-cp",directory,"GhostDeviceParser",str(sensor)],input=dump,
                              capture_output=True,text=True,check=True,timeout=10).stdout.strip()
        if parsed not in ("true","false"):
            raise RuntimeError("Actual Android 13 sensor dump could not be verified:\n"+dump)
        return parsed=="true"
    def set_and_check(name,sensor,desired):
        adb("shell","cmd","sensor_privacy","enable" if desired else "disable","0",name)
        for _ in range(10):
            if read(sensor)==desired:
                return
            time.sleep(0.3)
        raise RuntimeError(f"{name}: Android did not verify requested state {desired}")
    sensors=(("camera",2),("microphone",1))
    previous={name:read(sensor) for name,sensor in sensors}
    try:
        for name,sensor in sensors:
            set_and_check(name,sensor,True)
        assert all(read(sensor) for _,sensor in sensors), "Both sensors must be blocked together"
        for name,sensor in sensors:
            set_and_check(name,sensor,False)
        assert not any(read(sensor) for _,sensor in sensors), "Both sensors must be unblocked"
        print("[PASS] Android 13 shell toggled both real system privacy states")
    finally:
        failures=[]
        for name,sensor in sensors:
            try:
                set_and_check(name,sensor,previous[name])
            except Exception as err:
                failures.append(str(err))
        if failures:
            raise RuntimeError("Restoration failed: "+"; ".join(failures))
    print("[PASS] Original sensor states restored")
