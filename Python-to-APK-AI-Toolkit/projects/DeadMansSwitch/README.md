# Dead Man's Switch Android source

This folder contains the standalone Android build source package for Dead Man's Switch. The project source is stored as `DeadMansSwitch-Android-Source.zip.b64`; the GitHub Actions workflow decodes and expands it before compiling. This avoids committing generated build output while keeping the source package portable.

The finished signed universal APK is published to `DeadMansSwitch/DeadMansSwitch.apk`.

Target: Android 8.0+ (API 26), package `com.dedsec.deadmansswitch`, version 1.0.0. No Termux is required.