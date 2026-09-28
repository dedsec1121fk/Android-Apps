# Dead Man's Switch Android source

This folder contains the standalone Android build source package for Dead Man's Switch. The project source is stored as `DeadMansSwitch-Android-Source.zip.b64`; the GitHub Actions workflow decodes and expands it before compiling.

The finished signed universal APK is published to `APPS/DeadMansSwitch/DeadMansSwitch.apk`.

Target: Android 8.0+ (API 26), package `com.dedsec.deadmansswitch`, version **1.0.0**.

The first public release includes five app themes (System, Dark Purple, Light, AMOLED Black, and Ocean), GitHub browser verification using OAuth Device Flow, encrypted authorization storage, a personal-access-token fallback, native emergency capture integrations, and an immediate launch/loading screen before the main WebView is ready.
