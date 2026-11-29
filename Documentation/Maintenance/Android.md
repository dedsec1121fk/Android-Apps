# Android maintenance and release runbook

## Environment
Use Java 21 for Gradle/MediaPipe, Gradle 8.13, Python 3.11 for the current native CI staging path, Android platform 36 and build-tools 36.0.0, plus Node 24 for the Linux guest preparation. Install Android Studio or Android command-line tools, accept licenses, and set ANDROID_HOME. The current launcher minSdk is 26; target/compile SDK 36. Check app/build.gradle and the workflow before changing versions. Use the workflow's pinned dependencies and keep the machine's disk space adequate for the APK, intermediate files, emulator and archives.

```sh
java -version
gradle --version
python3 --version
node --version
sdkmanager 'platforms;android-36' 'build-tools;36.0.0'
```

## Source and changes
The launcher project is `Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher`. Java sources are under `app/src/main/java/com/dedsec/applauncher/`. HomeActivity owns launcher layout; LauncherFolders, LauncherAdvanced and LauncherWorkspace persist folder, dock, and workspace state. DedSecCatalog and HomeActivity.openEmbedded map catalog entries to source-integrated activities. OriginalScriptActivity and the packaged Python bridge run supported bilingual terminal editions. OfflineContentActivity, OfflineContentUpdates and offline_survival_android.py manage offline content. LauncherUpdateManager and LauncherUpdateJobs manage signed updates. Do not edit generated Python or build outputs as the canonical source.

For independent APKs use their own Gradle project, original source archive, build workflow and maintenance notes under APPS. Embedded and standalone apps have distinct storage and release identities. Source reuse is not a guarantee of identical behavior. Verify original source revisions and preserve language, menus, outputs, exit handling, and Android-compatible storage/permissions. Do not port unsupported or unsafe features merely to make a count match. Keep runtime permissions user-controlled; never silently disable platform protections.

## Build locally
Run from repository root. First read `.github/workflows/native-bilingual-android.yml` for current preparation order and prerequisites. Reproduce the CI steps rather than guessing new paths:
```sh
python3 .github/scripts/test-launcher-search.py
python3 .github/scripts/test-fk-local-intents.py
python3 .github/scripts/test-launcher-graphics-contract.py
python3 .github/scripts/test-launcher-memory-contract.py
python3 .github/scripts/prepare-linux-vm.py
python3 .github/scripts/prepare-integrated-launcher.py
python3 .github/scripts/test-original-cli-scripts.py
python3 .github/scripts/test-original-script-apps.py
python3 -m pip install mistune==3.2.0
python3 .github/scripts/prepare-offline-firstparty.py
python3 .github/scripts/prepare-dedsec-os.py
python3 .github/scripts/test-dedsec-os-android.py
python3 .github/scripts/prepare-preservation-archive.py
gradle -p Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher --no-daemon --max-workers=2 -PdedsecPreservationPrepared=true -PdedsecAbis=arm64-v8a :app:assembleDebug
```
Run in an isolated development environment. Preparation scripts may need network access to public pinned sources. Verify logs and outputs before continuing. The exact TEST signing procedure is .github/scripts/sign-launcher-test.sh, called by CI; do not improvise a signing identity or copy keys into source. The separately controlled production build uses the production keystore and publish-dedsec-launcher-update.yml. Do not use a TEST certificate as a substitute for a production certificate.

## Package and install checks
```sh
TOOLS="$ANDROID_HOME/build-tools/36.0.0"
"$TOOLS/apksigner" verify --verbose --print-certs path/to/app.apk
"$TOOLS/aapt" dump badging path/to/app.apk
"$TOOLS/aapt" dump xmltree path/to/app.apk AndroidManifest.xml
sha256sum path/to/app.apk
adb shell getprop ro.product.cpu.abilist
adb install -r path/to/app.apk
```
Use your own disposable test device or emulator first. Do not use -t or downgrade/signature bypasses to mask an installer rejection. Compare signer certificate and package ID to the installed package; if they differ, stop and protect existing user data. Android's installer dialog alone is not an error code. Use adb output and logcat (PackageManager, PackageInstaller, AndroidRuntime) to distinguish malformed ZIP, version downgrade, missing ABI, signature mismatch, storage or permission problems. Verify the actual signed release APK, not only a separate x86 build. ARM translation is not equivalent to a physical Samsung.

## Required device acceptance
- Test first run and both languages; Android HOME/default role, back navigation, rotation, safe insets, keyboard, permission prompts and optional feature denial.
- Test drawer search, category/folder management, delete-without-uninstall, sort, explicit move, saved positions, dock page/empty-slot moves, and settings reset/restore. Relaunch after process death.
- Open supported modules and compare original menus/outputs with source fixtures. For terminals, verify resizing, wrap, input, scrolling, file import/export and stopping. Check game saves and restart.
- Verify App Monitor only reports Android-supported metrics, stops the intended embedded session, and leaves HOME alive.
- Test offline content with network disabled, then explicit update checks on a trusted network; test invalid digest, failed download, database schema mismatch and preservation of existing content.
- Record idle/peak PSS using dumpsys meminfo; record actual device, ABI, RAM, sample phase and PID. Existing CI enforces the measured HOME threshold, not a total Linux memory guarantee.
- Test independent apps individually using their own smoke workflows. Keep the exact tested artifact SHA256, package/version, device details and test results.
- Do not run or expose network services without authorization. Use isolated local fixtures. Never test against real accounts or third-party networks.

## CI failure triage
Inspect the first actual failing step and surrounding logs. Fix source regressions before changing tests. Retry a confirmed transient runner failure only; do not suppress an assertion to obtain a release. Inspect emulator ABI, KVM, disk, System UI readiness, foreground focus and UI hierarchy. A continuous terminal redraw may prevent UIAutomator becoming idle; give stable accessible controls and test the actual action. Preserve test evidence. Avoid re-running unrelated builds. Keep signing keys, credentials, user data and logs with secrets out of Git.

## Version and rollback
Increase versionCode and versionName together; update corresponding release and install checks. Preserve signing identity per channel. Keep previous immutable releases, checksum files, and known-good source revisions. To restore source, revert the faulty commit rather than rewriting main. Android downgrade is normally rejected, so recovery may require a new higher-version signed build. Never require uninstall without warning about data loss.
