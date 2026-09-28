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

# Launch and verify the native loading screen is actually visible.
adb shell am start -W -n "$ACTIVITY" >/tmp/dms-am-start.txt
sleep 0.20
adb shell uiautomator dump /sdcard/dms-loading.xml >/dev/null
adb pull /sdcard/dms-loading.xml "$OUT/loading.xml" >/dev/null
grep -q "Dead Man" "$OUT/loading.xml"
if ! grep -Eq "Preparing app|Opening app" "$OUT/loading.xml"; then
  echo "Expected visible startup loading text was not found." >&2
  cat "$OUT/loading.xml" >&2
  exit 1
fi

# Wait for the minimum splash time plus WebView startup, then make sure the app
# is still alive and the loading overlay has gone away.
sleep 3
test -n "$(adb shell pidof "$PKG" | tr -d '\r')"
adb shell dumpsys activity activities >"$OUT/activities.txt"
grep -q "$PKG/.MainActivity" "$OUT/activities.txt"

adb shell uiautomator dump /sdcard/dms-main.xml >/dev/null
adb pull /sdcard/dms-main.xml "$OUT/main.xml" >/dev/null
if grep -Eq "Preparing app|Opening app" "$OUT/main.xml"; then
  echo "Loading screen did not dismiss after startup." >&2
  cat "$OUT/main.xml" >&2
  exit 1
fi

# WebView accessibility differs between Android versions, so treat these as
# affirmative checks when available rather than requiring one exact text tree.
if ! grep -Eq "GitHub|I Need Help|Dead Man" "$OUT/main.xml"; then
  echo "Main UI text was not exposed to UIAutomator; checking runtime health instead."
fi

adb logcat -d >"$OUT/logcat.txt"
if grep -E -A 20 "FATAL EXCEPTION|AndroidRuntime.*FATAL" "$OUT/logcat.txt" | grep -q "$PKG"; then
  echo "Fatal crash detected for $PKG" >&2
  grep -E -C 8 "FATAL EXCEPTION|AndroidRuntime.*FATAL" "$OUT/logcat.txt" >&2 || true
  exit 1
fi

echo "Dead Man's Switch startup smoke test passed."
