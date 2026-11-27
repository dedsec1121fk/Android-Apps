# Launcher RAM acceptance — 3.3.40 TEST

The launcher loads external icon artwork only when a visible tile requests it. The catalog stores package/component metadata. Original-icon cache: 20 entries on low-RAM or under-4-GiB devices, 48 otherwise. Drawer view cache: 12/24 entries. Icon-pack cache: 32 entries. Generated monochrome cache: 2 MiB, with at most 16 queued artwork jobs and a worker that times out when idle. The drawer drops adapters on dismiss; Android memory callbacks clear artwork caches. Linux releases the large restore-state reference after use and bounds serial console output. Guest RAM profiles (128 MiB terminal, 192/256 MiB graphical) are unchanged.

## Device measurement
Test the signed exact-version APK on the intended Samsung A22 or comparable low-end phone. Compare to the preceding version on the same Android build, same wallpaper, same installed apps, same foreground services and same guest workload. Do not equate guest RAM or Java heap to total process memory.

For each scenario, record `adb shell dumpsys meminfo com.dedsec.applauncher` (TOTAL PSS) and the WebView renderer's separately attributable PSS, where available, without double-counting shared memory. Use at least three samples after startup settles; also record available memory and whether Android reclaimed processes. Scenarios:
1. Fresh launcher home, 60 seconds idle, FK listening disabled.
2. Open drawer, scroll through installed apps, close drawer and return home.
3. Open and exit each built-in app, including Python and WebView modules; check idle memory after return.
4. Boot graphical Linux using the 192 MiB profile, idle at desktop, then exercise save/restore and close VM.
5. Test with opt-in FK background listening active; report separately.
6. Pair and use Ghost Mode on Android 13. Check settings externally, restore original states, and re-measure idle usage.

Target: graphical Linux session total attributable PSS around 600 MB or less where feasible; actual measured values required. Never claim this target based on guest memory allocation alone. Preserve user data, themes, installed apps and existing guest features. If the baseline comparison shows regressions, keep the release test-only.

Source regression tests are not equivalent to an on-device RAM measurement.
