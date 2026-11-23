# DedSec Android Suite — device and feature acceptance matrix

**Scope:** Launcher (Android-only) and independent APKs. All changes are on `main`. TEST website only. Nothing in this checklist authorizes release to the production website.

This is a **test plan**, not a claim that the suite works perfectly on every Android device. Android/OEM/CPU/permission differences are real. Record a failure even when the app starts. Keep the exact commit SHA, APK SHA-256, OS API, CPU ABI, model, RAM, permissions and run link with every result.

## Actual emulator results — 22 November 2026

| Test subject | API 26 / Android 8 | API 36 / Android 16 | Run |
|---|---|---|---|
| Original ButSystem standalone APK | PASS | PASS | [45033930675](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45033930675) |
| Original Dead Man's Switch standalone APK | PASS startup/UI | PASS startup/UI | [45033929952](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45033929952) |
| Original Connections, Server, Devices Finder, Digital Footprint Finder, Simple Websites Creator APKs | PASS smoke suite | PASS smoke suite | [45034447437](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45034447437) |
| Launcher 3.3.1 source + independent external-app icon test fixture build | PASS build | PASS build | [45034134982](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45034134982); runtime results tracked separately |
| Launcher 3.3.2 four-ABI tunnel integration | **Built and byte-parity verified**, runtime pending | **Built and byte-parity verified**, runtime pending | [45035218326](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45035218326); real ARM32 handset still required |

**Scope warning:** These standalone smoke passes establish the implemented assertions, not full real-device feature parity. Dead Man's Switch emergency dispatch, physical sensors and OEM background power remain deliberately untested. ButSystem's remote services can depend on internet provider and tunnel availability. The Android 16 standalone run [45033930455](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45033930455) initially failed when UiAutomator returned a null XML hierarchy during a Connections menu capture; [rerun 45034447437](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45034447437) passed after retry handling was added, with the same APKs.

## Android environment matrix

| Platform | What must be checked | Automated evidence |
|---|---|---|
| Android 8 / API 26, x86_64 emulator | Compile, install, launch, basic integrated behavior, standalone APKs, restored settings | Native feature workflow and dedicated standalone smoke workflows |
| Android 16 / API 36, x86_64 emulator | Target-SDK permissions, HOME role, startup, fonts, drawer, UI/theme, integrated behavior | Same workflows, selected API 36 |
| Android 8+ ARM32 handset | Install armeabi-v7a launcher APK, low RAM, native libraries, phone camera/SMS/Wi-Fi and battery management | **Physical-device acceptance still required** |
| Android 8+ ARM64 handset | Install arm64-v8a, original app functionality, biometric/permission prompts, prolonged launch and memory test | **Physical-device acceptance still required** |
| Samsung One UI and other OEM skins | HOME gesture navigation, Recents system behavior, app killing/background services, battery optimization | **Physical-device acceptance still required** |
| No network / weak network | Offline website and survival, no blocking on first launch, recoverable service errors | Partial emulator coverage only |

## Feature-by-feature acceptance

Legend: **Automated** means a specific existing executable smoke/QA test is available; it does not mean all runtime behavior has passed. **Hardware** means a real handset or consenting test account/network is required.

| APK or launcher module | Required real behavior to verify | Type |
|---|---|---|
| DedSec Launcher | Set/default HOME, installed *external* apps in drawer/home/dock, user-chosen icon override, 24 offline styles, installed third-party icon-pack res/xml mapping, launcher Activity component resolution, saved layout, settings/gestures/wallpaper, widget placement and OS notifications | Automated UI subset; Hardware for OEM behavior |
| FK (built into Launcher) | Spoken Greek/English commands where a provider exists, voice-only RECORD_AUDIO runtime prompt, on-device speech preference, explicit consent before potential network speech recognition, typed fallback, app launching, alarm/timer/dialer, no background microphone | Focused emulator test; device/TTS/provider differences remain |
| DedSec Transfer (built into Launcher) | User picks photos/videos/documents with SAF and destination ZIP, app inventory, share sheet, imported ZIP in chosen folder, anti-traversal and size checks, no private app-data/account-token extraction | Focused emulator picker test; actual two-phone transfer needs hardware |
| DedSec's Network | DNS/TLS/IP diagnostics produce actual output, offline errors, copy/export, runtime permissions | Automated diagnostic subset; Hardware |
| ButSystem | Auth/Creator approval, LAN server, upload/download, private chat/groups, local storage, backup, signed upgrade, permissions, biometric prompts, tunnel stop, optionally Cloudflare/Tor with test accounts | Automated HTTP integration subset; Hardware/network/cloud tests |
| Connections | Trusted-LAN server starts, peer/access controls, permissions, transfer, export, response/error handling | Automated local service subset; Hardware/network |
| Dead Man's Switch | Main UI and GitHub device flow; startup, persistence, camera/mic/location, notifications/SMS dispatch and real background behavior with **consenting test recipient** | Automated UI subset; Hardware for emergency path |
| DedSec's Server | LAN server starts, authentication/access restrictions, files, network errors and persistence | Automated local service subset; Hardware |
| Devices Finder | Consent-bound discovery on a controlled owned LAN, stop/cancel, accurate IP/hostnames, export and permission rejection | Automated UI subset; Hardware/network |
| Digital Footprint Finder | Passive queries on authorized test domains/accounts; result handling, rate limits, redaction and export | Automated UI subset; Test accounts/network |
| Simple Websites Creator | Create/edit/save/reopen a project, live preview, HTML export, rotate/restoring state and verifying exported file separately | Automated UI subset; Hardware/SAF |
| Offline DedSec Project Website | All included EN/GR pages open without network, links and in-page search work | Automated offline load subset |
| Offline Survival Project | Original command center starts and offline content is available; local storage and navigation | Automated offline load subset |
| Ghost-Mode | Displays *actual* verifiable state when Android exposes it; requests voluntary Accessibility; guides user through restricted camera/mic/location/airplane toggles | Automated UI subset; Hardware |
| Phone Specs | Actual CPU architecture, RAM, patch level, screen, battery and storage; no identifiers or unnecessary permission | Automated report subset; Hardware cross-check |

