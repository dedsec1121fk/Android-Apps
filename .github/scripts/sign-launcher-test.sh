#!/usr/bin/env bash
set -euo pipefail
out="$(realpath "$1")"
tools="$ANDROID_HOME/build-tools/36.0.0"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
chmod 700 "$tmp"
test -n "${TEST_SIGNING_BUNDLE:-}" || { echo "::error::Missing persistent TEST signing secret"; exit 1; }
python3 - "$tmp" <<'PY'
import os, json, base64, pathlib, sys
p=pathlib.Path(sys.argv[1])
bundle=json.loads(os.environ["TEST_SIGNING_BUNDLE"])
for name, value in (("key.p12",base64.b64decode(bundle["keystore"],validate=True)),("pass",bundle["password"].encode())):
    fd=os.open(p/name,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,"wb") as f: f.write(value)
PY
export APK_TEST_PASSWORD="$(cat "$tmp/pass")"
echo "::add-mask::$APK_TEST_PASSWORD"
unset TEST_SIGNING_BUNDLE
rm "$tmp/pass"
keytool -list -storetype PKCS12 -keystore "$tmp/key.p12" -storepass:env APK_TEST_PASSWORD -alias dedsec-test >/dev/null
certificate=""
for apk in "$out"/AndroidAppLauncher*-debug.apk; do
    test -s "$apk"
    "$tools/apksigner" verify "$apk"
    source_badging="$("$tools/aapt" dump badging "$apk")"
    source_package="$(sed -n '/^package: /p' <<< "$source_badging")"
    if [[ ! "$source_package" =~ ^package:\ name=\'com\.dedsec\.applauncher\'\ versionCode=\'[0-9]+\'\ versionName=\'[^\']+\' ]]; then
        echo "::error::Unexpected launcher package metadata: $source_package"
        exit 1
    fi
    if [[ -n "${EXPECTED_LAUNCHER_VERSION:-}" && "$source_package" != *" versionName='$EXPECTED_LAUNCHER_VERSION'"* ]]; then
        echo "::error::Unexpected launcher version: $source_package"
        exit 1
    fi
    "$tools/zipalign" -P 16 -f 4 "$apk" "$tmp/aligned.apk"
    "$tools/apksigner" sign --ks "$tmp/key.p12" --ks-type PKCS12 --ks-key-alias dedsec-test --ks-pass env:APK_TEST_PASSWORD --key-pass env:APK_TEST_PASSWORD --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out "$tmp/signed.apk" "$tmp/aligned.apk"
    "$tools/zipalign" -c -P 16 4 "$tmp/signed.apk"
    report="$("$tools/apksigner" verify --verbose --print-certs "$tmp/signed.apk")"
    printf '%s\n' "$report"
    fingerprint="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$report")"
    test -n "$fingerprint"
    if [[ "$fingerprint" != "8468565a2fbeabcf83725e3db0a71784c2fd0171dcf7705daef8a8a39177980d" ]]; then
        echo "::error::Unexpected persistent TEST certificate fingerprint"; exit 1
    fi
    if [[ -n "$certificate" && "$certificate" != "$fingerprint" ]]; then
        echo "::error::Launcher variants have different signing certificates"; exit 1
    fi
    certificate="$fingerprint"
    # Verify the final signed bytes, not only the pre-signing Gradle output.
    python3 - "$tmp/signed.apk" "$apk" <<'PYAPK'
import sys, zipfile
signed, name = sys.argv[1:]
with zipfile.ZipFile(signed) as z:
    assert z.testzip() is None, "Signed APK contains a damaged entry"
    assert len(z.namelist()) == len(set(z.namelist())), "Duplicate APK entries"
    assert "AndroidManifest.xml" in z.namelist()
    if "arm64-v8a" in name:
        libs=[n for n in z.namelist() if n.startswith("lib/") and n.endswith(".so")]
        assert libs and all(n.startswith("lib/arm64-v8a/") for n in libs)
PYAPK
    signed_badging="$("$tools/aapt" dump badging "$tmp/signed.apk")"
    signed_package="$(sed -n '/^package: /p' <<< "$signed_badging")"
    manifest="$("$tools/aapt" dump xmltree "$tmp/signed.apk" AndroidManifest.xml)"
    if grep -Eq 'android:testOnly.*(0xffffffff|0x1|="true")' <<< "$manifest"; then
        echo "::error::Refusing testOnly APK which Android's ordinary installer rejects"; exit 1
    fi
    if grep -Eq '(^package: .* split=|^uses-split:)' <<< "$signed_badging"; then
        echo "::error::Refusing non-standalone split APK"; exit 1
    fi
    "$tools/apksigner" verify --min-sdk-version 33 --max-sdk-version 33 "$tmp/signed.apk"
    if [[ "$signed_package" != "$source_package" ]]; then
        echo "::error::APK package or version metadata changed during signing"
        exit 1
    fi
    echo "Verified signed package metadata: $signed_package"
    "$tools/apksigner" verify --min-sdk-version 26 "$tmp/signed.apk"
    mv "$tmp/signed.apk" "$apk"
    rm -f "$tmp/aligned.apk"
done
test -n "$certificate"
printf '%s\n' "$certificate" > "$out/LAUNCHER-TEST-CERT-SHA256.txt"
(cd "$out" && sha256sum *-debug.apk > SHA256SUMS.txt)
unset APK_TEST_PASSWORD
echo "Persistent TEST signature and ZIP alignment verified."
