package com.dedsec.applauncher;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Original first-party source modules compiled inside the Launcher APK.
 * Standalone Android APKs remain independent and are NOT bundled into the Launcher.
 */
final class DedSecCatalog {
    static final class Item {
        final String name, packageName, descriptionEn, descriptionEl, glyph;
        final int accent, iconId;
        Item(String name, String packageName, String descriptionEn,
             String descriptionEl, String glyph, int accent, int iconId) {
            this.name = name;
            this.packageName = packageName;
            this.descriptionEn = descriptionEn;
            this.descriptionEl = descriptionEl;
            this.glyph = glyph;
            this.accent = accent;
            this.iconId = iconId;
        }
        String detail(boolean greek) { return greek ? descriptionEl : descriptionEn; }
    }

    // Each application has a distinct geometric glyph and unique accent.
    static final List<Item> APPS = Collections.unmodifiableList(Arrays.asList(
        new Item("DedSec's Network", "com.dedsec.network",
            "DNS, TLS, IP and network diagnostics", "Διάγνωση δικτύων, DNS, TLS και IP",
            "NET", 0xFFC99EF1, 0),
        new Item("ButSystem", "com.dedsec.butsystem",
            "Android utility suite", "Εργαλεία Android", "SYS", 0xFFC99EF1, 1),
        new Item("Connections", "com.dedsec.connections",
            "Connection and network utilities", "Εργαλεία συνδέσεων και δικτύου",
            "LINK", 0xFFC99EF1, 2),
        new Item("Dead Man's Switch", "com.dedsec.deadmansswitch",
            "Safety check-in app", "Εφαρμογή ειδοποιήσεων ασφαλείας",
            "TIME", 0xFFC99EF1, 3),
        new Item("DedSec's Server", "com.dedsec.server",
            "Server utilities", "Εργαλεία εξυπηρετητή", "SRV", 0xFFC99EF1, 4),
        new Item("Devices Finder", "com.dedsec.devicesfinder",
            "Device discovery", "Εντοπισμός συσκευών", "SCAN", 0xFFC99EF1, 5),
        new Item("Digital Footprint Finder", "com.dedsec.digitalfootprint",
            "Digital footprint checks", "Έλεγχοι ψηφιακού αποτυπώματος",
            "FOOT", 0xFFC99EF1, 6),
        new Item("Simple Websites Creator", "com.dedsec.webcreator",
            "Simple website creation", "Δημιουργία απλών ιστοσελίδων",
            "WEB", 0xFFC99EF1, 7),
        new Item("DedSec Project Website", "com.dedsec.projectwebsite",
            "Full bilingual offline public website and knowledge archive",
            "Ολόκληρη η δημόσια ιστοσελίδα και βιβλιοθήκη γνώσεων εκτός σύνδεσης",
            "SITE", 0xFFC99EF1, 8),
        new Item("Offline Survival Project", "com.dedsec.offlinesurvival",
            "Original bilingual offline survival library and Command Center",
            "Πλήρης δίγλωσση βιβλιοθήκη επιβίωσης και τοπικό κέντρο εργαλείων",
            "SAFE", 0xFFC99EF1, 9),
        new Item("Ghost-Mode", "com.dedsec.ghostmode",
            "Guided Android privacy controls (system confirmation required)",
            "Οδηγός ελέγχων απορρήτου Android (απαιτείται επιβεβαίωση)",
            "GHOST", 0xFFC99EF1, 10),
        new Item("Phone Specs", "com.dedsec.phonespecs",
            "Offline device, CPU, RAM, screen and battery report",
            "Πληροφορίες συσκευής, CPU, RAM, οθόνης και μπαταρίας χωρίς διαδίκτυο",
            "SPEC", 0xFFC99EF1, 11),
        new Item("FK", "com.dedsec.fk",
            "Voice and text personal assistant with opt-in microphone",
            "Προσωπικός βοηθός φωνής και κειμένου με άδεια μικροφώνου",
            "FK", 0xFFC99EF1, 12),
        new Item("DedSec Transfer", "com.dedsec.transfer",
            "Consent-based phone file transfer and app inventory",
            "Μεταφορά αρχείων κινητού και λίστας εφαρμογών με συναίνεση",
            "MOVE", 0xFFC99EF1, 13),
        new Item("Termux", "bundle.com.termux", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 34),
        new Item("Termux:API", "bundle.com.termux.api", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 35),
        new Item("Termux:Styling", "bundle.com.termux.styling", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 36),
        new Item("Termux:Widget", "bundle.com.termux.widget", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 37),
        new Item("Termux:Float", "bundle.com.termux.window", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 38),
        new Item("Fennec", "bundle.org.mozilla.fennec_fdroid", "F-Droid web browser · offline ARM64 installer", "Περιηγητής F-Droid · εγκατάσταση ARM64 εκτός σύνδεσης", "WEB", 0xFFC99EF1, 44),
        new Item("HeliBoard", "bundle.helium314.keyboard", "Offline keyboard · enable in Android settings", "Πληκτρολόγιο εκτός σύνδεσης · ενεργοποίηση στις ρυθμίσεις Android", "KEY", 0xFFC99EF1, 45),
        new Item("Thunderbird", "bundle.net.thunderbird.android", "Email client with offline installer", "Εφαρμογή email με εγκατάσταση εκτός σύνδεσης", "MAIL", 0xFFC99EF1, 43),
        new Item("F-Droid", "bundle.org.fdroid.fdroid", "Open or install the bundled APK offline", "Άνοιγμα ή εγκατάσταση εκτός σύνδεσης από το ενσωματωμένο APK", "APK", 0xFFC99EF1, 39),
        new Item("DedSec Scripts Reader", "com.dedsec.scriptsreader", "Read project source by section", "Ανάγνωση πηγαίου κώδικα ανά ενότητα", "READ", 0xFFC99EF1, 40),
        new Item("Android Savior", "com.dedsec.androidsavior", "Portable file and APK backups; account migration guide", "Φορητά αντίγραφα αρχείων και APK· οδηγός μεταφοράς λογαριασμών", "SAVE", 0xFFC99EF1, 33),
        new Item("File Explorer", "com.dedsec.fileexplorer", "Browse, open and manage documents", "Περιήγηση και διαχείριση αρχείων", "FILES", 0xFFC99EF1, 32),
        new Item("Anti-Virus", "com.dedsec.antivirus", "Local security review of apps and selected files", "Τοπικός έλεγχος ασφάλειας εφαρμογών και αρχείων", "AV", 0xFFC99EF1, 41),
        new Item("Unstoppable Wallet", "bundle.io.horizontalsystems.bankwallet", "Open wallet or install its bundled APK offline (Android 9+)", "Άνοιγμα πορτοφολιού ή εγκατάσταση εκτός σύνδεσης (Android 9+)", "WAL", 0xFFC99EF1, 42),
        new Item("App Monitor", "com.dedsec.monitor", "View and stop active built-in modules", "Προβολή και διακοπή ενεργών ενσωματωμένων εφαρμογών", "MON", 0xFFC99EF1, 31),
        new Item("Linux Environment", "com.dedsec.linuxenvironment", "Standalone offline Linux virtual machine", "Ανεξάρτητη εικονική μηχανή Linux", "LINUX", 0xFFC99EF1, 15),
        new Item("Save DedSec Project", "com.dedsec.archive", "Permanent offline preservation ZIP; export a copy", "Μόνιμο ενσωματωμένο ZIP διατήρησης· εξαγωγή αντιγράφου", "ZIP", 0xFFC99EF1, 16),
        new Item("CTF God", "script.ctfgod", "Original offline CTF puzzle game", "Αρχικό παιχνίδι γρίφων CTF", "CTF", 0xFFC99EF1, 17),
        new Item("Detective", "script.detective", "Original detective story game", "Αρχικό παιχνίδι μυστηρίου", "DET", 0xFFC99EF1, 18),
        new Item("Tamagotchi", "script.tamagotchi", "Original virtual pet game", "Αρχικό παιχνίδι εικονικού κατοικιδίου", "PET", 0xFFC99EF1, 19),
        new Item("Buzz", "script.buzz", "Original quiz game", "Αρχικό παιχνίδι ερωτήσεων", "BUZ", 0xFFC99EF1, 20),
        new Item("QR Code Generator", "script.qr", "Original QR code creator", "Αρχική δημιουργία κωδικών QR", "QR", 0xFFC99EF1, 21),
        new Item("Link Shield", "script.linkshield", "Original URL safety checker", "Αρχικός έλεγχος ασφάλειας URL", "URL", 0xFFC99EF1, 22),
        new Item("Tree Explorer", "script.tree", "Original file tree explorer (imported workspace)", "Αρχικός εξερευνητής εισαγμένων αρχείων", "TREE", 0xFFC99EF1, 23),
        new Item("File Type Checker", "script.filetype", "Original file type analyzer", "Αρχική ανάλυση τύπων αρχείων", "FILE", 0xFFC99EF1, 24),
        new Item("Password Master", "script.password", "Original password utility", "Αρχικό εργαλείο κωδικών", "PASS", 0xFFC99EF1, 25),
        new Item("Smart Notes", "script.smartnotes", "Original notes, search, calendar and Android reminders", "Αρχικές σημειώσεις, αναζήτηση, ημερολόγιο και υπενθυμίσεις Android", "NOTE", 0xFFC99EF1, 26),
        new Item("File Converter", "script.fileconverter", "Original image and CSV/JSON conversion, image PDF and portable archive extraction", "Αρχική μετατροπή εικόνων και CSV/JSON, PDF εικόνων και εξαγωγή αρχείων", "CONV", 0xFFC99EF1, 27),
        new Item("Pet Friends", "script.petfriends", "Original virtual pet adventure with local saves and game audio", "Αρχική περιπέτεια κατοικιδίων με τοπική αποθήκευση και ήχο", "PAW", 0xFFC99EF1, 28),
        new Item("Terminal Arcade", "script.terminalarcade", "Original collection of 40 terminal games; repaired Greek edition", "Αρχική συλλογή 40 παιχνιδιών τερματικού· αποκατεστημένη ελληνική έκδοση", "GAME", 0xFFC99EF1, 29),
        new Item("Loading Screen", "script.loadingscreen", "Original ASCII loading screen for the local Android terminal", "Αρχική οθόνη φόρτωσης ASCII για το τοπικό τερματικό Android", "LOAD", 0xFFC99EF1, 30)
    ));

    static Item byPackage(String packageName) {
        for (Item item : APPS) if (item.packageName.equals(packageName)) return item;
        return null;
    }

    private DedSecCatalog() {}
}
