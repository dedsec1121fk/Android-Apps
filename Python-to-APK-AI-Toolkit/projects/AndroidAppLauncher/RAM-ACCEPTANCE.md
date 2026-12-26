# Launcher memory measurements for 3.3.143

The [Android 13 emulator run](https://github.com/dedsec1121fk/Android-Apps/actions/runs/52010345833) with 3 GB of RAM measured peak PSS of **64.55 MB** across 20 samples of Home and the drawer. Version 3.3.142 measured 66.82 MB in its release run. The three cold starts in 3.3.143 peaked at 61.76, 64.55 and 63.94 MB. CI rejects a sampled peak above 100,000,000 bytes.

Στις 20 μετρήσεις ορατής αρχικής οθόνης και λίστας εφαρμογών σε εξομοιωτή Android 13 με 3 GB RAM, η μέγιστη τιμή PSS ήταν 64.55 MB. Η έκδοση 3.3.142 είχε φτάσει τα 66.82 MB. Οι μέγιστες τιμές στις τρεις ψυχρές εκκινήσεις ήταν 61,76, 64,55 και 63,94 MB. Το όριο ελέγχου είναι 100 MB.

The test covers the main launcher process during cold starts, navigation and icon movement. PSS apportions shared pages between processes. Other workspaces and WebView renderers consume additional memory. Samples can miss short spikes. Phone measurements are still required.

## Historical test plan

# Launcher RAM acceptance — 3.3.40 TEST

The launcher loads external icon artwork only when a visible tile requests it. The catalog stores package/component metadata. Original-icon cache: 20 entries on low-RAM or under-4-GiB devices, 48 otherwise. Drawer view cache: 12/24 entries. Icon-pack cache: 32 entries. Generated monochrome cache: 2 MiB, with at most 16 queued artwork jobs and a worker that times out when idle. The drawer drops adapters on dismiss; Android memory callbacks clear artwork caches. Linux releases the large restore-state reference after use and bounds serial console output. Linux guest RAM is fixed to approved profiles before boot or restore; unverified root defaults to the unrooted policy.

## Device measurement
Test the signed exact-version APK on the intended Samsung A22 or comparable low-end phone. Compare to the preceding version on the same Android build, same wallpaper, same installed apps, same foreground services and same guest workload. Do not equate guest RAM or Java heap to total process memory.

For each scenario, record `adb shell dumpsys meminfo com.dedsec.applauncher` (TOTAL PSS) and the WebView renderer's separately attributable PSS, where available, without double-counting shared memory. Use at least three samples after startup settles; also record available memory and whether Android reclaimed processes. Scenarios:
1. Fresh launcher home, 60 seconds idle, FK listening disabled.
2. Open drawer, scroll through installed apps, close drawer and return home.
3. Open and exit each built-in app, including Python and WebView modules; check idle memory after return.
4. Boot graphical Linux using the 192 MiB profile, idle at desktop, then exercise save/restore and close VM.
5. Test with opt-in FK background listening active; report separately.
6. Pair and use Ghost Mode on Android 13. Check settings externally, restore original states, and re-measure idle usage.

Linux targets: 300 decimal MB unrooted or root unverified; 400 decimal MB with root confirmed in the current launcher session. The guest allocation is limited to 128 MiB terminal or 192 MiB graphical, with 256 MiB available only for verified root on non-constrained devices. The in-app watchdog samples host PSS once per second and adds the guest/VGA reservation plus a conservative renderer allowance; at its estimate limit (or unavailable host measurement), it stops and destroys the VM WebView and offers the smaller profile. Unsaved changes may be lost. This is not a hard aggregate memory limit: Android does not expose a guaranteed cap covering the isolated WebView renderer, transient WASM/JS/snapshot allocations or the complete Linux process group. Root verification alone does not provide such a cap. A true hard limit would require a separately controlled engine/allocation model and enforceable OS accounting. Measure host plus attributable renderer PSS, including during boot, graphical workloads, save and restore, and record any overshoot. Never claim compliance from guest allocation or watchdog estimates alone. Preserve user data, themes, installed apps and existing guest features. If the baseline comparison shows regressions, keep the release test-only.

Source regression tests are not equivalent to an on-device RAM measurement.
