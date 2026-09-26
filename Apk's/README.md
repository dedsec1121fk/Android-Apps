# ButSystem APKs

**Version:** 1.0.0  
**Author:** dedsec1121fk  
**Package:** `com.dedsec.butsystem`  
**Minimum Android:** Android 8.0 / API 26

All APKs in this folder are release-signed with the same persistent ButSystem signing certificate so future builds can update the installed app.

## Which APK to install

- `ButSystem.apk` — preferred repository build. It is universal when the universal APK fits GitHub's normal per-file repository limit; otherwise it is the arm64 build.
- `ButSystem-v1.0.0-arm64-v8a.apk` — most modern Android phones and tablets.
- `ButSystem-v1.0.0-armeabi-v7a.apk` — older 32-bit ARM Android devices.
- `ButSystem-v1.0.0-x86.apk` — 32-bit x86 Android devices/emulators.
- `ButSystem-v1.0.0-x86_64.apk` — 64-bit x86 Android devices/emulators.

The **universal APK**, containing all supported ABIs, is always published in the GitHub Release named `ButSystem-v1.0.0`, even when it is too large to commit as a normal repository file.

## Included

- Same-Wi-Fi/offline LAN server mode.
- Cloudflare Quick Tunnel for normal HTTPS access from anywhere.
- Tor v3 onion access.
- Dark, white/light and system appearance modes plus the original ButSystem theme presets, accent colors and fonts.
- Optional Android fingerprint/face login.
- Android Keystore-protected biometric login token.
- Bundled Bootstrap and MediaPipe Face Mesh runtime for offline local UI/face-detector use.
- Camera, microphone, geolocation, file selection and Android downloads integration.

`ButSystem-v1.0.0.sha256` contains checksums for the signed release builds, and `ButSystem-build.txt` records the signing certificate fingerprint and build metadata.