### Explicit platform restrictions

- Android third-party HOME apps cannot replace the OS's protected system Recents/OEM navigation features on all devices.
- Camera, microphone, location and airplane mode may require user interaction in Android system UI; Accessibility alone cannot promise a device-wide kill switch. Ghost-Mode must not claim to have done what Android forbids.
- ButSystem's original Cloudflare tunnel native binary has not been validated for **ARM32**; do not claim equal ARM32 support for that feature merely because the launcher APK has an armeabi-v7a build.
- Built-in icon-frame styles decorate any launchable external application; independently installed third-party icon packs only replace applications for which the pack includes matching drawable mappings. Work profile apps and custom launcher activity aliases need separate acceptance; icon masks/animated clocks/dynamic calendars are not implied.
- The Windows/Linux suite is distinct from Android's launcher and permissions; do not claim full mobile functionality on desktop.

### Before opening permanent TEST downloads

1. Confirm the exact launcher APK version, architecture, signing certificate, SHA-256 and successful build on `main`.
2. Require Android 8 **and** Android 16 feature suites plus independent external-app icon-pack fixtures to pass on the **exact APK**.
3. Confirm separately signed standalone APKs install, start and function on Android 8 and 16; record any scope untested (e.g. physical sensors).
4. Obtain explicit physical-device verification for critical privacy or emergency functions before describing them as reliable.
5. Distribute only to the TEST website and verify that links point to the exact tested artifact. Never remove or silently replace existing user APKs and never alter production.
6. If signing keys differ, do not claim in-place upgrade continuity. Require a backup first.

**Important:** No emulator result proves a guaranteed emergency notification or identical operation on every Android phone.

## FK + Transfer 3.3.6 additional acceptance

- Android APK source and native PC builds are separate components; no terminal, website or third-party APK is required to open FK or Transfer within DedSec Launcher.
- On Android 8 and Android 16, verify tap-to-speak requests microphone only when invoked. Denying it must preserve keyboard commands. Confirm the on-device recognizer preference and the explicit warning when a cloud-backed provider may process audio.
- Check photo/video picker and document picker, selected ZIP destination, app list import, safe destination export, canceled picker handling, no Android/data or external app sandbox access, no silent permissions and no silent APK installation.
- Windows and Linux Transfer supports user-picked file/folder migration, duplicate-file refusal, explicit local software inventory, checksum verification, no remote transfer by default and exclusion of common credential directories. A ZIP is unencrypted; never market it as encrypted data migration.
- **Accounts:** Only official Android/device and vendor account recovery, supported cloud backup and manual sign-in can restore arbitrary protected account/app state. No root, Accessibility scraping, cookies or password exports are part of this module.
- The software's actual user-device functionality, supported voice recognizers, unusual file providers and OEM permission dialogs still require physical QA after compilation.

## Launcher 3.3.8 / standalone APK audit (22 November 2026)

This is an inventory of **separately versioned artifacts**, not a claim that every feature has been tested on physical phones.

| APK | Maintained version | Status and limitation |
|---|---:|---|
| DedSec Launcher | 3.3.8 source candidate | Includes source-integrated FK and Transfer, expanded local bilingual commands, AI model selector, folder colors/shapes and JSON layout backup; exact build/emulator gates must pass |
| ButSystem | 1.0.0 | Independently signed; Cloudflare/tunnel and individual functions require device/network QA |
| Connections | 1.0.3 | Independently signed; prior smoke tests cover selected UI/LAN operations, not complete feature parity |
| DedSec's Server | 1.0.3 | Independently signed; authentication, LAN and service lifecycle require device QA |
| Devices Finder | 1.0.3 | Independently signed; Wi-Fi/local-network permissions differ by Android version |
| Digital Footprint Finder | 1.0.3 | Independently signed; test actual supported providers, WebView and offline errors |
| Simple Websites Creator | 1.0.3 | Independently signed; document/SAF export, editor and preview require user-device tests |
| Dead Man's Switch | 1.0.1 | Independently signed; emergency actions must not be represented as fully verified without consenting-device/recipient testing |
| DedSec's Network | 1.0.1 in project Gradle | Independently built; DNS/TLS/IP feature QA separate |
| Phone Specs | 1.0.0 in project Gradle | Independently built; low-end hardware verification still needed |

