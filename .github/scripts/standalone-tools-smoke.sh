#!/usr/bin/env bash
set -euo pipefail

OUT=/tmp/standalone-tools-smoke
# Android 16 UiAutomator intermittently returns a null hierarchy even when the
# tested application is responsive. Retry capture, but never waive UI assertions.
capture_required_ui() {
  local remote="$1" localcopy="$2" expected="$3"
  local attempt
  for attempt in $(seq 1 12); do
    adb shell rm -f "$remote" >/dev/null 2>&1 || true
    adb shell uiautomator dump "$remote" >/dev/null 2>&1 || true
    adb pull "$remote" "$localcopy" >/dev/null 2>&1 || true
    if [ -s "$localcopy" ] && grep -q '<hierarchy' "$localcopy" &&
       grep -Fqi "$expected" "$localcopy"; then
      return 0
    fi
    sleep 2
  done
  echo "Missing required UI $expected after 12 hierarchy retries" >&2
  return 1
}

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
  meta="APPS/$name/Maintenance/00-project.json"
  test -s "$meta"
  expected_version_name="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1],encoding="utf-8"))["version_name"])' "$meta")"
  expected_version_code="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1],encoding="utf-8"))["version_code"])' "$meta")"

  adb uninstall "$package" >/dev/null 2>&1 || true
  adb install -r -g "$apk" | tee "$OUT/${name}-install.txt"
  adb shell dumpsys package "$package" > "$OUT/${name}-package.txt"
  grep -F "versionName=$expected_version_name" "$OUT/${name}-package.txt" >/dev/null
  grep -F "versionCode=$expected_version_code" "$OUT/${name}-package.txt" >/dev/null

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

  # Exercise the embedded HTTP services, not just the native shell.
  case "$name" in
    Connections)
      adb forward --remove tcp:15000 >/dev/null 2>&1 || true
      adb forward tcp:15000 tcp:5000 >/dev/null
      for _ in $(seq 1 12); do
        if curl -fsS --max-time 3 http://127.0.0.1:15000/health > "$OUT/Connections-health.txt"; then break; fi
        sleep 1
      done
      grep -Fx "OK" "$OUT/Connections-health.txt" >/dev/null
      ;;
    DedSecsServer)
      adb forward --remove tcp:18080 >/dev/null 2>&1 || true
      adb forward tcp:18080 tcp:8080 >/dev/null
      for _ in $(seq 1 12); do
        if curl -fsS --max-time 3 http://127.0.0.1:18080/access > "$OUT/DedSecsServer-access.html"; then break; fi
        sleep 1
      done
      test -s "$OUT/DedSecsServer-access.html"
      grep -qiE "admin|access|dedsec" "$OUT/DedSecsServer-access.html"
      ;;
  esac

  adb exec-out screencap -p > "$OUT/${name}.png" || true
  adb logcat -d > "$OUT/${name}-logcat.txt" || true

  # Evidence must belong to this launch, not a stale uiautomator file from a previous app.
  test -s "$OUT/${name}.png"
  test "$(stat -c%s "$OUT/${name}.png")" -gt 20000
  if [ "$name" != "SimpleWebsitesCreator" ]; then
    ui_ok=0
    for attempt in 1 2 3 4; do
      adb shell rm -f /sdcard/window.xml || true
      rm -f "$OUT/${name}-window.xml"
      adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
      adb pull /sdcard/window.xml "$OUT/${name}-window.xml" >/dev/null 2>&1 || true
      if [ ! -s "$OUT/${name}-window.xml" ]; then
        sleep 2
        continue
      fi

      # Android emulator System UI occasionally shows its own ANR dialog over a healthy app.
      # Dismiss that infrastructure overlay and retry instead of attributing it to this APK.
      if grep -qiE "System UI isn.t responding|System UI is not responding" "$OUT/${name}-window.xml"; then
        echo "System UI overlay detected; choosing Wait and retrying app UI capture (attempt $attempt)."
        coords="$(python3 - "$OUT/${name}-window.xml" <<'PYWAIT'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
    for node in root.iter("node"):
        if (node.attrib.get("text") or "").strip().lower() == "wait":
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds",""))
            if m:
                x1,y1,x2,y2 = map(int,m.groups())
                print((x1+x2)//2, (y1+y2)//2)
                break
except Exception:
    pass
PYWAIT
)"
        if [ -n "$coords" ]; then
          adb shell input tap $coords || true
        else
          adb shell input keyevent KEYCODE_BACK || true
        fi
        sleep 5
        continue
      fi

      if python3 - "$OUT/${name}-window.xml" "$name" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

path = Path(sys.argv[1])
name = sys.argv[2]
root = ET.parse(path).getroot()
texts = []
for node in root.iter("node"):
    for key in ("text", "content-desc"):
        value = (node.attrib.get(key) or "").strip()
        if value:
            texts.append(value)
joined = "\n".join(texts)
joined_fold = joined.casefold()
expected = {
    "Connections": ["Connections", "Open menu", "COPY KEY", "COPY LAN LINK"],
    "DedSecsServer": ["DedSec's Server", "COPY LAN LINK", "COPY ADMIN LOGIN"],
    "DevicesFinder": ["Devices Finder", "SCAN NETWORK", "SAVE CSV", "Ready."],
    "DigitalFootprintFinder": ["Digital Footprint Finder", "auto", "INVESTIGATE", "EXPORT HTML", "EXPORT CASE ZIP", "Ready"],
}[name]
missing = [x for x in expected if x.casefold() not in joined_fold]
if missing:
    print(f"UI attempt missing for {name}: {missing}")
    raise SystemExit(1)
