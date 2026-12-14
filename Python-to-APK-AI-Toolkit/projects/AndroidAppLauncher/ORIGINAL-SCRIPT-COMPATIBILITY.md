# Original script integration: 3.3.46 TEST

Source: supplied archive for DedSec revision fa48d937707d2b66331593748982d8525e76c9ef. 156 Python files (78 English, 78 Greek). Each added original edition is checked against the archive SHA-256 and pinned Git commit at build time. Both languages remain original code; no gameplay changes.

## Source-integrated entries
Existing eight native ports remain untouched: ButSystem, Connections, DedSec's Server, DedSec's Network, Dead Man's Switch, Devices Finder, Digital Footprint Finder, Simple Websites Creator.

New nine: CTF God, Detective, Tamagotchi, Buzz, QR Code Generator, Link Shield, Tree Explorer, File Type Checker, Password Master. Each has an individual scalable icon and language picker inside its console, original per-language workspace, Android document import/export. One script runner process separate from launcher; no external Termux required. Android adaptation: terminal clear/input/timeout, notification and clipboard APIs, bundled Python libraries, app-scoped paths. Tree operations use imported workspace; shell alias installation and unavailable system executables such as WHOIS are not reproduced. Greek Buzz archive corruption recovered with exact original gzip CRC, 15,000 unique JSON records, SHA256 3c7e3fab5029d82ecbca30869701675704f2d67540ff846c2b27ae9839ea730e. No new quiz content.

## Not yet integrated
- Smart Notes, Terminal Arcade, Pet Friends: actual curses screen/key handling needed.
- File Converter: native conversion tools and curses dependencies.
- DedSec Market, Mobile Developer Setup, Mobile Desktop, Termux Backup Restore, Termux Repair Wizard, Loading Screen, Settings: shell/package manager, external runtime, or privileged/Termux-private filesystem assumptions. Existing Linux environment does not prove script parity.
- Extra Content: existing preservation archive is separate; no new executable app. Android App Launcher: existing launcher; no duplicate script.
- Free Internet, Dark, Store Scrapper, Bug Hunter: require further runtime, dependencies, and appropriate authorization review; no claims of porting.
- Masker, Sod, Fake Pages (25), Personal Information Capture (17): not added as executable built-ins because the archive includes deceptive URL, flooding, impersonation or personal-data-capture functionality.

Local checks: 18 adapted script sources compiled under host Python; English and Greek QR generated valid PNG files; English/Greek CTF God, Detective, Tamagotchi and English Buzz reached their initial interactive prompts. Greek Buzz checksum and all 15,000 records validated after repair. Full Android build and actual on-device usage remain pending. The prior Ghost Quick Settings fixture failed; its release gate is retained.


## Next source integration (not an APK release)
Smart Notes is the tenth original console app. Both source editions are pinned to the uploaded ZIP and use their original menu, note storage, search and calendar logic through an in-package curses adapter. Greek Unicode entry, save, search and view passed desktop simulation. Termux scheduled notifications are explicitly unsupported in this port; reminders can still be stored and managed. The icon is a new notebook glyph because no original standalone icon is present in the script. The preflight now stages the package actually imported by the runtime and validates its Buzz database as well. Android build, signed APK, notification implementation and on-device interaction are not yet verified.

## Branding and settings source changes
Fixed first-party icon palette: #C99EF1 on #29292B, distinct vector symbols for launcher modules and standalone project icons. ButSystem phone/message and Dead Man's Switch timer are different. Original in-app imagery and the uploaded launcher application icon are unchanged. Optional outer icon frames, FK wake bar, live grid preview and per-control defaults are wired in the launcher source. Standalone APK binaries require separate signed rebuilds. No new device QA or APK release is asserted by this change.

Icon palette correction: pure black #000000 for all DedSec module and standalone icon backgrounds, #C99EF1 for the glyph. Grey #29292B remains the launcher panel color. User-installed third-party icons and the exact uploaded launcher app icon are not recolored.

