#!/usr/bin/env bash
set -euo pipefail

OUT=/tmp/standalone-tools-smoke
rm -rf "$OUT"
mkdir -p "$OUT"

apps=(
  "Connections|com.dedsec.connections|APPS/Connections/Connections.apk"
  "DedSecsServer|com.dedsec.server|APPS/DedSecsServer/DedSecsServer.apk"
  "DevicesFinder|com.dedsec.devicesfinder|APPS/DevicesFinder/DevicesFinder.apk"
  "DigitalFootprintFinder|com.dedsec.digitalfootprint|APPS/DigitalFootprintFinder/DigitalFootprintFinder.apk"
  "SimpleWebsitesCreator|com.dedsec.webcreator|APPS/SimpleWebsitesCreator/SimpleWebsitesCreator.apk"
)

adb wait-for-device
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true

for entry in "${apps[@]}"; do
  IFS='|' read -r name package apk <<<"$entry"
  echo "=== Smoke testing $name ($package) ==="
  test -s "$apk"

  adb uninstall "$package" >/dev/null 2>&1 || true
  adb install -r -g "$apk" | tee "$OUT/${name}-install.txt"

  adb logcat -c || true
  adb shell am force-stop "$package" || true
  adb shell am start -W -n "$package/.MainActivity" | tee "$OUT/${name}-start.txt"

  # Embedded-Python/WebView apps may need several seconds for first-run extraction.
  for _ in $(seq 1 20); do
    pid="$(adb shell pidof "$package" 2>/dev/null | tr -d '\r' || true)"
    [ -n "$pid" ] && break
    sleep 1
  done
  test -n "${pid:-}"

  sleep 6
  adb shell dumpsys activity activities > "$OUT/${name}-activity.txt"
  grep -F "$package" "$OUT/${name}-activity.txt" >/dev/null

  adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
  adb pull /sdcard/window.xml "$OUT/${name}-window.xml" >/dev/null 2>&1 || true
  adb exec-out screencap -p > "$OUT/${name}.png" || true
  adb logcat -d > "$OUT/${name}-logcat.txt" || true

  # Fail on fatal crashes or ANRs belonging to the app under test.
  python3 - "$OUT/${name}-logcat.txt" "$package" <<'PY'
import re
import sys
from pathlib import Path

text = Path(sys.argv[1]).read_text(encoding="utf-8", errors="ignore")
pkg = sys.argv[2]
lines = text.splitlines()

for i, line in enumerate(lines):
    if "FATAL EXCEPTION" in line:
        window = "\n".join(lines[i:i+50])
        if f"Process: {pkg}" in window or pkg in window:
            print(window)
            raise SystemExit(f"Fatal Android crash detected for {pkg}")

anr_patterns = (
    f"ANR in {pkg}",
    f"Application Not Responding: {pkg}",
)
for line in lines:
    if any(p in line for p in anr_patterns) or ("Input dispatching timed out" in line and pkg in line):
        print(line)
        raise SystemExit(f"Android ANR detected for {pkg}")
PY

  adb shell am force-stop "$package" || true
  echo "PASS: $name"
done

echo "All five standalone apps launched without a fatal crash or ANR."
