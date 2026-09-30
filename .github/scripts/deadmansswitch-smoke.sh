#!/usr/bin/env bash
set -euo pipefail

APK="${DMS_APK:-/tmp/deadmansswitch-test/DeadMansSwitch.apk}"
PKG="com.dedsec.deadmansswitch"
ACTIVITY="$PKG/.MainActivity"
OUT="/tmp/dms-smoke"
mkdir -p "$OUT"

dismiss_system_ui_dialog() {
  # API 36 emulators occasionally surface an emulator/SystemUI ANR dialog while
  # the tested app itself remains healthy. Dismiss "Wait" and continue testing
  # the app instead of treating the emulator's System UI as an app failure.
  for _ in 1 2 3; do
    if ! adb shell uiautomator dump /sdcard/dms-system-ui.xml >/dev/null 2>&1; then
      return 0
    fi
    adb pull /sdcard/dms-system-ui.xml "$OUT/system-ui.xml" >/dev/null 2>&1 || return 0
    if ! grep -q "System UI isn't responding" "$OUT/system-ui.xml"; then
      return 0
    fi
    wait_xy="$(python3 - "$OUT/system-ui.xml" <<'PY'
import sys, xml.etree.ElementTree as ET, re
root=ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.attrib.get("text")=="Wait":
        m=re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2=map(int,m.groups())
            print((x1+x2)//2,(y1+y2)//2)
            break
PY
)"
    if [ -n "$wait_xy" ]; then
      adb shell input tap $wait_xy
      sleep 1
    else
      return 0
    fi
  done
}

test -s "$APK"
adb install -r "$APK" >/dev/null
adb shell pm clear "$PKG" >/dev/null || true
adb logcat -c >/dev/null 2>&1 || true

# Launch the real signed APK. Startup telemetry is emitted by the Activity at the
# same points that the loading view is attached, Python becomes ready, the main
# WebView finishes, and the loading view is dismissed.
adb shell am start -W -n "$ACTIVITY" >"$OUT/am-start.txt"
sleep 0.25
adb exec-out screencap -p >"$OUT/loading-screen.png" || true
test -s "$OUT/loading-screen.png"

# Wait for the real WebView UI to finish JavaScript initialization, not merely
# for the loading overlay to begin fading.
ready=0
for _ in $(seq 1 40); do
  adb logcat -d >"$OUT/logcat.txt"
  if grep -q "DMS_UI_READY" "$OUT/logcat.txt" && grep -q "DMSStartup.*MAIN_WEBVIEW_READY" "$OUT/logcat.txt"; then
    ready=1
    break
  fi
  sleep 0.5
done
if [ "$ready" -ne 1 ]; then
  echo "Main WebView did not report ready state." >&2
  grep -E "DMSStartup|DMS_UI_READY|chromium.*CONSOLE" "$OUT/logcat.txt" >&2 || true
  exit 1
fi

# Give Chromium one extra frame window after onPageFinished/JS initialization.
sleep 1.2

test -n "$(adb shell pidof "$PKG" | tr -d '\r')"
adb shell dumpsys activity activities >"$OUT/activities.txt"
grep -q "$PKG/.MainActivity" "$OUT/activities.txt"

dismiss_system_ui_dialog
sleep 0.5
adb exec-out screencap -p >"$OUT/main-screen.png" || true
test -s "$OUT/main-screen.png"

# Verify real UI content through accessibility when available. Older WebView /
# emulator combinations may need a couple retries before exposing the DOM.
ui_ok=0
for _ in $(seq 1 5); do
  if adb shell uiautomator dump /sdcard/dms-main.xml >/dev/null 2>&1 &&
     adb pull /sdcard/dms-main.xml "$OUT/main.xml" >/dev/null 2>&1; then
    if grep -Eq "Dead Man.s Switch|I NEED HELP|GitHub|Create / Update" "$OUT/main.xml"; then
      ui_ok=1
      break
    fi
  fi
  sleep 0.5
done
if [ "$ui_ok" -ne 1 ]; then
  echo "Main UI content was not exposed after WebView reported ready." >&2
  test -f "$OUT/main.xml" && cat "$OUT/main.xml" >&2 || true
  exit 1
fi

# Verify the bubble tabs were replaced by a working burger drawer.
menu_xy="$(python3 - "$OUT/main.xml" <<'PY'
import sys, xml.etree.ElementTree as ET, re
root=ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.attrib.get("content-desc")=="Open menu" or n.attrib.get("text") in ("☰","Open menu"):
        m=re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2=map(int,m.groups())
            print((x1+x2)//2,(y1+y2)//2)
            break
PY
)"
if [ -z "$menu_xy" ]; then
  echo "Burger menu button was not exposed to Android accessibility." >&2
  cat "$OUT/main.xml" >&2
  exit 1
