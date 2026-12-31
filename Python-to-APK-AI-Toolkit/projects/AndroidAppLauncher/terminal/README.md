# DedSec Terminal 0.15

The launcher and standalone APK each have a private workspace. [Downloads and exports](DOWNLOADS.md)

## Launcher 3.3.153 and standalone preview

Swipe from the left or tap ☰. Pick **+ New session** for another Bash shell or **+ Termux session** to connect to an existing Termux installation. Long-press Ctrl to interrupt a command. Hold the keyboard key to review pasted text.

- Interactive Bash appends commands to `~/.bash_history`. Start a command with a space to exclude it. Create `~/.nohistory` and start a new shell to disable history on disk. Existing history is preserved.
- Set `background`, `foreground`, `cursor` or `color0` through `color15` in `~/.termux/colors.properties` using hex colors. In `~/.termux/termux.properties` set `terminal-cursor-style` to `block`, `bar` or `underline` and `terminal-transcript-rows` to 100–50000. Apply changes with `termux-reload-settings`.
- `termux-setup-storage` adds links under `~/storage` for directories Android lets the app read. It leaves existing files intact. Android may still limit individual files. Use `dedsec-download FILE` for public exports.
- Use `dpkg-query -W`, `dpkg -s bash`, `dpkg --print-architecture` and `dpkg --compare-versions` in scripts. These are read-only queries. For APK tools `dpkg -L` lists command links.

Open **Packages** to see the offline catalog. The APK contains 53 command packages including Bash, Python with pip, Git, tmux, jq, SQLite, nano, curl, wget, BusyBox, bc, xxd, pv, ncdu, fd and fzf. The command log, **VT** and **Float** share the same workspace and commands. No separate app, root access or RUN_COMMAND grant is needed. Use **VT** for interactive applications such as nano. Use `bash script.sh` or `python script.py` for local scripts.

### Install from Termux Main

In **Packages → Termux Main** choose an operation. Finish the command in the input field, review it and tap **Send**. Or type these commands directly.

```sh
pkg update
pkg search hello
pkg install hello
hello
pkg list-installed
pkg remove hello
```

### Check or repair a package

- Preview the dependency plan with `pkg install --dry-run hello`. This may refresh the signed index. It does not install files. The resolver also understands virtual packages and versioned alternatives.
- Run `pkg list-upgradable` or `apt list --upgradable` to see newer versions. Use `apt-cache show hello` for details.
- Use `pkg check` to verify dependencies, command links and the installed file inventory. For packages installed before 0.13 it can only check the recorded dependencies and links. Use `pkg reinstall hello` to download a verified replacement. The previous installation remains active if the replacement fails verification.
- The shell finds pip commands in `$PYTHONUSERBASE/bin`. Its interpreter has a stable path under `$PREFIX/bin` across APK updates. A Python minor version change can still require reinstalling Python modules.

The client verifies the signed Release, architecture index and SHA-256 of each download. It stages dependencies in private storage before switching the active tree. The shell searches `$DEDSEC_REPOSITORY/current/bin` after the built-in tools. Packages persist across sessions. Use `pkg files NAME`, `pkg show NAME`, `pkg upgrade` and `pkg clean` to inspect installed files, see metadata, refresh downloaded packages or remove abandoned package data. The 53 bundled groups update with the APK. Removing an optional bundled group disables its command links. The Python interpreter also runs the package manager and stays available. **Python** still opens a separate script console.

The `apt` and `apt-get` commands accept the same operations as `pkg`. The client supports the signed Main repository only. It does not execute package maintainer scripts. Programs that rely on those scripts, absolute paths into the official app, different dependency versions, root, X11 or specific Android features may not run. The list returned by `pkg search` shows catalog entries, not a device compatibility guarantee. Install trusted software only. Packages run with Terminal's permissions and can access its files.

