# DedSec Terminal 0.9

The launcher and standalone APK each have a private workspace. [Downloads and exports](DOWNLOADS.md)

## Live Termux session

1. Install Termux and any official plugins from the same source. Open Termux, run `pkg install python` and verify `python --version`. The Python interpreter bundled with DedSec belongs to a different app.
2. In **Termux → Connection settings**, read the permission notice. Only if you trust this Terminal build, enable `allow-external-apps=true` in `~/.termux/termux.properties`, run `termux-reload-settings` and grant Run commands to DedSec.
3. Choose **Termux → Live Termux session → Start session**. A tab labeled **Termux · PTY** runs your actual Termux login shell. Try `pwd`, `pkg list-installed`, or `python`. **Line** sends a reviewed line to the selected tab. Use **Back** to return to the log and **VT** to switch tabs.
4. Type `exit` or close the tab when done. Revoke Run commands and disable external apps after use if you no longer need this connection.

This mode runs a fixed Python adapter inside Termux through its documented RUN_COMMAND service. A single-use Android local socket connects the two apps. Both ends check the other app’s Android UID. The adapter opens a real terminal and sends key presses, output and size changes. There is no TCP port or remote server. It does not copy installed packages into DedSec. Closing the activity or losing either app process can end the session. Use `tmux` in Termux for work you want to reattach to later. Some Android devices restrict background work. If the tab cannot start, try **Open Termux**.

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

The local shell uses Android tools and supports a subset of Termux command names and options. For native packages use **Termux → Live Termux session**, **Open Termux**, or **Packages** to review a pkg command. Use one source for Termux and all official plugins. **Companion apps** checks installed signatures. Installing a package there does not add it to Android's local shell.

**Connection settings** explains the optional [RUN_COMMAND integration](https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent). Only enable it for apps you trust. **Interactive** runs the reviewed command in Termux. Standalone **Capture** returns up to 32,768 characters of output for one command without stdin. A timeout does not cancel the external command. Check Termux before trying again. Revoke Run commands and disable external apps after use if you do not need the bridge.