fi
adb shell input tap $menu_xy
sleep 0.8
menu_ok=0
for _ in $(seq 1 6); do
  if adb shell uiautomator dump /sdcard/dms-menu.xml >/dev/null 2>&1 &&
     adb pull /sdcard/dms-menu.xml "$OUT/menu.xml" >/dev/null 2>&1; then
    all_labels=1
    for label in "Home" "GitHub" "Appearance" "I Need Help Setup" "Personal Details" "Files" "Tools"; do
      if ! grep -q "text=\"$label\"" "$OUT/menu.xml"; then all_labels=0; fi
    done
    if [ "$all_labels" -eq 1 ]; then
      menu_ok=1
      break
    fi
  fi
  sleep 0.5
done
if [ "$menu_ok" -ne 1 ]; then
  echo "Burger drawer did not expose all navigation items." >&2
  test -f "$OUT/menu.xml" && cat "$OUT/menu.xml" >&2 || true
  exit 1
fi

github_xy="$(python3 - "$OUT/menu.xml" <<'PY'
import sys, xml.etree.ElementTree as ET, re
root=ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.attrib.get("text")=="GitHub":
        m=re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.attrib.get("bounds",""))
        if m:
            x1,y1,x2,y2=map(int,m.groups())
            print((x1+x2)//2,(y1+y2)//2)
            break
PY
)"
test -n "$github_xy"
adb shell input tap $github_xy
sleep 0.8
github_ok=0
for _ in $(seq 1 6); do
  if adb shell uiautomator dump /sdcard/dms-github.xml >/dev/null 2>&1 &&
     adb pull /sdcard/dms-github.xml "$OUT/github.xml" >/dev/null 2>&1; then
    if grep -q "Set up verification once" "$OUT/github.xml" &&
       grep -q "Open GitHub Developer settings" "$OUT/github.xml" &&
       grep -Eq "Save (&amp;|&) get code" "$OUT/github.xml" &&
       grep -q "GitHub App / OAuth App Client ID" "$OUT/github.xml"; then
      github_ok=1
      break
    fi
  fi
  sleep 0.5
done
if [ "$github_ok" -ne 1 ]; then
  echo "GitHub verification setup screen did not render after menu navigation." >&2
  test -f "$OUT/github.xml" && cat "$OUT/github.xml" >&2 || true
  exit 1
fi
adb exec-out screencap -p >"$OUT/github-screen.png" || true
test -s "$OUT/github-screen.png"

adb logcat -d >"$OUT/logcat.txt"

grep -q "DMSStartup.*LOADING_SCREEN_SHOWN" "$OUT/logcat.txt"
grep -q "DMSStartup.*PYTHON_READY" "$OUT/logcat.txt"
grep -q "DMSStartup.*MAIN_WEBVIEW_READY" "$OUT/logcat.txt"
grep -q "DMSStartup.*LOADING_SCREEN_HIDDEN" "$OUT/logcat.txt"
grep -q "DMS_UI_READY" "$OUT/logcat.txt"

if grep -q "Uncaught SyntaxError.*index.html" "$OUT/logcat.txt"; then
  echo "JavaScript syntax error detected in the main UI." >&2
  grep "Uncaught SyntaxError.*index.html" "$OUT/logcat.txt" >&2 || true
  exit 1
fi

visible_ms="$(grep "DMSStartup.*LOADING_SCREEN_HIDDEN" "$OUT/logcat.txt" | tail -n1 | sed -n 's/.*visible_ms=\([0-9][0-9]*\).*/\1/p')"
test -n "$visible_ms"
if [ "$visible_ms" -lt 1500 ]; then
  echo "Loading screen was visible for only ${visible_ms}ms; expected at least 1500ms." >&2
  grep "DMSStartup" "$OUT/logcat.txt" >&2 || true
  exit 1
fi

# Detect a fatal crash belonging to this package.
if grep -E -A 25 "FATAL EXCEPTION|AndroidRuntime.*FATAL" "$OUT/logcat.txt" | grep -q "$PKG"; then
  echo "Fatal crash detected for $PKG" >&2
  grep -E -A 25 "FATAL EXCEPTION|AndroidRuntime.*FATAL" "$OUT/logcat.txt" >&2 || true
  exit 1
fi

echo "Dead Man's Switch startup smoke test passed; loading screen visible_ms=$visible_ms."
