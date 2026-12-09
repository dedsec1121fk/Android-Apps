# Android Savior 0.1 (source preview)

## English
One archive format for Termux, the standalone Android app and the embedded launcher app.
- Portable ZIP: explicitly selected files, visible user APKs (base/splits), SHA-256 manifest, verify before restore into a new folder. ZIP is **not encrypted**. Do not select password CSVs, keys, recovery codes or other secrets.
- Root-assisted: Termux root-assisted APK reads and Magisk module-name inventory; native app root-assisted module-name inventory. Not a complete private-app-data or system-image backup. Use the app's own export or a trusted root backup solution for compatible private app data. Do not restore system partitions or accounts databases across ROMs.
- Account migration: official Google Password Manager, password/passkey transfer, Takeout and account security links. No account DB, token, cookie, hardware key or passkey extraction.
- Vault: explicitly select a file exported by the user; AES-256-GCM, PBKDF2-HMAC-SHA256 (600,000 iterations), random 16-byte salt and 12-byte nonce, authenticated ASV1 header. Max 8 MiB. Use a separate long printable ASCII passphrase. Decryption creates plaintext: import it promptly and remove the plaintext copy. No password recovery. Official transfers remain preferred for passkeys. This is not a password manager.
- Restore APKs manually; split APK sets must be installed together with a compatible package installer. Existing apps are not silently replaced.
- Android app stages ZIPs in its cache before verification; sufficient free internal storage is required. Termux may need storage permission. Archive verification detects corruption, not provenance or malware.
- Source preview only. Physical-device and CI build verification are still required.

### Termux
```sh
pkg install python
termux-setup-storage
python "Android Savior.py" --help
python "Android Savior.py" backup "$HOME/storage/downloads/savior.zip" "$HOME/storage/shared/DCIM" "$HOME/storage/shared/Documents" --apks
python "Android Savior.py" verify "$HOME/storage/downloads/savior.zip"
python "Android Savior.py" restore "$HOME/storage/downloads/savior.zip" "$HOME/storage/shared/Savior-Restored"
python "Android Savior.py" accounts
```
For the optional vault, install a Termux-compatible Python cryptography package first. Commands:
```sh
python "Android Savior.py" vault-encrypt /path/to/your-export.csv /path/to/export.asv
python "Android Savior.py" vault-decrypt /path/to/export.asv /path/to/restored-export.csv
```
Supply a new destination, never overwrite the existing export. Use the normal ZIP command only for nonsecret files.

### Build
From AndroidAppLauncher Gradle project, use `gradle :savior:assembleDebug` (or its existing Gradle wrapper if available), and existing integrated launcher preparation/build process for `:app`. The built-in activity is the same native source. APK signing/release and testing remain required.

## Ελληνικά
- Φορητά αντίγραφα επιλεγμένων αρχείων και ορατών APK, έλεγχος SHA-256 και εξαγωγή σε νέο φάκελο.
- Το απλό ZIP δεν είναι κρυπτογραφημένο. Μην προσθέτεις κωδικούς, ιδιωτικά κλειδιά ή διακριτικά.
- Η λειτουργία root δεν είναι πλήρες αντίγραφο ιδιωτικών δεδομένων εφαρμογών ή διαμερισμάτων. Αποφεύγεται η μεταφορά προστατευμένων στοιχείων σύνδεσης.
- Επίσημη μεταφορά Google Password Manager, Takeout και ανάκτηση λογαριασμού.
- Κρυπτογράφηση αρχείου εξαγωγής που επιλέγει ο χρήστης με AES-256-GCM, έως 8 MiB. Η συνθηματική φράση δεν ανακτάται. Η αποκρυπτογράφηση δημιουργεί απλό αρχείο.
- Έκδοση πηγαίου κώδικα υπό δοκιμή, όχι επιβεβαιωμένο APK.