## Native Smart Notes reminder source
Original bilingual reminder creation now calls a private Android AlarmManager/notification receiver. Inexact delivery may be delayed by Android, notification permission is required, and schedules are not restored after reboot or force-stop. The receiver rechecks the original note file and suppresses deleted or modified reminders. The previous desktop tests passed in CI; native scheduling and display still require device verification. The Ghost QA fixture now waits for the actual accessibility service connection rather than a fixed three-second delay; no production protection bypass.

## Launcher responsiveness source improvements
Coalesce concurrent app discovery and ignore unchanged package/label/activity inventories, index packages rather than repeatedly scanning the entire installed list for favorites and dock, avoid dock rebuilding on drag page changes, skip notification-driven redraws when dots are disabled, lower mascot animation frequency on low-memory devices, pause mascot and telemetry when window loses focus, and refresh telemetry every ten seconds. These are source-level changes, not measured physical-device FPS claims.

## File Converter source port
Both exact original language editions are included with their original conversion router, menus and Pillow/CSV/JSON functions. Android imports are routed into the original format folders. Images and image-to-PDF, CSV/JSON and TXT extraction are the portable scope; archive, audio/video, external document libraries and text-to-PDF remain explicitly unsupported. Long menus scroll in the text console. No package installation at runtime. Device and complete feature validation still pending.

The original English and Greek File Converter image conversion, image PDF, CSV/JSON round trip and CSV text extraction functions passed isolated host checks with synthetic files. The CI now additionally tests the adapted package and the original menu startup. Home view recycling uses a render generation to prevent stale settings or badges, ordinary swipe page changes keep the dock intact, and bounded icon caches survive normal app switching.

## Further responsiveness and Ghost diagnostics
The sectioned drawer now uses a bounded row cache (4 rows on constrained devices, 7 otherwise) and reuses unchanged row bindings; scrolling cache is disabled and expensive drawer entry animation is skipped on constrained devices. The last Ghost fixture passed script and reminder tests, but still failed camera discovery. Android's documented FLAG_RETRIEVE_INTERACTIVE_WINDOWS is now enabled only during explicit Ghost operations; the search checks only SystemUI system-window roots and still rejects ambiguous/missing tiles. See https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo#FLAG_RETRIEVE_INTERACTIVE_WINDOWS . No independent device pass yet.

## Pet Friends original port
Both exact uploaded editions were exercised locally using the timed console adapter: feeding, petting, bathing, training, renaming to Buddy2 and saving. The original game code and local saves are retained. Android MediaPlayer now replaces external audio player processes, using the game's own WAV synthesis. Timed input and coalesced frames avoid continuously clearing the text input. Back/stop allows save/cleanup before the private script process exits. Native audio, LAN and full Android gameplay remain unverified on-device; external browser links are limited to the project HTTPS host. CI repeats the original gameplay simulation.

## Terminal Arcade recovery
Verified the exact uploaded English/Greek SHA256 and pinned source blobs. Both original editions now pass all 45 module syntax checks, all 40 game entrypoint checks, and the original four logic sanity checks in local Python. Greek executable code is restored from aligned English tokens; 170 direct original Greek display strings retained, other text may remain English. The real-time games use the timed console adapter, but all 40 complete playthroughs on Android are not verified. The Ghost Android 13 run independently confirmed actual camera, microphone and location protection. Restoration test produced no app-side response; fixture now requires actual window focus and confirms OFF button click before waiting for readback. No reduction of the restoration gate.

## Input, reminder and search follow-up
Timed quiz input expires normally while timed game polling keeps controls enabled; generation guards prevent stale UI callbacks from clearing a new prompt. Drawer filtering is debounced by 90 ms and pending work is canceled on dismissal. Smart Notes now records explicitly scheduled future reminders in private atomic files and re-arms them after boot or package replacement, only if the original note still exists and notifications are allowed. Past-due reminders are not replayed; force-stop remains an Android limitation. These changes are committed at source level and require Android runtime testing.

## Portable archive formats restored
The original converter's archive menu supports ZIP, TAR, TAR.GZ, TAR.BZ2, GZ and BZ2 through bounded local extraction. The replacement extraction function passed local synthetic tests for all six formats and rejected traversal and symbolic links; CI repeats these checks using both original editions. Extraction is limited to 256 MiB and 4096 members, with fresh output directories and cleanup on failure. RAR/7Z and external multimedia/document dependencies remain unsupported. Device-level import/export remains to be verified.

