#!/usr/bin/env bash
set -Eeuo pipefail

SMOKE_STAGE="startup"
smoke_failure() {
  rc=$?
  trap - ERR
  echo "ButSystem smoke failed during: $SMOKE_STAGE (exit $rc)"
  echo "Recent Android/Python diagnostics:"
  adb logcat -d 2>/dev/null | grep -Ei 'ButSystem|python|chaquopy|traceback|exception|werkzeug|flask|sqlite|error' | tail -n 1400 || true
  exit "$rc"
}
trap smoke_failure ERR

APK="${BUTSYSTEM_APK:-/tmp/butsystem-test/ButSystem.apk}"
if [ ! -s "$APK" ]; then
  shopt -s nullglob
  apk_candidates=(/tmp/butsystem-test/*.apk)
  shopt -u nullglob
  if [ "${#apk_candidates[@]}" -eq 1 ] && [ -s "${apk_candidates[0]}" ]; then
    APK="${apk_candidates[0]}"
  else
    echo "ButSystem smoke APK not found or staging is ambiguous."
    echo "Expected: /tmp/butsystem-test/ButSystem.apk"
    echo "Staged files:"
    ls -lah /tmp/butsystem-test 2>/dev/null || true
    exit 1
  fi
fi
echo "Using smoke-test APK: $APK"

LOCAL_FORWARD_PORT=16970
LOCAL_PORT=""
forward_detected_local_server() {
  local detected=""
  local i
  for i in $(seq 1 90); do
    detected="$(adb logcat -d -s ButSystemServer:I '*:S' 2>/dev/null \
      | sed -nE 's#.*Starting embedded cloudflared for http://127\.0\.0\.1:([0-9]+).*#\1#p' \
      | tail -n 1 | tr -d '\r' || true)"
    if [[ "$detected" =~ ^[0-9]+$ ]]; then
      adb forward --remove "tcp:$LOCAL_FORWARD_PORT" >/dev/null 2>&1 || true
      adb forward "tcp:$LOCAL_FORWARD_PORT" "tcp:$detected" >/dev/null
      if curl -fsSL --max-time 3 "http://127.0.0.1:$LOCAL_FORWARD_PORT/android/status" \
          -o /tmp/butsystem-forward-status.json; then
        LOCAL_PORT="$detected"
        echo "Detected ButSystem local port: $LOCAL_PORT"
        return 0
      fi
    fi
    sleep 2
  done
  echo "Could not discover a reachable ButSystem local server port." >&2
  adb logcat -d -s ButSystemServer:I '*:S' | tail -n 300 || true
  return 1
}

EXPECTED_VERSION="$(python3 - <<'PY'
import json
with open("Python-to-APK-AI-Toolkit/projects/ButSystem/project.json", "r", encoding="utf-8") as f:
    print(json.load(f)["version_name"])
PY
)"
test -n "$EXPECTED_VERSION"

SMOKE_STAGE="APK installation"
adb wait-for-device
adb logcat -c >/dev/null 2>&1 || true
adb install -r "$APK"

# Package metadata and minimum runtime contract.
adb shell dumpsys package com.dedsec.butsystem > /tmp/butsystem-package.txt
grep -q "versionName=$EXPECTED_VERSION" /tmp/butsystem-package.txt

SMOKE_STAGE="app launch"
adb shell am start -W -n com.dedsec.butsystem/.MainActivity
forward_detected_local_server

SMOKE_STAGE="local server health check"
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

SMOKE_STAGE="mobile links and QR page"
curl -fsSL --max-time 10 http://127.0.0.1:16970/android/links -o /tmp/butsystem-links.html
grep -q "Links &amp; QR codes" /tmp/butsystem-links.html
grep -q "data:image/svg+xml;base64" /tmp/butsystem-links.html
grep -q "Same Wi-Fi" /tmp/butsystem-links.html

# Verify offline Face Detector runtime assets are actually inside the APK and served locally.
SMOKE_STAGE="Face Mesh JavaScript asset"
curl -fsSL --max-time 10   http://127.0.0.1:16970/android-static/mediapipe/face_mesh/face_mesh.js   -o /tmp/face_mesh.js
test -s /tmp/face_mesh.js
SMOKE_STAGE="Face Mesh SIMD WASM asset"
curl -fsSL --max-time 15   http://127.0.0.1:16970/android-static/mediapipe/face_mesh/face_mesh_solution_simd_wasm_bin.wasm   -o /tmp/face_mesh.wasm
test "$(stat -c%s /tmp/face_mesh.wasm)" -gt 5000000


# Authenticated core-route smoke checks. Create the first Creator account through
# the same in-app route used on a fresh installation, then render the major modules.
BASE="http://127.0.0.1:16970"
COOKIE_JAR="/tmp/butsystem-cookies.txt"
SMOKE_PASSWORD="$(python3 - <<'PY'
import secrets
print("S9!" + secrets.token_hex(12) + "aA")
PY
)"
SECONDARY_PASSWORD="$(python3 - <<'PY'
import secrets
print("T8!" + secrets.token_hex(12) + "bB")
PY
)"
SMOKE_STAGE="Creator setup page"
curl -fsSL -c "$COOKIE_JAR" "$BASE/android/setup" -o /tmp/butsystem-setup.html
CSRF="$(python3 - <<'PY'
import re
html = open("/tmp/butsystem-setup.html", "r", encoding="utf-8").read()
m = re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
if not m:
    raise SystemExit("CSRF token not found on Android setup page")
print(m.group(1))
PY
)"
test -n "$CSRF"

SMOKE_STAGE="Creator account creation"
SETUP_CODE="$(curl -sS -o /tmp/butsystem-setup-post.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "username=smokeadmin" \
  --data-urlencode "password=$SMOKE_PASSWORD" \
  --data-urlencode "confirm=$SMOKE_PASSWORD" \
  "$BASE/android/setup")"
case "$SETUP_CODE" in
  302|303) ;;
  *) echo "Creator setup returned unexpected HTTP $SETUP_CODE"; cat /tmp/butsystem-setup-post.html; exit 1 ;;
esac

# The first-run setup page is deliberately self-contained. Verify the full
# production theme only after authentication on a normal base.html page.
SMOKE_STAGE="authenticated theme markers"
curl -fsSL -L -b "$COOKIE_JAR" -c "$COOKIE_JAR"   "$BASE/profiler" -o /tmp/butsystem-auth-theme.html
grep -q "but_theme_mode" /tmp/butsystem-auth-theme.html
grep -q "light-theme" /tmp/butsystem-auth-theme.html
grep -q "butterfly_logo_light.jpg" /tmp/butsystem-auth-theme.html

SMOKE_STAGE="authenticated core routes"
for route in \
  /profiler \
  /files \
  /chats \
  /groups \
  /stories \
  /reports \
  /face-detector \
  /settings/security \
  /settings/appearance \
  /admin \
  /android/admin/signups
do
  safe="$(printf '%s' "$route" | tr '/?' '__')"
  curl -fsSL -L -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
    "$BASE$route" -o "/tmp/butsystem-route-$safe.html"
  test -s "/tmp/butsystem-route-$safe.html"
done

# Exercise the file manager with a real multipart upload.
SMOKE_STAGE="file manager upload"
printf 'ButSystem Android smoke upload\n' > /tmp/butsystem-smoke-upload.txt
curl -fsSL -L -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  -F "csrf_token=$CSRF" \
  -F "p=" \
  -F "conflict=replace" \
  -F "files=@/tmp/butsystem-smoke-upload.txt;type=text/plain" \
  "$BASE/upload" -o /tmp/butsystem-files-after-upload.html
grep -q "butsystem-smoke-upload.txt" /tmp/butsystem-files-after-upload.html

# Exercise core data mutation flows: account approval, direct chat, groups,
# reports, profiler entries, and stories.
SMOKE_STAGE="secondary user signup"
SIGNUP_COOKIE="/tmp/butsystem-signup-cookies.txt"
curl -fsSL -c "$SIGNUP_COOKIE" "$BASE/signup" -o /tmp/butsystem-signup.html
SIGNUP_CSRF="$(python3 - <<'PY'
import re
html=open("/tmp/butsystem-signup.html","r",encoding="utf-8").read()
m=re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
if not m:
    raise SystemExit("CSRF token not found on signup page")
print(m.group(1))
PY
)"
curl -fsSL -b "$SIGNUP_COOKIE" -c "$SIGNUP_COOKIE" \
  --data-urlencode "csrf_token=$SIGNUP_CSRF" \
  --data-urlencode "u1=smokeuser" \
  --data-urlencode "u2=smokeuser" \
  --data-urlencode "p1=$SECONDARY_PASSWORD" \
  --data-urlencode "p2=$SECONDARY_PASSWORD" \
  "$BASE/signup" -o /tmp/butsystem-signup-result.html

SMOKE_STAGE="secondary user approval"
curl -fsSL -L -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "username=smokeuser" \
  "$BASE/android/admin/signups/approve" -o /tmp/butsystem-approve-result.html

# Direct message to the newly approved user.
SMOKE_STAGE="direct messaging"
DM_CODE="$(curl -sS -o /tmp/butsystem-dm-send.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "body=ButSystem smoke direct message" \
  "$BASE/chat/smokeuser/send")"
case "$DM_CODE" in 302|303) ;; *) echo "DM send failed: HTTP $DM_CODE"; exit 1 ;; esac
curl -fsSL -L -b "$COOKIE_JAR" "$BASE/chat/smokeuser" -o /tmp/butsystem-dm.html
grep -q "ButSystem smoke direct message" /tmp/butsystem-dm.html

# Group creation plus group text message.
SMOKE_STAGE="group creation and messaging"
curl -sS -D /tmp/butsystem-group-headers.txt -o /tmp/butsystem-group-create.html \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "name=ButSystem Smoke Group" \
  --data-urlencode "members=smokeuser" \
  "$BASE/groups/create"
GROUP_PATH="$(awk 'BEGIN{IGNORECASE=1} /^Location:/{gsub("\r",""); print $2}' /tmp/butsystem-group-headers.txt | tail -n1)"
if [[ ! "$GROUP_PATH" =~ ^/groups/[0-9]+/chat$ ]]; then
  echo "Could not determine created group URL: $GROUP_PATH"
  cat /tmp/butsystem-group-headers.txt
  exit 1
fi
GID="$(printf '%s' "$GROUP_PATH" | sed -E 's#^/groups/([0-9]+)/chat$#\1#')"
GROUP_SEND_CODE="$(curl -sS -o /tmp/butsystem-group-send.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "body=ButSystem smoke group message" \
  "$BASE/groups/$GID/send")"
case "$GROUP_SEND_CODE" in 302|303) ;; *) echo "Group send failed: HTTP $GROUP_SEND_CODE"; exit 1 ;; esac
curl -fsSL -L -b "$COOKIE_JAR" "$BASE/groups/$GID/chat" -o /tmp/butsystem-group-chat.html
grep -q "ButSystem smoke group message" /tmp/butsystem-group-chat.html

# Encrypted report create/read.
SMOKE_STAGE="encrypted reports"
REPORT_CODE="$(curl -sS -o /tmp/butsystem-report-create.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "title=Smoke Report" \
  --data-urlencode "subject=Android runtime" \
  --data-urlencode "text=Encrypted report smoke content" \
  "$BASE/reports/create")"
case "$REPORT_CODE" in 302|303) ;; *) echo "Report create failed: HTTP $REPORT_CODE"; exit 1 ;; esac
curl -fsSL -L -b "$COOKIE_JAR" "$BASE/reports" -o /tmp/butsystem-reports.html
grep -q "Smoke Report" /tmp/butsystem-reports.html
grep -q "Encrypted report smoke content" /tmp/butsystem-reports.html

# Profiler create/read.
SMOKE_STAGE="profiler mutation"
PROFILER_CODE="$(curl -sS -o /tmp/butsystem-profiler-create.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  --data-urlencode "first=Smoke" \
  --data-urlencode "last=Profile" \
  --data-urlencode "info=Android profiler smoke content" \
  "$BASE/profiler/create")"
case "$PROFILER_CODE" in 302|303) ;; *) echo "Profiler create failed: HTTP $PROFILER_CODE"; exit 1 ;; esac
curl -fsSL -L -b "$COOKIE_JAR" "$BASE/profiler" -o /tmp/butsystem-profiler.html
grep -q "Smoke" /tmp/butsystem-profiler.html
grep -q "Profile" /tmp/butsystem-profiler.html

SMOKE_STAGE="profiler ZIP export"
curl -fsSL -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  "$BASE/profiler/export" -o /tmp/Profiler-Smoke.zip
unzip -t /tmp/Profiler-Smoke.zip >/dev/null
unzip -p /tmp/Profiler-Smoke.zip profiles.json > /tmp/butsystem-profiler-export.json
grep -q "Android profiler smoke content" /tmp/butsystem-profiler-export.json

SMOKE_STAGE="profiler ZIP import"
curl -fsSL -L -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  -F "csrf_token=$CSRF" \
  -F "profiler_zip=@/tmp/Profiler-Smoke.zip;type=application/zip" \
  "$BASE/android/profiler/combine" -o /tmp/butsystem-profiler-combine.html
grep -qi "Profiler" /tmp/butsystem-profiler-combine.html

SMOKE_STAGE="signed update preserves app data"

# The APK contains Python, Tor, Cloudflare and offline ML assets, so Android's
# package replacement temporarily needs substantial free /data space. Refuse
# to run the persistence assertion on a starved emulator, and trim disposable
# package caches once before the update when necessary.
DATA_FREE_KB="$(adb shell df -Pk /data 2>/dev/null | awk 'NR==2 {print $4}' | tr -d '\r' || true)"
if [[ "$DATA_FREE_KB" =~ ^[0-9]+$ ]] && [ "$DATA_FREE_KB" -lt 1048576 ]; then
  echo "Only $DATA_FREE_KB KB free on /data; trimming Android caches before update."
  adb shell pm trim-caches 1G >/dev/null 2>&1 || true
  sleep 2
  DATA_FREE_KB="$(adb shell df -Pk /data 2>/dev/null | awk 'NR==2 {print $4}' | tr -d '\r' || true)"
fi
echo "Free /data before signed update: ${DATA_FREE_KB:-unknown} KB"
if [[ "$DATA_FREE_KB" =~ ^[0-9]+$ ]] && [ "$DATA_FREE_KB" -lt 524288 ]; then
  echo "Insufficient Android /data space for a reliable signed-update test."
  adb shell df -h /data || true
  exit 1
fi

# Stop the running Python/Tor/Cloudflare process before replacing the APK.
# This mirrors a clean application update and avoids Android 35+ racing a
# package replacement against a large active native/Python process.
adb shell am force-stop com.dedsec.butsystem >/dev/null 2>&1 || true
sleep 2

# Non-streaming install is more reliable for this large universal APK on newer
# Android versions. -r preserves the package's existing app-private data.
adb install --no-streaming -r "$APK"

# Android 35+ can return from install -r before PackageManager has completely
# finished swapping the old APK/task. Wait for the package path/version to be
# readable and stable for several consecutive checks before relaunching.
stable_checks=0
last_pkg_path=""
for i in $(seq 1 60); do
  pkg_path="$(adb shell pm path com.dedsec.butsystem 2>/dev/null | tr -d '\r' | head -n 1 || true)"
  pkg_version="$(adb shell dumpsys package com.dedsec.butsystem 2>/dev/null \
    | sed -n 's/.*versionName=//p' | head -n 1 | tr -d '\r' || true)"
  if [[ "$pkg_path" == package:* ]] && [ "$pkg_version" = "$EXPECTED_VERSION" ]; then
    if [ "$pkg_path" = "$last_pkg_path" ]; then
      stable_checks=$((stable_checks + 1))
    else
      stable_checks=1
      last_pkg_path="$pkg_path"
    fi
    if [ "$stable_checks" -ge 3 ]; then
      break
    fi
  else
    stable_checks=0
  fi
  sleep 2
done
if [ "$stable_checks" -lt 3 ]; then
  echo "Updated ButSystem package did not become stable after install -r."
  adb shell dumpsys package com.dedsec.butsystem | head -n 200 || true
  exit 1
fi

adb shell am force-stop com.dedsec.butsystem >/dev/null 2>&1 || true
sleep 2
adb logcat -c >/dev/null 2>&1 || true
adb shell am start -W -n com.dedsec.butsystem/.MainActivity >/tmp/butsystem-relaunch.txt
forward_detected_local_server

# Authenticate again after the update instead of relying on an in-memory
# WebView/session cookie. This proves the Creator account, encryption keys and
# Profiler database content survived the signed package replacement itself.
UPDATE_COOKIE="/tmp/butsystem-update-cookies.txt"
curl -fsSL -c "$UPDATE_COOKIE" "$BASE/login" -o /tmp/butsystem-update-login.html
UPDATE_CSRF="$(python3 - <<'PY'
import re
html = open("/tmp/butsystem-update-login.html", "r", encoding="utf-8").read()
m = re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
if not m:
    raise SystemExit("CSRF token not found after signed update")
print(m.group(1))
PY
)"
UPDATE_LOGIN_CODE="$(curl -sS -o /tmp/butsystem-update-login-post.html -w '%{http_code}' \
  -b "$UPDATE_COOKIE" -c "$UPDATE_COOKIE" \
  --data-urlencode "csrf_token=$UPDATE_CSRF" \
  --data-urlencode "username=smokeadmin" \
  --data-urlencode "password=$SMOKE_PASSWORD" \
  "$BASE/login")"
case "$UPDATE_LOGIN_CODE" in
  302|303) ;;
  *)
    echo "Creator login failed after signed update: HTTP $UPDATE_LOGIN_CODE"
    cat /tmp/butsystem-update-login-post.html || true
    exit 1
    ;;
esac

persist_ok=0
for i in $(seq 1 45); do
  if curl -fsSL -L --max-time 5 -b "$UPDATE_COOKIE" -c "$UPDATE_COOKIE" \
      "$BASE/profiler" -o /tmp/butsystem-profiler-after-update.html; then
    if grep -q "Smoke" /tmp/butsystem-profiler-after-update.html \
        && grep -q "Profile" /tmp/butsystem-profiler-after-update.html \
        && grep -q "Android profiler smoke content" /tmp/butsystem-profiler-after-update.html; then
      persist_ok=1
      break
    fi
  fi
  sleep 2
done
if [ "$persist_ok" -ne 1 ]; then
  echo "ButSystem Creator/Profile data did not survive signed APK update."
  adb logcat -d | tail -n 1200
  exit 1
fi
echo "Signed update preserved Creator account and Profiler data."

# Story image upload/read with a tiny valid PNG.
SMOKE_STAGE="story upload"
python3 - <<'PY'
import base64
png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2n3sAAAAASUVORK5CYII="
open("/tmp/butsystem-story.png","wb").write(base64.b64decode(png))
PY
STORY_CODE="$(curl -sS -o /tmp/butsystem-story-upload.html -w '%{http_code}' \
  -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  -F "csrf_token=$CSRF" \
  -F "story=@/tmp/butsystem-story.png;type=image/png" \
  "$BASE/stories/upload")"
case "$STORY_CODE" in 302|303) ;; *) echo "Story upload failed: HTTP $STORY_CODE"; exit 1 ;; esac
curl -fsSL -L -b "$COOKIE_JAR" "$BASE/stories/view/smokeadmin" -o /tmp/butsystem-story-view.html
grep -qi "Story" /tmp/butsystem-story-view.html

echo "Core data mutation flows passed."

# Exercise the loopback-only biometric enrollment server path. The hardware
# BiometricPrompt itself is covered on a physical device because CI emulators
# do not have a real enrolled face/fingerprint.
SMOKE_STAGE="biometric enrollment server path"
curl -fsSL -b "$COOKIE_JAR" -c "$COOKIE_JAR" \
  --data-urlencode "csrf_token=$CSRF" \
  "$BASE/android/biometric/enroll" -o /tmp/butsystem-biometric-enroll.json
python3 - <<'PY'
import json
data = json.load(open("/tmp/butsystem-biometric-enroll.json", "r", encoding="utf-8"))
assert data.get("ok") is True, data
assert isinstance(data.get("token"), str) and len(data["token"]) >= 20, data
assert data.get("username") == "smokeadmin", data
print("Biometric enrollment server path passed.")
PY

# Verify the LAN HTTPS listener independently of the in-app loopback listener.
SMOKE_STAGE="LAN HTTPS listener"
curl -fsSL "$BASE/android/status" -o /tmp/butsystem-status.json
LAN_PORT="$(python3 - <<'PY'
import json
data=json.load(open("/tmp/butsystem-status.json","r",encoding="utf-8"))
print(int(data.get("lan_port") or 0))
PY
)"
test "$LAN_PORT" -gt 0
adb forward tcp:16969 "tcp:$LAN_PORT"
curl -kfsSL --max-time 10 https://127.0.0.1:16969/ -o /tmp/butsystem-lan-https.html
grep -q "ButSystem" /tmp/butsystem-lan-https.html
echo "Authenticated routes, file manager, biometric server path, and LAN HTTPS passed."

SMOKE_STAGE="app process liveness"
pid="$(adb shell pidof com.dedsec.butsystem | tr -d '\r' || true)"
test -n "$pid"
echo "ButSystem PID: $pid"

# Wait for an actual Cloudflare Quick Tunnel URL from the embedded Android binary.
SMOKE_STAGE="Cloudflare quick tunnel creation"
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
SMOKE_STAGE="Cloudflare end-to-end traffic"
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

CF_TRANSIENT=0
if [ "$cf_ok" -ne 1 ]; then
  # Accountless trycloudflare tunnels explicitly have no uptime guarantee and
  # can intermittently return Cloudflare 530 even after the connector is
  # registered. Treat that as external infrastructure flakiness only when the
  # embedded connector itself is demonstrably registered and the local server
  # has already passed its HTTPS/runtime tests.
  adb logcat -d -s ButSystemServer:I '*:S' > /tmp/butsystem-server-final.log || true
  if grep -q "Registered tunnel connection" /tmp/butsystem-server-final.log; then
    CF_TRANSIENT=1
    echo "Cloudflare quick tunnel registered, but public edge traffic is temporarily unavailable; continuing smoke."
  else
    echo "Cloudflare URL was created, but the embedded connector never registered."
    adb logcat -d | tail -n 1400
    exit 1
  fi
fi

if [ "$CF_TRANSIENT" -eq 0 ]; then
  # Prove a real user can authenticate through the worldwide HTTPS endpoint.
  SMOKE_STAGE="worldwide HTTPS login"
  PUBLIC_COOKIE="/tmp/butsystem-public-cookies.txt"
  curl -fsSL -c "$PUBLIC_COOKIE" "$cf_url/login" -o /tmp/butsystem-public-login.html
  PUBLIC_CSRF="$(python3 - <<'PY'
import re
html = open("/tmp/butsystem-public-login.html", "r", encoding="utf-8").read()
m = re.search(r'name="csrf_token"\s+value="([^"]+)"', html)
if not m:
    raise SystemExit("CSRF token not found on public login page")
print(m.group(1))
PY
)"
  PUBLIC_LOGIN_CODE="$(curl -sS -o /tmp/butsystem-public-login-post.html -w '%{http_code}' \
    -b "$PUBLIC_COOKIE" -c "$PUBLIC_COOKIE" \
    --data-urlencode "csrf_token=$PUBLIC_CSRF" \
    --data-urlencode "username=smokeadmin" \
    --data-urlencode "password=$SMOKE_PASSWORD" \
    "$cf_url/login")"
  case "$PUBLIC_LOGIN_CODE" in
    302|303) ;;
    *) echo "Worldwide HTTPS login returned unexpected HTTP $PUBLIC_LOGIN_CODE"; cat /tmp/butsystem-public-login-post.html; exit 1 ;;
  esac
  curl -fsSL -L -b "$PUBLIC_COOKIE" -c "$PUBLIC_COOKIE" "$cf_url/profiler" -o /tmp/butsystem-public-profiler.html
  grep -qi "Profiler" /tmp/butsystem-public-profiler.html
  echo "Worldwide HTTPS login passed."

  # Public tunnel must not expose Android-only status/biometric control endpoints.
  SMOKE_STAGE="public Android-endpoint isolation"
  PUBLIC_STATUS_CODE="$(curl -sS --max-time 10 -o /tmp/butsystem-public-status.json -w '%{http_code}' "$cf_url/android/status")"
  if [ "$PUBLIC_STATUS_CODE" != "403" ]; then
    echo "Android-only status endpoint was unexpectedly reachable through Cloudflare: HTTP $PUBLIC_STATUS_CODE"
    cat /tmp/butsystem-public-status.json || true
    exit 1
  fi
fi

# Verify the Tor hidden service itself, not just a ServiceConnection log line.
# Tor can need a few minutes to bootstrap on a fresh emulator/network.
SMOKE_STAGE="Tor hidden service"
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

SMOKE_STAGE="final crash check"
if adb logcat -d | grep -A5 -B3 "FATAL EXCEPTION" | grep -q "com.dedsec.butsystem"; then
  echo "ButSystem crashed during smoke test."
  adb logcat -d | tail -n 1600
  exit 1
fi

echo "ButSystem runtime smoke test passed."
