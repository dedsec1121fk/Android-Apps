# DedSec Launcher — Source Integration Acceptance Tests / Έλεγχοι αποδοχής

**Release candidate:** 3.3.8 (TEST source). **This is a testing procedure, not a certification.** A signed, bootable emulator APK does not prove hardware safety or production readiness.


**Exact 3.3.8 outcome:** [build 45070319760](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45070319760) passed Java FK natural-language tests, compilation and signed APK checks. [Android 8 focused run 45071034516](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034516) and [Android 16 focused run 45071034615](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034615) each passed 2/2 FK+Transfer and folder-customization cases. Test candidate only; other launcher feature gates and physical-device tests remain.

## Launcher 3.3.8 — 22 November 2026 (current TEST source candidate)

- FK: local Greek/English natural-language intent classifier with 23 isolated no-network assertions; in-app conversation history and quick shortcuts, plus opt-in API model choices. Prompted microphone permission, online use with user key and lack of full local LLM are unchanged boundaries.
- Launcher: six folder icon colors, three shapes, app count previews and layout-JSON round trip. FK and Transfer are reachable from the System settings category.
- Standalone APKs do not inherit Launcher changes. Audit their own release assets/metadata and separately run original tool emulator smoke checks. Do not represent a Launcher build as an all-APK update.
- **Acceptance:** pass exact-version 3.3.8 build (including FK classifier tests), Android 8 and 16 focused Launcher tests and real phone verification before general release.

---

## Launcher 3.3.5 — 22 November 2026 (previous TEST source candidate)

- Fixed user's screenshot findings: generated icons are now monochrome artwork, not simply framed original full-color squares. The 24 procedural styles use the same in-memory silhouette generator.
- Replaced one large settings dialog with independent category screens inspired by the order in Nova Launcher; all controls remain DedSec original UI.
- Added a toggle to hide the centered drawer button without losing gesture-based drawer access. Clock/date, quick home shortcuts and the existing search/dock visibility can be controlled separately.
- Drawer Close moved to the header rather than covering last app row; new preferences are exported/imported in backward-compatible layout JSON.
- **Compilation and emulator behavior must be confirmed against the new exact 3.3.5 build.** Prior v3.3.4 passes do not validate these changes.

---

## Launcher 3.3.4 — 22 November 2026 (previous TEST source candidate)

