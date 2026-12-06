#!/usr/bin/env bash
set -euo pipefail
apk="$(realpath "$1")"
pkg=com.dedsec.applauncher
proof="$RUNNER_TEMP/launcher-arm64-install-proof.txt"
rm -f "$proof"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test -s "$apk"
expected_version="${EXPECTED_LAUNCHER_VERSION:-3.3.87}"
expected_code="${EXPECTED_LAUNCHER_CODE:-107}"
previous="${2:-}"
abi="$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')"
echo "Android advertised ABIs: $abi"
sdk="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
bridge="$(adb shell getprop ro.dalvik.vm.native.bridge | tr -d '\r')"
echo "Android API: $sdk; native bridge: $bridge"
test "$sdk" = 30
if [[ "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" != "arm64-v8a" && ( -z "$bridge" || "$bridge" == "0" ) ]]; then
    echo "::error::ARM64 translation is not enabled on this test device."
    exit 1
fi
if ! grep -Eq '(^|,)arm64-v8a(,|$)' <<< "$abi"; then
    echo "::error::This emulator cannot verify ARM64 installation. Do not publish an untested phone APK."
    exit 1
fi
# Remove only the CI emulator's previously tested x86 build, not anything
# on a real device. The release package must be accepted without -t,
# downgrade flags, signature bypasses or install verification overrides.
adb shell am force-stop "$pkg"
if adb shell pm path "$pkg" | grep -q '^package:'; then
    adb uninstall "$pkg"
fi
adb shell df -h /data
install_checked() {
    local mode="$1"
    shift
    local result
    if ! result="$(adb install --no-streaming "$@" "$apk" 2>&1)"; then
        printf '%s\n' "$result"
        adb logcat -d -t 1500 -s PackageManager PackageInstaller PackageInstallerSession installd AndroidRuntime || true
        exit 1
    fi
    printf '%s\n' "$result"
    grep -Fx Success <<< "$result" >/dev/null
    adb shell pm path "$pkg" | grep -E '^package:.*base\.apk'
    metadata="$(adb shell dumpsys package "$pkg" | tr -d '\r')"
    grep -E "versionCode=${expected_code}([[:space:]]|$)" <<< "$metadata"
    grep -F "versionName=$expected_version" <<< "$metadata"
    grep -E 'primaryCpuAbi=arm64-v8a([[:space:]]|$)' <<< "$metadata"
    echo "[PASS] $mode"
}
install_checked "Fresh installation of exact signed ARM64 APK with automatic ABI selection"
install_checked "Replacement installation with persistent signature" -r
# A same-file reinstall is not an upgrade test. Install the actual previously
# published, checksum-pinned release, then update without -t or --abi.
if [[ -n "$previous" ]]; then
    test -s "$previous"
    adb uninstall "$pkg"
    if ! result="$(adb install --no-streaming "$previous" 2>&1)"; then
        printf '%s\n' "$result"
        exit 1
    fi
    printf '%s\n' "$result"
    grep -Fx Success <<< "$result" >/dev/null
    adb shell dumpsys package "$pkg" | grep -F "versionName=${PREVIOUS_LAUNCHER_VERSION:-3.3.68}"
    install_checked "Actual upgrade from previous ${PREVIOUS_LAUNCHER_VERSION:-3.3.68} APK" -r
else
    echo "::error::Prior release required for actual upgrade verification"
    exit 1
fi
sha256sum "$apk" > "$proof"
printf 'Android API %s; native bridge %s\n' "$sdk" "$bridge" >> "$proof"
echo 'PASS signed ARM64 install and same-certificate update' >> "$proof"
echo "PASS upgrade from previous ${PREVIOUS_LAUNCHER_VERSION:-3.3.68} APK with automatic ABI selection" >> "$proof"
cat "$proof"
