#!/usr/bin/env bash
set -euo pipefail

APK="/tmp/butsystem-test/ButSystem-v1.0.0-x86_64.apk"
test -s "$APK"

adb wait-for-device
adb logcat -c >/dev/null 2>&1 || true
adb install -r "$APK"

# Package metadata and minimum runtime contract.
adb shell dumpsys package com.dedsec.butsystem > /tmp/butsystem-package.txt
grep -q "versionName=1.0.0" /tmp/butsystem-package.txt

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
  adb logcat -d | tail -n 1000
  exit 1
fi

# Verify the original theme system is present in the Android-hosted UI.
grep -q "but_theme_mode" /tmp/butsystem-home.html
grep -q "light-theme" /tmp/butsystem-home.html
grep -q "butterfly_logo_light.jpg" /tmp/butsystem-home.html

# Verify offline Face Detector runtime assets are actually inside the APK and served locally.
curl -fsSL --max-time 10   http://127.0.0.1:16970/android-static/mediapipe/face_mesh/face_mesh.js   -o /tmp/face_mesh.js
test -s /tmp/face_mesh.js
curl -fsSL --max-time 15   http://127.0.0.1:16970/android-static/mediapipe/face_mesh/face_mesh_solution_simd_wasm_bin.wasm   -o /tmp/face_mesh.wasm
test "$(stat -c%s /tmp/face_mesh.wasm)" -gt 5000000

pid="$(adb shell pidof com.dedsec.butsystem | tr -d '\r' || true)"
test -n "$pid"
echo "ButSystem PID: $pid"

# Wait for an actual Cloudflare Quick Tunnel URL from the embedded Android binary.
cf_url=""
for i in $(seq 1 120); do
  adb logcat -d -s ButSystemServer:I '*:S' > /tmp/butsystem-server.log || true
  cf_url="$(grep -Eo 'https://[A-Za-z0-9-]+\.trycloudflare\.com' /tmp/butsystem-server.log | tail -n 1 || true)"
  if [ -n "$cf_url" ]; then
    echo "Cloudflare URL: $cf_url"
    break
  fi
  sleep 2
done

if [ -z "$cf_url" ]; then
  echo "Cloudflare quick tunnel did not become ready."
  adb logcat -d | tail -n 1200
  exit 1
fi

# Verify the public HTTPS tunnel carries real traffic back to this emulator.
cf_ok=0
for i in $(seq 1 60); do
  if curl -fsSL --max-time 10 "$cf_url/" -o /tmp/butsystem-cloudflare.html; then
    if grep -q "ButSystem" /tmp/butsystem-cloudflare.html; then
      cf_ok=1
      break
    fi
  fi
  sleep 3
done

if [ "$cf_ok" -ne 1 ]; then
  echo "Cloudflare URL was created, but end-to-end HTTPS traffic failed."
  adb logcat -d | tail -n 1400
  exit 1
fi

# Verify the Tor hidden service itself, not just a ServiceConnection log line.
# Tor can need a few minutes to bootstrap on a fresh emulator/network.
tor_url=""
for i in $(seq 1 150); do
  if curl -fsSL --max-time 5 http://127.0.0.1:16970/android/status -o /tmp/butsystem-status.json; then
    tor_url="$(python3 - <<'PY'
import json
try:
    with open("/tmp/butsystem-status.json", "r", encoding="utf-8") as f:
        print((json.load(f).get("onion_url") or "").strip())
except Exception:
    print("")
PY
)"
    if [[ "$tor_url" =~ ^http://[a-z2-7]{56}\.onion$ ]]; then
      echo "Tor onion URL: $tor_url"
      break
    fi
  fi
  sleep 2
done

if [[ ! "$tor_url" =~ ^http://[a-z2-7]{56}\.onion$ ]]; then
  echo "Tor hidden service did not become ready."
  echo "Last Android runtime status:"
  cat /tmp/butsystem-status.json 2>/dev/null || true
  echo
  echo "Tor-related logcat:"
  adb logcat -d | grep -Ei 'TorService|\btor\b|HiddenService|onion' | tail -n 800 || true
  exit 1
fi

if adb logcat -d | grep -A5 -B3 "FATAL EXCEPTION" | grep -q "com.dedsec.butsystem"; then
  echo "ButSystem crashed during smoke test."
  adb logcat -d | tail -n 1600
  exit 1
fi

echo "ButSystem runtime smoke test passed."
