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
