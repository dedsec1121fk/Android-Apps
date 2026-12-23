#!/usr/bin/env bash
set -euo pipefail
app=com.dedsec.checks
work="$RUNNER_TEMP/launcher-probes"
if [ "$1" = prepare ]; then
  sdk="$ANDROID_HOME/platforms/android-36/android.jar"
  bt="$ANDROID_HOME/build-tools/36.0.0"
  mkdir -p "$work/classes"
  cat > "$work/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$app">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="33"/>
  <application android:hasCode="true"/>
  <instrumentation android:name=".LauncherChecks" android:targetPackage="com.dedsec.applauncher"/>
</manifest>
XML
  javac --release 8 -classpath "$sdk" -d "$work/classes" .github/scripts/LauncherChecks.java
  "$bt/d8" --min-api 26 --lib "$sdk" --output "$work" "$work/classes/com/dedsec/checks/LauncherChecks.class"
  "$bt/aapt2" link -I "$sdk" --manifest "$work/AndroidManifest.xml" -o "$work/probe.apk"
  (cd "$work" && zip -q probe.apk classes.dex)
  "$bt/zipalign" -f 4 "$work/probe.apk" "$work/aligned.apk"
  python3 .github/scripts/sign-explorer.py "$work/aligned.apk" "$work/checks.apk"
else
  [ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ]
  adb install -r -t "$work/checks.apk"
  trap 'adb uninstall com.dedsec.checks >/dev/null || true' EXIT
  adb shell am instrument -w "$app/.LauncherChecks" | tee "$work/instrumentation.txt"
  grep -F PASS_WIDGETS_AND_SUNDAY "$work/instrumentation.txt"
fi
