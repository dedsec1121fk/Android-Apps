# DedSec's Network

## English

**Bilingual native Android source** migrated directly to `main`. Separate Android installable app, using standard Android APIs and no Termux runtime. Black / purple UI; English and Greek in `values` and `values-el` resources, and in-app language switch.

- Package: `com.dedsec.network`; Android 8.0+ (`minSdk 26`), target API 36.
- Implemented: Read local network interfaces and IPs; DNS/reverse DNS lookup; HTTPS headers and TLS certificate details; Check up to 32 user-specified TCP ports on authorized hosts; IPv4 subnet calculator; Public IP through ipify, RDAP registration and CMS hints.
- Limitations: This is a safe native subset: it does not implement Python shell scripts, SSH password guessing, SQL injection tests, vulnerability exploitation or external scanners.
- Build: GitHub **Actions → Build Bilingual Native Android Apps (manual) → Run workflow**; choose this app or both apps in one job. Every other workflow is also manually triggered only.
- **Current release state: source available; no compiled/verified APK from this change.** The workflow generates an Android-debug-signed APK for testing, retained for 3 days. Debug signing is not a replacement for a persistent production signing certificate; it may prevent updates over builds from a different keystore.
- Before publication: build successfully, install on physical phone, exercise language switch and functional checks, verify package and signatures. App is **not a complete parity port** of the Python script.

## Ελληνικά

**Android-native εφαρμογή στα Ελληνικά και Αγγλικά**, με πηγαίο κώδικα απευθείας στο `main`. Δεν απαιτείται Termux. Μαύρη/μωβ εμφάνιση, κουμπί αλλαγής γλώσσας, Android 8.0+.

- Αναγνωριστικό: `com.dedsec.network`.
- Λειτουργίες: Read local network interfaces and IPs; DNS/reverse DNS lookup; HTTPS headers and TLS certificate details; Check up to 32 user-specified TCP ports on authorized hosts; IPv4 subnet calculator; Public IP through ipify, RDAP registration and CMS hints.
- Περιορισμοί: This is a safe native subset: it does not implement Python shell scripts, SSH password guessing, SQL injection tests, vulnerability exploitation or external scanners.
- Build: Στο GitHub **Actions → Build Bilingual Native Android Apps (manual) → Run workflow** επιλέγεις αυτή την εφαρμογή ή και τις δύο. Καμία εκτέλεση σε push.
- **Κατάσταση: έτοιμος πηγαίος κώδικας, αλλά δεν έχει γίνει build/έλεγχος APK από αυτή την αλλαγή.** Τα debug APK είναι για δοκιμές και δεν έχουν μόνιμο κλειδί υπογραφής παραγωγής.
- Πριν τη δημοσίευση χρειάζονται επιτυχές build, εγκατάσταση σε συσκευή και πρακτικές δοκιμές. Δεν έχουν μεταφερθεί όλες οι λειτουργίες του αρχικού Python script.