**Important:** Updating or rebuilding the Launcher does not automatically update the original eight standalone program APK files in `APPS/`. Only increase their version codes after relevant source changes, with each original signing certificate preserved. Do not replace signed releases with ephemeral debug certificates. The user-requested full Nova-style parity and unattended account-data migration remain unsupported by ordinary Android permissions. FK online model usage needs a separately billed API key and is not validated without a consenting test account.


**3.3.8 exact-build evidence (22 November 2026):** [Launcher build 45070319760](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45070319760) **PASS** including 23 pure-Java FK language assertions, signed Universal/ARM64/ARM32 packages and SHA-256 manifest. The focused [Android 8/API26 run 45071034516](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034516) and [Android 16/API36 run 45071034615](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034615) each report **2 PASS, 0 FAIL** for FK UI/microphone permission and Transfer picker plus folder color/shape persistence. This remains a **TEST** candidate: cloud AI use with a real API key, real physical-phone/OEM behavior, extra Nova-style features, full app/account migration and all independent APK functionality are not certified.

## Launcher v3.3.12 screenshot-driven verification

- **Source/build:** Launcher `3.3.12` versionCode 32, exact Android build [45165966758](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45165966758), SUCCESS. Includes Universal/ARM64/ARM32 SHA-256-verified TEST/debug APKs, 14 source-integrated tools, 27 themes and original launcher customization.
- **Android 8/API 26:** [45167735824](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45167735824), advanced UI/permissions and app controls: **4 PASS, 0 FAIL**.
- **Android 16/API 36:** [45168638945](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45168638945), actual screenshot pixel comparison of distinct app/drawer artwork (including Chrome, Calendar, Contacts and DedSec tools): **1 PASS, 0 FAIL**. This is materially stronger than merely counting THEMED_ICON_DRAW logs.
- **Manual runtime permissions:** The setup wizard is source-integrated and auto-opens after a qualifying first installation/upgrade, but Android requires a positive approval on every sensitive grant; Ghost-Mode Accessibility may be disabled by restricted settings on sideloaded APKs. Never bypass this requirement.
- **Desktop-like settings:** Original separate Nova-inspired navigation plus compact gear, optional clock/drawer button, folder art, infinite home pages, dock opacity, drawer animation duration and low-lag mode. Full Nova feature parity is NOT proven or claimed.
- **Performance limitation:** A separate Android16 software-rendered frame-time run was cancelled while prioritizing the visual regression test. Do not claim a measured 60FPS/120FPS guarantee; physical OEM devices/low-end hardware still require confirmation.
- **Release:** [Private TEST 3.3.12 prerelease](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.12-test), with 12 APKs (3 Launcher ABIs + 9 independently signed, unchanged standalone tools), README-TEST.txt and SHA256SUMS.txt. Private repo access required; production website unmodified.

## Launcher 3.3.13 acceptance — 23 November 2026

**Verified / Επαληθεύτηκαν:**
- [Signed Launcher build 45269993245](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45269993245): compiled Universal/ARM64/ARM32 TEST APKs, version 3.3.13, source-integrated tools, signature check, static checks for 14 distinct built-in icon IDs, compact settings gear, foreground caterpillar resource and no main-thread icon-mask conversion. Downloaded APKs were independently re-hashed against their exact build manifest.
- [Android 8 real icon pixels 45271156527](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156527): 1 PASS, 0 FAIL — sampled actual drawer screenshots; third-party and built-in app icons differ substantially, with original app logos preserved.
- [Android 16 real icon pixels 45271156976](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156976): 1 PASS, 0 FAIL — separately confirmed visual difference in actual screenshot.
- [Android 16 permissions/customization 45271157113](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271157113): 6 PASS, 0 FAIL — FK mic consent and system file picker, folder color/shape, generated icon shapes/labels, correctly sized ⚙ drawer settings control, restricted Accessibility guidance and first launch permission dashboard.
- [Android 16 low-memory smoke 45271156406](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156406): 1 PASS, 0 FAIL — drawer reopened, no ANR or fatal crash, total reported PSS around 66 MiB; *no reliable per-frame FPS sample*. Do **not** label the software as guaranteed 60 FPS on any physical device.

**Still unverified / Εκκρεμούν:** real Samsung/OEM permission settings, sustained physical-device frame pacing and smoothness, every third-party icon pack and adaptive icon mask, full Nova 1:1 feature parity, all separate APK functions, full account migration, and live cloud AI provider tests. The Ghost-Mode Accessibility restriction on sideloaded APKs is controlled by Android and needs explicit user approval. TEST debug certificates can differ across builds; back up settings before replacement. Nine original standalone APKs remain separately versioned and unchanged. TEST website links are updated only after a successful release upload; no production website modifications.
