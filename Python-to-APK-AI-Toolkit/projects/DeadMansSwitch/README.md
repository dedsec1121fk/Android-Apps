# Dead Man's Switch Android source

This folder contains the standalone Android build source package for Dead Man's Switch. The project source is stored as `DeadMansSwitch-Android-Source.zip.b64`; the GitHub Actions workflow decodes and expands it before compiling.

The finished signed universal APK is published to `DeadMansSwitch/DeadMansSwitch.apk`.

Target: Android 8.0+ (API 26), package `com.dedsec.deadmansswitch`, version 1.1.0.

Version 1.1.0 adds five app themes (System, Dark Purple, Light, AMOLED Black, and Ocean), removes legacy runtime references from the in-app UI, and adds GitHub browser verification using OAuth Device Flow. Personal access token connection remains available as an advanced fallback. Authorization tokens are stored with Android Keystore encryption.
