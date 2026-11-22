#!/usr/bin/env bash
set -euo pipefail

# Manual API-36 emulator smoke test for both bilingual Android apps.
# No network scanning, external downloads by the apps, APK uninstall, or user-data collection.
dir="$1"
if [[ -z "$dir" || ! -d "$dir" ]]; then
    echo "Usage: native-bilingual-smoke.sh /path/to/apks" >&2
    exit 2
fi
cd "$dir"
sha256sum -c SHA256SUMS.txt
sdk="$ANDROID_HOME"
apksigner="$sdk/build-tools/36.0.0/apksigner"
aapt="$sdk/build-tools/36.0.0/aapt"
test -x "$apksigner"
test -x "$aapt"

for spec in "AndroidAppLauncher:com.dedsec.applauncher" "DedSecsNetwork:com.dedsec.network"; do
    IFS=: read -r app package <<< "$spec"
    apk="$dir/$app-debug.apk"
    if [[ ! -s "$apk" && "$app" == "DedSecsNetwork" ]]; then
        echo "[SMOKE] Standalone Network APK not included in this focused launcher-only build"
        continue
    fi
    test -s "$apk"
    "$apksigner" verify "$apk"
    "$aapt" dump badging "$apk" | grep -F "package: name='$package'" >/dev/null
    "$aapt" dump badging "$apk" | grep -F "sdkVersion:'26'" >/dev/null
    echo "[SMOKE] Installing $app / $package"
    # Cold emulators occasionally reset the package-manager binder on their
    # first large APK install. Retry *transport-only* failures, not genuine
    # Android install rejections such as ABI, signature or minSdk mismatch.
    installed=0
    for attempt in 1 2 3; do
        output="$(adb install --no-streaming -r "$apk" 2>&1)" && {
            printf '%s\n' "$output"
            installed=1
            break
        }
        printf '%s\n' "$output" >&2
        if ! printf '%s\n' "$output" | grep -Eqi 'Broken pipe|device offline|device not found|connection reset|closed|transport error|service package'; then
            echo "Non-transient APK installation failure for $app" >&2
            exit 1
        fi
        echo "[SMOKE] Retrying transient emulator install failure ($attempt/3)" >&2
        adb wait-for-device
        adb shell getprop sys.boot_completed >/dev/null 2>&1 || true
        sleep 5
    done
    if [[ "$installed" -ne 1 ]]; then
        echo "Emulator package service did not recover for $app" >&2
        exit 1
    fi
    adb shell logcat -c >/dev/null 2>&1 || true # API26 emulator may deny clearing log buffer
    adb shell am force-stop "$package" || true

    if [[ "$app" == "AndroidAppLauncher" ]]; then
        component="$package/.HomeActivity"
    else
        component="$package/.MainActivity"
    fi
    start_output="$(adb shell am start -W -n "$component")"
    printf '%s\n' "$start_output"
    echo "$start_output" | grep -q 'Status: ok'
    sleep 4
    pid="$(adb shell pidof "$package" | tr -d '\r' | tr -d '[:space:]')"
    if [[ -z "$pid" ]]; then
        adb logcat -d -v brief | tail -100
        echo "App exited immediately after launch: $package" >&2
        exit 1
    fi
    echo "[SMOKE] $app process alive pid=$pid"
    if [[ "$app" == "AndroidAppLauncher" ]]; then
        # The HOME/DEFAULT intent-filter must be present for Android's
        # default-launcher picker and RoleManager. Shell launch alone is insufficient.
        manifest="$("$aapt" dump xmltree "$apk" AndroidManifest.xml)"
        if ! grep -q 'android.intent.category.HOME' <<< "$manifest"; then
            echo "Launcher APK does not declare android.intent.category.HOME" >&2
            exit 1
        fi
        if ! grep -q 'android.intent.category.DEFAULT' <<< "$manifest"; then
            echo "Launcher APK does not declare android.intent.category.DEFAULT" >&2
            exit 1
        fi
        echo "[SMOKE] Launcher declares real HOME/DEFAULT intent filter"
    fi

    # Accessibility snapshot is helpful but not required for launch verification.
    adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
    if adb shell cat /sdcard/window.xml > "/tmp/$app-window.xml" 2>/dev/null; then
        echo "[SMOKE] UI hierarchy captured (may contain translated app names)"
    fi

    logs="$(adb logcat -d -v brief | tail -n 3500)"
    if echo "$logs" | grep -E -A 8 'FATAL EXCEPTION' | grep -F "$package" >/dev/null; then
        echo "Fatal Java exception detected in $package" >&2
        echo "$logs" | grep -E -A 15 'FATAL EXCEPTION' | tail -100 >&2
        exit 1
    fi
    adb shell am force-stop "$package"
done

echo "[SMOKE] Requested Android APKs installed, launched and remained alive."
