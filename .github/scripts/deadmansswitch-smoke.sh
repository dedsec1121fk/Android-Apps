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

sleep 3.5

test -n "$(adb shell pidof "$PKG" | tr -d '\r')"
adb shell dumpsys activity activities >"$OUT/activities.txt"
grep -q "$PKG/.MainActivity" "$OUT/activities.txt"

adb exec-out screencap -p >"$OUT/main-screen.png" || true
test -s "$OUT/main-screen.png"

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