## Loading Screen source port
Both pinned original language editions retain their menu and ASCII artwork. Installing default or custom artwork, changing delay and removing the screen now use a private atomic configuration shared with LocalTerminalActivity. It displays the artwork on terminal launch, can be skipped with Stop, and never executes artwork or modifies Termux shell startup files. Delays are limited to 0–30 seconds. The actual native integration is pending Android verification; a bilingual bridge test is included in CI.

## Frame timing verification
Corrected the performance QA to select FrameCompleted by CSV header instead of assuming the last column, retain long stalls, and measure drawer scrolling plus home swipes against the actual view bounds. It saves raw frame stats and JSON with median, 95th percentile, maximum and count above the 16.67 ms reference budget; insufficient samples are an explicit failure, not a pass. The parser passed its isolated synthetic test. The actual full launcher performance scope has not yet run on a phone or emulator. The prior Android 13 Ghost activation/restoration fixture passed for unchanged Ghost code at commit 85f45aa0e86c9da175afd39f3ce281b2b6da512a.

## 3.3.47 TEST source update
The home-screen default icon path now uses a bounded background loader; first-party artwork remains unchanged. Telemetry sampling moved off the UI thread, hidden wallpaper decoding is skipped, update setup is deferred, and mascot rendering is reduced on constrained devices. Original console applications receive the launcher language as an explicit intent extra across the isolated process boundary and start without a local language picker. Embedded Network now uses the host locale; standalone APK preferences remain independent. The existing eight native ports and fourteen original-console applications retain their established functionality and limitations; structural parity is not proof of complete behavioral parity.

Ghost ON/OFF uses only consented accessibility actions on matching SystemUI switches. Android 8–11 no longer blocks available radio controls merely because device-wide camera/microphone privacy tiles do not exist. Public Android state reads can establish unchanged radio states and preserve airplane-mode restoration snapshots when a standalone radio tile is not present. Actual changes still require the corresponding exact SystemUI switch. The disposable Android 13 fixture now also tests airplane mode and restoration; physical Samsung/TCL behavior remains unverified.

The offline Tiny Core graphical image is prepared with Fluff file manager, Flcalc calculator, Flviewer image viewer and Nano editor, including package dependencies and archive checksums. Low-memory devices are limited to a 192 MiB graphical guest (128 MiB terminal profile), with additional Android headroom checks. The 600 MB overall process/renderer memory target is not guaranteed or measured here. The updated guest image uses a new snapshot key; earlier saved VM sessions are not migrated. Boot smoke tests, source contracts, signing and APK verification are required before a test build is available.


## 3.3.48 TEST source update
Standalone APK source language selectors remain unchanged. The launcher console receives its selected locale from HOME; the native Network embedded staging removes its independent picker without editing standalone Network. The other source-integrated native Activities inherit the launcher locale through the private read-only provider. The eight native Activities, related services, Offline Content and Linux VM run in a separate workspace process; all existing WebView consumers stay together to preserve Android 8 compatibility and WebView data. The HOME process no longer initializes the native classes by reflection. This is process isolation, not a guarantee of total APK memory: active workspace apps, foreground services and the VM use extra RAM.

Left and right swipes now have independent configurable actions, two-finger swipe up is configurable, and dock apps can be hidden independently of the drawer button. Page-only swipes reuse the app index and reset grid scroll; the page indicator respects its setting. Low-memory mode is enabled by default on constrained hardware and uses a static butterfly. The 50 MB idle HOME goal and 600 MB overall Linux goal require physical-device PSS measurements. Android 8 is the configured minimum; the requested ARM64 test build does not cover 32-bit-only devices. Existing parity limitations and platform-specific features remain as documented. No new standalone APKs are requested in this build.

## Smart Notes mobile interface
Native touch-first Android note list, search, full-size multiline editor, share/delete, separate reminder list and date/time picker. Reads and atomically writes the original language-specific .smart_notes.json without migration or deleting other keys. Reminder notification opens the native activity. The original CLI source remains bundled. Native UI build/device tests pending.
