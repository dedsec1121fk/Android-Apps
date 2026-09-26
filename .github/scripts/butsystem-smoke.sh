#!/usr/bin/env bash
set -euo pipefail

APK="Apk's/ButSystem-v1.0.0-x86_64.apk"
test -s "$APK"

adb wait-for-device
adb logcat -c >/dev/null 2>&1 || true
adb install -r "$APK"
adb shell am start -W -n com.dedsec.butsystem/.MainActivity

adb forward tcp:16970 tcp:6970

ok=0
for i in $(seq 1 90); do
  if curl -fsSL --max-time 5 http://127.0.0.1:16970/ -o /tmp/butsystem-home.html; then
    if grep -q "Create Creator account" /tmp/butsystem-home.html; then
      ok=1
      break
    fi
  fi
  sleep 2
done

if [ "$ok" -ne 1 ]; then
  echo "ButSystem local Flask server did not become healthy."
  adb logcat -d | tail -n 800
  exit 1
fi

pid="$(adb shell pidof com.dedsec.butsystem | tr -d '\r' || true)"
test -n "$pid"
echo "ButSystem PID: $pid"

cf=0
for i in $(seq 1 90); do
  adb logcat -d -s ButSystemServer:I '*:S' > /tmp/butsystem-server.log || true
  if grep -Eq 'https://[A-Za-z0-9-]+\.trycloudflare\.com' /tmp/butsystem-server.log; then
    cf=1
    grep -Eo 'https://[A-Za-z0-9-]+\.trycloudflare\.com' /tmp/butsystem-server.log | tail -n 1
    break
  fi
  sleep 2
done

if [ "$cf" -ne 1 ]; then
  echo "Cloudflare quick tunnel did not become ready."
  adb logcat -d | tail -n 1000
  exit 1
fi

adb logcat -d -s ButSystemServer:I '*:S' > /tmp/butsystem-server.log || true
grep -q "Embedded Tor service connected" /tmp/butsystem-server.log

if adb logcat -d | grep -A5 -B3 "FATAL EXCEPTION" | grep -q "com.dedsec.butsystem"; then
  echo "ButSystem crashed during smoke test."
  adb logcat -d | tail -n 1200
  exit 1
fi

echo "ButSystem runtime smoke test passed."