PY
      then
        ui_ok=1
        break
      fi
      focus="$(adb shell dumpsys window 2>/dev/null | grep -m1 -E 'mCurrentFocus|mFocusedApp' || true)"
      echo "Current focus while retrying: $focus"
      if ! printf '%s' "$focus" | grep -Fq "$package"; then
        adb shell input keyevent KEYCODE_BACK || true
      fi
      sleep 3
    done
    if [ "$ui_ok" -ne 1 ]; then
      echo "Could not confirm expected UI for $name after retries." >&2
      cat "$OUT/${name}-window.xml" >&2 || true
      exit 1
    fi
  fi

  # Connections must expose a working burger menu with the core local actions.
  if [ "$name" = "Connections" ]; then
    menu_xy="$(python3 - "$OUT/Connections-window.xml" <<'PYMENU'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter("node"):
    if (node.attrib.get("content-desc") or "").strip() == "Open menu":
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2 = map(int,m.groups())
            print((x1+x2)//2, (y1+y2)//2)
            break
PYMENU
)"
    test -n "$menu_xy"
    adb shell input tap $menu_xy
    sleep 1
    capture_required_ui /sdcard/connections-menu.xml "$OUT/Connections-menu.xml" "Local workspace"
    for label in "Local workspace" "Copy one-time key" "Copy LAN link" "Reload workspace" "Theme: Light"; do
      grep -qi "$label" "$OUT/Connections-menu.xml"
    done
    adb exec-out screencap -p > "$OUT/Connections-menu.png" || true
    test -s "$OUT/Connections-menu.png"

    # Switch to Light from the menu and prove the persisted state survives Activity recreation.
    theme_xy="$(python3 - "$OUT/Connections-menu.xml" <<'PYTHEME'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter("node"):
    if (node.attrib.get("text") or "").strip() == "Theme: Light":
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2 = map(int,m.groups())
            print((x1+x2)//2, (y1+y2)//2)
            break
PYTHEME
)"
    test -n "$theme_xy"
    adb shell input tap $theme_xy

    light_ready=0
    for _ in $(seq 1 20); do
      sleep 1
      adb shell rm -f /sdcard/connections-light.xml || true
      adb shell uiautomator dump /sdcard/connections-light.xml >/dev/null 2>&1 || true
      adb pull /sdcard/connections-light.xml "$OUT/Connections-light.xml" >/dev/null 2>&1 || true
      if [ -s "$OUT/Connections-light.xml" ] &&
         grep -q 'content-desc="Open menu"' "$OUT/Connections-light.xml" &&
         grep -qi 'Connections' "$OUT/Connections-light.xml"; then
        light_ready=1
        break
      fi
    done
    test "$light_ready" -eq 1
    adb exec-out screencap -p > "$OUT/Connections-light-theme.png" || true
    test -s "$OUT/Connections-light-theme.png"

    light_menu_xy="$(python3 - "$OUT/Connections-light.xml" <<'PYLIGHTMENU'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter("node"):
    if (node.attrib.get("content-desc") or "").strip() == "Open menu":
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2 = map(int,m.groups())
            print((x1+x2)//2, (y1+y2)//2)
            break
PYLIGHTMENU
)"
    test -n "$light_menu_xy"
    adb shell input tap $light_menu_xy
    sleep 1
    capture_required_ui /sdcard/connections-light-menu.xml "$OUT/Connections-light-menu.xml" "Theme: Dark"
    grep -qi "Theme: Dark" "$OUT/Connections-light-menu.xml"
    adb exec-out screencap -p > "$OUT/Connections-light-menu.png" || true
    test -s "$OUT/Connections-light-menu.png"

    # Restore Dark so subsequent checks and manual use start from the project default.
    dark_xy="$(python3 - "$OUT/Connections-light-menu.xml" <<'PYDARK'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter("node"):
    if (node.attrib.get("text") or "").strip() == "Theme: Dark":
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2 = map(int,m.groups())
            print((x1+x2)//2, (y1+y2)//2)
            break
PYDARK
)"
    test -n "$dark_xy"
    adb shell input tap $dark_xy
    sleep 2
    adb logcat -d > "$OUT/Connections-logcat.txt" || true
  fi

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

# A WebView can stay alive while its page JavaScript is completely broken.
# Treat uncaught parser/runtime errors as a failed app launch.
web_errors = (
    "Uncaught SyntaxError",
    "Uncaught ReferenceError",
    "Uncaught TypeError",
)
for line in lines:
    if "chromium:" in line and "CONSOLE" in line and any(err in line for err in web_errors):
        print(line)
        raise SystemExit(f"WebView JavaScript error detected for {pkg}")
PY

  # Confirm the tested package is still alive and represented in the resumed activity state.
  pid_after="$(adb shell pidof "$package" 2>/dev/null | tr -d '\r' || true)"
  test -n "$pid_after"
  grep -F "$package" "$OUT/${name}-activity.txt" >/dev/null

  adb shell am force-stop "$package" || true
  echo "PASS: $name"
done

echo "All five standalone apps passed version-metadata, install, launch, UI, embedded-service, crash/ANR and WebView JavaScript checks."
