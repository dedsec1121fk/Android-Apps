> **Current supported platforms:** Android (including Termux-compatible tools), Ubuntu, Kali Linux and Linux Mint. Windows builds and distribution are retired. Any older Windows references below are historical only. Linux Mint runtime verification remains pending.

<div align="center">
  <h1>DedSec Apps — Android and Desktop</h1>
  <p><strong>Android APKs, Linux executables, source packages, build workflows and maintenance documentation.</strong></p>
</div>
## Maintenance and distribution / Συντήρηση και διανομή

**[Human maintenance handbook](Documentation/Maintenance/README.md)** — complete starting point for source navigation, local builds, testing, signing, debugging, desktop packaging, publication and preservation. No assistant is required. [Optional assistant-assisted development](Documentation/Maintenance/Optional-AI-Workflow.md) remains separate. The existing APK source/build toolkit paths are retained for compatibility.

For the public distribution catalog, see [DedSec Project](https://github.com/dedsec1121fk/DedSec-Project). TEST build descriptions below are historical release records, not a claim that the latest queued build has succeeded. Refer to the exact successful workflow and immutable release assets for the current version.



---

<a id="english-readme"></a>

# English

> **Για να μεταβείτε στην πλήρη Ελληνική έκδοση, συνεχίστε [Πατώντας Εδώ](#greek-readme).**

## Apps

[ARM64 APK](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM64.apk) · [ARMv7 APK](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM.apk) · [DedSec Terminal](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Terminal-0.15.apk) · [Terminal guide](https://github.com/dedsec1121fk/Android-Apps/blob/361456ad659bf07a95d623e811456c5292d06b89/Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/terminal/README.md) · [Portable Linux](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSecDesktop-Linux.tar.gz) · [Linux runtime](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/dedsec-desktop-runtime_0.2.6_amd64.deb) · [Linux launcher](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/dedsec-desktop_0.2.6_all.deb) · [Test coverage](https://github.com/dedsec1121fk/DedSec-Project/blob/main/Apps/Release-Notes/3.3.154-tests.md)

Signed preview for Android 8 and later. Choose the smaller ARM64 APK on 64-bit ARM Android. The ARMv7 download covers both 32-bit and 64-bit ARM. For a fresh install or an update from 3.3.152 or 3.3.153, open the completed 3.3.154 APK in Downloads. Keep the existing app installed. If Android rejects the package, check the version, SHA-256 and signing certificate.

Open Launcher Settings → Screen time and app pauses to pause launches for 15, 30 or 60 minutes or until midnight. Daily limits on installed apps use Android usage access. These controls cover launches through DedSec only. Running apps stay open. Terminal 0.15 keeps interpreter paths stable during updates and finds pip commands. Preview installations with pkg install --dry-run, check installed files with pkg check and repair a package with pkg reinstall. It comes with 53 offline packages such as Bash, Python, Git and tmux. Use Packages to install compatible tools from Termux Main. For an interactive window over other apps, choose Float and allow overlay access. The two editions have separate workspaces. Some packages and official plugins still require Termux. PDFs go to Downloads/DedSec Terminal. Linux can save the session and free RAM when idle. Keep Termux Family for its packages and plugins.

Υπογεγραμμένη δοκιμαστική έκδοση για Android 8 ή νεότερο. Σε Android ARM 64 bit επίλεξε το μικρότερο APK ARM64. Η λήψη ARMv7 καλύπτει ARM 32 και 64 bit. Για νέα εγκατάσταση ή ενημέρωση από 3.3.152 ή 3.3.153, άνοιξε το APK 3.3.154 στις Λήψεις αφού ολοκληρωθεί η λήψη. Κράτησε την υπάρχουσα εφαρμογή εγκατεστημένη. Αν το Android απορρίψει το πακέτο, έλεγξε την έκδοση, το SHA-256 και την υπογραφή.

Άνοιξε Ρυθμίσεις Launcher → Χρόνος οθόνης και παύση εφαρμογών για παύση 15, 30 ή 60 λεπτών ή μέχρι τα μεσάνυχτα. Τα ημερήσια όρια εγκατεστημένων εφαρμογών χρειάζονται πρόσβαση χρήσης. Ισχύουν μόνο για εκκινήσεις μέσω DedSec. Οι ανοιχτές εφαρμογές συνεχίζουν να λειτουργούν. Το Terminal 0.15 διατηρεί σταθερή τη διαδρομή του διερμηνέα στις ενημερώσεις και βρίσκει τις εντολές του pip. Δοκίμασε pkg install --dry-run για προεπισκόπηση, pkg check για έλεγχο και pkg reinstall για επανεγκατάσταση. Περιλαμβάνει 53 πακέτα για χρήση εκτός σύνδεσης, μεταξύ τους Bash, Python, Git και tmux. Από τα Πακέτα εγκαθιστάς συμβατά εργαλεία από το Termux Main. Για διαδραστικό παράθυρο πάνω από άλλες εφαρμογές επίλεξε Παράθυρο και δώσε άδεια επικάλυψης. Οι δύο εκδόσεις έχουν χωριστούς χώρους εργασίας. Ορισμένα πακέτα και τα επίσημα πρόσθετα χρειάζονται το Termux. Τα PDF αποθηκεύονται στις Λήψεις/DedSec Terminal. Το Linux μπορεί να αποθηκεύει και να αποδεσμεύει RAM σε αδράνεια. Ο φάκελος Termux Family παραμένει διαθέσιμος.

## DedSec Launcher 3.3.154

[ARM64 launcher APK](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM64.apk) · [ZIP](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM64.zip) · [Standalone apps](https://github.com/dedsec1121fk/DedSec-Project/tree/main/Apps/Android) · [SHA-256](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/SHA256SUMS.txt) · [Android checks](https://github.com/dedsec1121fk/Android-Apps/actions/runs/53131087301)

Home packs folders first, then apps, using the selected order. Dragging to a specific slot enables manual placement. FK offers optional 167 MB and 547 MB model downloads. ButSystem loads its logo from packaged artwork.

Fennec, ButSystem and File Explorer stay outside the default folders.

Long-press a widget to move it. Drag one of the handles to resize it.

**Missing the Unstoppable Wallet shortcut?** Choose **Settings → Reset icon positions**. This resets icon positions and restores the shortcut in Favorites, Pre-Installed Apps and F-Droid Apps. It keeps your other favorites and folders. **Reset Home and drawer** also restores the shortcut, rebuilds the layout and makes hidden apps visible again. Neither option installs the wallet.

CELL shows download and upload rates in bytes per second. The five Termux shortcuts share **Termux Family**. **F-Droid Apps** contains F-Droid, Thunderbird, HeliBoard and Unstoppable Wallet. The wallet is an optional shortcut. Tap it to install from the repository or F-Droid, or choose **Uninstall** to remove the shortcut.

The launcher checks for updates on Sunday at 00:00 local time and retries missed checks. Choose Download, No or Later separately for the launcher, offline website and Save DedSec Project. Later reminds you in about 24 hours. Review pending downloads in Settings if notifications are off. Installing an APK still needs confirmation. Automatic Favorites updates preserve custom folders. You can turn off automatic updates for Favorites in settings.

Tap a gray icon to choose **Install From Repository**, **Install From F-Droid Store** or **Uninstall**. Confirm the repository download with **Yes**. The launcher checks the package name, size and SHA-256 and falls back to the second repository if the first download fails verification. Android asks before installing. The F-Droid store itself can be installed offline. Uninstall on a missing app removes its shortcut after confirmation. Restore it from launcher settings. To remove an installed copy, long-press its icon and select **Uninstall installed Android copy**.

Linux now has four workspaces per profile, a saved-session picker and Buildroot file transfers up to 8 MiB. File Explorer 1.29 adds 7z previews, selective extraction and TAR testing. It accepts a SHA-256 digest or a SHA256SUMS list. Android Savior 0.5 shows restore progress. Scripts Reader 1.3 supports zoom and Anti-Virus 0.2 reports scan progress. Back up your data before replacing an older standalone build signed with a different key.

### Ελληνικά

Τα Fennec, ButSystem και File Explorer παραμένουν έξω από τους προεπιλεγμένους φακέλους.

Κράτησε πατημένο ένα widget για να το μετακινήσεις. Για αλλαγή μεγέθους σύρε μία από τις λαβές του.

**Λείπει η συντόμευση του Unstoppable Wallet;** Επίλεξε **Ρυθμίσεις → Επαναφορά θέσεων εικονιδίων**. Η συντόμευση επιστρέφει στα Αγαπημένα, στις Προεγκατεστημένες εφαρμογές και στον φάκελο F-Droid Apps. Τα εικονίδια αλλάζουν θέση, αλλά διατηρείς τα υπόλοιπα αγαπημένα και τους φακέλους σου. Η **Επαναφορά αρχικής και συρταριού** επαναφέρει επίσης τη συντόμευση, δημιουργεί ξανά τη διάταξη και εμφανίζει τις κρυφές εφαρμογές. Καμία επιλογή δεν εγκαθιστά το πορτοφόλι.

Το CELL δείχνει ταχύτητα λήψης και αποστολής σε byte ανά δευτερόλεπτο. Οι πέντε συντομεύσεις Termux βρίσκονται στο **Termux Family**. Στον φάκελο **F-Droid Apps** θα βρεις F-Droid, Thunderbird, HeliBoard και Unstoppable Wallet. Το πορτοφόλι είναι προαιρετικό. Πάτησε τη συντόμευση για εγκατάσταση από το αποθετήριο ή το F-Droid ή επίλεξε **Απεγκατάσταση** για να αφαιρέσεις τη συντόμευση.

Ο έλεγχος γίνεται κάθε Κυριακή στις 00:00 τοπική ώρα και επαναλαμβάνεται αν χαθεί. Επίλεξε Λήψη, Όχι ή Αργότερα χωριστά για launcher, τοπικό ιστότοπο και Save DedSec Project. Η υπενθύμιση έρχεται περίπου σε 24 ώρες. Αν έκλεισες τις ειδοποιήσεις, δες τις εκκρεμείς λήψεις στις ρυθμίσεις. Η εγκατάσταση APK χρειάζεται επιβεβαίωση. Η αυτόματη ενημέρωση των Αγαπημένων διατηρεί τους προσωπικούς φακέλους. Μπορείς να την απενεργοποιήσεις στις ρυθμίσεις.

Πάτησε ένα γκρι εικονίδιο και διάλεξε **Εγκατάσταση από αποθετήριο**, **Εγκατάσταση από F-Droid** ή **Απεγκατάσταση**. Με το **Ναι** ξεκινά η λήψη. Ο launcher ελέγχει το όνομα του πακέτου, το μέγεθος και το SHA-256 και δοκιμάζει το δεύτερο αποθετήριο αν αποτύχει η λήψη ή ο έλεγχος. Το Android ζητά επιβεβαίωση εγκατάστασης. Το κατάστημα F-Droid εγκαθίσταται και εκτός σύνδεσης. Αν η εφαρμογή λείπει, η απεγκατάσταση αφαιρεί μόνο τη συντόμευση μετά από επιβεβαίωση. Μπορείς να την επαναφέρεις από τις ρυθμίσεις. Για εγκατεστημένη εφαρμογή, πάτησε παρατεταμένα και επίλεξε **Απεγκατάσταση αντιγράφου Android**.

Το Linux διαθέτει τέσσερις χώρους ανά προφίλ, επιλογή συνεδρίας και μεταφορά αρχείων έως 8 MiB μέσω Buildroot. Το File Explorer 1.29 προσφέρει προεπισκόπηση 7z, επιλεκτική εξαγωγή και έλεγχο TAR. Συγκρίνει αθροίσματα ελέγχου. Το Android Savior 0.5 δείχνει την πρόοδο επαναφοράς. Το Scripts Reader 1.3 υποστηρίζει μεγέθυνση και το Anti-Virus 0.2 δείχνει την πρόοδο της σάρωσης. Κράτησε αντίγραφα των δεδομένων σου πριν αντικαταστήσεις παλαιότερη αυτόνομη δοκιμαστική έκδοση με διαφορετική υπογραφή.

## Historical Launcher TEST v3.3.23 — DedSec hardware theme

Black, white and lavender UI across the HOME launcher, drawer and embedded DedSec OS. The drawer separates pre-installed and user-installed apps. The integrated desktop is based on Settings.py; the Android Linux environment and companion setup are separate from the desktop itself.

- [ARM64 ZIP (extract APK)](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794/artifacts/15064060561)
- [All build variants](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794/artifacts/15064030635)
- [Successful signed build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794)

Private GitHub access required. Workflow artifacts expire on 2 December 2026. Physical-device FPS and complete Nova parity are not certified. The previous permanent release below remains available.

## Previous permanent Launcher TEST: v3.3.13 — recognizable icons, permissions and reduced drawer lag

**[DedSec Launcher 3.3.13 TEST release](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-launcher-v3.3.13-test)** · Android 8.0+ · private GitHub access required · 23 November 2026.

**Visual fix verified on both Android 8 and Android 16:** The Launcher no longer converts installed-app logos into opaque purple squares. All visible installed apps receive matching DedSec theme frames **around their recognizable original artwork**, plus a short identity badge. The 14 embedded DedSec tools use individually drawn glyphs. The Launcher’s adaptive app icon is a minimalist purple/cyan **caterpillar**.

**UI and performance:** Compact gear-only settings button in the app drawer (no full-width settings bar), 11 searchable Nova-inspired settings sections, adjustable home-screen side padding and backup support, removable clock and drawer button, configurable home/drawer/dock, themes, icon packs, widgets and gestures. Removed main-thread icon-mask conversion and cached icon geometry. Android 16's low-memory smoke test completed without an ANR/crash; sustained FPS on physical hardware remains unverified.

**Permissions:** First install/upgrade presents a bilingual permission guide, offering explicit system approval for Home role, notifications, FK microphone, nearby-device tools, optional emergency functions and Ghost-Mode Accessibility. Android’s **restricted settings** for sideloaded Accessibility must still be approved by the phone owner. No silent grants or protected-account migration.

| Launcher APK | Version | Private GitHub download |
| --- | --- | --- |
| Universal (recommended) | 3.3.13 | [Download Universal APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-Universal-debug.apk) |
| ARM64 | 3.3.13 | [Download ARM64 APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-ARM64-debug.apk) |
| ARM32 | 3.3.13 | [Download ARM32 APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-ARM32-debug.apk) |

[SHA-256 manifest](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/SHA256SUMS.txt) · [Permissions and release notes](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/README-TEST.txt) · [Build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45269993245) · [Android 8 pixel icon test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156527) · [Android 16 pixel icon test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156976) · [Android 16 settings/permissions: 6/6](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271157113) · [Android 16 performance smoke](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156406).

**Nine separate standalone APKs** keep their original versions/signatures at the [previous combined TEST release](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.12-test); updating Launcher 3.3.13 does not rebuild them. This remains a **debug-signed TEST release**, not full Nova feature parity or a physical-phone FPS guarantee. Back up your layout before changing signing certificates. Only Android-Apps and the **TEST website** are being updated; production remains untouched.

---

## Previous Launcher TEST v3.3.10 (historical)
 (screenshots/permissions fixes)

**[Open the private Launcher 3.3.10 prerelease](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-launcher-v3.3.10-test)** · Android 8.0+ · TEST/debug signed · 23 November 2026.

The new build fixes the blank purple icon masks (recognizable two-tone rendering and preservation of original artwork where necessary), maps each installed or built-in DedSec app to its distinct icon glyph, adds a minimalist purple/cyan caterpillar launcher icon, compact gear-only Settings and unclipped drawer rows, reduces repainting on sliders/low-RAM devices, and expands functional customization with generated icon shapes plus 1–3 lines of labels. First launch opens an optional permission guide: Android asks you to authorize each sensitive permission; Ghost-Mode Accessibility restrictions cannot be bypassed.

| Launcher APK | Version | Download |
| --- | --- | --- |
| Universal (recommended) | 3.3.10 | [Download APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-Universal-debug.apk) |
| ARM64 | 3.3.10 | [Download APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-ARM64-debug.apk) |
| ARM32 | 3.3.10 | [Download APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-ARM32-debug.apk) |

[SHA-256 checksums](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/SHA256SUMS.txt) · [Permissions, release notes and limitations](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/README-3310.txt) · [Build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45143855754) · [Android 8 runtime test (6 passed)](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45144747946) · [Android 16 runtime test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45144748177).

**Separate standalone APKs are unchanged** and available via the [previous combined release](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.8-test). These private release assets require your authorized GitHub login. Install only one launcher variant. Back up your current launcher settings before replacing a debug APK signed with a different key. Focused emulator checks do not certify visual fidelity on every real phone or complete Nova feature parity.

---

## Previous TEST release: DedSec Launcher v3.3.8 + standalone Android APKs

**[Open the Android APK TEST prerelease](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.8-test)** · Android 8.0+ · 22 November 2026 · private GitHub downloads (repository access required). This is **not** a production, fully hardware-certified release.

**Launcher 3.3.8:** an actual Android HOME app with Nova-inspired categorized/searchable settings, configurable home grid, pages, dock and removable app-drawer button, optional clock/date, widgets, gesture shortcuts, custom folder colors/shapes, 27 color themes, 24 built-in icon styles and support for compatible icon packs. Its 14 built-in entries include **FK** (Greek/English commands and optional separately billed conversational AI using the user's own API key) and **DedSec Transfer** (user-selected photos/files ZIP export/import and an app inventory; not protected app-account or password migration). Use **one** Launcher APK matching the phone's CPU, not all three.

| Installable APK / download | Version | What it does |
| --- | --- | --- |
| [DedSec Launcher — Universal](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-Universal-debug.apk) | 3.3.8 | Full Android HOME replacement; searchable customization, 27 themes, icon styles, widgets, FK and Transfer |
| [DedSec Launcher — ARM64](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-ARM64-debug.apk) | 3.3.8 | Smaller Launcher APK for 64-bit ARM phones; same built-in features |
| [DedSec Launcher — ARM32](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-ARM32-debug.apk) | 3.3.8 | Smaller Launcher APK for 32-bit ARM phones; same supported features |
| [ButSystem](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/ButSystem.apk) | 1.0.0 | ButSystem local workspace, server and original tools; device-specific components need testing |
| [Connections](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/Connections.apk) | 1.0.3 | Connections and trusted local-network diagnostics |
| [Dead Man's Switch](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DeadMansSwitch.apk) | 1.0.1 | User-configured emergency actions; not certified for critical safety use |
| [DedSec's Server](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSecsServer.apk) | 1.0.3 | Local-server and LAN management utilities |
| [Devices Finder](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DevicesFinder.apk) | 1.0.3 | Find compatible devices on a permitted local network |
| [Digital Footprint Finder](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DigitalFootprintFinder.apk) | 1.0.3 | Research publicly available digital-footprint information |
| [Simple Websites Creator](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/SimpleWebsitesCreator.apk) | 1.0.3 | Build and edit simple websites with local project files |
| [DedSec's Network](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSecsNetwork-debug.apk) | 1.0.1 | DNS, IP and TLS diagnostic utilities (debug build) |
| [Phone Specs](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/PhoneSpecs-debug.apk) | 1.0.0 | Read device CPU, RAM, battery and screen characteristics (debug build) |

[Verify SHA-256 checksums](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/SHA256SUMS.txt) · [Release notes, permissions and limitations](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/README-TEST.txt) · [Launcher 3.3.8 build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45070319760) · [Android 8 focused test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034516) · [Android 16 focused test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034615).

**Version boundaries:** Existing original standalone APKs retain their own package names, signing identities and release versions; they were **not** silently updated to Launcher 3.3.8. The Launcher variants and Network/Phone Specs debug APKs are **test-signed**; back up existing launcher data before replacing an incompatible signature. Physical-phone, device-specific permissions, online AI provider and every standalone feature require additional verification. APK links are GitHub private release assets, **not public website-hosted downloads**.

---

## Historical release candidate: DedSec Launcher v2.2.1

**One source-integrated APK, with all eight DedSec program modules; zero nested APK installers.** The verified [v2.2.1 manual build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42568319625) produced a 66.8 MB debug-signed launcher, featuring the repaired shared Python runtime, separate per-module storage, Dead Man's Switch loading overlay fix, and newly added safe layout JSON export/import. Standalone original APKs remain available separately in `APPS/`.

[Detailed integration and real-device acceptance checks](Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/INTEGRATION-QA.md). The [Android 16 deep QA](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42569264853) **passed 10/10**: eight integrated source screens and three concurrently working local backends (HTTP 200 on 6970, 5000, and 8080). Android 8 startup, physical-device emergency features, remote services, full feature parity, and production signing are **separate verification gates**. Historical Lite/Offline-APK-bundle sections below describe older designs, **not the current build**.

This repository contains the maintained sources, build, signing, testing and distribution workflows for compatible DedSec Project Android and desktop apps.

The repository separates finished artifacts from their build sources so maintainers can reproduce and verify each release.

<details>
<summary><strong>Main-only development, branch consolidation and minimum GitHub Actions</strong></summary>

- **Main-only:** All repository edits and commits go directly to `main`; never create branches or pull requests. Rules: `AGENTS.md`, `.github/copilot-instructions.md`, and `DedSec Project Docs/09-ai-change-checklist.json`.
- **Historical branches:** The five former branch tips were included as merge parents in commit `abe2879400b7f2f6d1075afec640f02b3ddafae1`. All five are verified behind `main` by zero ahead commits; users may delete their remote references if not needed by outside tooling. Git commit history survives deletion.
- **Actions:** All existing build, audit, and emulator workflows have been configured to run by manual `workflow_dispatch` only. No automatic GitHub Actions builds are needed for normal pushes.
- **Two new bilingual native Android source projects:** `AndroidAppLauncher` and `DedSecsNetwork`. The single manual workflow `.github/workflows/native-bilingual-android.yml` builds either project or both in one job, and uploads debug-signed Lite APKs (2-day retention), and an optional full Offline APK (1-day retention).
- **Status:** These two projects have verified **debug APK builds** in [manual Actions run 42359471643](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42359471643), and passed an [Android 16 emulator startup test](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42359885676), but remain untested on a physical device and are not production-signed. They provide selected Android-native functions, **not complete Python-script feature parity**. Previously built APKs under `APPS/` were left unchanged.

</details>

A separate **manual-only** API 36 emulator workflow (`.github/workflows/native-bilingual-device-smoke.yml`) downloads the exact built artifacts and validates install, activity launch and absence of immediate fatal errors. Its latest run [42359885676](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42359885676) passed for both native apps. Interactive feature testing and persistent release signing are not complete.

## DedSec Launcher v2 — actual Android HOME (Lite + Offline)

The `AndroidAppLauncher` project now builds **DedSec Launcher**, a genuine Android HOME app (`MAIN + HOME + DEFAULT`) selectable under **Settings → Default apps → Home app**, or via its own **Customize → Set as default launcher** button. Its native EN/GR UI includes a searchable desktop, optional single-screen/all-apps mode or favorites plus drawer, configurable grid rows/columns, text sizes, eight distinct DedSec app icons, and the original black/white butterfly logo wallpaper presets from the official DedSec website.

The **Lite** APK is small; the **Offline** APK includes all **eight companion APK installers** in one signed application: seven original `APPS/` files and the latest compiled DedSec's Network. Every included APK passed its package-name and APK signature checks, and all **311,659,714 companion APK bytes** were re-verified inside the finished offline launcher using SHA-256. **No app can be silently preinstalled by a normal unprivileged launcher:** tap any uninstalled DedSec tile and explicitly approve the standard Android package installer. The source APKs and their signing identities are preserved.

- [Verified Lite and full offline build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482667536) — separate `bilingual-native-android-debug` and `dedsec-launcher-offline-bundle-debug` artifacts.
- Offline builds are large (~312 MB) and kept **1 day** to minimize GitHub Actions storage; Lite builds are kept **2 days**. The APKs are debug-signed and not production releases. Physical-device testing remains outstanding.
- Full details: `Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/README.md`.

## DedSec Launcher 2.1 — Offline is primary; automatic verified updates

**Historical build notes** Run [Build Android packages (manual)](https://github.com/dedsec1121fk/Android-Apps/actions/workflows/native-bilingual-android.yml) with default inputs. The single main downloadable artifact is `dedsec-android-main-debug` containing the full launcher and DedSec's Network. The older Lite edition is an explicit alternative (`include_offline_bundle=false`), not the default. [Successful main Offline build 42488919537](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42488919537).

Update downloads default to Wi-Fi. The launcher checks APK size, SHA-256, package, version and signing identity before installation. Preview builds check the preview feed.

## Historical: DedSec Launcher v2.2 — eight source-integrated apps

**The launcher is now one 66.8 MB debug APK (including signed ButSystem native tunnel code) compiled from eight original program source projects, not an installer that carries seven or eight complete APK files.** [Successful v2.2 source-integrated build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42500521097) verified **17 Java source files + 10 Python source files** and **zero embedded APKs**. The DedSec home screen and app catalog launch the eight program Activities directly inside `com.dedsec.applauncher`, with one shared Chaquopy Python 3.12 runtime. Standalone builds remain independent and are not deleted: seven already-signed programs live under `APPS/`, and DedSec's Network also builds its own APK in the combined workflow. This architecture has different app-private storage from separately installed APKs; no data migration is implied.

**Note:** The previous v2.1 “Offline edition” sections below are historical. For v2.2 there is NO APK-in-APK bundling, NO companion APK installer, and no 312 MB launcher. Background services, emergency features, local networking and physical-device behavior need individual testing. The updater still targets best-effort local midnight checks with explicit Android installation approval. [Source and maintenance documentation](Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/README.md).

## Repository map

- `APPS/` — finished signed Android app folders and per-app maintenance metadata.
- `Python-to-APK-AI-Toolkit/` — reusable Android build guidance plus app-specific Android source packages.
- `DedSec Project Docs/` — structured JSON documentation intended for AI maintainers working on the DedSec Project and related APK conversions.
- `.github/workflows/` — GitHub Actions used to build, sign, test, and publish APKs.
- `.github/scripts/` — helper scripts used by automated validation where applicable.

<details>
<summary><strong>Purpose of this repository</strong></summary>

The repository provides the source and maintenance references needed to:

- understand how an existing Python/Termux project was converted into a standalone Android application;
- preserve the behavior of an existing app while replacing platform-specific dependencies with Android-native equivalents;
- build universal and ABI-specific APKs;
- keep Android package names and signing identities stable across updates;
- run build-time checks and, where available, Android runtime smoke tests;
- keep finished APKs separate from source/tooling;
- maintain reproducible project metadata for future updates;
- understand DedSec Project cross-platform conventions before changing shared scripts.

</details>

<details>
<summary><strong>APPS folder</strong></summary>

Each finished app belongs under:

```text
APPS/<AppName>/
```

A typical app folder contains:

```text
APPS/<AppName>/<AppName>.apk
APPS/<AppName>/Maintenance/*.json
```

The repository copy should normally keep the **signed universal APK** plus maintenance JSON files. ABI-specific APKs may be published as GitHub Release assets or workflow artifacts when the build supports them.

Current app folders:

- `APPS/ButSystem/`
- `APPS/Connections/`
- `APPS/DeadMansSwitch/`
- `APPS/DedSecsServer/`
- `APPS/DevicesFinder/`
- `APPS/DigitalFootprintFinder/`
- `APPS/SimpleWebsitesCreator/`

The five converted DedSec utility apps are built by `.github/workflows/standalone-tools-android.yml`, signed with stable per-app identities, and runtime-smoke-tested on the Android 8.0 minimum baseline and the current Android API level by `.github/workflows/standalone-tools-device-smoke.yml`. Their launcher artwork follows the repository project palette: black (`#000000`) and purple (`#8B5CF6`) only.

### Easy installation on Android

Use the [Apps catalogue](https://ded-sec.space/android-apps-test) for current Android and Linux downloads.

Every Android app in this repository should show an immediate loading/splash screen while its runtime or WebView initializes. ButSystem already provides the reference loading screen; Dead Man's Switch follows the same repository-wide rule.

</details>

<details>
<summary><strong>AI maintenance workflow</strong></summary>

Before changing an Android app:

1. Read `Python-to-APK-AI-Toolkit/PROJECT_INDEX.json`.
2. Read the app's `APPS/<AppName>/Maintenance/` JSON files.
3. Read the source package documentation under `Python-to-APK-AI-Toolkit/projects/<AppName>/`.
4. Read the relevant workflow under `.github/workflows/`.
5. Preserve the package name and signing identity for installable updates.
6. Change `versionCode` only when an actual installable update requires it; change `versionName` according to the release plan.
7. Build and verify the APK before publication.
8. Run available smoke tests and document hardware-dependent checks that still require a real Android device.
9. Keep secrets, tokens, keystores, credentials, private user data, and personal information out of committed AI documentation.

</details>

<details>
<summary><strong>DedSec Project AI documentation</strong></summary>

The `DedSec Project Docs/` folder contains structured project reference files for maintainers.

They describe:

- supported platforms and launch paths;
- setup and runtime environment rules;
- path and storage conventions;
- script-maintenance rules;
- English/Greek documentation conventions;
- safe Git/update/package workflows;
- Android/APK conversion conventions;
- security, secrets, and privacy rules.

The JSON documentation deliberately excludes private personal data, account secrets, passwords, tokens, private keys, and unrelated personal information.

</details>

<details>
<summary><strong>Android build principles</strong></summary>

For simple Android utilities, prefer a normal Android Activity and standard Android APIs.

For larger Python applications, embedded Python may be used when it materially preserves existing application logic, while device integration should use Android-native APIs for permissions, storage, notifications, camera, microphone, location, biometrics, background/foreground services, and file selection.

The current compatibility baseline used by the Android projects in this repository is Android 8.0+ where the individual app metadata says `minSdk: 26`.

</details>

<details>
<summary><strong>Security and privacy rules</strong></summary>

- Never commit access tokens, passwords, API secrets, cookies, private keys, signing private material, or user credentials.
- Store app secrets with appropriate Android secure-storage mechanisms when required.
- Keep signing identities stable for future upgrades, but keep private signing material outside public source files.
- Do not place personal information from conversations into AI-maintenance JSON files.
- Validate downloaded build inputs and prefer reproducible build steps.
- Keep user-visible high-impact behavior transparent and permission-based.

</details>

---

<a id="greek-readme"></a>

# Ελληνικά

## Δοκιμαστική έκδοση Launcher 3.3.154 και Terminal 0.15

[Launcher ARM64](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM64.apk) · [Launcher ARMv7](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Launcher-3.3.154-ARM.apk) · [Αυτόνομο Terminal](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.154-test-53131087301/DedSec-Terminal-0.15.apk) · [Δοκιμές και περιορισμοί](https://github.com/dedsec1121fk/DedSec-Project/blob/main/Apps/Release-Notes/3.3.154-tests.md)

Το Terminal περιλαμβάνεται και στις δύο εκδόσεις του Launcher. Εγκατάστησε το αυτόνομο APK αν θέλεις χωριστό χώρο εργασίας.

## Παλαιότερη έκδοση Launcher v3.3.23 — DedSec hardware

Κοινή σχεδίαση σε μαύρο, λευκό και λεβάντα για αρχική οθόνη, συρτάρι και ενσωματωμένο DedSec OS. Ξεχωριστές κατηγορίες προεγκατεστημένων εφαρμογών και εφαρμογών χρήστη. Το γραφικό περιβάλλον βασίζεται στο Settings.py· το περιβάλλον Linux Android και η εγκατάσταση βοηθητικών εφαρμογών είναι ξεχωριστά.

- [Λήψη ARM64 ZIP (εξαγωγή APK)](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794/artifacts/15064060561)
- [Όλες οι εκδόσεις](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794/artifacts/15064030635)
- [Επιτυχής υπογεγραμμένη μεταγλώττιση](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45700615794)

Απαιτείται πρόσβαση στο ιδιωτικό GitHub. Τα προσωρινά αρχεία λήγουν στις 2 Δεκεμβρίου 2026. Δεν έχουν πιστοποιηθεί FPS σε πραγματικά κινητά ούτε πλήρης ισοδυναμία με Nova. Η προηγούμενη μόνιμη έκδοση παραμένει διαθέσιμη παρακάτω.

## Προηγούμενη μόνιμη δοκιμαστική έκδοση Launcher: v3.3.13 — ευδιάκριτα εικονίδια και ομαλότερη χρήση

**[DedSec Launcher 3.3.13 TEST](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-launcher-v3.3.13-test)** · Android 8.0+ · χρειάζεται πρόσβαση στο ιδιωτικό GitHub · 23 Νοεμβρίου 2026.

**Εικονίδια:** Πέρασε πραγματικό έλεγχο οθόνης σε Android 8 και 16. Οι εξωτερικές εφαρμογές κρατούν το αναγνωρίσιμο αυθεντικό λογότυπό τους μέσα σε πλαίσιο DedSec, αντί για τα ίδια μωβ τετράγωνα. Τα 14 ενσωματωμένα εργαλεία έχουν ξεχωριστά σχέδια. Το εικονίδιο του Launcher είναι απλή μωβ/κυανή **κάμπια**.

**Παραμετροποίηση και απόδοση:** Μικρό γρανάζι Ρυθμίσεων στο συρτάρι, 11 αναζητήσιμες κατηγορίες εμπνευσμένες από Nova, νέα ρύθμιση πλευρικών περιθωρίων και εξαγωγή διάταξης, προαιρετικό ρολόι/κουμπί συρταριού, εικονίδια, θέματα, widgets και χειρονομίες. Αφαιρέθηκε η βαριά μετατροπή εικόνων από το κύριο νήμα. Ο δοκιμαστικός έλεγχος Android 16 πέρασε χωρίς ANR· η απόδοση FPS σε πραγματικά κινητά δεν έχει πιστοποιηθεί.

**Άδειες:** Εμφανίζεται οδηγός κατά την πρώτη εκκίνηση/αναβάθμιση και κάθε ευαίσθητη άδεια απαιτεί έγκριση Android. Η περιορισμένη Προσβασιμότητα Ghost-Mode ενεργοποιείται μόνο χειροκίνητα από τον χρήστη, χωρίς παράκαμψη.

| APK Launcher | Έκδοση | Ιδιωτική λήψη GitHub |
| --- | --- | --- |
| Universal (προτεινόμενο) | 3.3.13 | [Λήψη Universal APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-Universal-debug.apk) |
| ARM64 | 3.3.13 | [Λήψη ARM64 APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-ARM64-debug.apk) |
| ARM32 | 3.3.13 | [Λήψη ARM32 APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/DedSec-Launcher-3.3.13-ARM32-debug.apk) |

[Έλεγχοι SHA-256](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/SHA256SUMS.txt) · [Οδηγίες/δικαιώματα](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.13-test/README-TEST.txt) · [Build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45269993245) · [Android 8 εικονίδια](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156527) · [Android 16 εικονίδια](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156976) · [Android 16 δικαιώματα 6/6](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271157113) · [Android 16 απόδοση](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45271156406).

**Τα εννέα αυτόνομα APK** διατηρούν ξεχωριστές εκδόσεις/υπογραφές στο [προηγούμενο κοινό TEST release](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.12-test). Δεν αναβαθμίστηκαν αυτόματα μαζί με τον Launcher 3.3.13. Πρόκειται για **debug-signed δοκιμαστική έκδοση**, όχι πλήρη ισοδυναμία με Nova ή εγγυημένα FPS. Κράτησε αντίγραφα πριν από αλλαγή υπογραφής. Η ιστοσελίδα παραγωγής παραμένει αμετάβλητη.

---

## Προηγούμενη δοκιμαστική έκδοση v3.3.10 (ιστορική)


**[Άνοιγμα ιδιωτικής έκδοσης Launcher 3.3.10](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-launcher-v3.3.10-test)** · Android 8.0+ · ΔΟΚΙΜΑΣΤΙΚΗ · 23 Νοεμβρίου 2026.

Διορθώθηκαν τα σκέτα μωβ τετράγωνα σε εξωτερικές εφαρμογές με δίχρωμη απόδοση που διατηρεί αναγνωρίσιμες λεπτομέρειες, τα πανομοιότυπα εικονίδια ορισμένων DedSec εφαρμογών, το μεγάλο κουμπί Ρυθμίσεων και η αποκοπή στο κάτω μέρος συρταριού. Νέο απλό εικονίδιο μωβ/κυανής κάμπιας. Περισσότερες επιλογές για σχήματα εικονιδίων και γραμμές ονομάτων, με πιο ομαλές κινήσεις και αποθήκευση στα αντίγραφα διάταξης. Στην πρώτη εκκίνηση εμφανίζεται ο οδηγός δικαιωμάτων· κάθε ευαίσθητη άδεια απαιτεί τη δική σου έγκριση από το Android, χωρίς παράκαμψη της Προσβασιμότητας.

| Έκδοση Launcher | Αριθμός | Λήψη |
| --- | --- | --- |
| Universal (προτεινόμενο) | 3.3.10 | [Λήψη APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-Universal-debug.apk) |
| ARM64 | 3.3.10 | [Λήψη APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-ARM64-debug.apk) |
| ARM32 | 3.3.10 | [Λήψη APK](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/DedSec-Launcher-3.3.10-ARM32-debug.apk) |

[Έλεγχοι SHA-256](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/SHA256SUMS.txt) · [Οδηγίες και δικαιώματα](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.10-test/README-3310.txt) · [Build](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45143855754) · [Android 8: 6 επιτυχημένοι έλεγχοι](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45144747946) · [Έλεγχοι Android 16](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45144748177).

Τα **εννέα ξεχωριστά APK** παραμένουν στην [προηγούμενη συλλογή](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.8-test) και δεν αναδημιουργήθηκαν. Απαιτείται σύνδεση στο ιδιωτικό GitHub. Εγκατάστησε μόνο μία έκδοση Launcher και κράτησε αντίγραφο πριν αλλάξεις APK με διαφορετική υπογραφή. Οι έλεγχοι δεν πιστοποιούν κάθε πραγματική συσκευή ή πλήρη ισοδυναμία με Nova.

---

## Προηγούμενη έκδοση TEST: DedSec Launcher v3.3.8 και αυτόνομα Android APK

**[Άνοιγμα δοκιμαστικής έκδοσης Android APK](https://github.com/dedsec1121fk/Android-Apps/releases/tag/dedsec-android-apps-v3.3.8-test)** · Android 8.0+ · 22 Νοεμβρίου 2026 · ιδιωτικές λήψεις GitHub (απαιτείται πρόσβαση). **Δεν αποτελεί τελική πιστοποιημένη έκδοση παραγωγής.**

**Launcher 3.3.8:** πραγματική εφαρμογή αρχικής οθόνης (HOME) με κατηγορίες ρυθμίσεων εμπνευσμένες από τον Nova, αναζήτηση ρυθμίσεων, πλέγμα, σελίδες, dock, προαιρετικό κουμπί συρταριού/ρολόι, widgets, χειρονομίες, χρώματα και σχήματα φακέλων, 27 θέματα και 24 στυλ εικονιδίων. Περιλαμβάνει **FK** (ελληνικές/αγγλικές εντολές και προαιρετική συνομιλία AI με δικό σου API key που χρεώνεται χωριστά) και **DedSec Transfer** (επιλεγμένες φωτογραφίες/αρχεία σε ZIP και λίστα εφαρμογών, όχι μεταφορά κωδικών ή προστατευμένων λογαριασμών). Εγκατάστησε **μόνο ένα** APK Launcher, ανάλογα με τον επεξεργαστή.

| Εφαρμογή / λήψη APK | Έκδοση | Περιγραφή |
| --- | --- | --- |
| [DedSec Launcher — Universal](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-Universal-debug.apk) | 3.3.8 | Αρχική οθόνη Android με πλήρεις κατηγορίες ρυθμίσεων, 27 θέματα, εικονίδια, widgets, FK και Transfer |
| [DedSec Launcher — ARM64](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-ARM64-debug.apk) | 3.3.8 | Μικρότερο Launcher APK για κινητά ARM 64-bit με ίδιες λειτουργίες |
| [DedSec Launcher — ARM32](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSec-Launcher-3.3.8-ARM32-debug.apk) | 3.3.8 | Μικρότερο Launcher APK για ARM 32-bit με ίδιες υποστηριζόμενες λειτουργίες |
| [ButSystem](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/ButSystem.apk) | 1.0.0 | Περιβάλλον ButSystem, τοπικός διακομιστής και εργαλεία· απαιτούνται δοκιμές συσκευής |
| [Connections](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/Connections.apk) | 1.0.3 | Συνδέσεις και διαγνωστικά έμπιστου τοπικού δικτύου |
| [Dead Man's Switch](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DeadMansSwitch.apk) | 1.0.1 | Ενέργειες ανάγκης με ρυθμίσεις χρήστη· όχι πιστοποιημένο για κρίσιμη ασφάλεια |
| [DedSec's Server](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSecsServer.apk) | 1.0.3 | Εργαλεία τοπικού διακομιστή και δικτύου LAN |
| [Devices Finder](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DevicesFinder.apk) | 1.0.3 | Εντοπισμός συμβατών συσκευών σε επιτρεπόμενο τοπικό δίκτυο |
| [Digital Footprint Finder](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DigitalFootprintFinder.apk) | 1.0.3 | Έρευνα δημόσια διαθέσιμων στοιχείων ψηφιακού αποτυπώματος |
| [Simple Websites Creator](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/SimpleWebsitesCreator.apk) | 1.0.3 | Δημιουργία και επεξεργασία απλών ιστοσελίδων με τοπικά αρχεία |
| [DedSec's Network](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/DedSecsNetwork-debug.apk) | 1.0.1 | Εργαλεία διαγνωστικών DNS, IP και TLS (δοκιμαστικό APK) |
| [Phone Specs](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/PhoneSpecs-debug.apk) | 1.0.0 | Έλεγχος CPU, RAM, μπαταρίας και χαρακτηριστικών οθόνης (δοκιμαστικό APK) |

[Έλεγχος SHA-256](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/SHA256SUMS.txt) · [Σημειώσεις έκδοσης και δικαιώματα](https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-android-apps-v3.3.8-test/README-TEST.txt) · [Build Launcher 3.3.8](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45070319760) · [Δοκιμή Android 8](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034516) · [Δοκιμή Android 16](https://github.com/dedsec1121fk/Android-Apps/actions/runs/45071034615).

**Σημαντικό:** Τα αρχικά ανεξάρτητα APK διατηρούν τις παλιές δικές τους εκδόσεις και υπογραφές, δεν αναβαθμίστηκαν όλα στην 3.3.8. Τα δοκιμαστικά APK ενδέχεται να μην αναβαθμίζουν εγκαταστάσεις διαφορετικής υπογραφής. Πάρε αντίγραφο της διάταξης πριν από αντικατάσταση. Απαιτούνται επιπλέον δοκιμές πραγματικής συσκευής και κάθε επιμέρους λειτουργίας. Οι σύνδεσμοι απαιτούν πρόσβαση στο ιδιωτικό GitHub repository.

---

## Ιστορική δοκιμαστική έκδοση: DedSec Launcher v2.2.1

**Ένα ενιαίο APK με ενσωματωμένο πηγαίο κώδικα από οκτώ προγράμματα, χωρίς άλλους εγκαταστάτες APK.** Το [επιτυχές build v2.2.1](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42568319625) δημιούργησε δοκιμαστικό debug APK 66,8 MB. Περιλαμβάνει βελτιώσεις στον κοινό Python runtime, ξεχωριστούς χώρους αποθήκευσης, διόρθωση του loading του Dead Man's Switch και δυνατότητα **Εξαγωγής/Εισαγωγής διάταξης JSON**. Τα αυτόνομα APK παραμένουν στο `APPS/`.

[Αναλυτικοί έλεγχοι και δοκιμές φυσικής συσκευής](Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/INTEGRATION-QA.md). Η επιτυχημένη μεταγλώττιση **δεν πιστοποιεί** πλήρη λειτουργία, ειδοποιήσεις έκτακτης ανάγκης ή μόνιμη υπογραφή παραγωγής. Το [τεστ Android 16](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42569264853) **πέρασε 10/10 ελέγχους** για τις οκτώ ενσωματωμένες οθόνες και τους τρεις ταυτόχρονους τοπικούς servers (HTTP 200 στις θύρες 6970, 5000, 8080). Η πλήρης λειτουργία σε πραγματικό κινητό, οι ειδοποιήσεις ανάγκης και η μόνιμη υπογραφή παραγωγής απαιτούν ξεχωριστή επαλήθευση. Οι παλιές ενότητες Lite/Offline-APK που ακολουθούν αναφέρονται σε προηγούμενες εκδόσεις, όχι στο τρέχον build.



> **Για επιστροφή στην πλήρη Αγγλική έκδοση, πατήστε [Εδώ](#english-readme).**

Το αποθετήριο περιέχει πηγαίο κώδικα, διαδικασίες μεταγλώττισης, υπογραφής, δοκιμών και δημοσίευσης για εφαρμογές Android και υπολογιστών του DedSec Project.

Η δομή διαχωρίζει τα τελικά αρχεία από τον πηγαίο κώδικα και τις διαδικασίες αναπαραγωγής και επαλήθευσής τους.

<details>
<summary><strong>Εργασία μόνο στο main, συγχώνευση branches και ελάχιστα GitHub Actions</strong></summary>

- **Μόνο main:** Όλες οι αλλαγές γίνονται απευθείας στο `main`, χωρίς δημιουργία νέων branches ή pull requests. Κανόνες στα `AGENTS.md`, `.github/copilot-instructions.md` και `DedSec Project Docs/09-ai-change-checklist.json`.
- **Παλαιότερα branches:** Τα πέντε παλιά branch tips διατηρούνται ως πρόγονοι του merge commit `abe2879400b7f2f6d1075afec640f02b3ddafae1`. Επαληθεύτηκε ότι κανένα δεν είναι μπροστά από το `main`. Μπορούν να διαγραφούν από το GitHub εφόσον δεν τα χρειάζονται εξωτερικά εργαλεία, χωρίς απώλεια commit ιστορικού.
- **Actions:** Τα υπάρχοντα build, audit και emulator workflows εκτελούνται μόνο χειροκίνητα μέσω `workflow_dispatch`, όχι αυτόματα σε push.
- **Δύο νέα Android-native projects:** `AndroidAppLauncher` και `DedSecsNetwork`, με UI στα Ελληνικά/Αγγλικά. Με ένα χειροκίνητο workflow `.github/workflows/native-bilingual-android.yml` χτίζεις τη μία ή και τις δύο εφαρμογές στην ίδια εργασία. Τα debug APK της Lite διατηρούνται 2 ημέρες και η προαιρετική Offline 1 ημέρα.
- **Κατάσταση:** Υπάρχει ο πηγαίος κώδικας στο `main`, αλλά **έγινε επιτυχές build των δύο debug APK και έλεγχος υπογραφής v2**, και επιτυχής [έλεγχος εκκίνησης σε Android 16 emulator](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42359885676), αλλά δεν έχει γίνει δοκιμή σε πραγματική συσκευή. Έχει μεταφερθεί μέρος των λειτουργιών των Python scripts, όχι το σύνολό τους. Τα υπάρχοντα APK στο `APPS/` δεν άλλαξαν.

</details>

Ένα επιπλέον **μόνο χειροκίνητο** workflow API 36 (`.github/workflows/native-bilingual-device-smoke.yml`) εγκαθιστά τα ακριβή APK και ελέγχει την εκκίνηση και την απουσία άμεσων κρίσιμων σφαλμάτων. Το [run 42359885676](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42359885676) πέτυχε και για τις δύο εφαρμογές. Παραμένουν ανοιχτοί οι διαδραστικοί έλεγχοι λειτουργιών και η σταθερή υπογραφή έκδοσης παραγωγής.

## DedSec Launcher v2 — πραγματική αρχική Android (Lite + Offline)

Το `AndroidAppLauncher` έγινε **DedSec Launcher**, πραγματικός launcher αρχικής οθόνης με `MAIN + HOME + DEFAULT`. Μπορεί να επιλεγεί στις **Ρυθμίσεις → Προεπιλεγμένες εφαρμογές → Αρχική οθόνη** ή από το κουμπί **Προσαρμογή → Ορισμός ως προεπιλεγμένη**. Διαθέτει UI στα Ελληνικά/Αγγλικά, αναζήτηση, μία αρχική με όλες τις εφαρμογές ή αρχική με αγαπημένα και συρτάρι, ρυθμιζόμενες σειρές/στήλες/μέγεθος γραμμάτων, ξεχωριστά εικονίδια DedSec και τις αυθεντικές μαύρη/λευκή ταπετσαρίες πεταλούδας.

Η έκδοση **Lite** είναι ελαφριά. Η **Offline** περιέχει **οκτώ επιπλέον APK εγκατάστασης**: τα επτά αρχικά από το `APPS/` και το νεότερο DedSec's Network. Επαληθεύτηκαν τα αναγνωριστικά πακέτων και οι υπογραφές, καθώς και **311.659.714 bytes** μέσα στο τελικό APK μέσω SHA-256. **Καμία εφαρμογή δεν εγκαθίσταται αθόρυβα από κανονικό launcher**: ο χρήστης πατάει το εικονίδιο και εγκρίνει κάθε εγκατάσταση στο Android.

- [Επιτυχές build Lite και Offline](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482667536) — artifacts `bilingual-native-android-debug` και `dedsec-launcher-offline-bundle-debug`.
- Η Offline είναι περίπου **312 MB** και διατηρείται **1 ημέρα** για εξοικονόμηση GitHub Actions, η Lite **2 ημέρες**. Οι υπογραφές είναι δοκιμαστικές debug, όχι παραγωγής. Χρειάζονται δοκιμές σε φυσική συσκευή.
- Αναλυτικές οδηγίες: `Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/README.md`.

## DedSec Launcher 2.1 — βασική η Offline, ασφαλείς αυτόματες ενημερώσεις

**Η πλήρης έκδοση Offline με τα οκτώ APK είναι πλέον η ΠΡΟΕΠΙΛΟΓΗ του κύριου build στο `main`.** Άνοιξε το [χειροκίνητο Android build](https://github.com/dedsec1121fk/Android-Apps/actions/workflows/native-bilingual-android.yml) με τις προεπιλογές. Το μοναδικό μεγάλο artifact ονομάζεται `dedsec-android-main-debug` και περιλαμβάνει τον Offline launcher και το DedSec's Network. Η Lite χτίζεται μόνο αν επιλεγεί ρητά `include_offline_bundle=false`. [Επιτυχές build 42488919537](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42488919537).

Οι λήψεις γίνονται από προεπιλογή μέσω Wi-Fi. Πριν από την εγκατάσταση ελέγχονται το μέγεθος, το SHA-256, το πακέτο, η έκδοση και η υπογραφή.

## Τρέχουσα έκδοση: DedSec Launcher v2.2 — οκτώ εφαρμογές μέσα στον κώδικα

**Ο Launcher πλέον είναι ένα ενιαίο APK 66,8 MB (debug, με υπογεγραμμένο εγγενή κώδικα ButSystem) με πηγαίο κώδικα οκτώ προγραμμάτων, χωρίς να περιλαμβάνει άλλους εγκαταστάτες APK.** Το [επιτυχές build v2.2](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42500521097) επαλήθευσε **17 Java + 10 Python αρχεία** και **μηδέν εμφωλευμένα APK**. Κάθε εφαρμογή ανοίγει απευθείας ως εσωτερική Android Activity, με κοινό Python 3.12 runtime. Τα επτά αυτόνομα υπογεγραμμένα APK διατηρούνται στο `APPS/`, ενώ το DedSec's Network παράγεται και ως ξεχωριστό APK.

**Σημείωση:** Οι παρακάτω ενότητες v2.1 για Offline εγκαταστάτες είναι ιστορικές. Στη v2.2 **δεν ενσωματώνεται κανένα άλλο APK**, δεν υπάρχει εγκατάσταση επιπλέον εφαρμογής μέσα από τον Launcher, ούτε έκδοση 312 MB. Τα δεδομένα των αυτόνομων εφαρμογών δεν μεταφέρονται αυτόματα. Οι υπηρεσίες, οι λειτουργίες ασφαλείας και οι συσκευές απαιτούν ξεχωριστές δοκιμές. [Αναλυτική συντήρηση](Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/README.md).

## Δομή αποθετηρίου

- `APPS/` — τελικοί φάκελοι υπογεγραμμένων Android εφαρμογών και metadata συντήρησης.
- `Python-to-APK-AI-Toolkit/` — επαναχρησιμοποιήσιμες οδηγίες Android build και app-specific source packages.
- `DedSec Project Docs/` — δομημένα JSON έγγραφα για AI που συντηρεί το DedSec Project και σχετικές APK μετατροπές.
- `.github/workflows/` — GitHub Actions για build, signing, testing και publication.
- `.github/scripts/` — βοηθητικά scripts για αυτοματοποιημένους ελέγχους όπου χρησιμοποιούνται.

<details>
<summary><strong>Σκοπός του αποθετηρίου</strong></summary>

Το αποθετήριο περιέχει πηγαίο κώδικα και τεκμηρίωση για τις ακόλουθες εργασίες:

- καταλαβαίνει πώς ένα υπάρχον Python/Termux project μετατράπηκε σε αυτόνομη Android εφαρμογή;
- διατηρεί τη συμπεριφορά της υπάρχουσας εφαρμογής αντικαθιστώντας platform-specific εξαρτήσεις με Android-native λειτουργίες;
- δημιουργεί universal και ABI-specific APK;
- διατηρεί σταθερά package names και signing identities στα updates;
- εκτελεί build-time checks και, όπου υπάρχουν, Android runtime smoke tests;
- κρατά χωριστά τα τελικά APK από τον πηγαίο κώδικα και τα build εργαλεία;
- διατηρεί reproducible metadata για μελλοντικές ενημερώσεις;
- καταλαβαίνει τις cross-platform συμβάσεις του DedSec Project πριν αλλάξει κοινόχρηστα scripts.

</details>

<details>
<summary><strong>Φάκελος APPS</strong></summary>

Κάθε τελική εφαρμογή πρέπει να βρίσκεται στο:

```text
APPS/<AppName>/
```

Μια τυπική εφαρμογή περιέχει:

```text
APPS/<AppName>/<AppName>.apk
APPS/<AppName>/Maintenance/*.json
```

Κανονικά το repository copy κρατά το **υπογεγραμμένο universal APK** και τα maintenance JSON. Τα ABI-specific APK μπορούν να δημοσιεύονται ως GitHub Release assets ή workflow artifacts όταν υποστηρίζονται από το build.

Τρέχοντες φάκελοι εφαρμογών:

- `APPS/ButSystem/`
- `APPS/Connections/`
- `APPS/DeadMansSwitch/`
- `APPS/DedSecsServer/`
- `APPS/DevicesFinder/`
- `APPS/DigitalFootprintFinder/`
- `APPS/SimpleWebsitesCreator/`

Οι πέντε μετατρεπόμενες εφαρμογές DedSec χτίζονται από το `.github/workflows/standalone-tools-android.yml`, υπογράφονται με σταθερή ξεχωριστή ταυτότητα ανά εφαρμογή και ελέγχονται με Android emulator τόσο στο ελάχιστο Android 8.0 όσο και στο τρέχον Android API μέσω του `.github/workflows/standalone-tools-device-smoke.yml`. Τα launcher icons χρησιμοποιούν μόνο τη χρωματική παλέτα του project: μαύρο (`#000000`) και μωβ (`#8B5CF6`).

### Εύκολη εγκατάσταση στο Android

Για τις τρέχουσες λήψεις Android και Linux άνοιξε τον [κατάλογο εφαρμογών](https://ded-sec.space/android-apps-test).

Κάθε Android εφαρμογή σε αυτό το repository πρέπει να εμφανίζει άμεσα loading/splash screen όσο αρχικοποιείται το runtime ή το WebView. Το ButSystem αποτελεί το reference loading screen και το Dead Man's Switch ακολουθεί τον ίδιο γενικό κανόνα.

</details>

<details>
<summary><strong>Ροή συντήρησης για AI</strong></summary>

Πριν αλλάξει μια Android εφαρμογή:

1. Διαβάζει το `Python-to-APK-AI-Toolkit/PROJECT_INDEX.json`.
2. Διαβάζει τα JSON στο `APPS/<AppName>/Maintenance/`.
3. Διαβάζει τα source package docs στο `Python-to-APK-AI-Toolkit/projects/<AppName>/`.
4. Διαβάζει το αντίστοιχο workflow στο `.github/workflows/`.
5. Διατηρεί σταθερά package name και signing identity για installable updates.
6. Αλλάζει το `versionCode` μόνο όταν ένα πραγματικό installable update το απαιτεί και αλλάζει το `versionName` σύμφωνα με το release plan.
7. Κάνει build και verification του APK πριν τη δημοσίευση.
8. Εκτελεί τα διαθέσιμα smoke tests και καταγράφει ποιοι hardware-dependent έλεγχοι χρειάζονται πραγματική Android συσκευή.
9. Δεν αποθηκεύει secrets, tokens, keystores, credentials, ιδιωτικά δεδομένα χρηστών ή προσωπικές πληροφορίες μέσα στα AI documentation files.

</details>

<details>
<summary><strong>AI τεκμηρίωση του DedSec Project</strong></summary>

Ο φάκελος `DedSec Project Docs/` περιέχει JSON αρχεία ώστε τα AI maintainers να έχουν σταθερό project context χωρίς να εξαρτώνται από προηγούμενα chats.

Περιγράφουν:

- υποστηριζόμενες πλατφόρμες και launch paths;
- setup και runtime environment κανόνες;
- path και storage conventions;
- κανόνες συντήρησης scripts;
- conventions για Αγγλικά/Ελληνικά documentation;
- ασφαλή Git/update/package workflows;
- Android/APK conversion conventions;
- κανόνες ασφάλειας, secrets και privacy.

Τα JSON αυτά δεν πρέπει να περιέχουν ιδιωτικά προσωπικά δεδομένα, account secrets, passwords, tokens, private keys ή άσχετες προσωπικές πληροφορίες.

</details>

<details>
<summary><strong>Αρχές Android build</strong></summary>

Για απλά Android utilities προτιμάται κανονικό Android Activity και standard Android APIs.

Για μεγαλύτερες Python εφαρμογές μπορεί να χρησιμοποιείται embedded Python όταν αυτό διατηρεί ουσιαστικά την υπάρχουσα λογική, ενώ οι λειτουργίες της συσκευής πρέπει να χρησιμοποιούν Android-native APIs για permissions, storage, notifications, camera, microphone, location, biometrics, background/foreground services και file selection.

Το τρέχον compatibility baseline που χρησιμοποιείται από τα Android projects αυτού του repository είναι Android 8.0+ όπου το metadata της εφαρμογής δηλώνει `minSdk: 26`.

</details>

<details>
<summary><strong>Κανόνες ασφάλειας και ιδιωτικότητας</strong></summary>

- Ποτέ μην γίνεται commit access tokens, passwords, API secrets, cookies, private keys, signing private material ή user credentials.
- Όπου απαιτείται, τα app secrets αποθηκεύονται με κατάλληλους Android secure-storage μηχανισμούς.
- Το signing identity πρέπει να παραμένει σταθερό για μελλοντικά upgrades, αλλά το ιδιωτικό signing material μένει έξω από τα public source files.
- Προσωπικές πληροφορίες από συνομιλίες δεν μπαίνουν στα AI-maintenance JSON.
- Τα downloaded build inputs πρέπει να ελέγχονται και προτιμώνται reproducible build steps.
- Οι user-visible λειτουργίες υψηλού αντίκτυπου πρέπει να παραμένουν διαφανείς και permission-based.

</details>
