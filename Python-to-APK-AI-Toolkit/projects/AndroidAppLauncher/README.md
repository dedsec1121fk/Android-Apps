# DedSec Launcher 3.3.148 · Linux 0.2.6

[ARM64 APK](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/DedSec-Launcher-3.3.148-ARM64.apk) · [ARMv7 APK](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/DedSec-Launcher-3.3.148-ARMv7.apk) · [DedSec Terminal](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/DedSec-Terminal-0.12.apk) · [Portable Linux](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/DedSecDesktop-Linux.tar.gz) · [Linux runtime](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/dedsec-desktop-runtime_0.2.6_amd64.deb) · [Linux launcher](https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.148-test-52513542938/dedsec-desktop_0.2.6_all.deb) · [Test coverage](https://github.com/dedsec1121fk/DedSec-Project/blob/main/Apps/Release-Notes/3.3.148-tests.md)


This is a signed test release. Device coverage and feature comparisons with the original scripts are incomplete.

[Test results](https://github.com/dedsec1121fk/DedSec-Project/blob/main/Apps/Release-Notes/3.3.148-tests.md) describe the tested Android versions and limitations. Launcher 3.3.148 and Terminal 0.12 keep separate copies of QR codes and Tree Explorer reports with matching filenames. Browse folders with Export file to retrieve private copies, even if Android denied access to Downloads.

## Android

[Where to find saved files · Αποθήκευση αρχείων](terminal/DOWNLOADS.md)

Pick the APK for your Android system. Use ARM64 for 64-bit ARM Android and ARMv7 for 32-bit ARM Android, even on a phone with a 64-bit processor. Both builds require Android 8 or later. If installation fails, check the file size and SHA-256, free space and the signing identity of the installed app. Back up your layout and data before considering a reinstall.

- Open Launcher Settings from the gear on the dashboard or the separate Settings icon. Choose a clock format, show seconds or hide the date.
- Under **Screen time and app pauses**, pause an app for 15, 30 or 60 minutes or until midnight. Select **Resume now** to end a pause. Daily limits on installed apps use Android usage access and reset at local midnight. The launcher checks new launches. Running apps, notifications and other launchers remain available.
- Under **Theme** choose Lavender, Green on black, Ocean or Amber. **Keys** sends PTY navigation and control keys. **Hide / show input** masks typing and skips local history. A program can still echo its input. Use `dedsec-storage` to check free space.
- **Python** now reads standard input from the keyboard. Send Ctrl+D for end of input. Import a trusted pure Python wheel with **Import file**, list it with `wheels()`, then enable it for this session with `use('name-1.0-py3-none-any.whl')`. Only zip-importable py3-none-any packages work. Dependencies must already be available or loaded individually. No native libraries, installation scripts or automatic downloads.
- Use `pdf('Hello', 'hello.pdf')` to create a PDF in Downloads/DedSec Terminal. The File Converter also accepts TXT, CSV and JSON for PDF export (256 KiB source, up to 128 pages).
- In Linux settings, choose an **Idle timer** and **Save and free RAM** under **When idle**. Confirming enables automatic replacement of the current profile’s snapshot in all workspaces. A failed save keeps the guest and switches back to Pause. Backgrounding only pauses the guest.
- Tap **Python** to start the offline Python 3.11 prompt. **Import file** copies a file into the private workspace. List Python files with `files()`, run a trusted one with `run('example.py')`, check the current battery percentage with `battery()` and leave with `exit()`. The Python prompt and shell share the same workspace inside one app. The standalone has a separate workspace.
- **Tools** includes File Type Checker, File Converter, Tree Explorer, Smart Notes, QR Code Generator, Link Shield, Password Master, Detective, Tamagotchi, Buzz, CTF God, Pet Friends and Terminal Arcade. The standalone uses the device language and bundles the reviewed English and Greek editions. Internet access supports network features. Smart Notes can request notification permission and restore reminders on reboot.
- **DedSec Terminal 0.12** runs a local Android shell. Commands share a session, so working directories and environment variables persist. Use **Restart** to start a new shell. The clock widget opens Terminal. Choose **Float → Interactive** and grant overlay access to type over another app. Picture-in-picture is read-only. In PTY mode, Ctrl+C interrupts a foreground command and Ctrl+D sends end of input. Choose **Script** to review a UTF-8 shell script up to 256 KiB. **Prepare command** fills the command field. Only press **Send** for code you trust. Commands are visible and use the host app’s permissions. Use the standalone for a separate workspace. Termux Family stays available for packages and features the preview lacks.
- In Terminal, `termux-info` prints the Android API level and machine type. `termux-battery-status` refreshes on submission and visible battery changes. Use `dedsec-hash FILE` for a SHA-256 digest. Use **VT** for interactive programs and `dedsec-api` to list Android commands. The [Terminal guide](terminal/README.md) explains what works with the 42 offline packages, the signed Termux Main repository and official Termux plugins.
- In Linux, resume the last saved session offline or use Delete, F1–F4, Ctrl+A, Ctrl+E, Ctrl+U and Ctrl+Z.
- On phones with limited memory, Home now asks Android to release unused resources after reading app labels for the first time. In 20 Home and drawer samples on a 3 GB Android 13 emulator, peak PSS was 67.47 MB. Home now loads optional artwork only when visible. The 100 MB goal applies to the sampled Home process on this emulator. Linux and other workspaces use additional memory. [Emulator tests](https://github.com/dedsec1121fk/Android-Apps/actions/runs/52513542938) · [Verified release](https://github.com/dedsec1121fk/Android-Apps/actions/runs/52523406880)

## Linux

The portable amd64 suite includes 14 desktop tools. For Debian packages, install the matching runtime with the launcher or individual applications. PC Specs can identify common file formats and calculate SHA-256 without opening the file as a program. Savior Backup works with local PC folders.

## Ελληνικά

Έλεγξε τις εντολές πριν από την αποστολή.

Δοκιμαστική έκδοση. Σε 20 μετρήσεις σε εξομοιωτή Android 13 με 3 GB RAM, η μέγιστη τιμή PSS στην αρχική οθόνη και τη λίστα εφαρμογών ήταν 67,47 MB, εντός του στόχου των 100 MB για τη συγκεκριμένη δοκιμή. Σε συσκευές με λίγη μνήμη η αρχική οθόνη ζητά από το Android να αποδεσμεύσει αχρησιμοποίητους πόρους μετά την πρώτη ανάγνωση των ονομάτων των εφαρμογών. Ο έλεγχος συμβατότητας συσκευών και λειτουργιών των αρχικών σεναρίων συνεχίζεται.

Διάλεξε ARM64 για Android ARM 64 bit ή ARMv7 για Android ARM 32 bit. Μετράει η έκδοση του λειτουργικού, ακόμη και αν ο επεξεργαστής είναι 64 bit. Απαιτείται Android 8 ή νεότερο. Αν η εγκατάσταση αποτύχει, έλεγξε μέγεθος, SHA-256, ελεύθερο χώρο και υπογραφή εφαρμογής. Κράτησε αντίγραφα διάταξης και δεδομένων πριν από επανεγκατάσταση.

- Άνοιξε τις ρυθμίσεις Launcher από το γρανάζι στην αρχική οθόνη ή το ξεχωριστό εικονίδιο. Άλλαξε τη μορφή ώρας και ημερομηνίας.
- Στον **Χρόνο οθόνης και παύση εφαρμογών** επίλεξε 15, 30 ή 60 λεπτά ή παύση μέχρι τα μεσάνυχτα. Πάτησε **Συνέχεια τώρα** για άρση. Τα ημερήσια όρια χρειάζονται πρόσβαση χρήσης. Ο έλεγχος αφορά νέες εκκινήσεις από τον DedSec Launcher. Οι εφαρμογές που είναι ανοιχτές συνεχίζουν να τρέχουν.
- Στο **Θέμα** διάλεξε ανάμεσα σε τέσσερα χρώματα. Τα **Πλήκτρα** στέλνουν εντολές πλοήγησης και ελέγχου στο PTY. Η **Κρυφή εισαγωγή** αποκρύπτει την πληκτρολόγηση και παραλείπει το τοπικό ιστορικό. Το πρόγραμμα μπορεί να εμφανίσει την είσοδο. Με `dedsec-storage` βλέπεις τον ελεύθερο χώρο.
- Η Python διαβάζει την τυπική είσοδο από το πληκτρολόγιο. Με Ctrl+D στέλνεις τέλος εισόδου. Εισήγαγε αξιόπιστο αρχείο wheel καθαρής Python, δες τα διαθέσιμα με `wheels()` και ενεργοποίησέ το με `use('name-1.0-py3-none-any.whl')` για αυτή τη συνεδρία. Λειτουργούν μόνο πακέτα py3-none-any που φορτώνονται από ZIP. Οι εξαρτήσεις φορτώνονται χωριστά χωρίς αυτόματες λήψεις.
- Με `pdf('Γεια', 'hello.pdf')` δημιουργείς PDF στον φάκελο Λήψεις/DedSec Terminal. Η μετατροπή αρχείων υποστηρίζει TXT, CSV και JSON σε PDF (256 KiB, έως 128 σελίδες).
- Στις ρυθμίσεις Linux όρισε **Χρόνο αδράνειας** και **Αποθήκευση και αποδέσμευση RAM**. Η επιβεβαίωση επιτρέπει αντικατάσταση της αποθήκευσης του τρέχοντος προφίλ σε όλους τους χώρους. Σε αποτυχία η συνεδρία παραμένει στη μνήμη και η επιλογή επανέρχεται στην παύση. Στο παρασκήνιο γίνεται μόνο παύση.
- Ο Launcher 3.3.148 και το Terminal 0.12 κρατούν χωριστά αντίγραφα για κωδικούς QR και αναφορές Tree Explorer με το ίδιο όνομα. Με την Εξαγωγή αρχείου μπορείς να βρεις τα ιδιωτικά αντίγραφα ανά φάκελο, ακόμη κι αν το Android αρνήθηκε την πρόσβαση στις Λήψεις.
- Πάτησε **Python** για την Python 3.11 εκτός σύνδεσης. Η **Εισαγωγή αρχείου** αντιγράφει αρχεία στον ιδιωτικό χώρο της εφαρμογής. Με `files()` βλέπεις τα αρχεία Python. Με `run('example.py')` εκτελείς έμπιστο αρχείο, με `battery()` βλέπεις την τρέχουσα μπαταρία και με `exit()` κλείνεις τη συνεδρία. Το κέλυφος και η Python μοιράζονται τον χώρο εργασίας της ίδιας εφαρμογής.
- Τα **Εργαλεία** περιλαμβάνουν 13 εφαρμογές στα ελληνικά και αγγλικά. Η αυτόνομη έκδοση ακολουθεί τη γλώσσα της συσκευής. Χρησιμοποιεί διαδίκτυο για τις λειτουργίες δικτύου. Οι έξυπνες σημειώσεις μπορούν να ζητήσουν άδεια ειδοποιήσεων και να επαναφέρουν υπενθυμίσεις μετά την επανεκκίνηση.
- Το **DedSec Terminal 0.12** διατηρεί τη συνεδρία μέχρι την επανεκκίνηση του κελύφους. Με το **Παράθυρο → Διαδραστικά** μπορείς να γράφεις πάνω από άλλη εφαρμογή αφού δώσεις άδεια επικάλυψης. Η εικόνα μέσα σε εικόνα είναι μόνο για ανάγνωση. Σε λειτουργία PTY πάτησε Ctrl+C για διακοπή ή Ctrl+D για τέλος εισόδου. Άνοιξε **Σενάριο** για έλεγχο αρχείου UTF-8 έως 256 KiB. Η **Προετοιμασία εντολής** συμπληρώνει το πεδίο. Πάτησε **Αποστολή** μόνο για κώδικα που εμπιστεύεσαι. Οι εντολές είναι ορατές και χρησιμοποιούν τα δικαιώματα της εφαρμογής. Η ανεξάρτητη έκδοση έχει ξεχωριστό χώρο εργασίας. Ο φάκελος Termux Family παραμένει διαθέσιμος.
- Στο Terminal το `termux-info` εμφανίζει το επίπεδο API Android και την αρχιτεκτονική, το `termux-battery-status` το ποσοστό κατά την αποστολή εντολής και σε αλλαγές μπαταρίας όσο το παράθυρο είναι ορατό και το `dedsec-hash FILE` το SHA-256 αρχείου. Επίλεξε **VT** για διαδραστικά προγράμματα και γράψε `dedsec-api` για τις εντολές Android. Στον [οδηγό Terminal](terminal/README.md) θα βρεις πληροφορίες για τα 42 πακέτα εκτός σύνδεσης, το υπογεγραμμένο αποθετήριο Termux Main και τα επίσημα πρόσθετα του Termux.
- Στο Linux συνέχισε εκτός σύνδεσης την τελευταία αποθηκευμένη συνεδρία. Προστέθηκαν Delete, F1–F4, Ctrl+A, Ctrl+E, Ctrl+U και Ctrl+Z.
- Η φορητή έκδοση Linux amd64 περιλαμβάνει 14 εργαλεία υπολογιστή. Για μεμονωμένα πακέτα DEB εγκατάστησε και το αντίστοιχο runtime. Στα Στοιχεία υπολογιστή μπορείς να ελέγξεις τύπο αρχείου και SHA-256.


---

## Previous release · DedSec Launcher v3.3.15 — original image and first-run FK controls (TEST)

## v3.3.15 · 24 November 2026

**EN:** Keeps the **same user-uploaded grim-reaper illustration** as v3.3.14, without a replacement graphic. Improves FK on compact Android devices by preventing the command text field from automatically opening the keyboard and obscuring voice or optional AI controls. The Android 8/16 acceptance script now navigates the actual settings categories, scrolls to controls, and verifies a real clock toggle is saved and restored through Android's SAF JSON backup/import. No permission is silently granted; existing source-integrated 14 modules and customization are retained.

**ΕΛ:** Διατηρείται ακριβώς η αρχική εικόνα του Χάρου που έστειλε ο χρήστης, χωρίς νέα δημιουργία. Ο βοηθός FK δεν ανοίγει πλέον αυτόματα το πληκτρολόγιο που έκρυβε τα κουμπιά ομιλίας και AI. Οι έλεγχοι Android 8/16 χρησιμοποιούν τις πραγματικές κατηγορίες ρυθμίσεων, τα widgets και την εξαγωγή/εισαγωγή JSON ελέγχοντας ότι επανέρχεται η ορατότητα του ρολογιού.

**Acceptance status:** This is a TEST source candidate. Build checks and device QA must pass before releasing new binaries. Live API conversation, privileged Ghost-Mode permissions, full account migration and every Nova feature/OEM remain separate limitations.

---

## Previous release: v3.3.14 — original user-uploaded artwork icon (TEST)

## v3.3.14 · 24 November 2026

**EN — Launcher icon:** Uses the user's **original purple-robed grim reaper illustration** as supplied in the chat, not a regenerated or restyled graphic. The original artwork is only downsampled to Android icon resolution and inset into Android's adaptive-icon safe area to avoid hiding its edges when an OEM applies an icon mask. No added border, elements, or stylized remake; the earlier caterpillar is no longer referenced by the active icon resources. Original-derived WebP checksum is verified at build time. Android 13+ themed-icon monochrome recoloring is not explicitly requested, to retain original colors where supported.

**ΕΛ — Εικονίδιο:** Χρησιμοποιείται αποκλειστικά η αρχική εικόνα του χρήστη με τον μωβ Χάρο, χωρίς παραγωγή νέου σχεδίου ή αλλαγή αισθητικής. Γίνεται μόνο προσαρμογή ανάλυσης για εικονίδιο Android και περιθώριο για την αυτόματη μάσκα συσκευής. Ελέγχεται το SHA-256 της εικόνας στο build.

**Capabilities:** All existing 3.3.13 Launcher controls, 14 built-in tools, FK, Transfer, installed-app icons, original app icons/theme frames, notifications, home/dock/drawer personalization and first-run opt-in permissions are retained. Each OS permission still requires device-owner consent. This update is an icon replacement, not a new claim of Nova 1:1 feature parity or end-to-end validation of every OEM and integrated app. The source QA suite and Android 8/16 emulator acceptance tests must pass before any TEST release is promoted.

**QA boundary:** The source image file is stored as five text-safe Base64 chunks because the connected GitHub source uploader accepts UTF-8 rather than binary. Gradle deterministically decodes the **same uploaded composition** at 192px WebP icon resolution, checks a fixed SHA-256, and injects it into Android resources before resource compilation. No external image download or runtime web request is used.

---

## Previous release: v3.3.13 — recognizable themed icons, caterpillar and smoother drawer (TEST)

## v3.3.13 · 23 November 2026

**EN — Critical user-reported icon regression:** All installed applications now retain the actual Android/OEM icon artwork inside the DedSec-generated frame. Each generated external icon also shows a compact app-specific identity badge. Removed monochrome quantization from the active home/drawer drawing paths: this had produced uniform purple tiles for applications such as Camera, Chrome, ChatGPT and Calendar and repeatedly processed bitmap pixels on the main thread. The selected 24 original color/icon frame themes and compatible external icon packs still apply to third-party apps, but the recognisable app logo is no longer erased by a failed mask. This is a deliberate identity-first rendering strategy, not arbitrary generated vector logos for every application. Actual rendering must pass visual Android emulator tests and physical-phone review.

**ΕΛ — Διόρθωση εικονιδίων:** Οι εγκατεστημένες εφαρμογές κρατούν το πραγματικό εικονίδιό τους μέσα σε πλαίσιο του επιλεγμένου DedSec θέματος, με μικρή διακριτή ταυτότητα. Καταργείται η βαριά μετατροπή bitmap από το κύριο νήμα σχεδίασης, η οποία μπορούσε να εμφανίζει ίδια μωβ τετράγωνα και να προκαλεί κολλήματα. Τα 24 στυλ πλαισίων και τα συμβατά εξωτερικά icon packs παραμένουν διαθέσιμα.

**EN — Launcher appearance:** Refined the distinctive simple purple/cyan caterpillar adaptive launcher icon. Built-in DedSec module glyphs remain individually drawn from 14 separate icon IDs rather than recycling old APK icons. The drawer settings control stays a compact gear (52dp), not a full-width bar. Added a working home screen side-margin slider (0–24dp) and stored it with layout backup/restore.

**ΕΛ — Εμφάνιση:** Ανανεωμένο απλό μωβ/κυανό εικονίδιο κάμπιας. Τα 14 ενσωματωμένα εργαλεία έχουν διαφορετικά πρωτότυπα εικονίδια. Οι ρυθμίσεις του συρταριού ανοίγουν από μικρό γρανάζι αντί για οριζόντια μπάρα. Προστέθηκε ρύθμιση πλευρικών περιθωρίων αρχικής οθόνης με υποστήριξη εξαγωγής/εισαγωγής διάταξης.

**Permissions:** On upgrade to 3.3.13, the optional first-run permission dashboard is shown again once. Users can enable required features explicitly via Android dialogs (default Home, notification badges/notifications, microphone for FK, nearby-device permissions, optional emergency camera/SMS, Accessibility approval for Ghost-Mode and file picker for Transfer). The restricted-settings warning on sideloaded APKs is an Android security boundary; this update does not bypass it. Access remains optional and requires the device owner's informed confirmation.

**Performance/testing:** Removed first-draw icon bitmap scans and cached icon outline/path metadata. Added automated regression guardrails for 14 unique glyphs, first-run permission setup, gear size, app-artwork preservation and caterpillar resources. Android 8/16 visual regression, integrated module behavior, OEM launcher gesture tests and complete Nova parity must be verified separately. Do not call this production-ready before those pass.

---

## Previous release: v3.3.12 — icon identity, permissions and smoother customization (TEST)

## v3.3.12 · 23 November 2026

**EN — Icons:** Updated the themed-icon pipeline to reject uniform-color bitmaps that would otherwise erase app identity. For legacy/adaptive icons it prefers the recognisable original/duotone; unsupported artwork retains the original with an app-name identity marker instead of showing the same blank purple tile. Conversion is spread across UI frames instead of blocking initial drawer rendering. Each original DedSec built-in uses its own unique glyph even when an installed external icon pack maps multiple old first-party names to a repeated asset; per-app user overrides still win.

**EN — Setup and visuals:** First-run permission dashboard now has an explicit opt-in button for common Android runtime permissions and an optional battery settings card. SMS/Accessibility are excluded from bulk requests and need separate user and OS approval. Ghost-Mode restricted Accessibility from a sideloaded APK cannot be bypassed. The mascot becomes a flatter DedSec caterpillar, with an Android 13+ monochrome icon layer.

**EN — Nova-style controls:** Added functional infinite home page scrolling, adjustable dock background opacity, adjustable drawer opening duration and a low-lag mode that disables expensive decorative animation/shadows. Home search no longer rebuilds the dock on each keystroke. All new preferences round-trip through layout backup/import. Existing searchable Settings, 27 color themes, icon packs, gestures, folders, widgets, dock and drawer controls remain.

**ΕΛ — Διορθώσεις:** Η παραγωγή εικονιδίων δεν επιτρέπεται να κρύβει τα λογότυπα πίσω από ίδια μωβ τετράγωνα. Τα αναγνωρίσιμα σύμβολα και η ταυτότητα κάθε εφαρμογής διατηρούνται, η παραγωγή μοιράζεται σε διαδοχικά καρέ και κάθε ενσωματωμένο εργαλείο DedSec έχει το δικό του εικονίδιο. Προστέθηκαν προαιρετικό αίτημα βασικών αδειών, ρυθμίσεις μπαταρίας, απλούστερη μωβ κάμπια με μονόχρωμο επίπεδο Android, κυκλική εναλλαγή σελίδων αρχικής, αδιαφάνεια dock, διάρκεια κίνησης συρταριού και λειτουργία χαμηλής καθυστέρησης. Όλες οι νέες επιλογές περιλαμβάνονται στο αντίγραφο διάταξης. Οι άδειες SMS/Προσβασιμότητας απαιτούν χωριστή επιβεβαίωση.

**TEST LIMITS:** No claim of identical 1:1 Nova Launcher behavior, support for all proprietary OEM icon packs or automatic granting of Android privileged access. FK's optional cloud AI needs an explicit user-supplied, separately billed API key. The APK requires compilation, Android 8/16 emulator checks and real-phone testing before production. Do not overwrite production website or original standalone signing identities.

---

## Previous release: v3.3.11 — preserve recognizable themed app artwork (TEST)

## v3.3.11 · 23 November 2026

**EN:** An Android 16 QA screenshot of v3.3.10 showed that some apps, especially Chrome and Calendar, had different monochrome tiles but still looked like dots or squares. This version preserves distinct internal artwork: where Android 13+ offers a native detailed monochrome adaptive icon, it uses that layer; otherwise, multicolor foregrounds with strong internal light/dark variation automatically use a two-tone rendering rather than being flattened into a solid alpha silhouette. If the original cannot be represented safely it is shown without a blank mask. This is an original DedSec theming algorithm, not copying third-party art.

**ΕΛ:** Σε στιγμιότυπο δοκιμής Android 16 της έκδοσης 3.3.10 διαπιστώθηκε ότι εικονίδια όπως Chrome και Calendar είχαν γίνει πολύ απλά σχήματα. Η νέα απόδοση διατηρεί τις εσωτερικές λεπτομέρειες χρησιμοποιώντας το επίσημο μονόχρωμο επίπεδο του Android 13+, όπου υπάρχει, ή δίχρωμη απόδοση της αρχικής εφαρμογής. Αποφεύγεται το ενιαίο μωβ σχήμα.

**Unchanged from 3.3.10:** minimalist caterpillar, distinct DedSec icons, compact settings gear, first-launch permission dashboard, icon shape controls, adjustable label lines and reduced expensive UI redraws. APK remains a TEST/debug-signed candidate; test on Android 8/16 and physical phone before production.

---

## Previous release: v3.3.10 — icon rescue, permissions onboarding and smoother customization (TEST)

## v3.3.10 · 23 November 2026

**EN: Screenshot-driven fixes, source candidate only until the exact APK passes QA.**
- **Generated icons:** opaque adaptive app artwork (Assistant, Chrome, games, etc.) no longer becomes a generic solid-colored square: unsuitable monochrome masks now use a real two-tone image that retains recognizable app-specific detail. If the source cannot be stylized safely, FK preserves the original instead of showing a blank placeholder. The icon cache is reused across app refreshes and generated icon styles; there is no repeated redraw of every icon on each launcher resume.
- **Unique DedSec icons:** installed standalone DedSec APKs, as well as source-integrated modules, use the distinctive 14-glyph DedSec icon family when no user override/selected external icon-pack icon is available.
- **Settings and performance:** the app drawer contains a compact gear icon, **not** a full-width settings bar. Settings stays reachable from the home gear even if favorites/widget shortcuts are hidden. Sliders do not redraw every icon during dragging; low-RAM devices skip decorative drawer animation and the last app row can scroll above the Android navigation bar.
- **More functional customization:** generated icon tile shapes (follow theme, rounded, circle, octagon, soft corners, square) and 1–3 lines of home/app-drawer labels, with bilingual labels and import/export support. Existing 11 Nova-inspired settings categories, 27 themes, app drawer sorting/tabs, gesture controls, icon packs, hidden clock/drawer button, wallpaper, widgets, folders, dock and backups remain.
- **Permissions:** the first launch after installing/updating opens the built-in, bilingual permissions dashboard automatically. Every sensitive Android permission requires an intentional action and OS confirmation; SMS/Accessibility are not auto-enabled. Optional Ghost-Mode Accessibility may be restricted by Android for sideloaded apps; the dashboard explains the manual App Info → Allow restricted settings step. APK install-source permission is requested through system Settings only for the update-install feature.
- **App icon:** replaced the detailed mascot vector with a clean flat line-art purple/black caterpillar with small cyan eyes, using Android adaptive-icon safe geometry.

**ΕΛ — Διορθώσεις από τις πραγματικές φωτογραφίες:**
- Τα εικονίδια Chrome, παιχνιδιών και άλλων εφαρμογών δεν πρέπει να μετατρέπονται σε άδεια μωβ τετράγωνα: το νέο δίχρωμο σχέδιο διατηρεί αναγνωρίσιμες λεπτομέρειες. Ο Launcher χρησιμοποιεί 14 ξεχωριστά εικονίδια και για αυτόνομα APK DedSec, όχι μόνο για τις ενσωματωμένες εφαρμογές.
- Οι Ρυθμίσεις ανοίγουν με μικρό γρανάζι, όχι με τεράστια μπάρα. Οι αλλαγές πλέγματος με sliders εφαρμόζονται μετά την απελευθέρωση, ενώ σε συσκευές χαμηλής RAM παραλείπονται ακριβές κινήσεις.
- Επιλογή σχήματος αυτόματων εικονιδίων και 1–3 γραμμών για τα ονόματα σε αρχική οθόνη/συρτάρι· αποθήκευση σε αντίγραφα διάταξης.
- Στην πρώτη εκκίνηση μετά την εγκατάσταση ή αναβάθμιση εμφανίζεται ο οδηγός δικαιωμάτων. Ο χρήστης επιλέγει κάθε ευαίσθητη άδεια χωριστά· ο περιορισμός Προσβασιμότητας Android δεν παρακάμπτεται.
- Νέο λιτό μωβ εικονίδιο κάμπιας, με κυανές λεπτομέρειες, στη σχεδιαστική γλώσσα DedSec.

**Release boundary:** TEST/debug APK only until 3.3.10 compilation, Android 8/16 emulators and real-device inspection. Full 1:1 Nova Launcher parity, all third-party OEM icon quirks, unrestricted Accessibility and automatic account migration are not claimed. Do not update production website or change existing standalone APK signatures.

---

## Previous release: v3.3.9 — recognizable generated icons and guided permissions (TEST)

## v3.3.9 · 23 November 2026

**EN — UI fixes from physical-phone screenshots:**
- Fixed the generated-icon renderer to avoid converting fully opaque third-party artwork into blank single-color squares. Android adaptive icon foregrounds are used when available; a low-memory image cache and a safe recognizable-artwork fallback preserve logos when a monochrome silhouette cannot be extracted. Theme colors and frames still apply.
- All 14 source-integrated apps use distinct first-party scalable icon glyphs by default instead of relying on the identical bundled legacy icon assets. User-selected icon packs and explicit overrides still take precedence.
- The drawer no longer puts a full-width Launcher settings button over app content. Its new ⚙ settings icon sits beside the drawer close control. Added bottom navigation-inset spacing, reused/cached drawer item views, and reduced icon redraws.
- New functional Nova-inspired options: show/hide drawer tabs, drawer search, separate drawer icon spacing, dock height, home page indicator, optional label shadows, and optional opening animation. Layout exports/imports include all options.
- On first launch, a bilingual user-initiated permission setup offers individual Android controls for default Home, notification badges and notification permission, FK microphone, location, nearby Wi-Fi, camera, explicit emergency SMS, and Ghost-Mode Accessibility. Permission grants always require user approval. Android may restrict sideloaded Accessibility; this is not bypassed. Transfer uses the system file picker instead of blanket storage access.

**ΕΛ:** Διορθώθηκε η δημιουργία κενών μονόχρωμων εικονιδίων, προστέθηκαν 14 μοναδικά εικονίδια για τα ενσωματωμένα εργαλεία, μικρό ⚙ για ρυθμίσεις συρταριού, καλύτερα περιθώρια στη μπάρα Android και αποδοτικότερη μνήμη. Νέες πραγματικές επιλογές για κατηγορίες και αναζήτηση συρταριού, αποστάσεις εικονιδίων, ύψος dock, ένδειξη σελίδων, σκιές ονομάτων και κίνηση ανοίγματος. Η πρώτη εκκίνηση προσφέρει οθόνη δικαιωμάτων με μεμονωμένα αιτήματα και χειροκίνητη έγκριση για Προσβασιμότητα Ghost-Mode· δεν παρακάμπτει το Android.

**TEST gates:** Exact-version build (Android 8+), launcher navigation and 8/16 runtime smoke test, visible icon sampling on physical phones, app-specific permission flows and performance tests remain separate requirements. Full 1:1 Nova feature parity is still not claimed.

---

## Previous release: v3.3.8 — improved FK and folder customization (TEST)

## v3.3.8 · 22 November 2026

**EN — FK:** Expanded the fully local command interpreter with a bilingual Greek/English normalizer for everyday phrases (such as "set a timer for five minutes", "βάλε ξυπνητήρι στις 7:30", app launching, Wi-Fi/Bluetooth/airplane settings, system dialer, browser search and navigation). FK now has visible session-only chat history, tap shortcuts, a clear-chat action, and a choice of economy (GPT-4.1 mini), balanced (GPT-6.2 Sol), or stronger (GPT-6.2 Astra) optional conversational models. The stronger models may have higher API costs. AI still requires the user's own billed API credentials and explicit opt-in; local commands work offline. Device actions are performed through permitted Android Activities/system confirmation screens, never by arbitrary model-generated code or silent permission bypass. No wake-word/background mic listener or full offline LLM is claimed.

**ΕΛ — FK:** Νέες φυσικές ελληνικές/αγγλικές εντολές, ορατό ιστορικό συνομιλίας μόνο όσο είναι ανοιχτή η εφαρμογή, γρήγορες επιλογές και καθαρισμός. Στο προαιρετικό online AI επιλέγεις οικονομικό, ισορροπημένο ή ισχυρότερο μοντέλο με αντίστοιχη πιθανή χρέωση API. Η τοπική λειτουργία δεν χρειάζεται λογαριασμό. Οι ενέργειες συσκευής παραπέμπουν σε ασφαλή μενού και εφαρμογές Android, χωρίς παράκαμψη αδειών.

**EN — Launcher:** Folder icons can now change across six colors and three shapes, displaying a count of the folder's assigned apps. Added direct entries to FK and DedSec Transfer under System settings. Folder colors and shapes are backed up in layout JSON. Existing searchable Nova-inspired settings, lockable workspace, drawer sizing/labels, icon themes and hidden clock/drawer controls remain. Nova-level 1:1 feature parity is not claimed.

**ΕΛ — Launcher:** Εικονίδια φακέλων με έξι χρώματα και τρία σχήματα, αριθμό εφαρμογών και αποθήκευση των επιλογών στο αντίγραφο διάταξης. Το FK και το DedSec Transfer ανοίγουν και από τις ρυθμίσεις Συστήματος.

**Verification:** Source changes need a passing exact-version Android build and Android 8/16 emulator tests. The eight original standalone apps remain separately versioned; updating Launcher source does **not** update their signed APKs. Physical-device voice recognition, all OEMs, all provider API keys and complete app transfer are outside automated acceptance.

---

## Previous release: v3.3.7 — searchable settings, locked layout and optional conversational FK AI (TEST)

## v3.3.7 · 22 November 2026

**FK intelligent mode (optional):** FK retains its local offline voice and typed system commands, while adding a separate on-demand conversational answer mode backed by OpenAI's Responses API. The user must opt in, provide their own separately billed API key, and explicitly submit every message. The key is encrypted with Android Keystore AES-GCM and excluded from all launcher backups; the model receives only the message and up to four preceding Q/A pairs in temporary memory, not microphone audio, contacts, photos, phone credentials or other apps' data. Remote output is shown and optionally spoken; it cannot automatically execute OS commands. Uses `store:false` and caps response size and output tokens. Internet/API billing required, and no general offline LLM is bundled. ChatGPT subscriptions do not include OpenAI API usage.

**Launcher UI:** The existing Nova-inspired settings categories now have a searchable settings index (including labels nested inside each section). Home workspace positions can be locked without losing the long-press context menu; the option survives a layout backup/export. The App drawer separately controls its own icon dimensions, label text size, and label visibility without changing the home grid; these options are backed up as well. The original 27 themes, 24 icon styles, visibility toggles for clock/date and drawer button, gestures, widgets, folders, icon pack support and both EN/GR languages are retained.

**Ελληνικά:** Το FK διαθέτει πλέον προαιρετική **κανονική συνομιλία AI** μέσω OpenAI API με προσωπικό κλειδί του χρήστη και χωριστή χρέωση. Οι εντολές κινητού λειτουργούν τοπικά, χωρίς ενεργοποίηση AI. Μόνο οι ερωτήσεις που υποβάλλει ο χρήστης και έως τέσσερα προηγούμενα ζεύγη συνομιλίας αποστέλλονται στην υπηρεσία, με ρητή ενεργοποίηση. Το κλειδί κρυπτογραφείται και δεν περιλαμβάνεται στα αντίγραφα ασφαλείας. Οι απαντήσεις AI δεν εκτελούν ενέργειες στη συσκευή. Προστέθηκε επίσης αναζήτηση στις ενότητες ρυθμίσεων και κλείδωμα θέσεων εικονιδίων στην αρχική.

**Verification boundary:** A successful build does not guarantee all original standalone APKs are updated or prove Nova feature parity. The original standalone APKs remain separately maintained. Native Android 8/16 emulator QA, physical phones, credential/AI-provider behavior, gestures and all original modules have separate acceptance criteria. Never publish to production website based on this source change.

---

## Previous release: v3.3.6 — FK assistant and DedSec Transfer (TEST)

## v3.3.6 · 22 November 2026

**EN — FK:** Adds an entirely built-in native FK assistant with tap-to-talk system speech recognition (Android RECORD_AUDIO permission requested only when the user taps the microphone), on-device recognition where the OS provides it, an explicit consent dialog before using a potentially cloud-powered speech provider, optional TextToSpeech answers, and keyboard command fallback. Supported commands are installed-app launch, time/date, battery level, camera, Wi-Fi/system settings, transfer app, user-confirmed alarm/timer/dialer, navigation and browser search. FK is not a background or wake-word listener, and no undocumented AI model/cloud service is implied.

**ΕΛ — FK:** Προστέθηκε ο ενσωματωμένος βοηθός FK με ελληνικά/αγγλικά, πληκτρολόγηση, ομιλία με πάτημα, φωνητική απάντηση και άδεια μικροφώνου μόνο όταν χρησιμοποιείται. Όπου υπάρχει τοπική αναγνώριση επιλέγεται αυτή. Αν η υπηρεσία αναγνώρισης ενδέχεται να χρησιμοποιεί δίκτυο, ζητείται ρητή συναίνεση. Υποστηρίζονται γνωστές εντολές για εφαρμογές, ώρα, ημερομηνία, μπαταρία, κάμερα, Wi-Fi, ρυθμίσεις, κλήσεις από τον τηλεφωνητή, ξυπνητήρι/χρονόμετρο, αναζήτηση και πλοήγηση.

**EN — Transfer:** Adds DedSec Transfer in the built-in drawer/favorites. Users choose photos/videos/documents via Android's Storage Access Framework, select where to save a ZIP and can share it through Android's standard share sheet. The ZIP includes a visible-launcher-app inventory. Receiving Android selects a ZIP and destination folder explicitly. A safe streaming importer rejects traversal and limits size, while the app list offers manual Play Store reinstall links. No blanket storage permission, root, hidden account extraction, app-private data copying or silent installs. ZIP files are not encrypted; users should not include sensitive documents unless intentional. For full device app/account data, use Android's official backup/transfer flow and log in again where required.

**ΕΛ — Transfer:** Επιλογή φωτογραφιών, βίντεο και εγγράφων από τον επίσημο επιλογέα Android, ZIP αρχείο με λίστα εφαρμογών, κοινοποίηση με έγκριση και εισαγωγή σε επιλεγμένο φάκελο στο νέο κινητό. Δεν απαιτείται γενική άδεια αποθηκευτικού χώρου ή root, δεν εξάγονται αυτόματα κωδικοί, δεδομένα άλλων εφαρμογών ή ενεργές συνδέσεις. Τα ZIP δεν είναι κρυπτογραφημένα. Για πλήρη μεταφορά λογαριασμών/δεδομένων χρησιμοποιήστε την επίσημη μεταφορά Android.

**Desktop:** Windows/Linux includes two matching native sidebar apps. FK handles supported local typed commands and opt-in system speech output. DedSec Transfer exports only user-selected files plus a software-inventory manifest and restores them without overwriting existing data. Browser profiles, known credential stores and symlinks are excluded. Desktop binaries and Android emulator tests are distinct acceptance gates; source-only changes do not constitute a stable release.

---

## Previous release: v3.3.5 — fully themed icons, removable home elements and organized settings

## v3.3.5 · 22 November 2026

**EN:** Fixes the reported icon-frame-only behavior: locally generated theme icons now convert recognizable installed-app artwork to an actual monochrome silhouette, removing a uniform original icon plate where possible. This works on third-party installed apps as well as DedSec built-ins, including the 24 original built-in styles; authored third-party icon-pack artwork and user overrides remain higher priority. A new independently scrollable, Nova-inspired Settings category menu lists Home screen, App drawer, Dock, Folders, Search, Look & feel, Gestures & inputs, Notification badges, Wallpapers, Backup & updates, and System & language. The clock/date can be hidden from Home screen settings or by long pressing the clock. The centered drawer button and home shortcuts can be disabled separately, without disabling the dock. Drawer Close moved to the top so it does not cover app rows. All new toggles persist and survive layout backups. These are independent DedSec visuals, not a copy of Nova's proprietary artwork.

**ΕΛ:** Τα αυτόματα θεματικά εικονίδια δεν προσθέτουν μόνο πλαίσιο: αποδίδουν μονόχρωμη αναγνωρίσιμη μορφή της κάθε εγκατεστημένης εφαρμογής, ακόμη και των εξωτερικών εφαρμογών, και αφαιρούν όπου είναι εφικτό το παλιό συμπαγές υπόβαθρο του εικονιδίου. Οι προσωπικές επιλογές και τα αυθεντικά εικονίδια των εγκατεστημένων icon packs έχουν προτεραιότητα. Οι Ρυθμίσεις χωρίζονται σε 11 ξεχωριστές ενότητες σύμφωνα με τη λογική του Nova, με ανεξάρτητη κύλιση. Μπορείς να κρύψεις ρολόι/ημερομηνία, το κεντρικό κουμπί συρταριού και τις συντομεύσεις αρχικής ξεχωριστά. Το κουμπί κλεισίματος στο συρτάρι μεταφέρθηκε επάνω για να μην καλύπτει εφαρμογές. Όλες οι νέες επιλογές αποθηκεύονται στα αντίγραφα διάταξης.

**TEST acceptance:** Android 8/16 emulator navigation, original app launching, generated icon appearance, low-end/OEM hardware and stable signing must be verified separately before production release.

---

## Previous release: v3.3.4 — automatic theme icons for all installed apps

## v3.3.4 · 22 November 2026

**EN:** Selecting any of the 27 color themes now generates matching icons locally for each **visible installed launcher app**, including unrelated third-party apps without an authored icon-pack mapping. The generated icon contains the recognizable original logo in a colored shape or an initial glyph if the source icon is unavailable. Rendering is on demand (no downloaded packs or thousands of bitmap files). Applies in home, drawer and dock; embedded DedSec tools use the same palette. The Appearance toggle, enabled by default, lets users disable automatic icon generation. Selecting **Original application icons** turns it off, while selecting a new color theme turns it on. User-specified per-app icons, installed third-party pack icons and selected DedSec procedural styles take priority. Unmapped icons from a third-party pack automatically fall back to the generated theme. Backup JSON preserves the toggle. A launcher cannot change icons on the Android system Settings screen, or for apps hidden by Android package visibility and work-profile permissions.

**ΕΛ:** Η επιλογή οποιουδήποτε από τα 27 θέματα δημιουργεί αυτόματα εικονίδια για **όλες τις ορατές εγκατεστημένες εφαρμογές**, ακόμη κι αν δεν είναι εφαρμογές DedSec. Τα σήματα τους διατηρούνται αναγνωρίσιμα. Η παραγωγή γίνεται τοπικά, χωρίς λήψεις ή εκατοντάδες αποθηκευμένα bitmap, για την αρχική οθόνη, το συρτάρι και το dock. Υπάρχει διακόπτης εμφάνισης και η ρύθμιση συμπεριλαμβάνεται στα αντίγραφα ασφαλείας. Οι προσωπικές αλλαγές και τα ήδη εγκατεστημένα icon packs έχουν προτεραιότητα.

**QA:** Compilation, emulator checks (Android 8 and 16), performance and OEM device testing remain separate release gates.


## v3.3.3 / 22 November 2026

**EN:** Keeps existing full activity-specific appfilter.xml mapping and iconback fallback for non-DedSec apps. Also discovers installed visible packs containing an appfilter XML/raw/asset, even without a standard theme-action declaration. The scan runs off the UI thread to prevent freezes on older devices. QA fixtures deliberately omit the theme intent to test this route. Icons are resolved when shown on the home screen, in the drawer and in the dock. Original app icons and user-selected overrides are still supported. Full coverage of proprietary pack formats, hidden Android packages or every OEM is not claimed.

**ΕΛ:** Προστέθηκε αυτόματη αναγνώριση εγκατεστημένων icon packs που περιέχουν appfilter αλλά δεν δηλώνουν τυπικό action θέματος. Η αναζήτηση γίνεται σε ξεχωριστό νήμα ώστε να μη μπλοκάρει η αρχική οθόνη. Τα πακέτα εφαρμόζονται και σε εξωτερικές εφαρμογές, όχι μόνο στα ενσωματωμένα εργαλεία. Παραμένουν τα αρχικά εικονίδια και οι χειροκίνητες αλλαγές.

**Testing:** Source change is not a certified release. Android 8/16 emulator tests, original-app QA, signing continuity and hardware/OEM checks remain separate acceptance gates.


**English:** Retains the external-app icon-pack improvements from v3.3.1 and now attempts to integrate all original signed ButSystem Cloudflare tunnel binaries for ARM64, ARM32 (armeabi-v7a), x86 and x86_64 when the original universal APK contains them. The build compares included binaries against signed original APK entries, so a missing native dependency fails validation instead of silently shipping an incomplete app. Android 8 emulator and real ARM32 handset functional QA are separate acceptance criteria; inclusion alone does not guarantee a native tunnel will start on every OEM.

**Ελληνικά:** Διατηρείται η υποστήριξη icon packs για εξωτερικές εφαρμογές και προστίθεται ενσωμάτωση των εγγενών βιβλιοθηκών ButSystem για ARM32, ARM64, x86 και x86_64, όπου αυτές υπάρχουν στο αυθεντικό υπογεγραμμένο APK. Η μεταγλώττιση συγκρίνει τα αρχεία μεταξύ πρωτότυπου και launcher. Απαιτούνται ξεχωριστές πραγματικές δοκιμές στις συσκευές, ιδιαίτερα για το Cloudflare σε ARM32.


**English:** Third-party icon packs now apply to normal installed apps from the device's launcher inventory as well as DedSec-built tools. The selected pack resolves actual target Activity components where available; supports res/xml, res/raw, and assets appfilter.xml; supports appfilter.xml.gz; finds action-based and category-based pack advertising; loads mappings off the UI thread; and bounds drawable caching for low-end phones. Existing per-app overrides take priority. Pack creators determine which apps have authored icons, so unmatched apps retain their original icons. Multi-user/work-profile, animated clock/calendar, all masks and OEM system screens are not automatically themed. Build/test evidence is linked in INTEGRATION-QA.md.

**Ελληνικά:** Τα εγκατεστημένα icon packs εφαρμόζονται και στις εξωτερικές εφαρμογές που εμφανίζονται στον launcher, όχι μόνο στις ενσωματωμένες DedSec. Υποστηρίζονται αντιστοιχίσεις με πραγματική Activity και οι βασικές θέσεις appfilter.xml, με φόρτωση στο παρασκήνιο για παλαιότερες συσκευές. Προηγούνται τα μεμονωμένα εικονίδια του χρήστη. Όταν δεν υπάρχει εικόνα στο πακέτο, διατηρείται το αρχικό εικονίδιο. Χρειάζονται δοκιμές σε πραγματικά τηλέφωνα και εναλλακτικά προφίλ Android.


## v3.3.0 — 27 themes, 24 original built-in icon styles, third-party icon packs

**English:** The launcher now has 27 complete color themes (including the original dark/light/system choices), a matching automatic accent option and 24 original built-in icon-frame styles. Users can continue to use original app icons, apply a pack installed separately via supported appfilter.xml protocols or override a single app's icon. Built-in styles do not require downloads, accounts, network or additional permissions. Styling is painted on demand, rather than storing large duplicated image sets, to accommodate Android 8 and low-memory phones. Backup import/export validates and preserves the new selections. The original per-app launcher identities remain distinct; system/default original icons and user overrides remain supported. Full physical-device testing and APK release remain separate acceptance steps.

**Ελληνικά:** Ο launcher διαθέτει 27 θέματα χρωμάτων (μαζί με σκοτεινό, φωτεινό και συστήματος), επιλογή έμφασης του θέματος και 24 ενσωματωμένα πρωτότυπα στυλ εικονιδίων. Τα στυλ λειτουργούν εκτός σύνδεσης και δεν χρειάζονται πρόσθετες άδειες. Παραμένουν διαθέσιμα τα αρχικά εικονίδια, τα εγκατεστημένα συμβατά icon packs και η αλλαγή μεμονωμένου εικονιδίου. Οι ρυθμίσεις περιλαμβάνονται στον έλεγχο και την επαναφορά αντιγράφων JSON. Απαιτείται ξεχωριστός έλεγχος APK σε πραγματική συσκευή.


## v3.2.0 — Android 8 / low-RAM support and source-verified apps

**English:** Replaces the default launcher app icon with an original neon caterpillar adaptive icon. Adds **Phone Specs** as the twelfth source-built companion application, with a separate standalone APK using exactly the same Java source. It reports Android API/security patch, CPU architecture/cores, available and total RAM, internal storage, display, battery and supported hardware; no personal IDs, new runtime permissions, network calls or background polling. A shared Python 3.11 Chaquopy runtime enables Android 8.0 (API 26) and both ARM32/ARM64 plus emulator x86/x86_64 architectures. Build artifacts include full universal APK and compact full-featured ARMv7 and ARM64 phone APKs. The original eight tools continue to ship as compiled source—not nested APKs—and the offline Site, Survival and Ghost-Mode are retained. Original ButSystem's native Cloudflare tunnel library is **available only on ARM64/x86_64**; core tools can run on ARMv7 but that particular tunnel feature has not been established there. Original signed standalone APKs are tested and tracked separately.

**Ελληνικά:** Νέο μόνιμο εικονίδιο launcher με **μωβ κάμπια**, προσαρμοστικό για Android 8+. Η δωδέκατη ενσωματωμένη εφαρμογή **Phone Specs** ελέγχει CPU, RAM, ελεύθερο χώρο, έκδοση Android, οθόνη, μπαταρία και εξοπλισμό, χωρίς προσωπικά αναγνωριστικά ή επιπλέον άδειες. Διατίθεται και αυτόνομο ελαφρύ APK από τον ίδιο πηγαίο κώδικα. Με Python 3.11 προστίθεται υποστήριξη για 32-bit ARM σε παλαιότερα κινητά και παραμένει η υποστήριξη 64-bit. Παράγονται μικρότερα APK ειδικά για ARM32 και ARM64 πέρα από το καθολικό πακέτο. **Προσοχή:** το αρχικό cloudflared του ButSystem δεν διαθέτει εξακριβωμένο δυαδικό ARM32. Οι άλλες λειτουργίες και τα αυτόνομα APK ελέγχονται χωριστά σε Android 8 και νεότερο.

**TEST-only distribution:** Site links must only be added to the private TEST repository after source-parity, signed-APK and emulator checks; do **not** modify the production DedSec website. Private GitHub release assets require authorized GitHub access until a public object-store mirror is approved.

## v3.1.0 — Optional paged, half-cell widget canvas

**English:** A selectable new home-widget mode displays actual Android AppWidgetHost widgets above the home workspace instead of the scrolling top strip. Users can configure widget page, X/Y half-cell coordinates and width/height, open a per-widget menu, or long-press that menu and drag the widget to a new half-cell position. Widget-only pages remain reachable by home swipes. The strip remains the default for backward compatibility. This uses standard Android widgets, which still need provider installation and user approval; widget IDs cannot be transferred across devices with a JSON layout backup.

**Ελληνικά:** Προαιρετική τοποθέτηση πραγματικών widgets Android επάνω στις σελίδες της αρχικής οθόνης, αντί για την κλασική επάνω λωρίδα. Κάθε widget αποκτά σελίδα, θέση σε μισά κελιά, πλάτος/ύψος και μενού αλλαγής θέσης· το μενού μπορεί επίσης να συρθεί με παρατεταμένο πάτημα. Οι σελίδες μόνο με widgets είναι προσβάσιμες. Η αρχική λωρίδα widgets παραμένει η προεπιλογή. Οι άδειες και η εγκατάσταση των widget providers ελέγχονται από το Android· τα IDs των widgets δεν μεταφέρονται μέσω JSON σε άλλη συσκευή.

**Parity:** Adds meaningful subgrid widget placement. Still not exact Nova compatibility for overlapping/free-form widgets, seamless cross-device widget restore, full content integration, adaptive icons and every OEM gesture/transition. Real-device testing is required.



## v3.0.0 — customizable themes, gestures, drawer paging and local search

**English:** Adds real dark/light/system-following launcher themes, six DedSec accent colors plus Android 12+ Material You system accent; number-style notification badges; customizable widget corner radius; horizontal-paged or vertical app drawer; and new direct gesture assignments for swipe up/down, double tap on an empty home cell, pinch in/out and two-finger downward swipe. Gestures can open the drawer/search/settings/inspector, change pages or request notification shade, Quick Settings or lock screen through the **optional**, user-enabled Ghost Accessibility service. A local search micro-result calculator supports simple math and ten basic unit pairs (no server). All new preferences are validated and included in layout JSON backup/restore.

This is **not** a verified 1:1 reproduction of Nova Prime. Remaining gaps, including arbitrary widget subgrid positioning, full contact/inside-app integrated search and proprietary animations, are listed in `NOVA-FEATURE-AUDIT.md`. The DedSec design and icons remain independently authored.

**Ελληνικά:** Προστέθηκαν φωτεινό/σκοτεινό θέμα ή συγχρονισμός με Android, έξι χρώματα έμφασης μαζί με Material You, αριθμοί ειδοποιήσεων, στρογγυλεμένες γωνίες widgets, συρτάρι με οριζόντιες σελίδες, και προσαρμόσιμες χειρονομίες (πάνω/κάτω, διπλό πάτημα σε κενό, pinch και σύρσιμο δύο δαχτύλων). Οι ενέργειες μπορούν να ανοίγουν συρτάρι, αναζήτηση, ρυθμίσεις, αλλαγή σελίδων ή προαιρετικά μέσω επιβεβαιωμένης προσβασιμότητας τις ειδοποιήσεις/γρήγορες ρυθμίσεις/κλείδωμα. Η αναζήτηση υπολογίζει απλά μαθηματικά και μετατροπές μονάδων χωρίς σύνδεση. Οι επιλογές αποθηκεύονται σε JSON backup. Οι ελλείψεις έναντι του πλήρους Nova καταγράφονται ξεχωριστά και δεν παρουσιάζονται ως ολοκληρωμένες.

## v2.9.0 — Free-position workspace and persistent Settings navigation

**English:** New optional sparse home grid assigns saved row/column slots to icons and folders. Long-press and drag a home icon to an empty or occupied cell (occupied cells swap); from an app's drawer menu, choose **Place on home grid** to select page, row and column. Additional blank home pages and reset controls are provided. Grid positions and settings are included in validated JSON backup. Original sequential favorites layout remains the default. Persistent Settings navigation buttons jump directly to Default Home, Appearance, Dock & drawer, Wallpaper and Backups; opening Settings resets scroll to the beginning.

**Ελληνικά:** Προστέθηκε προαιρετική ελεύθερη διάταξη αρχικής με αποθηκευμένες θέσεις εικονιδίων και φακέλων ανά σελίδα, γραμμή και στήλη. Με παρατεταμένο πάτημα ένα εικονίδιο μπορεί να μετακινηθεί σε κενό ή κατειλημμένο κελί. Από το συρτάρι παρέχεται η ενέργεια «Τοποθέτηση στην αρχική» για επιλογή ακριβούς θέσης. Υπάρχει προσθήκη κενών σελίδων και επαναφορά διάταξης. Οι νέες θέσεις συμπεριλαμβάνονται στα αντίγραφα JSON. Οι Ρυθμίσεις διαθέτουν μόνιμες συντομεύσεις ενότητας και ανοίγουν στην κορυφή.

**Remaining differences from Nova:** The free grid supports home app icons and folders; unrestricted widget positioning/resizing anywhere on the same 2D canvas, deep gesture profiles and all proprietary animations/integrations still require additional work. Not every Nova feature can be replicated by a third-party launcher on all OEM Android versions.



## v2.8.0 — Drawer folders, folder shortcuts in dock and Android deep shortcuts

**English:** Home folders now appear in a dedicated Folders drawer tab and can be pinned to the multi-page dock. Third-party installed apps expose Android manifest/dynamic shortcuts through their long-press menu (only after the user sets DedSec as the default Home app and the OS grants shortcut-host access). This update preserves the v2.7 per-app icon overrides, opt-in notification dots and widget-size controls. Folder labels, drawer tab names and actions are bilingual.

**Ελληνικά:** Οι φάκελοι αρχικής οθόνης εμφανίζονται και σε ξεχωριστή καρτέλα «Φάκελοι» του συρταριού και μπορούν να προστεθούν στο πολυσέλιδο dock. Οι εγκατεστημένες εφαρμογές προσφέρουν συντομεύσεις Android από το παρατεταμένο πάτημα, εφόσον ο DedSec είναι ο προεπιλεγμένος launcher και το Android επιτρέπει πρόσβαση στις συντομεύσεις. Διατηρούνται οι εξατομικευμένες εικόνες, οι προαιρετικές ενδείξεις ειδοποιήσεων και το μέγεθος των widgets.

**Parity:** Still not equivalent to every Nova feature, especially freely draggable widgets, arbitrary workspace positioning, all gestures/animations, third-party feeds and OEM integrations.



## v2.7.0 — Further Nova-style customizable launcher features

**English:** Adds optional Android notification dots (per-package counts only; opt-in notification listener permission), independently selectable image icons through Android's document picker, and three sizes for each hosted widget. Custom icon images are cached and stay local; SAF permission is required and is not portable in layout backup. Original built-in app sources and the offline website and Survival snapshots remain bundled. v2.6 features include multi-page dock, user-made drawer tabs, app rename and custom swipe actions. Does not use Nova Launcher source code, its assets, or proprietary branding.

**Ελληνικά:** Προστέθηκαν προαιρετικές κουκκίδες ειδοποιήσεων (μόνο πλήθος ανά εφαρμογή και με ρητή άδεια Android), επιλογή εικόνας ως ξεχωριστού εικονιδίου εφαρμογής και τρία μεγέθη ανά widget. Οι εικόνες παραμένουν τοπικές, χωρίς αποστολή δεδομένων, και δεν μεταφέρονται αυτομάτως σε άλλη συσκευή μέσω αντιγράφου διάταξης. Παραμένουν όλες οι ενσωματωμένες εφαρμογές και τα offline έργα.

**Important parity status:** Unlike Nova, DedSec does not yet support arbitrary 2D home placements, freely resizable draggable widgets, full Android deep shortcut hosting, or every gesture/transition and OEM integration. Device and Android version can restrict badges and navigation.



## v2.6.0 — Advanced home and app-drawer organization

**English:** The dock now supports up to 32 user-selected launch shortcuts, four per page, with previous/next controls and a permanently centered app-drawer button. Dedicated dock-icon sizing, reordering and shortcut selection are available in Settings and app long-press menus. The drawer supports up to twelve custom named tabs with editable membership alongside All, Favorites and DedSec tools. Apps can be renamed locally and assigned independent swipe-up actions to open another app, its details or the app drawer. All changes are included in validated JSON layout export/import without copying app-private data. These are original DedSec features informed by Nova Launcher functionality, not Nova source or artwork.

**Ελληνικά:** Το dock υποστηρίζει έως 32 συντομεύσεις, τέσσερις ανά σελίδα, με κουμπιά προηγούμενης/επόμενης και σταθερά κεντραρισμένο κουμπί συρταριού. Οι χρήστες μπορούν να διαλέγουν εφαρμογές, να αλλάζουν σειρά και μέγεθος εικονιδίων. Το συρτάρι υποστηρίζει έως δώδεκα προσαρμοσμένες καρτέλες με δικά τους ονόματα και εφαρμογές. Επιπλέον, υπάρχουν τοπική μετονομασία και εξατομικευμένη ενέργεια σύρσιμου κάθε εικονιδίου προς τα πάνω. Όλα περιλαμβάνονται σε ελεγχόμενο αντίγραφο διάταξης JSON.

**Parity note:** This release does not claim complete Nova parity; notably free-position drag-and-drop icons, arbitrary resizable widgets and notification badges remain separate milestones.



## v2.5.0 — Home presentation and app-drawer categories

**English:** The built-in app drawer has explicit **All apps**, **Favorites**, and **DedSec tools** category tabs. Tabs combine with text search, hidden-app rules, and user-selected drawer sorting. The launcher has an optional **Compact home controls** setting that removes the large on-screen editing buttons, reduces clock space and hides the favorites heading while keeping the Settings gear. Favorites, widgets and folders remain accessible inside Settings, and the drawer remains centered. Compact layout is included in JSON backup and restore.

**Ελληνικά:** Το συρτάρι εφαρμογών διαθέτει καρτέλες **Όλες**, **Αγαπημένα**, και **Εργαλεία DedSec** που λειτουργούν μαζί με την αναζήτηση, την απόκρυψη και την ταξινόμηση. Η νέα επιλογή **Συμπαγής αρχική οθόνη** κρύβει τα μεγάλα κουμπιά επεξεργασίας, μειώνει το ρολόι και αποκρύπτει την επικεφαλίδα αγαπημένων, αφήνοντας προσβάσιμο το γρανάζι Ρυθμίσεων. Τα αγαπημένα, widgets και φάκελοι παραμένουν στις Ρυθμίσεις και το κεντραρισμένο app drawer διατηρείται. Οι νέες επιλογές περιλαμβάνονται σε backup JSON.



## v2.4.2 — Website lifecycle and offline routing safety

**English:** Prevent the offline website's asynchronous archive preparation from loading into a destroyed WebView after the user returns Home. Redirect supported public ded-sec.space pages to packaged offline content. Wait for real WebView page readiness rather than the launch splash in emulator QA; test offline modules in separate process sessions to prevent cascading failures. Device-side testing still determines whether the archive, local Python Command Center and Ghost-Mode permission prompt work reliably.

**Ελληνικά:** Αποτρέπεται η καθυστερημένη φόρτωση της offline ιστοσελίδας σε WebView που έχει κλείσει. Οι δημόσιες διευθύνσεις του ded-sec.space οδηγούν στο αντίστοιχο πακεταρισμένο offline αρχείο όταν υπάρχει. Ο αυτοματοποιημένος έλεγχος περιμένει την πραγματική φόρτωση αντί για το μήνυμα προετοιμασίας, ενώ οι ενσωματωμένες εφαρμογές δοκιμάζονται χωριστά.



## v2.4.1 — opt-in Ghost Accessibility / Εθελοντική προσβασιμότητα Ghost

**English:** Ghost-Mode now requests *optional* user-enabled Android Accessibility assistance when ON/OFF is selected. The service is explicitly declared to the OS, cannot retrieve windows or text, never observes or stores user events, and is used only to open the Quick Settings panel on direct request. Airplane, camera, mic, and location controls still require normal Android system approval; a launcher cannot automatically enforce these toggles by claiming Accessibility or ordinary Device Admin permission. Users can disable the service at any time in Android Accessibility settings. Dead Man's Switch uses a separate clock-style fallback icon when its original drawable is absent in archived source, and the original built-in icon mapping no longer references ButSystem's butterfly.

**Ελληνικά:** Το Ghost-Mode ζητά προαιρετικά άδεια Προσβασιμότητας Android όταν ο χρήστης επιλέξει ON/OFF. Η υπηρεσία δεν διαβάζει παράθυρα ή κείμενο, δεν παρακολουθεί ούτε αποθηκεύει συμβάντα χρήστη, και ανοίγει τις Γρήγορες ρυθμίσεις μόνο κατόπιν ρητού αιτήματος. Η λειτουργία πτήσης, η κάμερα, το μικρόφωνο και η τοποθεσία παραμένουν υπό τον έλεγχο του Android· η απλή Προσβασιμότητα ή Διαχείριση συσκευής δεν δίνει απεριόριστο δικαίωμα αλλαγής. Η υπηρεσία απενεργοποιείται ανά πάσα στιγμή από τις ρυθμίσεις Android. Το Dead Man's Switch διαθέτει ξεχωριστό εικονίδιο ρολογιού όταν δεν υπάρχει αρχικό drawable στη συσκευασία πηγαίου κώδικα.



## v2.4.0 — Original icons, ButSystem parity resources and power-user customization

- Preserve standalone app icon assets when available instead of substituting custom geometry. Integrated ButSystem uses the butterfly bitmap from its verified first-party signed APK.
- Restore offline Bootstrap, butterfly artwork and MediaPipe Face Mesh assets from the original signed ButSystem distribution, which the source-only integration previously omitted.
- Home folders with editable app membership and deletion, pinned-app ordering, paged home workspace with horizontal swipe, configurable icon pack support for installed third-party icon packs, drawer sorting A–Z/Z–A/favorites/frequency, wallpaper dimming, text color and swipe-down actions.
- Extend layout JSON backup to cover these new preferences and folder structure; retain compatibility with earlier backups.
- Original app functionality and data are not automatically transferable between separate package/signing identities. ButSystem's standalone data stays private and requires user-authorized export/import for migration.
- Device Admin or Accessibility permission is not a silent privacy master switch on modern Android. Ghost-Mode opens the relevant OS privacy settings with user confirmation rather than falsely claiming privileged control.



## v2.3.0 — Home, widgets, and offline first-party modules

- Home dock now has one **centered Open drawer** action instead of a labeled All apps button and App inspector shortcut.
- Home includes a user-editable favorites chooser and an Android AppWidgetHost picker supporting up to six independently removable system widgets. Android may require approval and may not expose all OEM widgets.
- Added separate drawer-column count, dock visibility, and swipe-up-from-bottom gesture in addition to the existing layout preferences.
- New self-contained built-in apps: DedSec Project Website (compiled public static publication), Offline Survival Project (original Python source, database, entire library, standalone reader and local Command Center) and Ghost-Mode (a guided system privacy settings tool). The original eight source-integrated apps are preserved. No installable APKs are nested in the launcher.
- The Website snapshot deliberately excludes Cloudflare account/online services and blocks live subresources: those cannot work offline. Offline Survival uses a localhost web service with Android's shared Python runtime.
- Ghost-Mode requires a user to change system settings. Ordinary Android launchers cannot silently set airplane mode or globally disable camera, microphone or location.
- Original public repositories are downloaded during the build; builds fail if the offline bundles cannot be created and verified. Save data for original modules remain in the launcher application sandbox.



## v2.2.3 Home settings and icons / Ρυθμίσεις αρχικής και εικονίδια

**English:** Launcher settings can now be opened from the home screen and the app drawer. There is a guided system prompt for selecting DedSec as the default HOME app, with status and a way back to Android Home settings. New saved preferences include icon size, icon spacing, application labels, Built in markers, clock/date, search field, and hiding/restoring applications. Original Android icons are preserved for independently installed apps; purpose-drawn DedSec icons are used only for its eight built-in source modules. JSON layout backups include the new preferences while accepting older backups. Android always requires user approval when switching the default launcher.

**Ελληνικά:** Οι ρυθμίσεις ανοίγουν από την αρχική οθόνη και το συρτάρι εφαρμογών. Υπάρχει οδηγός ορισμού προεπιλεγμένου launcher με αίτημα προς το Android, ένδειξη κατάστασης και επιστροφή στις ρυθμίσεις αρχικής του συστήματος. Προστέθηκαν μέγεθος/απόσταση εικονιδίων, ονόματα, ενδείξεις ενσωματωμένων εφαρμογών, ρολόι, αναζήτηση και απόκρυψη/επαναφορά εφαρμογών. Οι εγκατεστημένες εφαρμογές κρατούν τα αυθεντικά εικονίδιά τους, ενώ τα οκτώ ενσωματωμένα εργαλεία έχουν ξεχωριστά σχεδιασμένα εικονίδια. Οι νέες επιλογές περιλαμβάνονται στο αντίγραφο JSON και τα παλιά αντίγραφα παραμένουν συμβατά. Η αλλαγή προεπιλεγμένης αρχικής απαιτεί πάντα επιβεβαίωση χρήστη.


## v2.2.2 UX and verification / Χρηστικότητα και επαληθεύσεις

**English:** Everyday Customize controls (text size, rows, columns, drawer mode, wallpapers) now appear **before** repository update diagnostics to avoid needless scrolling. Portable JSON backup and restore follow the display options; update checks are lower in the same dialog. The new default-HOME check confirms that Android 16 accepts this package as HOME and the Home key opens it. Android 8/API 26 installs, starts, and retains HOME/DEFAULT intent filters. All eight integrated tools and the three concurrent local servers passed the Android 16 10/10 suite. A real Android SAF layout JSON export has been validated; full import/restore is a separate acceptance test, not assumed completed. Signing remains debug/beta. The source integration remains one APK with zero nested APK installers.

**Ελληνικά:** Οι καθημερινές ρυθμίσεις (μέγεθος κειμένου, στήλες, σειρές, συρτάρι, ταπετσαρίες) εμφανίζονται **πριν** από τα διαγνωστικά ενημερώσεων. Η Εξαγωγή/Εισαγωγή διάταξης JSON βρίσκεται μετά τις ρυθμίσεις εμφάνισης. Στο Android 16 επαληθεύτηκε η ανάθεση του HOME ρόλου και ότι το πλήκτρο Home ανοίγει τον DedSec Launcher· στο Android 8/API 26 επαληθεύτηκε η εγκατάσταση και εκκίνηση. Τα οκτώ ενσωματωμένα εργαλεία και οι τρεις ταυτόχρονες τοπικές υπηρεσίες πέρασαν 10/10 ελέγχους Android 16. Επαληθεύτηκε η εξαγωγή πραγματικού JSON χωρίς μυστικά δεδομένα· η πλήρης επαναφορά μέσω εισαγωγής αποτελεί ξεχωριστή δοκιμή. Η εφαρμογή παραμένει debug beta, με **μηδέν εμφωλευμένα APK**.

## v2.2.1 fixes / Διορθώσεις

**English:** The eight programs still run from original source code inside one launcher APK; no nested APKs. The Python-backed modules now have isolated data roots, and Python runtime startup is synchronized across their services and activities. Dead Man's Switch no longer relies on an animation callback to remove its startup overlay. Home screens visibly identify integrated programs as **Built in** versus independently installed APKs. A new **Export layout backup / Import layout backup** action uses Android's document picker to save/restore only layout, favorites, display language, grid dimensions and selected wallpaper — never app credentials, databases, tokens, emergency contacts or encryption keys. Use this before uninstalling an ephemerally debug-signed build. The new source-integrated APK passed compilation and signature checks; emulator and phone-specific reliability require separate results and checks, documented in [INTEGRATION-QA.md](INTEGRATION-QA.md).

**Ελληνικά:** Τα οκτώ εργαλεία παραμένουν ενσωματωμένα μέσω πηγαίου κώδικα, **χωρίς άλλα APK μέσα στον launcher**. Οι υπηρεσίες Python έχουν πλέον ξεχωριστό χώρο δεδομένων και κοινή, συγχρονισμένη εκκίνηση. Το Dead Man's Switch αφαιρεί άμεσα το σκοτεινό loading overlay. Τα εσωτερικά εργαλεία αναγνωρίζονται με την ένδειξη **«Ενσωματωμένο»**. Οι νέες επιλογές **Εξαγωγή/Εισαγωγή διάταξης (JSON)** αποθηκεύουν μόνο στήλες, σειρές, μέγεθος κειμένου, αγαπημένα, γλώσσα, διάταξη και επιλογή ταπετσαρίας μέσω Android. **Δεν** περιέχουν κωδικούς, βάσεις δεδομένων, στοιχεία ανάγκης ή κλειδιά. Χρησιμοποίησέ τες πριν από την απεγκατάσταση debug έκδοσης. Αναλυτικές δοκιμές: [INTEGRATION-QA.md](INTEGRATION-QA.md).

## English — Current architecture

**The Launcher is now a single Android package containing code from eight original DedSec programs, not eight APK installers.** The seven existing signed standalone APKs remain separately available under `APPS/<app>/<app>.apk` and DedSec's Network still builds its own APK from its original native project. No standalone Android app is deleted or repackaged.

The launcher build uses `.github/scripts/prepare-integrated-launcher.py` to expand the original source archives and integrate **17 Java classes and 10 Python sources** across DedSec's Network, ButSystem, Connections, Dead Man's Switch, DedSec's Server, Devices Finder, Digital Footprint Finder and Simple Websites Creator. It reuses the existing standalone source-polishing script for the five archived-source projects, assigns unique Python entrypoints to avoid collisions, namespaces Android resources and uses **one shared Chaquopy Python 3.12 runtime**. The native Java Activity of each program is registered as a private in-package Activity. ButSystem's signed `libcloudflared.so` native code (if available for the chosen ABI) is extracted from the original signed APK **after APK signature verification**, never by embedding the APK; native libraries are source-runtime dependencies, not extra installable APKs. Home tiles and the DedSec app catalog start that Activity directly, without Android APK installation.

**Separate APKs:** Existing independent release assets remain available through each original app's workflow/repository directory. The combined workflow `.github/workflows/native-bilingual-android.yml` builds the unified Launcher and a separate DedSec's Network debug APK; they appear as different files in the `dedsec-android-main-debug` artifact. No APK files are copied into the Launcher build. The test `.github/scripts/verify-launcher-source-bundle.py` rejects any nested `*.apk` asset in the finished launcher.

**Compatibility and limits:** This unified runtime targets 64-bit ARM and x86_64 (emulator), Android API 26+. Original programs may require different permissions, Python libraries and background services, so every integrated module requires separate on-device acceptance tests. Sharing an Android package changes application data directories: standalone-app data is **not** migrated automatically. ButSystem's external tunnel/Tor binaries and Dead Man's Switch safety-sensitive capture/SMS functions must not be assumed production-ready in the combined Launcher without dedicated tests. Earlier v2.1 APK-inside-launcher instructions below are retained for historical reference only; they no longer describe the current build. Automated signed repository updates continue to use the public feed and will need a permanent production signing identity.

## Ελληνικά — Τρέχουσα αρχιτεκτονική

Ο **DedSec Launcher πλέον περιλαμβάνει τον κώδικα οκτώ εφαρμογών**, όχι τους ξεχωριστούς εγκαταστάτες APK. Τα επτά υπάρχοντα αυτόνομα, υπογεγραμμένα APK παραμένουν στα `APPS/`, ενώ το DedSec's Network εξακολουθεί να χτίζεται ως ξεχωριστό APK. Δεν αλλάζουν ή καταργούνται τα αρχικά αυτόνομα προγράμματα.

Το νέο build ενσωματώνει τον πραγματικό **πηγαίο κώδικα Java/Python** των οκτώ προγραμμάτων, χρησιμοποιεί κοινό Chaquopy Python 3.12, χωριστά Python entrypoints για αποφυγή σύγκρουσης, διακριτούς πόρους Android και ξεχωριστά εικονίδια. Πατώντας το εικονίδιο στον launcher, ανοίγει απευθείας η εσωτερική Activity του εργαλείου — **δεν γίνεται εγκατάσταση άλλου APK**.

**Συντήρηση:** Εκτέλεση του `.github/scripts/prepare-integrated-launcher.py` πριν από το Gradle. Το χειροκίνητο `native-bilingual-android.yml` δημιουργεί τον Launcher και το αυτόνομο DedSec's Network ως ξεχωριστά αρχεία. Ο έλεγχος `verify-launcher-source-bundle.py` απορρίπτει κάθε APK ενσωματωμένο μέσα στον Launcher. Το κύριο αποθετήριο παραμένει στο `main` μόνο.

**Σημαντικοί περιορισμοί:** Υποστήριξη Android 8+ σε 64-bit ARM και x86_64. Τα δεδομένα των ξεχωριστών εγκαταστάσεων **δεν μεταφέρονται αυτόματα** στο εσωτερικό του Launcher. Η ενσωμάτωση πραγματικών υπηρεσιών Python/Tor και οι λειτουργίες έκτακτης ανάγκης, κάμερας, μικροφώνου και SMS απαιτούν ουσιαστικές δοκιμές σε φυσική συσκευή πριν θεωρηθούν πλήρως αξιόπιστες. Οι παλιές πληροφορίες v2.1 που ακολουθούν είναι ιστορικές, όχι οι οδηγίες της νέας έκδοσης.

---

# DedSec Launcher — native HOME / Αρχική οθόνη Android

## English

DedSec Launcher v2 is a **real Android HOME launcher**, not only an app-inspection tool. It declares the Android `MAIN + HOME + DEFAULT` intent and can be selected through Android's default Home role/settings. Package: `com.dedsec.applauncher`, minimum Android 8.0 (API 26), target Android 16 (API 36). Source is on `main` only; no new branches or pull requests.

**Home features:** Native searchable launcher grid, live time/date, native Android icons for non-DedSec apps, distinct drawn icons for eight DedSec apps, long-press pin/unpin, single scrolling home screen **or** favorites home with a full app drawer, adjustable **text size (10–20 sp)**, **grid columns (3–7)** and **rows (3–8)**. Settings and favorites persist locally. English/Greek can be switched in-app. App inspection, permission details, signing hashes and APK export remain available under **App inspector**.

**Wallpapers:** The actual `Black Purple Butterfly Logo.jpeg` and `White Purple Butterfly Logo.jpeg` from the official website repo are stored unchanged in `drawable-nodpi`. The Wallpaper settings construct screen-sized, aspect-safe dark/white wallpapers from those original images and apply them only when the user taps a preset. Standard Android `SET_WALLPAPER`; no root or background monitoring.

### Choose an edition

- **Lite:** Small standalone launcher. Displays already installed applications and the DedSec app catalog. No external APK binaries are bundled, so uninstalled companions must be installed separately.
- **Offline:** Includes **eight verified companion APKs**: DedSec's Network, ButSystem, Connections, Dead Man's Switch, DedSec's Server, Devices Finder, Digital Footprint Finder and Simple Websites Creator. Uninstalled companions appear as installable tiles on the home grid/drawer, and in the DedSec catalog. They are *included APK installers*, not silently preinstalled apps. Android's official package installer requires user approval for each app, including any one-time “Install unknown apps” permission.

The seven original signed APKs are **not changed, recompiled, re-signed, or copied into Git history a second time**. The eighth (DedSec's Network) is built from the current native source in the same manual run. The build verifies signatures and package names, then stages all APKs only into the Offline flavor. A SHA-256 and byte-count manifest accompanies those exact APK bytes. On device, the installer streams one selected APK to a private cache, checks free space, SHA-256, size and expected Android package ID, then grants Android's package installer temporary read access through a read-only private provider. Installation is never silent. Large APKs need free storage beyond the size of the launcher; the offline build is approximately **312 MB**.

### Build and use

Go to **GitHub Actions → Build Bilingual Native Android Apps (manual) → Run workflow**, select `AndroidAppLauncher` or `both`, and set `include_offline_bundle=true` if you want the full offline package. One run produces `bilingual-native-android-debug` (Lite launcher and Network) and, if explicitly requested, `dedsec-launcher-offline-bundle-debug`. Full offline artifacts are kept **1 day** to conserve Actions storage; Lite artifacts are kept **2 days**.

Install the chosen APK, open **DedSec Launcher → Customize → Set as default launcher** and accept the Android Home role prompt, or select it in **Settings → Apps → Default apps → Home app**. For the Offline edition, tap any uninstalled DedSec tile and approve Android's separate installation request.

**Important limitations:** Builds are *debug signed* with a temporary runner-generated certificate; production signing with a stable protected key is still needed. A different debug key cannot upgrade an installed APK without uninstalling it. A phone with an existing default Home launcher remains recoverable through Android Settings. Full interaction testing on physical Android devices, Android 8 compatibility, automatic app updates, and widget hosting are not verified or implemented. This is not equivalent to installing eight APKs at operating-system build time (which requires an OEM/managed-device installation).

## Ελληνικά

Ο **DedSec Launcher v2** είναι πραγματικός **launcher αρχικής οθόνης (HOME)** για Android 8+, όχι απλώς εργαλείο διαχείρισης εφαρμογών. Δηλώνει `MAIN + HOME + DEFAULT` και μπορεί να επιλεγεί ως προεπιλεγμένη αρχική οθόνη από το Android. Όλος ο πηγαίος κώδικας βρίσκεται απευθείας στο `main`.

**Λειτουργίες:** Πλέγμα εφαρμογών με αναζήτηση, ρολόι/ημερομηνία, ξεχωριστά εικονίδια για κάθε DedSec εφαρμογή, καρφίτσωμα αγαπημένων με παρατεταμένο πάτημα, **μία αρχική με όλες τις εφαρμογές** ή **αρχική με αγαπημένα και συρτάρι**, ρύθμιση **μεγέθους γραμμάτων (10–20)**, **στηλών (3–7)** και **σειρών (3–8)**, μόνιμη αποθήκευση ρυθμίσεων και UI στα Ελληνικά/Αγγλικά. Ο παλιός έλεγχος δικαιωμάτων/υπογραφών και η εξαγωγή APK υπάρχουν στο «Έλεγχος εφαρμογών».

**Ταπετσαρίες:** Οι πραγματικές μαύρη και λευκή πεταλούδες του DedSec Project από το επίσημο website repo βρίσκονται στο app. Ο χρήστης μπορεί να τις ορίσει ως ταπετσαρία αρχικής μέσα από την «Προσαρμογή». Δεν απαιτείται root.

**Εκδόσεις:** Η `Lite` είναι ελαφριά χωρίς άλλους εγκαταστάτες. Η `Offline` περιλαμβάνει και τα **8 APK** των DedSec εφαρμογών με ξεχωριστά εικονίδια, ακόμη και πριν την εγκατάστασή τους. Για πραγματική εγκατάσταση, το Android ζητά έγκριση για κάθε APK. Ο launcher δεν μπορεί να τα εγκαταστήσει αθόρυβα χωρίς προνόμια συστήματος.

**Ασφάλεια και χώρος:** Τα 7 παλιά υπογεγραμμένα APK μένουν αμετάβλητα· το DedSec's Network χτίζεται από το νέο πηγαίο έργο. Όλα επαληθεύονται με υπογραφή, αναγνωριστικό πακέτου και SHA-256. Η Offline έκδοση είναι περίπου **312 MB** και η εγκατάσταση κάθε εφαρμογής απαιτεί πρόσθετο χώρο. Οι εγκαταστάτες ενσωματώνονται μόνο κατά το χειροκίνητο build, χωρίς διπλασιασμό των αρχείων μέσα στο Git.

**Ορισμός ως προεπιλεγμένη:** Άνοιξε `DedSec Launcher → Προσαρμογή → Ορισμός ως προεπιλεγμένη αρχική` και αποδέξου το παράθυρο Android. Εναλλακτικά, `Ρυθμίσεις → Εφαρμογές → Προεπιλεγμένες εφαρμογές → Εφαρμογή αρχικής οθόνης`.

**Εκκρεμότητες:** Οι δοκιμαστικές εκδόσεις έχουν προσωρινή υπογραφή debug, όχι μόνιμο κλειδί παραγωγής. Δεν υπάρχει ακόμη πλήρης δοκιμή σε φυσικό κινητό ή σε όλες τις εκδόσεις Android, ούτε υποστήριξη widgets/αυτόματων ενημερώσεων. Η εγκατάσταση οκτώ APK ως πραγματικές εφαρμογές συστήματος απαιτεί διαχειριζόμενη συσκευή ή firmware OEM.

## Maintenance / Συντήρηση

- Source: `Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/`
- Manual build: `.github/workflows/native-bilingual-android.yml`
- Offline staging: `.github/scripts/prepare-launcher-offline.sh`
- Emulator QA: `.github/workflows/native-bilingual-device-smoke.yml`, `.github/scripts/native-bilingual-feature-test.py`
- Source of original wallpapers: `dedsec1121fk/dedsec1121fk.github.io`, `DedSec-Project-Website/dedsec/Assets/Images/Logos/`
- Preserve existing APK signatures; never commit keystores, never create branches, and never enable automatic Actions triggers.

## Verified Android 16 offline emulator QA (8 November 2026)

[Run 42482957022](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482957022) finished **successfully: 2 passes, 0 failures** with the actual full Offline APK from [build 42482667536](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482667536). Android installed and launched DedSec Launcher, confirmed the HOME/DEFAULT intent categories, and the GUI test saw the grid, customization, wallpaper choices and default Home role button. The second test selected an uninstalled companion on the HOME screen, opened the standard user-approved Android package installer, and **installed the original signed Devices Finder APK**. Captured QA screenshots and data are in the run's `native-bilingual-feature-qa` artifact. Other bundled APK assets have signature, package, byte count and SHA-256 verification, but their installation was not tested one by one. No physical-device test and no release signing is claimed.

## Επιβεβαιωμένες δοκιμές Offline σε Android 16 (8 Νοεμβρίου 2026)

Το [run 42482957022](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482957022) ολοκληρώθηκε **επιτυχώς με 2 επιτυχίες, 0 αποτυχίες** χρησιμοποιώντας το πλήρες APK της [έκδοσης 42482667536](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42482667536). Το Android εγκατέστησε και εκκίνησε το DedSec Launcher, επαλήθευσε τους τύπους HOME/DEFAULT και εμφάνισε το πλέγμα, την προσαρμογή, τις ταπετσαρίες και την επιλογή προεπιλεγμένης αρχικής. Στη δεύτερη δοκιμή, η εφαρμογή άνοιξε τον επίσημο εγκαταστάτη Android και **εγκατέστησε το αρχικό υπογεγραμμένο Devices Finder APK** από το ενσωματωμένο πακέτο μετά από επιβεβαίωση. Τα υπόλοιπα APK έχουν επαληθευμένες υπογραφές και SHA-256, αλλά δεν έγιναν ξεχωριστές εγκαταστάσεις για καθένα. Δεν έχει γίνει δοκιμή σε φυσική συσκευή ούτε υπογραφή παραγωγής.


## v2.1.0 — Primary Offline build and repository updates

### English

- **Offline is the default main build**: manually run `.github/workflows/native-bilingual-android.yml` with defaults (`both`, `include_offline_bundle=true`). This produces ONE full-size artifact named **`dedsec-android-main-debug`**, containing `AndroidAppLauncher-debug.apk` (full Offline, with 8 companion APKs) and `DedSecsNetwork-debug.apk`. It is retained for 1 day. To explicitly build the small Lite variant instead, set `include_offline_bundle=false`. This avoids uploading two duplicate ~312 MB bundles.
- **Update channel**: public, anonymous, read-only JSON at `https://raw.githubusercontent.com/dedsec1121fk/dedsec1121fk.github.io/main/launcher-updates/stable.json`, hosted by the user's public website repository. The private Android-Apps repository is the **source and build system**, not an unauthenticated download endpoint. No GitHub token is embedded into the Android app.
- **Timing**: `LauncherUpdateJobs` schedules the next check for **00:00 in the phone's current timezone**, reschedules at each local midnight, and recovers after reboot/timezone changes or when the launcher opens after missing a day. JobScheduler can defer the actual check for Doze, network availability or power management. This is **best effort**, not a guarantee of execution at exactly 00:00; no exact alarm special permission is requested.
- **Downloads**: Newer full Offline APK versions are automatically queued to Android DownloadManager, **Wi-Fi only by default**. The user can toggle updates and Wi-Fi restriction in Settings or manually press **Check repository now**. No APK is downloaded unless the public manifest explicitly announces `available=true` with a higher version code, an expected HTTPS GitHub Release URL, a byte count, and SHA-256 hash.
- **Safety**: After download, a separate scheduled verification job checks byte count, SHA-256, package name, newer versionCode, and that the signing certificate matches the **currently installed** launcher. Only then does Settings show the downloaded version and localized EN/GR change log and offer an **Install downloaded update** button. Clicking it rechecks SHA-256 and opens Android's official installer, which asks the user again. **No silent installation, no installation of a wrong-signer APK, no root.** Old APK continues running unless Android approves the upgrade. User can delete the downloaded update.
- **Storage**: The app downloads roughly 312 MB per full update into its app-specific Downloads directory; leave additional free space for installation. It does not download when no stable release is published. The public update manifest currently starts with `available=false`.
- **Production publishing**: `.github/workflows/publish-dedsec-launcher-update.yml` is **manual only**. It requires repository secrets `DEDSEC_LAUNCHER_KEYSTORE_B64`, `DEDSEC_LAUNCHER_STORE_PASSWORD`, `DEDSEC_LAUNCHER_KEY_ALIAS`, `DEDSEC_LAUNCHER_KEY_PASSWORD`, plus `DEDSEC_PUBLIC_RELEASE_TOKEN` with **Contents read/write** permissions on public `dedsec1121fk/dedsec1121fk.github.io`. It builds the full Offline APK with the protected persistent keystore, verifies all bundled APKs, creates a public GitHub Release, and only then updates the public manifest with version and Greek/English release notes. **Publishing cannot run successfully until these secrets have been configured.**
- **Key warning**: Previously downloaded GitHub Actions *debug builds* have ephemeral debug certificates. They **cannot be updated in place** to the first permanently signed production release. Uninstall the beta and install the production launcher for the first time (export any desired local launcher settings beforehand; uninstalling resets app-private settings). All subsequent production updates can install normally if the same keystore is reused and the versionCode increases. Never regenerate the production keystore or store it inside the repository.

### Ελληνικά

- **Η Offline είναι πλέον η βασική έκδοση**: Στο χειροκίνητο `.github/workflows/native-bilingual-android.yml` οι προεπιλογές είναι `both` και `include_offline_bundle=true`. Το ένα artifact **`dedsec-android-main-debug`** περιέχει τον πλήρη Offline launcher με 8 APK και το DedSec's Network. Διατηρείται 1 ημέρα για εξοικονόμηση χώρου. Η Lite δημιουργείται μόνο αν επιλεγεί ρητά `include_offline_bundle=false`.
- **Αναζήτηση ενημερώσεων**: Από το δημόσιο `launcher-updates/stable.json` του GitHub website repository χωρίς να απαιτείται token στη συσκευή. Το ιδιωτικό `Android-Apps` παραμένει αποθετήριο πηγής και κατασκευής.
- **Χρόνος**: Έλεγχος προγραμματισμένος στις **00:00 της τοπικής ώρας**, με επαναφορά μετά από επανεκκίνηση, αλλαγή ώρας/ζώνης και έλεγχο όταν ανοιχτεί ο launcher μετά από χαμένη ημέρα. Το Android ενδέχεται να καθυστερήσει τον έλεγχο λόγω εξοικονόμησης ενέργειας/δικτύου. **Δεν εγγυάται ακριβώς 00:00** και δεν απαιτείται ειδική άδεια exact alarm.
- **Αυτόματη λήψη**: Όταν δημοσιευτεί έγκυρη νεότερη έκδοση, ξεκινά λήψη μέσω του Android DownloadManager, **μόνο Wi-Fi από προεπιλογή**. Οι έλεγχοι, το Wi-Fi και η χειροκίνητη αναζήτηση ρυθμίζονται στις «Προσαρμογή → Ενημερώσεις αποθετηρίου».
- **Έγκριση**: Μετά τη λήψη ελέγχονται SHA-256, μέγεθος, αναγνωριστικό, νεότερη έκδοση και η ίδια υπογραφή με τον εγκατεστημένο launcher. Στις Ρυθμίσεις εμφανίζονται **η ληφθείσα έκδοση, οι αλλαγές στα Ελληνικά/Αγγλικά και το κουμπί εγκατάστασης**. Εσύ επιλέγεις αν θα εγκατασταθεί· το Android ζητά επιπλέον επιβεβαίωση. **Δεν υπάρχει σιωπηρή εγκατάσταση.**
- **Δημοσίευση**: Το `publish-dedsec-launcher-update.yml` χτίζει και δημοσιεύει υπογεγραμμένες σταθερές εκδόσεις και ενημερώνει το δημόσιο JSON μόνο με χειροκίνητη εκτέλεση και αφού ρυθμιστούν πέντε GitHub Secrets (σταθερό keystore και εξουσιοδοτημένο token δημόσιου repository). Το αρχικό JSON έχει `available=false`, δηλαδή δεν προωθεί ανύπαρκτο update.
- **Προσοχή στις beta υπογραφές**: Τα προηγούμενα debug APK έχουν διαφορετικά προσωρινά πιστοποιητικά. Δεν μπορούν να αναβαθμιστούν στην πρώτη έκδοση παραγωγής με διαφορετική υπογραφή. Θα απαιτηθεί απεγκατάσταση beta / καθαρή εγκατάσταση της πρώτης stable· μετά οι αναβαθμίσεις θα λειτουργούν με το ίδιο σταθερό κλειδί. Κράτησε το production keystore ασφαλές και ποτέ στο Git.
