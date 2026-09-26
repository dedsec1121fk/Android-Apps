# ButSystem Android

Standalone Android 8.0+ port of ButSystem.

- No Termux required.
- Embedded Python/Flask runtime via Chaquopy.
- Same-Wi-Fi access works directly over the LAN.
- Worldwide access uses an embedded Tor v3 onion service, so no router port forwarding is required.
- Android WebView bridges camera, microphone, geolocation, uploads and downloads.
- The foreground service keeps the phone-hosted server alive while the UI is closed.

The original ButSystem Python application is kept in app/src/main/python/ButSystem.py, with an Android adaptation layer in android_entry.py.