The preview build checks the [Termux package repository](https://packages.termux.dev/apt/termux-main/) signature against the [automatic builds public key](https://github.com/termux/termux-keyring) and verifies package hashes. It packages unmodified Android binaries without running maintainer scripts. See `$PREFIX/share/dedsec/sources.json` for the versions, checksums and upstream projects, `$PREFIX/share/LICENSES` for license texts, and [termux-packages](https://github.com/termux/termux-packages/tree/master/packages) for source references, patches and recipes. Each APK manages its own packages. In Launcher, shell commands use Launcher's files and permissions. Only run code you trust.

Use `termux-dialog -l` for input options or try `termux-dialog sheet -t Pick -v Alpha,Beta`. The built-in dialogs support text, confirmation, checkboxes, counters, dates, radio buttons, sheets, spinners and time. `termux-storage-get input.txt` opens Android’s picker to import a file up to 128 MiB into a new file inside the workspace. It won’t overwrite an existing file. Select within 32 seconds. `termux-open` accepts HTTP and HTTPS links with confirmation.

Use `termux-open notes.txt` to open a local file or `termux-share --file notes.txt` to share it. The path starts in the current shell directory and must stay inside the workspace. Review the name and size before choosing the app. Each grant opens a read-only copy of up to 32 MiB for 15 minutes. A recipient can keep its own copy. Piped text still works with `termux-share`.

## Optional connection to an existing Termux installation

1. Install Termux and any official plugins from the same source. Open Termux, run `pkg install tmux` and verify `tmux -V`.
2. In **Termux → Connection settings**, read the permission notice. Only if you trust this Terminal build, enable `allow-external-apps=true` in `~/.termux/termux.properties`, run `termux-reload-settings` and grant Run commands to DedSec.
3. In either edition choose **Termux → Live Termux session → Start session**. Select Termux 1–4 before starting. The **Termux · PTY** tab uses the corresponding `tmux -L dedsec` session (`terminal`, `terminal2`, `terminal3` or `terminal4`). It uses the real Termux home, commands and packages. Try `pwd` and `pkg list-installed`. **Line** sends a reviewed line to the tab.
4. Close the tab to detach. Open it again to resume if Termux is still running. **Attach in Termux** lets you review the native attach command. Use it for fast full-screen applications, mouse input or long scrollback. Type `exit` in the shell to end the session. Revoke Run commands and disable external apps after use if you no longer need this connection.

This mode uses the documented RUN_COMMAND service and a private Android callback for each request. There are four tab slots shared by Termux and local shells. DedSec batches key presses, forwards terminal dimensions and refreshes the visible screen plus up to 60 previous lines. Refresh slows when idle and pauses when the tab is hidden. Input and screen updates may lag. No network port or new Android permission is needed. Android can stop either process.

For the official Android API, install Termux:API from the same source as Termux. Review `pkg install termux-api` in **Packages** and select **Interactive**. Then run `termux-battery-status` from the live tab. Android permissions still apply. The local shell has its own smaller set of API commands.

## Local shell

- **VT** opens an interactive Android shell with scrollback, cursor keys and automatic sizing. Use **+** for up to four live sessions. Choose **Classic console** to return to the command log without closing the sessions. **Sessions** switches or ends one. Running programs stop when their activity or its process ends. A recent Android System WebView is needed for VT. The command log also works without it.
- **Float** in both editions lets you move the current session above other apps. Grant overlay access, return and select **Float → Interactive** again. Drag the title to move it, the corner to resize it, or tap ↗ to return. Picture-in-picture is view only.
- **Theme**, **Image** and the font buttons customize the command log. VT uses the selected colors, image and text size. **Python** runs the bundled interpreter and supports local pure-Python wheels.
- **Shortcuts** creates and lists the private directory ~/.shortcuts. For a first example run `mkdir -p ~/.shortcuts` and `echo date > ~/.shortcuts/date.sh`. The widget opens the script list or Python. The launcher widget links to QR and conversion through Home. Inspect each script and tap **Prepare command**, then **Send**. Only run trusted code that can use this app's data and permissions.

Use **Sessions → Rename** to label a running shell. **Find** selects exact matches in scrollback, including wrapped lines. Ctrl+Shift+T opens a session, Ctrl+Shift+Page Up or Page Down switches, Ctrl+Shift+F finds text and Ctrl+Shift+W asks to close. **Restart** opens a fresh shell after exit. Back from the command log offers **Minimize** or **End all**. The Float minus button hides the window. Reopen Terminal to return. Dragging or resizing saves the geometry for that orientation. Android can still stop a background app.

## DedSec API

Run `dedsec-api` to list local commands. Examples include `dedsec-api battery-status`, `termux-volume`, `termux-vibrate -d 200`, `termux-toast hello`, `termux-dialog Name`, `termux-clipboard-get`, `termux-clipboard-set hello`, `termux-tts-speak hello`, `termux-notification hello`, `termux-notification-remove` and `dedsec-download report.txt`. The export path starts at $HOME. Clipboard access, text-to-speech, notifications and file publication require confirmation in the foreground. Enable notifications in **API**. In a shell script the explicit client also works, for example `"$DEDSEC_API" termux-volume`.

Use `termux-sensor -l` to list sensors and `termux-tts-engines` to list speech engines. `termux-open-url https://ded-sec.space` asks before opening a web link. `printf hello | termux-share` asks before opening Android’s share sheet. Clipboard set, toast, notification, share and speech also read piped text with no arguments (up to 8192 UTF-8 bytes, 4000 characters for speech). Keep Terminal in the foreground for confirmation.

### Device and document commands

- `termux-saf-managedir` opens Android's folder picker. `termux-saf-dirs` lists granted folders. Pass their URIs to `termux-saf-ls`, `termux-saf-stat`, `termux-saf-create` or `termux-saf-mkdir`. Use `termux-saf-read URI > copy.bin` or `termux-saf-write URI < copy.bin` for files up to 128 MiB. Overwriting, deleting with `termux-saf-rm` and revoking a grant with `dedsec-saf-revoke` require confirmation. Choose a dedicated folder you are comfortable sharing with local programs.
- `termux-audio-info`, `termux-media-player info`, `termux-camera-info`, `termux-wifi-connectioninfo` and `termux-sensor -s accelerometer -n 3` query available device features. Sensor samples stop when Terminal loses focus. `termux-brightness auto` restores the app window's normal brightness. `termux-torch on` uses camera permission and the torch switches off when Terminal stops.
- `termux-camera-photo picture.jpg`, `termux-microphone-record -f sound.m4a`, `termux-speech-to-text` and `termux-contact-list` open user interfaces on the device. Contacts return only the chosen number. Calls, SMS and Wi-Fi changes require completion in Android. `termux-notification-list` is limited to this app. `termux-fingerprint` requests system biometric confirmation on Android 9 or newer. It cannot provide raw biometric data.
- `termux-download -t name.txt https://example.org/name.txt` submits a confirmed HTTPS request to Android Download Manager. Use `dedsec-download FILE` for a file already in the workspace.
- Run `dedsec-api` for the supported command names. Hardware, installed handlers and permission grants vary. Official Termux:API options and output formats are partially supported. This build has no background call-log or message reader.

### Interactive requests, keys and jobs

- `termux-location -p gps -r once` asks for one reading. Use `-r last` for cached data. `termux-wifi-scaninfo` shows Wi-Fi names and signal levels already supplied by Android. `termux-telephony-cellinfo` reports signal readings without cell IDs. Confirm each request in Terminal. Location permission is also required. `termux-nfc -r short` or `-r full` reads one NDEF tag. Continuous tracking and tag writing are unavailable.
- Use `termux-keystore generate example -a EC`, then `printf hello | termux-keystore sign example SHA256withECDSA > hello.sig`. Verify with `printf hello | termux-keystore verify example SHA256withECDSA hello.sig`. Use a workspace signature file and input up to 4 MiB. Check the input fingerprint before approving. `termux-keystore list -d` shows public key details and `termux-keystore delete example` deletes a key after confirmation. The app manages only its own CLI aliases.
- Enable notifications under **API → Notifications**. Save a Bash script in your workspace, for example `echo 'date >> dates.txt' > dates.sh`. Review it with `termux-job-scheduler -s dates.sh --job-id 8 --period-ms 900000 --network none`. Omit the period for a single run. Use `termux-job-scheduler --pending` to list jobs and `termux-job-scheduler --cancel --job-id 8` to cancel. Android chooses the run time. The minimum repeat interval is 15 minutes. Jobs stop at reboot. A changed script must be scheduled again. Only the script itself is checked, so use trusted dependencies. Jobs run in the home directory with Terminal's permissions, without the interactive API socket. Redirect output to a file. The limits are 20 jobs, 4 KiB per script and 60 seconds for the Bash process.
- Downloaded Python modules use the matching `site-packages` directory. Try `pkg install python-msgpack` and `python -c 'import msgpack as m; print(m.unpackb(m.packb(813)))'`.
- This preview implements a subset of the options for 54 of 57 commands in Termux:API 0.60.1. It omits `termux-call-log`, `termux-sms-list` and `termux-sms-inbox`.

## Official Termux compatibility

The optional **Termux** menu appears when the separate app is installed. It can reach an existing Termux environment or packages outside the built-in catalog. Official plugins require a matching source. The two apps have separate files and package databases.

**Connection settings** explains the optional [RUN_COMMAND integration](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent). Only enable it for apps you trust. **Interactive** runs the reviewed command in Termux. **Capture** returns up to 32,768 characters of output for one command without stdin. A timeout does not cancel the external command. Check Termux before trying again. Revoke Run commands and disable external apps after use if you do not need the bridge.

The offline renderer includes [xterm.js](https://github.com/xtermjs/xterm.js) 5.5.0 and addon-fit 0.10.0, with their MIT notices in assets/terminal. The renderer cannot load external pages. The Android channel is limited to this session's terminal data and display controls.

# DedSec Terminal 0.15 στα ελληνικά

## Launcher 3.3.153 και αυτόνομη δοκιμαστική έκδοση

Σύρε από την αριστερή άκρη ή πάτησε ☰. Άνοιξε **+ Νέα συνεδρία** για Bash ή **+ Συνεδρία Termux** για σύνδεση με εγκατεστημένο Termux. Κράτησε πατημένο το Ctrl για διακοπή εντολής ή το πλήκτρο πληκτρολογίου για επικόλληση με προεπισκόπηση.

- Το Bash γράφει τις εντολές στο `~/.bash_history`. Βάλε κενό πριν από μια εντολή για να παραλειφθεί. Για απενεργοποίηση της αποθήκευσης δημιούργησε το `~/.nohistory` και άνοιξε νέα συνεδρία. Το παλιό ιστορικό διατηρείται.
- Όρισε `background`, `foreground`, `cursor` και `color0` έως `color15` με δεκαεξαδικά χρώματα στο `~/.termux/colors.properties`. Στο `~/.termux/termux.properties` όρισε `terminal-cursor-style` σε `block`, `bar` ή `underline` και `terminal-transcript-rows` από 100 έως 50000. Εφάρμοσε τις αλλαγές με `termux-reload-settings`.
- Το `termux-setup-storage` δημιουργεί συνδέσμους στο `~/storage` για τους προσβάσιμους φακέλους χωρίς αντικατάσταση αρχείων. Το Android μπορεί να περιορίζει την πρόσβαση. Για δημόσια εξαγωγή δώσε `dedsec-download ΑΡΧΕΙΟ`.
- Τα `dpkg-query -W`, `dpkg -s bash`, `dpkg --print-architecture` και `dpkg --compare-versions` υποστηρίζουν μόνο ανάγνωση. Για τα ενσωματωμένα πακέτα η `dpkg -L` δείχνει συνδέσμους εντολών.

Τα **Πακέτα** δείχνουν τον τοπικό κατάλογο. Το APK περιέχει 53 πακέτα, μεταξύ άλλων Bash, Python με pip, Git, tmux, jq, SQLite, nano, curl, wget, BusyBox, bc, xxd, pv, ncdu, fd και fzf. Η γραμμή εντολών, το **VT** και το **Παράθυρο** χρησιμοποιούν τα ίδια αρχεία και εργαλεία. Δεν απαιτείται άλλη εφαρμογή, root ή άδεια RUN_COMMAND. Για διαδραστικά εργαλεία όπως το nano άνοιξε το **VT**. Για τοπικά αρχεία δοκίμασε `bash script.sh` ή `python script.py`.

### Εγκατάσταση από το Termux Main

Στο **Πακέτα → Termux Main** διάλεξε λειτουργία, συμπλήρωσε την εντολή και πάτησε **Αποστολή**. Δοκίμασε με τη σειρά `pkg update`, `pkg search hello`, `pkg install hello`, `hello` και `pkg remove hello`.

### Έλεγχος και επανεγκατάσταση πακέτων

- Με `pkg install --dry-run hello` βλέπεις τις εξαρτήσεις πριν από την εγκατάσταση. Μπορεί να ανανεωθεί ο υπογεγραμμένος κατάλογος. Υποστηρίζονται εικονικά πακέτα και εναλλακτικές εξαρτήσεις με συγκεκριμένη έκδοση.
- Με `pkg list-upgradable` ή `apt list --upgradable` βλέπεις διαθέσιμες αναβαθμίσεις. Με `apt-cache show hello` βλέπεις λεπτομέρειες.
- Με `pkg check` ελέγχεις τις εξαρτήσεις, τους συνδέσμους και τα αρχεία. Για πακέτα εγκατεστημένα πριν από την έκδοση 0.13 ελέγχονται μόνο οι καταγεγραμμένες εξαρτήσεις και οι σύνδεσμοι. Η εντολή `pkg reinstall hello` κατεβάζει νέο αντίγραφο. Αν αποτύχει η επαλήθευση, η προηγούμενη εγκατάσταση παραμένει ενεργή.
- Το κέλυφος αναζητά τις εντολές του pip στο `$PYTHONUSERBASE/bin`. Η διαδρομή του διερμηνέα στο `$PREFIX/bin` παραμένει σταθερή μετά την ενημέρωση του APK. Αν αλλάξει η έκδοση Python, ίσως χρειαστεί επανεγκατάσταση βιβλιοθηκών.

Ελέγχονται η υπογραφή του αποθετηρίου, ο κατάλογος για τον επεξεργαστή και το SHA-256 κάθε αρχείου. Οι εξαρτήσεις ετοιμάζονται πριν ενεργοποιηθούν τα νέα πακέτα. Ο κατάλογος `$DEDSEC_REPOSITORY/current/bin` ακολουθεί τα ενσωματωμένα εργαλεία στη διαδρομή αναζήτησης. Τα πακέτα παραμένουν μετά το κλείσιμο του Terminal. Χρησιμοποίησε `pkg list-installed`, `pkg files ΟΝΟΜΑ`, `pkg upgrade` και `pkg clean`. Τα 53 ενσωματωμένα πακέτα ενημερώνονται με νέο APK. Η αφαίρεση προαιρετικού ενσωματωμένου πακέτου απενεργοποιεί τις εντολές του. Η Python χρησιμοποιείται και από τον διαχειριστή πακέτων. Το κουμπί **Python** ανοίγει ξεχωριστή κονσόλα.

Τα `apt` και `apt-get` δέχονται τις ίδιες εντολές με το `pkg`. Υποστηρίζεται το υπογεγραμμένο αποθετήριο Main. Δεν εκτελούνται τα σενάρια εγκατάστασης των δημιουργών των πακέτων. Προγράμματα που απαιτούν τέτοια σενάρια, συγκεκριμένες διαδρομές του Termux, άλλες εκδόσεις εξαρτήσεων, root ή X11 ίσως δεν λειτουργήσουν. Εγκατάστησε μόνο έμπιστα προγράμματα. Έχουν πρόσβαση στα αρχεία και στα δικαιώματα του Terminal.

Η κατασκευή επαληθεύει την υπογραφή του αποθετηρίου και το SHA-256 κάθε πακέτου. Δες τις εκδόσεις και τις πηγές στο `$PREFIX/share/dedsec/sources.json` και τις άδειες στο `$PREFIX/share/LICENSES`. Κάθε εφαρμογή διατηρεί τα δικά της πακέτα. Στον Launcher οι εντολές χρησιμοποιούν τα αρχεία και τις άδειες του Launcher. Εκτέλεσε μόνο κώδικα που εμπιστεύεσαι.

Με `termux-dialog -l` βλέπεις τις εννέα επιλογές εισαγωγής. Δοκίμασε `termux-dialog sheet -t Pick -v Alpha,Beta`. Με `termux-storage-get input.txt` επιλέγεις μέσα σε 32 δευτερόλεπτα αρχείο έως 128 MiB από το Android. Δημιουργείται νέο αρχείο στον χώρο εργασίας χωρίς αντικατάσταση υπάρχοντος αρχείου. Η εντολή `termux-open` υποστηρίζει συνδέσμους HTTP και HTTPS με επιβεβαίωση.

Άνοιξε ένα αρχείο με `termux-open notes.txt` ή κοινοποίησέ το με `termux-share --file notes.txt`. Η διαδρομή ξεκινά στον τρέχοντα φάκελο και πρέπει να παραμένει μέσα στον χώρο εργασίας. Έλεγξε το όνομα και το μέγεθος πριν επιλέξεις εφαρμογή. Η πρόσβαση αφορά αντίγραφο έως 32 MiB, μόνο για ανάγνωση, για 15 λεπτά. Ο παραλήπτης μπορεί να κρατήσει δικό του αντίγραφο.

### Εντολές συσκευής και αρχείων

- Με `termux-saf-managedir` επιλέγεις έναν φάκελο στο Android. Δες τους φακέλους με `termux-saf-dirs` και τα αρχεία με `termux-saf-ls URI`. Η ανάγνωση και η εγγραφή με `termux-saf-read` και `termux-saf-write` υποστηρίζουν έως 128 MiB. Η αντικατάσταση και η διαγραφή χρειάζονται επιβεβαίωση. Με `dedsec-saf-revoke URI` ανακαλείς την πρόσβαση.
- Δοκίμασε `termux-audio-info`, `termux-media-player info`, `termux-camera-info` και `termux-sensor -s accelerometer -n 3`. Η φωτεινότητα αφορά το παράθυρο του Terminal. Ο φακός απαιτεί άδεια κάμερας και σβήνει όταν η εφαρμογή σταματά.
- Η κάμερα, η εγγραφή ήχου, η αναγνώριση ομιλίας και η επιλογή μίας επαφής ανοίγουν το αντίστοιχο παράθυρο του Android. Ο χρήστης ολοκληρώνει τις κλήσεις, τα SMS και τις αλλαγές Wi-Fi. Οι ειδοποιήσεις περιορίζονται στην εφαρμογή. Η βιομετρική επιβεβαίωση απαιτεί Android 9 ή νεότερο.
- Το `termux-download` υποβάλλει λήψη HTTPS μετά από επιβεβαίωση. Για υπάρχον αρχείο δώσε `dedsec-download ΑΡΧΕΙΟ`. Το `dedsec-api` δείχνει τις εντολές. Η υποστήριξη του Termux:API είναι μερική και εξαρτάται από τη συσκευή και τις άδειες.

### Μετρήσεις, κλειδιά και εργασίες

- Με `termux-location -p gps -r once` ζητάς μία μέτρηση ή με `-r last` την τελευταία αποθηκευμένη θέση. Τα `termux-wifi-scaninfo` και `termux-telephony-cellinfo` δείχνουν αποθηκευμένα ονόματα Wi-Fi και μετρήσεις σήματος. Απαιτούν άδεια τοποθεσίας και επιβεβαίωση κάθε εντολής. Με `termux-nfc -r short` ή `-r full` διαβάζεις μία ετικέτα NDEF. Δεν υποστηρίζονται συνεχής παρακολούθηση και εγγραφή σε ετικέτες.
- Δημιούργησε κλειδί με `termux-keystore generate example -a EC`. Δοκίμασε `printf hello | termux-keystore sign example SHA256withECDSA > hello.sig` και έλεγξε με `printf hello | termux-keystore verify example SHA256withECDSA hello.sig`. Επίλεξε αρχείο υπογραφής στον χώρο εργασίας και δεδομένα έως 4 MiB. Έλεγξε το αποτύπωμα πριν εγκρίνεις την υπογραφή. Το `termux-keystore list -d` δείχνει δημόσια στοιχεία. Το `termux-keystore delete example` ζητά επιβεβαίωση διαγραφής.
- Ενεργοποίησε τις **Ειδοποιήσεις** από το **API**. Δοκίμασε `echo 'date >> dates.txt' > dates.sh` και `termux-job-scheduler -s dates.sh --job-id 8 --period-ms 900000 --network none`. Χωρίς περίοδο η εκτέλεση γίνεται μία φορά. Το `termux-job-scheduler --pending` δείχνει τις εργασίες και το `termux-job-scheduler --cancel --job-id 8` ακυρώνει την εργασία 8. Το Android επιλέγει την ώρα. Η ελάχιστη περίοδος είναι 15 λεπτά. Οι εργασίες λήγουν στην επανεκκίνηση. Αν αλλάξεις το σενάριο πρέπει να το προγραμματίσεις ξανά. Χρησιμοποίησε μόνο έμπιστες εξαρτήσεις. Οι εργασίες ξεκινούν στον αρχικό φάκελο με τις άδειες της εφαρμογής και χωρίς το διαδραστικό API. Αποθήκευσε τα αποτελέσματα σε αρχείο. Ισχύουν όρια 20 εργασιών, 4 KiB ανά σενάριο και 60 δευτερολέπτων για το Bash.
- Η Python αναζητά τα πακέτα του Termux Main στο αντίστοιχο `site-packages`. Δοκίμασε `pkg install python-msgpack` και `python -c 'import msgpack'`.
- Η έκδοση υποστηρίζει μέρος των επιλογών για 54 από τις 57 εντολές του Termux:API 0.60.1. Απουσιάζουν οι `termux-call-log`, `termux-sms-list` και `termux-sms-inbox`.

## Προαιρετική σύνδεση με υπάρχουσα εγκατάσταση Termux

1. Εγκατάστησε το Termux και τα πρόσθετά του από την ίδια πηγή. Στο Termux εκτέλεσε `pkg install tmux` και `tmux -V`.
2. Διάβασε τις **Ρυθμίσεις σύνδεσης**. Μόνο αν εμπιστεύεσαι την εφαρμογή, βάλε `allow-external-apps=true` στο `~/.termux/termux.properties`, εκτέλεσε `termux-reload-settings` και δώσε στο DedSec άδεια εκτέλεσης εντολών.
3. Και στις δύο εκδόσεις επίλεξε **Termux → Ζωντανή συνεδρία Termux → Έναρξη συνεδρίας**. Πριν ξεκινήσεις επίλεξε μία από τις τέσσερις συνεδρίες. Στην καρτέλα **Termux · PTY** χρησιμοποιείς τα πραγματικά πακέτα και αρχεία του Termux. Δοκίμασε `pwd` και `pkg list-installed`. Με τη **Γραμμή** στέλνεις εντολή στην επιλεγμένη καρτέλα.
4. Με το κλείσιμο της καρτέλας αποσυνδέεσαι από τη συνεδρία που επέλεξες (`terminal`, `terminal2`, `terminal3` ή `terminal4`) του `tmux -L dedsec`. Άνοιξε ξανά την καρτέλα για να συνεχίσεις αν το Termux εκτελείται ακόμα. Για εφαρμογές πλήρους οθόνης, ποντίκι ή μεγάλο ιστορικό επίλεξε **Συνέχεια στο Termux**. Γράψε `exit` για τερματισμό. Αν δεν χρειάζεσαι πλέον τη σύνδεση, ανάκλησε την άδεια και απενεργοποίησε τις εξωτερικές εφαρμογές.

Για το επίσημο API εγκατάστησε το Termux:API από την ίδια πηγή με το Termux. Από τα **Πακέτα** επίλεξε `pkg install termux-api` και **Διαδραστικά**. Δοκίμασε `termux-battery-status` στη ζωντανή καρτέλα. Ισχύουν οι άδειες του Android.

Η σύνδεση χρησιμοποιεί το RUN_COMMAND του Termux. Το DedSec εμφανίζει την τρέχουσα οθόνη και έως 60 προηγούμενες γραμμές. Η ανανέωση επιβραδύνεται σε αδράνεια και σταματά όταν η καρτέλα δεν είναι ορατή. Μπορεί να υπάρχει καθυστέρηση. Το Android μπορεί να σταματήσει οποιαδήποτε εφαρμογή.

- Το **VT** ανοίγει διαδραστικό κέλυφος Android με χρώματα και αυτόματη προσαρμογή. Χρειάζεται πρόσφατο Android System WebView. Με το **+** ανοίγεις έως τέσσερις συνεδρίες. Η **Κλασική κονσόλα** εμφανίζει τη γραμμή εντολών. Από τις **Συνεδρίες** αλλάζεις ή κλείνεις συνεδρία. Αν τερματιστεί η εφαρμογή, σταματούν τα προγράμματα.
- Και στις δύο εκδόσεις επίλεξε **Παράθυρο → Διαδραστικά**. Δώσε άδεια επικάλυψης και επανάλαβε. Σύρε τον τίτλο για μετακίνηση και τη γωνία για μέγεθος. Με ↗ επιστρέφεις στην εφαρμογή. Το PiP είναι μόνο για προβολή.
- Από τις **Συνεδρίες** μπορείς να μετονομάσεις το κέλυφος ή να βρεις ακριβές κείμενο στο ιστορικό εξόδου. Ctrl+Shift+T για νέα συνεδρία, Ctrl+Shift+Page Up ή Page Down για εναλλαγή, Ctrl+Shift+F για αναζήτηση και Ctrl+Shift+W για κλείσιμο με επιβεβαίωση. Η **Επανεκκίνηση** ανοίγει νέο κέλυφος μετά την έξοδο. Με το μείον κρύβεις το παράθυρο. Άνοιξε ξανά το Terminal για επιστροφή. Το παράθυρο θυμάται τη θέση και το μέγεθος. Το Android μπορεί να κλείσει εφαρμογές στο παρασκήνιο.
- Δες τους αισθητήρες με `termux-sensor -l` και τις μηχανές ομιλίας με `termux-tts-engines`. Οι εντολές `termux-open-url https://ded-sec.space` και `printf hello | termux-share` ζητούν επιβεβαίωση. Για πρόχειρο, ειδοποίηση, εκφώνηση, σύντομο μήνυμα και κοινοποίηση μπορείς να δώσεις κείμενο μέσω διοχέτευσης έως 8192 byte UTF-8 (έως 4000 χαρακτήρες για εκφώνηση).
- Το **Θέμα** και το μέγεθος κειμένου ισχύουν και στο VT. Η **Εικόνα** ισχύει και στο VT. Η **Python** δέχεται τοπικά πακέτα wheel γραμμένα σε Python.
- Στις **Συντομεύσεις** θα βρεις τα σενάρια του ~/.shortcuts. Δοκίμασε `mkdir -p ~/.shortcuts` και `echo date > ~/.shortcuts/date.sh`. Το widget της εφαρμογής ανοίγει σενάρια ή Python. Το widget του launcher ανοίγει QR ή μετατροπές. Έλεγξε τον κώδικα πριν επιλέξεις **Προετοιμασία εντολής** και **Αποστολή**.
- Η εντολή `dedsec-api` δείχνει τις διαθέσιμες λειτουργίες. Δοκίμασε `dedsec-api battery-status`, `termux-volume` και `dedsec-download report.txt`. Για πρόχειρο, εκφώνηση, ειδοποιήσεις και εξαγωγή απαιτείται επιβεβαίωση. Ενεργοποίησε τις ειδοποιήσεις από το **API**.
- Για ασύμβατα πακέτα ή επίσημα πρόσθετα μπορείς να χρησιμοποιήσεις το **Termux** από την ίδια πηγή εγκατάστασης. Το τοπικό κέλυφος υποστηρίζει μέρος των εντολών και επιλογών. Τα πακέτα παραμένουν στο Termux. Η προαιρετική σύνδεση **RUN_COMMAND** δίνει πρόσβαση σε αρχεία και προγράμματα Termux. Ενεργοποίησέ την μόνο για έμπιστες εφαρμογές. Με το **Διαδραστικά** η εντολή εκτελείται στο Termux. Η **Επιστροφή εξόδου** εμφανίζει το αποτέλεσμα μίας εντολής χωρίς εισαγωγή. Αν λήξει η αναμονή, έλεγξε πρώτα το Termux. Η εντολή μπορεί να εκτελείται ακόμη.
