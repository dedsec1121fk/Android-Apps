# DedSec Terminal 0.10

The launcher and standalone APK each have a private workspace. [Downloads and exports](DOWNLOADS.md)

## Standalone preview

Open **Packages** to see the offline catalog. The APK contains 42 command packages including Bash, Python with pip, Git, tmux, jq, SQLite, nano, curl, wget, BusyBox, bc, xxd, pv, ncdu, fd and fzf. The command log, **VT** and **Float** share the same workspace and commands. No separate app, root access or RUN_COMMAND grant is needed. Use **VT** for interactive applications such as nano. Use `bash script.sh` or `python script.py` for local scripts.

Try `pkg list-installed`, `pkg search python`, `pkg show git`, `pkg uninstall jq` and `pkg install jq`. Local pkg, apt and apt-get manage the bundled command links. Removal leaves the signed binaries in the APK. Updates come with a new APK. These commands do not fetch arbitrary .deb packages. The built-in Android API implements a subset of Termux:API. Run `dedsec-api` to see the list. The separate **Python** button still opens the script console with its own interpreter and libraries.

The preview build checks the [Termux package repository](https://packages.termux.dev/apt/termux-main/) signature against the [automatic builds public key](https://github.com/termux/termux-keyring) and verifies package hashes. It packages unmodified Android binaries without running maintainer scripts. See `$PREFIX/share/dedsec/sources.json` for the versions, checksums and upstream projects, `$PREFIX/share/LICENSES` for license texts, and [termux-packages](https://github.com/termux/termux-packages/tree/master/packages) for source references, patches and recipes. The launcher retains its separate shell.

Use `termux-dialog -l` for input options or try `termux-dialog sheet -t Pick -v Alpha,Beta`. The built-in dialogs support text, confirmation, checkboxes, counters, dates, radio buttons, sheets, spinners and time. `termux-storage-get input.txt` opens Android’s picker to import a file up to 128 MiB into a new file inside the workspace. It won’t overwrite an existing file. Select within 32 seconds. `termux-open` accepts HTTP and HTTPS links with confirmation.

## Optional connection to an existing Termux installation

1. Install Termux and any official plugins from the same source. Open Termux, run `pkg install tmux` and verify `tmux -V`.
2. In **Termux → Connection settings**, read the permission notice. Only if you trust this Terminal build, enable `allow-external-apps=true` in `~/.termux/termux.properties`, run `termux-reload-settings` and grant Run commands to DedSec.
3. In standalone Terminal choose **Termux → Live Termux session → Start session**. Select Termux 1–4 before starting. The **Termux · PTY** tab uses the corresponding `tmux -L dedsec` session (`terminal`, `terminal2`, `terminal3` or `terminal4`). It uses the real Termux home, commands and packages. Try `pwd` and `pkg list-installed`. **Line** sends a reviewed line to the tab.
4. Close the tab to detach. Open it again to resume if Termux is still running. **Attach in Termux** lets you review the native attach command. Use it for fast full-screen applications, mouse input or long scrollback. Type `exit` in the shell to end the session. Revoke Run commands and disable external apps after use if you no longer need this connection.

This mode uses the documented RUN_COMMAND service and a private Android callback for each request. There are four tab slots shared by Termux and local shells. DedSec batches key presses, forwards terminal dimensions and refreshes the visible screen plus up to 60 previous lines. Refresh slows when idle and pauses when the tab is hidden. Input and screen updates may lag. No network port or new Android permission is needed. The launcher can open the same session in Termux. Android can stop either process.

For the official Android API, install Termux:API from the same source as Termux. Review `pkg install termux-api` in **Packages** and select **Interactive**. Then run `termux-battery-status` from the live tab. Android permissions still apply. The local shell has its own smaller set of API commands.

## Local shell

- **VT** opens an interactive Android shell with scrollback, cursor keys and automatic sizing. Use **+** for up to four live sessions. **Back** returns to the command log without closing the sessions. **Sessions** switches or ends one. Running programs stop when their activity or its process ends. A recent Android System WebView is needed for VT. The command log also works without it.
- **Float** in the standalone app lets you move the current session above other apps. Grant overlay access, return and select **Float → Interactive** again. Drag the title to move it, the corner to resize it, or tap ↗ to return. The launcher offers a compact view and can open the standalone app. Picture-in-picture is view only.
- **Theme**, **Image** and the font buttons customize the command log. VT uses the selected colors and text size. **Python** runs the bundled interpreter and supports local pure-Python wheels.
- **Shortcuts** creates and lists the private directory ~/.shortcuts. For a first example run `mkdir -p ~/.shortcuts` and `echo date > ~/.shortcuts/date.sh`. The widget opens the script list or Python. The launcher widget links to QR and conversion through Home. Inspect each script and tap **Prepare command**, then **Send**. Only run trusted code that can use this app's data and permissions.

Use **Sessions → Rename** to label a running shell. **Find** selects exact matches in scrollback, including wrapped lines. Ctrl+Shift+T opens a session, Ctrl+Shift+Page Up or Page Down switches, Ctrl+Shift+F finds text and Ctrl+Shift+W asks to close. **Restart** opens a fresh shell after exit. Back from the command log offers **Minimize** or **End all**. The Float minus button hides the window. Reopen Terminal to return. Dragging or resizing saves the geometry for that orientation. Android can still stop a background app.

## DedSec API

Run `dedsec-api` to list local commands. Examples include `dedsec-api battery-status`, `termux-volume`, `termux-vibrate -d 200`, `termux-toast hello`, `termux-dialog Name`, `termux-clipboard-get`, `termux-clipboard-set hello`, `termux-tts-speak hello`, `termux-notification hello`, `termux-notification-remove` and `dedsec-download report.txt`. The export path starts at $HOME. Clipboard access, text-to-speech, notifications and file publication require confirmation in the foreground. Enable notifications in **API**. Vibration requires the standalone app. In a shell script the explicit client also works, for example `"$DEDSEC_API" termux-volume`.

Use `termux-sensor -l` to list sensors and `termux-tts-engines` to list speech engines. `termux-open-url https://ded-sec.space` asks before opening a web link. `printf hello | termux-share` asks before opening Android’s share sheet. Clipboard set, toast, notification, share and speech also read piped text with no arguments (up to 8192 UTF-8 bytes, 4000 characters for speech). Keep Terminal in the foreground for confirmation.

## Official Termux compatibility

The optional **Termux** menu appears when the separate app is installed. It can reach an existing Termux environment or packages outside the built-in catalog. Official plugins require a matching source. The two apps have separate files and package databases.

**Connection settings** explains the optional [RUN_COMMAND integration](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent). Only enable it for apps you trust. **Interactive** runs the reviewed command in Termux. Standalone **Capture** returns up to 32,768 characters of output for one command without stdin. A timeout does not cancel the external command. Check Termux before trying again. Revoke Run commands and disable external apps after use if you do not need the bridge.

The offline renderer includes [xterm.js](https://github.com/xtermjs/xterm.js) 5.5.0 and addon-fit 0.10.0, with their MIT notices in assets/terminal. The renderer cannot load external pages. The Android channel is limited to this session's terminal data and display controls.

# DedSec Terminal 0.10 στα ελληνικά

## Αυτόνομη δοκιμαστική έκδοση

Τα **Πακέτα** δείχνουν τον τοπικό κατάλογο. Το APK περιέχει 42 πακέτα, μεταξύ άλλων Bash, Python με pip, Git, tmux, jq, SQLite, nano, curl, wget, BusyBox, bc, xxd, pv, ncdu, fd και fzf. Η γραμμή εντολών, το **VT** και το **Παράθυρο** χρησιμοποιούν τα ίδια αρχεία και εργαλεία. Δεν απαιτείται άλλη εφαρμογή, root ή άδεια RUN_COMMAND. Για διαδραστικά εργαλεία όπως το nano άνοιξε το **VT**. Για τοπικά αρχεία δοκίμασε `bash script.sh` ή `python script.py`.

Δοκίμασε `pkg list-installed`, `pkg search python`, `pkg show git`, `pkg uninstall jq` και `pkg install jq`. Οι τοπικές εντολές pkg, apt και apt-get διαχειρίζονται τους συνδέσμους του καταλόγου. Τα προγράμματα παραμένουν στο APK και ενημερώνονται με νέο APK. Δεν γίνεται λήψη άλλων πακέτων .deb. Η εντολή `dedsec-api` δείχνει τις διαθέσιμες λειτουργίες. Το κουμπί **Python** ανοίγει ξεχωριστή κονσόλα με τις δικές της βιβλιοθήκες.

Η κατασκευή επαληθεύει την υπογραφή του αποθετηρίου και το SHA-256 κάθε πακέτου. Δες τις εκδόσεις και τις πηγές στο `$PREFIX/share/dedsec/sources.json` και τις άδειες στο `$PREFIX/share/LICENSES`. Ο launcher διατηρεί το δικό του κέλυφος.

Με `termux-dialog -l` βλέπεις τις εννέα επιλογές εισαγωγής. Δοκίμασε `termux-dialog sheet -t Pick -v Alpha,Beta`. Με `termux-storage-get input.txt` επιλέγεις μέσα σε 32 δευτερόλεπτα αρχείο έως 128 MiB από το Android. Δημιουργείται νέο αρχείο στον χώρο εργασίας χωρίς αντικατάσταση υπάρχοντος αρχείου. Η εντολή `termux-open` υποστηρίζει συνδέσμους HTTP και HTTPS με επιβεβαίωση.

## Προαιρετική σύνδεση με υπάρχουσα εγκατάσταση Termux

1. Εγκατάστησε το Termux και τα πρόσθετά του από την ίδια πηγή. Στο Termux εκτέλεσε `pkg install tmux` και `tmux -V`.
2. Διάβασε τις **Ρυθμίσεις σύνδεσης**. Μόνο αν εμπιστεύεσαι την εφαρμογή, βάλε `allow-external-apps=true` στο `~/.termux/termux.properties`, εκτέλεσε `termux-reload-settings` και δώσε στο DedSec άδεια εκτέλεσης εντολών.
3. Στο αυτόνομο Terminal επίλεξε **Termux → Ζωντανή συνεδρία Termux → Έναρξη συνεδρίας**. Πριν ξεκινήσεις επίλεξε μία από τις τέσσερις συνεδρίες. Στην καρτέλα **Termux · PTY** χρησιμοποιείς τα πραγματικά πακέτα και αρχεία του Termux. Δοκίμασε `pwd` και `pkg list-installed`. Με τη **Γραμμή** στέλνεις εντολή στην επιλεγμένη καρτέλα.
4. Με το κλείσιμο της καρτέλας αποσυνδέεσαι από τη συνεδρία που επέλεξες (`terminal`, `terminal2`, `terminal3` ή `terminal4`) του `tmux -L dedsec`. Άνοιξε ξανά την καρτέλα για να συνεχίσεις αν το Termux εκτελείται ακόμα. Για εφαρμογές πλήρους οθόνης, ποντίκι ή μεγάλο ιστορικό επίλεξε **Συνέχεια στο Termux**. Γράψε `exit` για τερματισμό. Αν δεν χρειάζεσαι πλέον τη σύνδεση, ανάκλησε την άδεια και απενεργοποίησε τις εξωτερικές εφαρμογές.

Για το επίσημο API εγκατάστησε το Termux:API από την ίδια πηγή με το Termux. Από τα **Πακέτα** επίλεξε `pkg install termux-api` και **Διαδραστικά**. Δοκίμασε `termux-battery-status` στη ζωντανή καρτέλα. Ισχύουν οι άδειες του Android.

Η σύνδεση χρησιμοποιεί το RUN_COMMAND του Termux. Το DedSec εμφανίζει την τρέχουσα οθόνη και έως 60 προηγούμενες γραμμές. Η ανανέωση επιβραδύνεται σε αδράνεια και σταματά όταν η καρτέλα δεν είναι ορατή. Μπορεί να υπάρχει καθυστέρηση. Ο launcher ανοίγει την ίδια συνεδρία στο Termux. Το Android μπορεί να σταματήσει οποιαδήποτε εφαρμογή.

- Το **VT** ανοίγει διαδραστικό κέλυφος Android με χρώματα και αυτόματη προσαρμογή. Χρειάζεται πρόσφατο Android System WebView. Με το **+** ανοίγεις έως τέσσερις συνεδρίες. Το **Πίσω** επιστρέφει στη γραμμή εντολών. Από τις **Συνεδρίες** αλλάζεις ή κλείνεις συνεδρία. Αν τερματιστεί η εφαρμογή, σταματούν τα προγράμματα.
- Στο αυτόνομο Terminal επίλεξε **Παράθυρο → Διαδραστικά**. Δώσε άδεια επικάλυψης και επανάλαβε. Σύρε τον τίτλο για μετακίνηση και τη γωνία για μέγεθος. Με ↗ επιστρέφεις στην εφαρμογή. Ο launcher προσφέρει σμίκρυνση και άνοιγμα της αυτόνομης εφαρμογής. Το PiP είναι μόνο για προβολή.
- Από τις **Συνεδρίες** μπορείς να μετονομάσεις το κέλυφος ή να βρεις ακριβές κείμενο στο ιστορικό εξόδου. Ctrl+Shift+T για νέα συνεδρία, Ctrl+Shift+Page Up ή Page Down για εναλλαγή, Ctrl+Shift+F για αναζήτηση και Ctrl+Shift+W για κλείσιμο με επιβεβαίωση. Η **Επανεκκίνηση** ανοίγει νέο κέλυφος μετά την έξοδο. Με το μείον κρύβεις το παράθυρο. Άνοιξε ξανά το Terminal για επιστροφή. Το παράθυρο θυμάται τη θέση και το μέγεθος. Το Android μπορεί να κλείσει εφαρμογές στο παρασκήνιο.
- Δες τους αισθητήρες με `termux-sensor -l` και τις μηχανές ομιλίας με `termux-tts-engines`. Οι εντολές `termux-open-url https://ded-sec.space` και `printf hello | termux-share` ζητούν επιβεβαίωση. Για πρόχειρο, ειδοποίηση, εκφώνηση, σύντομο μήνυμα και κοινοποίηση μπορείς να δώσεις κείμενο μέσω διοχέτευσης έως 8192 byte UTF-8 (έως 4000 χαρακτήρες για εκφώνηση).
- Το **Θέμα** και το μέγεθος κειμένου ισχύουν και στο VT. Η **Εικόνα** ισχύει στη γραμμή εντολών. Η **Python** δέχεται τοπικά πακέτα wheel γραμμένα σε Python.
- Στις **Συντομεύσεις** θα βρεις τα σενάρια του ~/.shortcuts. Δοκίμασε `mkdir -p ~/.shortcuts` και `echo date > ~/.shortcuts/date.sh`. Το widget της εφαρμογής ανοίγει σενάρια ή Python. Το widget του launcher ανοίγει QR ή μετατροπές. Έλεγξε τον κώδικα πριν επιλέξεις **Προετοιμασία εντολής** και **Αποστολή**.
- Η εντολή `dedsec-api` δείχνει τις διαθέσιμες λειτουργίες. Δοκίμασε `dedsec-api battery-status`, `termux-volume` και `dedsec-download report.txt`. Για πρόχειρο, εκφώνηση, ειδοποιήσεις και εξαγωγή απαιτείται επιβεβαίωση. Ενεργοποίησε τις ειδοποιήσεις από το **API**. Η δόνηση απαιτεί το αυτόνομο APK.
- Για πακέτα εκτός του τοπικού καταλόγου και για τα επίσημα πρόσθετα χρησιμοποίησε το **Termux** από την ίδια πηγή εγκατάστασης. Το τοπικό κέλυφος υποστηρίζει μέρος των εντολών και επιλογών. Τα πακέτα παραμένουν στο Termux. Η προαιρετική σύνδεση **RUN_COMMAND** δίνει πρόσβαση σε αρχεία και προγράμματα Termux. Ενεργοποίησέ την μόνο για έμπιστες εφαρμογές. Με το **Διαδραστικά** η εντολή εκτελείται στο Termux. Η **Επιστροφή εξόδου** στο αυτόνομο APK εμφανίζει το αποτέλεσμα μίας εντολής χωρίς εισαγωγή. Αν λήξει η αναμονή, έλεγξε πρώτα το Termux. Η εντολή μπορεί να εκτελείται ακόμη.
