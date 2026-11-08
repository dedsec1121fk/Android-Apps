#!/usr/bin/env bash
set -euo pipefail

# Stage original repository APKs only during an explicit manual full offline build,
# without committing redundant binary copies to Git history.
# Usage: bash .github/scripts/prepare-launcher-offline.sh /path/to/DedSecsNetwork-debug.apk
network_apk="\${1:?Pass the latest compiled DedSecsNetwork debug APK}"
root="Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/offline/assets"
dest="$root/apk"
mkdir -p "$dest"
rm -f "$dest"/*.apk "$root/apk_inventory.tsv"
manifest="$root/apk_inventory.tsv"

test -n "\${ANDROID_HOME:-}"
signer="$ANDROID_HOME/build-tools/36.0.0/apksigner"
aapt="$ANDROID_HOME/build-tools/36.0.0/aapt"
test -x "$signer"
test -x "$aapt"

apps=(
  "ButSystem|com.dedsec.butsystem"
  "Connections|com.dedsec.connections"
  "DeadMansSwitch|com.dedsec.deadmansswitch"
  "DedSecsServer|com.dedsec.server"
  "DevicesFinder|com.dedsec.devicesfinder"
  "DigitalFootprintFinder|com.dedsec.digitalfootprint"
  "SimpleWebsitesCreator|com.dedsec.webcreator"
  "DedSecsNetwork|com.dedsec.network"
)

for item in "\${apps[@]}"; do
  IFS='|' read -r short expected <<< "$item"
  if [[ "$short" == "DedSecsNetwork" ]]; then
    source_apk="$network_apk"
  else
    source_apk="APPS/$short/$short.apk"
  fi
  if [[ ! -s "$source_apk" ]]; then
    echo "::error::Missing APK: $source_apk" >&2
    exit 1
  fi
  echo "[OFFLINE] Inspecting $source_apk"
  # Verify the APK signature. Android verifies it again during installation.
  "$signer" verify --verbose "$source_apk" | grep -E 'Verified using|Number of signers' || {
    echo "::error::APK signature verification failed: $source_apk" >&2
    exit 1
  }
  installed_package="$("$aapt" dump badging "$source_apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)"
  if [[ "$installed_package" != "$expected" ]]; then
    echo "::error::APK package mismatch: $source_apk expected $expected, got $installed_package" >&2
    exit 1
  fi
  size="$(stat -c %s "$source_apk")"
  test "$size" -gt 10000
  cp "$source_apk" "$dest/$short.apk"
  digest="$(sha256sum "$dest/$short.apk" | cut -d' ' -f1)"
  printf "%s.apk\t%s\t%s\n" "$short" "$digest" "$size" >> "$manifest"
  echo "[OFFLINE] $short: $installed_package, $size bytes, sha256 $digest"
done

test "$(find "$dest" -maxdepth 1 -name '*.apk' -type f | wc -l)" -eq 8
test "$(wc -l < "$manifest")" -eq 8
du -h "$dest"
echo "[OFFLINE] All 8 signed APKs are ready with SHA-256 inventory."
