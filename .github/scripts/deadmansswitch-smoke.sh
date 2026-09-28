#!/usr/bin/env bash
set -euo pipefail

APK="${DMS_APK:-/tmp/deadmansswitch-test/DeadMansSwitch.apk}"
PKG="com.dedsec.deadmansswitch"
ACTIVITY="$PKG/.MainActivity"
OUT="/tmp/dms-smoke"
mkdir -p "$OUT"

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
