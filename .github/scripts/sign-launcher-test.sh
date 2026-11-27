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
    "$tools/zipalign" -P 16 -f 4 "$apk" "$tmp/aligned.apk"
    "$tools/apksigner" sign --ks "$tmp/key.p12" --ks-type PKCS12 --ks-key-alias dedsec-test --ks-pass env:APK_TEST_PASSWORD --key-pass env:APK_TEST_PASSWORD --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false --out "$tmp/signed.apk" "$tmp/aligned.apk"
    "$tools/zipalign" -c -P 16 4 "$tmp/signed.apk"
    report="$("$tools/apksigner" verify --verbose --print-certs "$tmp/signed.apk")"
    printf '%s\n' "$report"
    fingerprint="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$report")"
    test -n "$fingerprint"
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
    "$tools/aapt" dump badging "$tmp/signed.apk" | grep -F "package: name='com.dedsec.applauncher' versionCode='60' versionName='3.3.40'"
    "$tools/apksigner" verify --min-sdk-version 26 "$tmp/signed.apk"
    mv "$tmp/signed.apk" "$apk"
    rm -f "$tmp/aligned.apk"
done
test -n "$certificate"
printf '%s\n' "$certificate" > "$out/LAUNCHER-TEST-CERT-SHA256.txt"
(cd "$out" && sha256sum *-debug.apk > SHA256SUMS.txt)
unset APK_TEST_PASSWORD
echo "Persistent TEST signature and ZIP alignment verified."