- [Theme-icon renderer commit 7a1b53b](https://github.com/dedsec1121fk/Android-Apps/commit/7a1b53bb2d429b738159b1b6d12f1f5403f2b514): on-device procedural theme-color icon wrappers for **all visible installed apps** (external apps and integrated tools) on home, dock and drawer. The app's original icon is preserved as recognizable center art, with letter glyph fallback if no icon is available. There is no network download or persistent bitmap dump.
- Icon precedence: user-picked single-app overrides > actual installed third-party pack artwork or fallback > selected DedSec procedural style > automatic generated theme icon > original launcher icon. **Selecting a color theme re-enables automatic icons**; selecting *Original application icons* explicitly disables it; the bilingual Appearance checkbox can toggle it. Full backup exports/imports that preference.
- [Settings consistency commit 97002d2](https://github.com/dedsec1121fk/Android-Apps/commit/97002d2378598fa8dbc0ad0840acafbc279e2704): chooser now updates the visible automatic-theme checkbox without requiring Settings to reopen.
- [Final current-source build 45042973578](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45042973578) **PASS**. Universal and ARM variants of the Android 8+ debug launcher compiled successfully. Test APK signing is ephemeral and is not suitable for future production OTA updates.
- [Emulator personalization QA Android 8 45043336740](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45043336740) and [Android 16 45043336793](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45043336793) were queued against exact final build 45042973578; **do not record PASS until complete**. Tests install a separate third-party Android app, select the original icons then enable theme generation, and require a real themed drawable draw event plus successful external-app launch.
- This enables on-device appearance **inside DedSec Launcher**, not changing other launchers or Android Settings. Apps hidden by profile policy, non-launchable packages and vendor-restricted apps are outside the standard visible launcher inventory.
- **Release gate remains CLOSED** until emulator results are green and physical low-end Samsung/OEM, launch/permission and multi-profile scenarios have been checked. A successful UI test does not establish 100% compatibility of every installed third-party package.

---

## Launcher 3.3.3 — 22 November 2026 (previous TEST source candidate)

- [Source commit 2323016](https://github.com/dedsec1121fk/Android-Apps/commit/23230168c49f4ee084998c342b4471ba439b7673): adds discovery of visible installed packs with appfilter XML/raw/assets but no advertised theme action. Discovery runs off the main/UI thread and preserves original icons, manually overridden icons and activity-specific mapping for unrelated applications.
- [Build 45040835882](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45040835882): **PASS** for the integrated universal and ARM-specific Launcher, standalone Network and Phone Specs and the independent icon-pack test fixture. This is a debug-signing/build integrity check, not a universal functionality certificate.
- [Android 8/API26 integrated QA 45041392759](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45041392759) and [Android 16/API36 QA 45041271006](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45041271006): triggered for the *same exact build* with full supported emulator suite; final results must be recorded before raising release gate. These runs include the external no-theme-action icon-pack fixture. If either fails, keep the gate closed.
- [Android 16/API36 preceding 3.3.2 icon pack test 45040330608](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45040330608): **4 pass, 0 fail** including a real separately installed external app and third-party pack with an advertised action.
- Earlier standalone smoke [ButSystem](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45033930675), [Dead Man's Switch](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45033929952), and [five other standalone apps](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45034447437): all **PASS** on Android API26 and API36. Each verifies defined installation/UI/local behaviors, not full production-grade reliability of every operation.
- [Emulator workflow queue fix d7b5b33](https://github.com/dedsec1121fk/Android-Apps/commit/d7b5b338f42e5271b55ef2ebb86077e267cca9e2): separate Android API26/API36 concurrency groups and preserve queued tests.
- **Outstanding release gates:** actual APK downloads and upgrades using a stable certificate; physical Samsung and other OEM testing on ARM32 and ARM64; cold startup, CPU/memory/battery measurements; widgets, overlay permissions and launchers with different OEM gesture systems; real network/Cloudflare features on owned LAN; app-specific file export/import and persistence; emergency app alert delivery under approved test conditions; full bilingual navigation and accessibility QA; third-party icon packs of multiple independent vendors (not only the included QA pack).

Do not claim perfect compatibility with every Android device, third-party icon format or protected Android setting, or all standalone script features based on these emulators.

---

## Launcher 3.3.2 — 22 November 2026 (previous TEST source candidate)

- [Build 45035218326](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45035218326) **PASS**. The launcher compiled universal, armeabi-v7a and arm64-v8a debug APKs and verified the original signed ButSystem tunnel code is byte-identical for ARM64, ARM32, x86 and x86_64 inside the universal launcher APK. QA fixture apps for installed third-party external app icon mapping also built successfully.
- [Original source mapping commit d854389](https://github.com/dedsec1121fk/Android-Apps/commit/d8543890521ee26fdb0c40fcac8791437b997d99) adds external installed app icon rendering, res/xml and res/raw appfilter compatibility and full activity matching; test fixtures drive the real launcher UI.
- **Full Android 8/16 feature and external icon QA is not yet complete.** Debug build pass is not a physical device/OEM guarantee. Permanent TEST APK publication remains gated.

---

## Launcher 3.3.0 — 22 November 2026 (previous release evidence)

- [Targeted build 45030379130](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45030379130): success. Launcher universal, ARM32 and ARM64 debug APK builds completed; source-parity, package and signature checks passed.
- [Android 16/API 36 personalization QA 45030801875](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45030801875): **3 passed, 0 failed**. Validated light/accent preference persistence, horizontal-paged drawer and double-tap gesture persistence, and a 27-theme / 24-style selection roundtrip (AMOLED Violet and DedSec Neon Purple).
- [Android 8/API 26 personalization QA 45031083902](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45031083902): **3 passed, 0 failed**, against the same 3.3.0 build on Android 8. Validated light/accent persistence, horizontal drawer/double-tap, and AMOLED Violet / DedSec Neon Purple theme and icon-style persistence.
- [TEST website deployment 45030864795](https://github.com/dedsec1121fk/Test/actions/runs/45030864795): passed. English and Greek Credits remove the Zyxen helper entry; launcher 3.3.0 source preview describes unverified APK acceptance and leaves downloads gated. Production was not changed.
- 27 theme modes (original dark/light/system plus 24 color schemes), and 24 **original procedural icon-frame styles**. These frame application graphics; they are not 24 licensed full third-party icon collections. Installed compatible third-party appfilter.xml packs and per-app custom images remain supported.
- **Still outstanding:** complete API26/API36 3.3.0 end-to-end acceptance, release-candidate signature continuity, OEM/Samsung and other physical-device checks, real widgets and emergency/network hardware checks, and approval for a permanent TEST APK release. Windows/Linux desktop v0.1.2 is separately distributed and not full mobile feature parity.

---

## Latest TEST evidence — 22 November 2026 (launcher 3.2.0)

These results are **source/QA acceptance evidence**, not full OEM- or hardware-level certification.

- **Build** [44950837577](https://github.com/dedsec1121fk/Android-Apps/actions/runs/44950837577): the integrated launcher and standalone Network/Phone Specs APK set compiled and passed signing/package checks. Eight original modules share source code inside the launcher; there are no nested APK installers.
- **Android 8/API 26 integrated-module QA** [45021419045](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45021419045): **10 passed, 0 failed**. All eight original tools launched from the launcher UI without separate Network APK installation. ButSystem, Connections, and DedSec's Server remained available together on loopback ports 6970, 5000 and 8080, each responding with HTTP 200.
- **Android 8/API 26 full compatibility QA** [45022102391](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45022102391): **19 passed, 0 failed**, across Phone Specs (2), integrated modules (10), offline website/survival/Ghost Mode (3), HOME role (1), widget canvas preferences (1), and personalization (2). Widget-canvas toggle persistence does **not** certify third-party widget drag/resizing or physical-device behavior.
- **Original standalone APK smoke** [45023131548](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45023131548): **9 passed, 0 failed**. Signature, API 26 eligibility, install, foreground launch, and rendered UI verified for Network, ButSystem, Connections, Dead Man's Switch, Server, Devices Finder, Digital Footprint Finder, Simple Websites Creator, and Phone Specs.
- **Android 16/API 36 full compatibility** [45023132415](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45023132415): **running at the time this report was written**; a prior Android 8 pass does not establish Android 16 acceptance.
- **Windows/Linux Desktop v0.1.2 private TEST** [successful build 45022576146](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45022576146) and [private prerelease](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-desktop-v0.1.2-test): both native packages passed packaging/source-import checks and 13 desktop unit tests; Linux GUI startup passed. Linux process-tree shutdown was also exercised against a local child TCP listener. Desktop original-engine feature parity and real Windows GUI interaction are still **not** certified. The desktop switch remains a local archive tool, not an emergency monitor.
- **TEST website only** [deployment 45022897214](https://github.com/dedsec1121fk/Test/actions/runs/45022897214) published the updated desktop prerelease links. The production website is unchanged.

The failed Android 8 module tests before 22 November were caused in part by test-harness search entry duplicating the first letter (e.g. `bbutsystem` and `sserver`). The harness now validates the exact visible query instead of treating a misspelled search as module failure. The subsequently successful module and full-compatibility runs are the authoritative evidence for these checked behaviors.

**Do not open the public Android APK release gate** until both API 26 and API 36 full suites, the standalone APK checks, signatures, and exact-build inventories are confirmed. Do not claim Nova 1:1 feature parity or emergency reliability without physical-device validation and the checklist below.

---

## Verified evidence as of 9 November 2026

- **Build 42568319625:** v2.2.1 launcher source compiled and signed; APK size 66,821,252 bytes; 8 source modules, 17 Java, 10 Python files, native ButSystem cloudflared code, and no nested APK binaries. [Build evidence](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42568319625).
- **Android 16 deeper functional test 42567245504:** 6 passed / 4 failed before QA improvements. Real ButSystem HTTP backend replied **200**, Dead Man's Switch reported WebView ready with rendered content, Network local interfaces worked, and native Devices Finder and Digital Footprint loaded. Connections and Server were blocked by a **Nearby devices permission dialog** in the test; Websites Creator visibly rendered but Android accessibility XML omitted WebView child nodes; final cross-server check could not pass while those two services were unstarted. This is **not evidence that all eight services are reliable**. [Test evidence](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42567245504).
- **Android 16 final deep integration QA 42569264853: PASS, 10/10, 0 failures.** Verified eight native source-module screens from the one launcher package; separate Network APK was removed before testing. ButSystem, Connections, and DedSec's Server responded **HTTP 200** from loopback ports **6970, 5000 and 8080**, and were **all still responding together after switching across modules**. Dead Man's Switch showed the real WebView startup, Website Creator rendered its HTML editor, native Network reported local interfaces, and Devices Finder + Digital Footprint screens loaded. This is *not* proof of remote network endpoints, external accounts, file exports, full feature parity or reliable emergency alerts. [Run and screenshots](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42569264853).
- **Android 8/API 26 startup verification: PASS.** [Run 42569355643](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42569355643) installed and launched the final v2.2.1 launcher APK; process remained alive and HOME/DEFAULT filters were present. This establishes minimum-SDK startup, **not all eight apps' functional parity on Android 8**.
- **Actual Android default-HOME role: VERIFIED.** On the disposable Android 16 emulator, the system accepted `com.dedsec.applauncher` as the HOME role holder and pressing the Home key returned to the DedSec Launcher. [Run 42574598658](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42574598658). A subsequent customization UI test failed due a large test swipe skipping intermediate settings; this does not undo the successful HOME-role evidence.
- **Layout export/import:** An Android DocumentsUI round-trip is under direct emulator testing. Only mark it passed once both a nonempty exported JSON and restored setting values are verified. [Round-trip test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42575152937).
- **Production:** stable signing and physical device tests are outstanding. Never represent this beta as a certified emergency alert application.

## Android emulator checks (automated)

Manual workflow: `.github/workflows/native-bilingual-device-smoke.yml`, `feature_scope=modules`, pointing to the exact build run ID.

The test should check *real* integrated activities launched through the HOME UI, without installing separate companion APKs. It must explicitly dismiss runtime permission dialogs before deciding whether an app works.

| Module | Safe automated assertion |
|---|---|
| DedSec's Network | Embedded Activity opens, local interface diagnostic yields real output |
| ButSystem | Embedded WebView displays content and local HTTP backend responds on a loopback port (normally 6970); no external link is required to pass |
| Connections | Embedded app UI and socket/HTTP backend on loopback 5000 respond; test does not contact real users |
| Dead Man's Switch | WebView content and native Python ready logs appear; loading overlay is removed; screenshot is not an opaque blank screen; **do not trigger emergency actions or send SMS** |
| DedSec's Server | Embedded UI and HTTP backend on loopback 8080 respond |
| Devices Finder | Native controls appear; no scan of a non-owned external network |
| Digital Footprint Finder | Native input and investigate controls load; avoid active testing against third-party personal targets |
| Simple Websites Creator | Native/WebView editor displays title, text fields and save action; no separate APK needed |

**Shared interpreter test:** Start the server modules in one launcher process without force-stopping the application; ensure their separate backends are still available after switching to another module. Data roots must remain separate: `embedded_connections`, `embedded_server`, `embedded_footprint`, and `embedded_butsystem`. All modules share **one serialized Chaquopy startup** and must not rewrite process-global `HOME` for their private files.

**Source integrity test:** `.github/scripts/verify-launcher-source-bundle.py` checks eight source programs, Python runtime, WebView assets, and **zero nested `.apk` files**. Build artifacts are debug signed and expire after a day to limit Actions storage.

## On-device acceptance checklist (physical phone required)

- [ ] Set DedSec as default HOME app and successfully return to your previous launcher in Android Default Apps settings.
- [ ] Test EN/GR language switching, 3–7 columns, 3–8 rows, text size, favorites and drawer/single-screen modes; close and reopen to check persistence.
- [ ] Export a **layout-only** JSON backup to a user-chosen document folder, change a setting, import it and verify restoration.
- [ ] Check both original black/white DedSec wallpapers and the ability to restore a different Android wallpaper.
- [ ] Open all eight integrated modules without installing any separate companion APK.
- [ ] For ButSystem, confirm the real server UI, login, local LAN HTTPS, and database persistence across a reboot. Test Cloudflare/Tor modes *only with informed user control* on a non-production instance; confirm remote links stop when the server is stopped.
- [ ] For Connections and DedSec's Server, verify access restrictions, authentication, local file transfer and report/export with test accounts on a network you control.
- [ ] For Devices Finder, scan only an owned test LAN, validate IP/hostname results, stop/cancel, and export a CSV.
- [ ] For Digital Footprint Finder, use test domains/accounts you own, review passive-source disclaimers and verify export.
- [ ] For Simple Websites Creator, create a page, save it, reopen it, preview, export HTML, and check the HTML file in an independent browser.
- [ ] For Dead Man's Switch, check setup, GitHub authorization, safe local backup, notification handling and battery optimization instructions. **Never assume emergency monitoring or alerts are dependable without successful end-to-end testing with a consenting test contact.** Separately test camera, microphone, location and SMS on a real handset, without triggering a real emergency.
- [ ] Verify normal Android permissions are only requested when needed. Revoke a permission, reopen its feature and confirm a helpful failure path instead of a crash.
- [ ] Restart the phone and check launcher availability, server state transitions and battery behavior.
- [ ] Before installing a differently signed stable release, export launcher-layout JSON. Android cannot replace an existing app signed by another certificate; uninstalling a debug build deletes that package's private data. **Do not expect unrelated standalone-app private data or encrypted keys to migrate automatically.**
- [ ] Once an actual permanently signed public GitHub Release exists, validate that update checks/downloads work on local-midnight scheduling (best effort), display localized release notes, verify the download and **ask before opening the Android package installer**. Confirm settings survive upgrades with the same signing identity.

## Ελληνικά — απαραίτητοι έλεγχοι σε πραγματική συσκευή

Η επιτυχής μεταγλώττιση και ένα emulator **δεν αρκούν** για αξιόπιστες υπηρεσίες έκτακτης ανάγκης. Για να θεωρηθεί έτοιμος ο launcher απαιτείται δοκιμή σε πραγματικό κινητό.

- [ ] Δοκίμασε τον DedSec ως προεπιλεγμένη αρχική οθόνη και τη δυνατότητα επαναφοράς του προηγούμενου launcher.
- [ ] Έλεγξε ελληνικά/αγγλικά, στήλες, σειρές, μέγεθος γραμμάτων, αγαπημένα, συρτάρι και τις δύο αυθεντικές ταπετσαρίες.
- [ ] Κάνε **Εξαγωγή διάταξης JSON**, άλλαξε ρύθμιση, ξανακάνε **Εισαγωγή** και επαλήθευσε ότι αποκαταστάθηκε.
- [ ] Άνοιξε και τα οκτώ εργαλεία χωρίς επιπλέον εγκαταστάσεις APK.
- [ ] Έλεγξε τις υπηρεσίες ButSystem, Connections και DedSec's Server σε δικό σου LAN, με δοκιμαστικούς λογαριασμούς και έλεγχο πρόσβασης. Cloudflare/Tor μόνο σε μη παραγωγικό περιβάλλον και με ρητή πρόθεση.
- [ ] Έλεγξε Devices Finder μόνο στο δικό σου δίκτυο, Digital Footprint Finder μόνο με δοκιμαστικά δεδομένα που επιτρέπεται να ελέγξεις και Simple Websites Creator με πραγματική αποθήκευση, άνοιγμα και εξαγωγή HTML.
- [ ] Για Dead Man's Switch έλεγξε ιδιωτικά την αρχικοποίηση, άδειες, GitHub, φωτογραφία, μικρόφωνο, GPS και SMS με **άτομο που συμφωνεί**· μην βασιστείς σε ειδοποιήσεις ανάγκης χωρίς πλήρη δοκιμή και επιβεβαιωμένη παραλαβή.
- [ ] Έλεγξε μετά από επανεκκίνηση, με αργό/χωρίς δίκτυο και με αρνήσεις αδειών.
- [ ] Η αλλαγή από προσωρινά debug σε μόνιμη stable υπογραφή απαιτεί απεγκατάσταση της προηγούμενης έκδοσης. **Αποθήκευσε πρώτα τη διάταξη**. Η εξαγωγή διάταξης δεν περιέχει κλειδιά, κωδικούς, βάσεις ή στοιχεία άλλων εφαρμογών.
- [ ] Οι σταθερές αυτόματες ενημερώσεις λειτουργούν μόνο όταν υπάρχει δημόσια έκδοση GitHub με μόνιμη υπογραφή και έγκυρο JSON ενημέρωσης. Το Android μπορεί να καθυστερήσει τον έλεγχο των 00:00.

**Owner's acceptance gate:** Production status should remain **beta** unless the physical-device checklist, stable signing, and at least one real upgrade are verified and evidence is saved.
