# Android App Launcher

## English

**Bilingual native Android source** migrated directly to `main`. Separate Android installable app, using standard Android APIs and no Termux runtime. Black / purple UI; English and Greek in `values` and `values-el` resources, and in-app language switch.

- Package: `com.dedsec.applauncher`; Android 8.0+ (`minSdk 26`), target API 36.
- Implemented: Launch installed launcher-visible apps; Open Android settings and uninstall confirmation; Export a base APK using Storage Access Framework; Inspect declared Android permissions.
- Limitations: Android package visibility excludes hidden/system apps. Split APK exports may not be reinstallable as a standalone base APK.
- Build: GitHub **Actions → Build Bilingual Native Android Apps (manual) → Run workflow**; choose this app or both apps in one job. Every other workflow is also manually triggered only.
- **Current build status: DEBUG APK successfully compiled and APK v2 signature-verified in GitHub Actions run [42358309883](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42358309883).** The workflow generates an Android-debug-signed APK for testing, retained for 3 days. Debug signing is not a replacement for a persistent production signing certificate; it may prevent updates over builds from a different keystore.
- Before publication: build successfully, install on physical phone, exercise language switch and functional checks, verify package and signatures. App is **not a complete parity port** of the Python script.

## Ελληνικά

**Android-native εφαρμογή στα Ελληνικά και Αγγλικά**, με πηγαίο κώδικα απευθείας στο `main`. Δεν απαιτείται Termux. Μαύρη/μωβ εμφάνιση, κουμπί αλλαγής γλώσσας, Android 8.0+.

- Αναγνωριστικό: `com.dedsec.applauncher`.
- Λειτουργίες: Launch installed launcher-visible apps; Open Android settings and uninstall confirmation; Export a base APK using Storage Access Framework; Inspect declared Android permissions.
- Περιορισμοί: Android package visibility excludes hidden/system apps. Split APK exports may not be reinstallable as a standalone base APK.
- Build: Στο GitHub **Actions → Build Bilingual Native Android Apps (manual) → Run workflow** επιλέγεις αυτή την εφαρμογή ή και τις δύο. Καμία εκτέλεση σε push.
- **Κατάσταση: επιτυχές build DEBUG APK και επιβεβαίωση υπογραφής APK v2 στο GitHub Actions run [42358309883](https://github.com/dedsec1121fk/Android-Apps/actions/runs/42358309883).** Τα debug APK είναι για δοκιμές και δεν έχουν μόνιμο κλειδί υπογραφής παραγωγής.
- Πριν τη δημοσίευση χρειάζονται επιτυχές build, εγκατάσταση σε συσκευή και πρακτικές δοκιμές. Δεν έχουν μεταφερθεί όλες οι λειτουργίες του αρχικού Python script.

**Artifact:** `bilingual-native-android-debug` (both APKs and SHA256SUMS.txt), valid until 2026-11-10 09:07:58 UTC. No physical-device test has been performed. Production-release signing remains unconfigured.

**Λήψη:** Artifact `bilingual-native-android-debug` με δύο APK και SHA256SUMS.txt, διαθέσιμο έως 10/11/2026 11:07:58 ώρα Ελλάδας. Δεν έχει γίνει δοκιμή σε φυσική συσκευή ούτε υπογραφή παραγωγής.
