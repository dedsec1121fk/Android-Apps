#!/usr/bin/env python3
"""Read-only physical phone QA for a trusted, already authorized ADB connection.

From the checkout run python3 QA/launcher-phone.py start phone.json
Disconnect USB and use the phone normally. Reconnect to the same computer, then
run python3 QA/launcher-phone.py finish phone.json. Keep the report private.
USB charging near either snapshot can affect results. Do not reset battery
statistics, change phones, install updates or charge between readings.

The JSON includes manual checks for each catalog item. Record actual outcomes
in the file, using disposable data and only consented features. Check launch,
one benign core action, Back and HOME, reopen and saved state. Do not trigger
emergency messages, spend funds or change privileged settings for this audit.
No status is automatically inferred from the presence of an icon.
"""
import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import re
import subprocess
import tempfile

PKG = "com.dedsec.applauncher"
PROJECT = Path(__file__).resolve().parents[1] / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher"


def manual_checks():
    src = PROJECT / "app/src/main/java/com/dedsec/applauncher/DedSecCatalog.java"
    rows = re.findall(r'^\s*new Item\("([^"]+)",\s*"([^"]+)"', src.read_text(encoding="utf-8"), re.M)
    assert rows and len(set(pkg for _, pkg in rows)) == len(rows)
    return [{"name": name, "package": pkg, "checks": dict.fromkeys(
        ("launch", "core_action", "back", "home", "reopen", "saved_state"), "untested")}
        for name, pkg in rows]


def shell(*args):
    return subprocess.run(["adb", "shell", *args], check=True, timeout=60, text=True,
                          stdout=subprocess.PIPE).stdout.strip()


def estimate(data, uid):
    for line in data.splitlines():
        fields = line.split(",")
        if len(fields) >= 6 and fields[1:5] == [uid, "l", "pwi", "uid"]:
            try:
                value = float(fields[5])
            except ValueError:
                continue
            if math.isfinite(value) and value >= 0:
                return value
    return None


def snapshot():
    if shell("getprop", "ro.kernel.qemu") == "1" or shell("getprop", "ro.boot.qemu") == "1":
        raise SystemExit("Use a physical device for this report.")
    version = re.search(r"\bversionName=(\S+)", shell("dumpsys", "package", PKG))
    user = shell("am", "get-current-user")
    if not user.isdecimal():
        raise SystemExit("Current user unavailable")
    uid = re.search(r"^package:" + re.escape(PKG) + r"\s+uid:(\d+)\b",
                    shell("pm", "list", "packages", "--user", user, "-U", PKG), re.M)
    if not version or not uid:
        raise SystemExit("Launcher unavailable for current Android user.")
    battery = shell("dumpsys", "battery")
    def field(name):
        match = re.search(r"^\s*" + name + r":\s*(-?\d+)\s*$", battery, re.M)
        return int(match[1]) if match else None
    if "UPDATES STOPPED" in battery.upper():
        raise SystemExit("Android battery updates are currently overridden.")
    boot = shell("cat", "/proc/sys/kernel/random/boot_id")
    if not re.fullmatch(r"[a-fA-F0-9-]{36}", boot):
        raise SystemExit("Cannot verify a continuous boot session.")
    stats = shell("dumpsys", "batterystats", "-c", "--charged", PKG)
    return {"version": version[1], "uid": uid[1],
            "session": hashlib.sha256(boot.encode()).hexdigest(),
            "uptime_s": float(shell("cat", "/proc/uptime").split()[0]),
            "level": field("level"), "scale": field("scale"),
            "charge_counter_uah": field("Charge counter"),
            "launcher_estimate_mah": estimate(stats, uid[1])}


def difference(a, b):
    if any(a[k] != b[k] for k in ("session", "version", "uid")):
        raise ValueError("Phone, boot session, version or UID changed")
    seconds = b["uptime_s"] - a["uptime_s"]
    if seconds <= 0:
        raise ValueError("Invalid snapshot order")
    result = {"elapsed_s": round(seconds, 2), "phone_drop_percentage_points": None,
              "launcher_uid_estimated_mah_change": None}
    if a["scale"] and a["scale"] == b["scale"] and None not in (a["level"], b["level"]):
        result["phone_drop_percentage_points"] = round(100*(a["level"]-b["level"])/a["scale"], 3)
    start, end = a["launcher_estimate_mah"], b["launcher_estimate_mah"]
    if start is not None and end is not None and end >= start:
        result["launcher_uid_estimated_mah_change"] = round(end-start, 6)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("action", choices=["start", "finish"])
    parser.add_argument("report", type=Path)
    args = parser.parse_args()
    path = args.report
    if args.action == "start":
        report = {"format": "launcher-phone-1", "start": snapshot(), "manual": manual_checks()}
        with path.open("x", encoding="utf-8") as file:
            json.dump(report, file, ensure_ascii=False, indent=2)
        print("Started", len(report["manual"]), "manual checks. No features marked passed.")
        return
    report = json.loads(path.read_text(encoding="utf-8"))
    if report.get("format") != "launcher-phone-1" or "finish" in report or path.is_symlink():
        raise SystemExit("Expected an unfinished regular launcher-phone report")
    report["finish"] = snapshot()
    report["results"] = difference(report["start"], report["finish"])
    with tempfile.NamedTemporaryFile("w", dir=path.parent, encoding="utf-8", delete=False) as file:
        json.dump(report, file, ensure_ascii=False, indent=2)
    os.replace(file.name, path)
    print(json.dumps(report["results"], indent=2))
    print("Null means unavailable. UID estimates cover shared launcher processes. Phone drop covers all apps.")


if __name__ == "__main__":
    main()