The offline renderer includes [xterm.js](https://github.com/xtermjs/xterm.js) 5.5.0 and addon-fit 0.10.0, with their MIT notices in assets/terminal. The renderer cannot load external pages. The Android channel is limited to this session's terminal data and display controls.

# DedSec Terminal 0.9 στα ελληνικά

## Ζωντανή συνεδρία Termux

1. Εγκατάστησε το Termux και τα πρόσθετά του από την ίδια πηγή. Άνοιξε το Termux και εκτέλεσε `pkg install python` και `python --version`. Η ενσωματωμένη Python του DedSec είναι ξεχωριστή.
2. Διάβασε τις **Ρυθμίσεις σύνδεσης**. Μόνο αν εμπιστεύεσαι την εφαρμογή, βάλε `allow-external-apps=true` στο `~/.termux/termux.properties`, εκτέλεσε `termux-reload-settings` και δώσε στο DedSec άδεια εκτέλεσης εντολών.
3. Επίλεξε **Termux → Ζωντανή συνεδρία Termux → Έναρξη συνεδρίας**. Στην καρτέλα **Termux · PTY** χρησιμοποιείς το πραγματικό κέλυφος και τα αρχεία του Termux. Δοκίμασε `pwd`, `pkg list-installed` ή `python`. Με τη **Γραμμή** στέλνεις εντολή στην επιλεγμένη καρτέλα. Με **Πίσω** και **VT** αλλάζεις συνεδρία.
4. Γράψε `exit` ή κλείσε την καρτέλα. Αν δεν χρειάζεσαι πλέον τη σύνδεση, ανάκλησε την άδεια και απενεργοποίησε τις εξωτερικές εφαρμογές.

Η σύνδεση γίνεται τοπικά στη συσκευή με έλεγχο των δύο εφαρμογών. Δεν ανοίγει θύρα δικτύου. Τα πακέτα μένουν στο Termux. Η συνεδρία μπορεί να λήξει αν το Android σταματήσει κάποια εφαρμογή. Για επανασύνδεση δοκίμασε το `tmux` στο Termux. Αν η καρτέλα δεν εκκινεί, επίλεξε **Άνοιγμα Termux**.


Ο launcher και το αυτόνομο APK έχουν διαφορετικούς χώρους εργασίας. [Λήψεις και εξαγωγή αρχείων](DOWNLOADS.md)

- Το **VT** ανοίγει διαδραστικό κέλυφος Android με χρώματα και αυτόματη προσαρμογή. Χρειάζεται πρόσφατο Android System WebView. Με το **+** ανοίγεις έως τέσσερις συνεδρίες. Το **Πίσω** επιστρέφει στη γραμμή εντολών. Από τις **Συνεδρίες** αλλάζεις ή κλείνεις συνεδρία. Αν τερματιστεί η εφαρμογή, σταματούν τα προγράμματα.
- Στο αυτόνομο Terminal επίλεξε **Παράθυρο → Διαδραστικά**. Δώσε άδεια επικάλυψης και επανάλαβε. Σύρε τον τίτλο για μετακίνηση και τη γωνία για μέγεθος. Με ↗ επιστρέφεις στην εφαρμογή. Ο launcher προσφέρει σμίκρυνση και άνοιγμα της αυτόνομης εφαρμογής. Το PiP είναι μόνο για προβολή.
- Από τις **Συνεδρίες** μπορείς να μετονομάσεις το κέλυφος ή να βρεις ακριβές κείμενο στο ιστορικό εξόδου. Ctrl+Shift+T για νέα συνεδρία, Ctrl+Shift+Page Up ή Page Down για εναλλαγή, Ctrl+Shift+F για αναζήτηση και Ctrl+Shift+W για κλείσιμο με επιβεβαίωση. Η **Επανεκκίνηση** ανοίγει νέο κέλυφος μετά την έξοδο. Με το μείον κρύβεις το παράθυρο. Άνοιξε ξανά το Terminal για επιστροφή. Το παράθυρο θυμάται τη θέση και το μέγεθος. Το Android μπορεί να κλείσει εφαρμογές στο παρασκήνιο.
- Δες τους αισθητήρες με `termux-sensor -l` και τις μηχανές ομιλίας με `termux-tts-engines`. Οι εντολές `termux-open-url https://ded-sec.space` και `printf hello | termux-share` ζητούν επιβεβαίωση. Για πρόχειρο, ειδοποίηση, εκφώνηση, σύντομο μήνυμα και κοινοποίηση μπορείς να δώσεις κείμενο μέσω διοχέτευσης έως 8192 byte UTF-8 (έως 4000 χαρακτήρες για εκφώνηση).
- Το **Θέμα** και το μέγεθος κειμένου ισχύουν και στο VT. Η **Εικόνα** ισχύει στη γραμμή εντολών. Η **Python** δέχεται τοπικά πακέτα wheel γραμμένα σε Python.
- Στις **Συντομεύσεις** θα βρεις τα σενάρια του ~/.shortcuts. Δοκίμασε `mkdir -p ~/.shortcuts` και `echo date > ~/.shortcuts/date.sh`. Το widget της εφαρμογής ανοίγει σενάρια ή Python. Το widget του launcher ανοίγει QR ή μετατροπές. Έλεγξε τον κώδικα πριν επιλέξεις **Προετοιμασία εντολής** και **Αποστολή**.
- Η εντολή `dedsec-api` δείχνει τις διαθέσιμες λειτουργίες. Δοκίμασε `dedsec-api battery-status`, `termux-volume` και `dedsec-download report.txt`. Για πρόχειρο, εκφώνηση, ειδοποιήσεις και εξαγωγή απαιτείται επιβεβαίωση. Ενεργοποίησε τις ειδοποιήσεις από το **API**. Η δόνηση απαιτεί το αυτόνομο APK.
- Για τα πακέτα και τα επίσημα πρόσθετα χρησιμοποίησε το **Termux** από την ίδια πηγή εγκατάστασης. Το τοπικό κέλυφος υποστηρίζει μέρος των εντολών και επιλογών. Τα πακέτα παραμένουν στο Termux. Η προαιρετική σύνδεση **RUN_COMMAND** δίνει πρόσβαση σε αρχεία και προγράμματα Termux. Ενεργοποίησέ την μόνο για έμπιστες εφαρμογές. Με το **Διαδραστικά** η εντολή εκτελείται στο Termux. Η **Επιστροφή εξόδου** στο αυτόνομο APK εμφανίζει το αποτέλεσμα μίας εντολής χωρίς εισαγωγή. Αν λήξει η αναμονή, έλεγξε πρώτα το Termux. Η εντολή μπορεί να εκτελείται ακόμη.
