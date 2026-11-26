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
            "NET", 0xFF8B5CF6, 0),
        new Item("ButSystem", "com.dedsec.butsystem",
            "Android utility suite", "Εργαλεία Android", "SYS", 0xFFF472B6, 1),
        new Item("Connections", "com.dedsec.connections",
            "Connection and network utilities", "Εργαλεία συνδέσεων και δικτύου",
            "LINK", 0xFF38BDF8, 2),
        new Item("Dead Man's Switch", "com.dedsec.deadmansswitch",
            "Safety check-in app", "Εφαρμογή ειδοποιήσεων ασφαλείας",
            "TIME", 0xFFF59E0B, 3),
        new Item("DedSec's Server", "com.dedsec.server",
            "Server utilities", "Εργαλεία εξυπηρετητή", "SRV", 0xFF34D399, 4),
        new Item("Devices Finder", "com.dedsec.devicesfinder",
            "Device discovery", "Εντοπισμός συσκευών", "SCAN", 0xFFFB7185, 5),
        new Item("Digital Footprint Finder", "com.dedsec.digitalfootprint",
            "Digital footprint checks", "Έλεγχοι ψηφιακού αποτυπώματος",
            "FOOT", 0xFFA78BFA, 6),
        new Item("Simple Websites Creator", "com.dedsec.webcreator",
            "Simple website creation", "Δημιουργία απλών ιστοσελίδων",
            "WEB", 0xFF22D3EE, 7),
        new Item("DedSec Project Website", "com.dedsec.projectwebsite",
            "Full bilingual offline public website and knowledge archive",
            "Ολόκληρη η δημόσια ιστοσελίδα και βιβλιοθήκη γνώσεων εκτός σύνδεσης",
            "SITE", 0xFFBDA5F9, 8),
        new Item("Offline Survival Project", "com.dedsec.offlinesurvival",
            "Original bilingual offline survival library and Command Center",
            "Πλήρης δίγλωσση βιβλιοθήκη επιβίωσης και τοπικό κέντρο εργαλείων",
            "SAFE", 0xFF5DD6A4, 9),
        new Item("Ghost-Mode", "com.dedsec.ghostmode",
            "Guided Android privacy controls (system confirmation required)",
            "Οδηγός ελέγχων απορρήτου Android (απαιτείται επιβεβαίωση)",
            "GHOST", 0xFFD9C3FF, 10),
        new Item("Phone Specs", "com.dedsec.phonespecs",
            "Offline device, CPU, RAM, screen and battery report",
            "Πληροφορίες συσκευής, CPU, RAM, οθόνης και μπαταρίας χωρίς διαδίκτυο",
            "SPEC", 0xFF4DE2C8, 11),
        new Item("FK", "com.dedsec.fk",
            "Voice and text personal assistant with opt-in microphone",
            "Προσωπικός βοηθός φωνής και κειμένου με άδεια μικροφώνου",
            "FK", 0xFFBFA1FF, 12),
        new Item("DedSec Transfer", "com.dedsec.transfer",
            "Consent-based phone file transfer and app inventory",
            "Μεταφορά αρχείων κινητού και λίστας εφαρμογών με συναίνεση",
            "MOVE", 0xFF56DDBB, 13),
        new Item("DedSec OS", "com.dedsec.os",
            "Original browser desktop, private Android workspace", "Αρχικό γραφικό περιβάλλον και ιδιωτικός χώρος Android",
            "OS", 0xFF76E0C1, 14),
        new Item("Linux Environment", "com.dedsec.linuxenvironment", "Termux Linux desktop and companion setup", "Ρύθμιση Linux και Termux", "LINUX", 0xFFF5BB63, 15),
        new Item("Save DedSec Project", "com.dedsec.archive", "Permanent offline preservation ZIP; export a copy", "Μόνιμο ενσωματωμένο ZIP διατήρησης· εξαγωγή αντιγράφου", "ZIP", 0xFFC99EF1, 16)
    ));

    static Item byPackage(String packageName) {
        for (Item item : APPS) if (item.packageName.equals(packageName)) return item;
        return null;
    }

    private DedSecCatalog() {}
}
