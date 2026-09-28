# ButSystem Android

Standalone Android port of ButSystem.

- Version: **1.0.0**
- Author: **dedsec1121fk**
- Minimum Android: **8.0 / API 26**
- Target SDK: **36**
- ABIs: **arm64-v8a, armeabi-v7a, x86, x86_64**

## Included

- No Termux requirement.
- Immediate ButSystem loading screen while Python, database, and offline assets initialize.
- Embedded Python 3.11 / Flask runtime through Chaquopy.
- Existing ButSystem UI, SQLite data model, encrypted fields, chats, groups, stories, profiler, file handling and admin functions.
- Same-Wi-Fi HTTPS access which works without internet when devices are on the same LAN.
- Worldwide normal-browser HTTPS access using an embedded Cloudflare Quick Tunnel.
- Worldwide private access using an embedded Tor v3 onion service.
- Android-native camera, microphone, location, upload and download permission bridges.
- Mobile Links page beside the app logo with live QR codes for same-Wi-Fi, Cloudflare HTTPS and Tor access.
- Profiler ZIP export/import uses Android downloads and the system file picker for device-to-device exchange.
- Creator/Admin account approval: new signup requests remain pending until an admin accepts or declines them from the Admin page.
- Android fingerprint / face login when the device supports and has enrolled biometrics.
- Biometric bearer tokens are stored encrypted with Android Keystore; the server stores only token hashes.
- ButSystem light/white mode, dark mode, system mode, all saved UI theme presets, accent choices and font choices from the original Python application.
- Foreground server service and wake lock to keep the phone-hosted server available while the UI is not in the foreground.
- Release APKs are signed and verified by the build workflow with a persistent ButSystem signing identity.
- App-private database and keys stay under the same Android package and signing identity, so normal signed upgrades preserve existing app data.

## Network modes

The Android app starts two Flask listeners:

- Loopback HTTP for the in-app WebView and the tunnel processes.
- LAN HTTPS for other devices on the same Wi-Fi.

The Cloudflare and Tor links require the host phone to have internet. The LAN link does not require internet.

## APKs

The universal signed APK is published as `APPS/ButSystem/ButSystem.apk`; ABI-specific builds are published as GitHub Release assets.

The build produces one APK for each supported ABI and a universal APK containing all supported ABIs. The workflow uses the universal build as `APPS/ButSystem/ButSystem.apk` when it is small enough for GitHub's normal repository file limit.

## Compatibility

The project is designed for Android 8.0 and newer. Runtime smoke tests cover API 26 and API 36 on x86_64 emulators. Hardware-dependent features such as fingerprint/face authentication, cameras and some OEM background-power behavior depend on the capabilities and policies of the specific phone.

## Runtime verification

The Android CI installs the exact signed x86_64 release APK on Android 8.0 (API 26) and Android 16/API 36 emulators. It verifies the local Flask server, bundled offline UI/Face Detector assets, a real Cloudflare Quick Tunnel URL with end-to-end HTTPS traffic, Tor hidden-service readiness, package/version metadata, the launch/loading screen, and absence of app fatal crashes.
