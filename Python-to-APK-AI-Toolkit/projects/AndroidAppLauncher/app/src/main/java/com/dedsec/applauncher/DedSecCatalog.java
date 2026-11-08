package com.dedsec.applauncher;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * All first-party APKs as inventoried in Android-Apps/main.
 * Offline distribution copies existing APK files into this launcher's assets at build time,
 * avoiding duplicate Git blobs. Apps are NEVER silently installed.
 */
final class DedSecCatalog {
    static final class Item {
        final String name, packageName, apk, descriptionEn, descriptionEl, glyph;
        final int accent, iconId;
        Item(String name, String packageName, String apk, String descriptionEn,
             String descriptionEl, String glyph, int accent, int iconId) {
            this.name = name;
            this.packageName = packageName;
            this.apk = apk;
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
        new Item("DedSec's Network", "com.dedsec.network", "DedSecsNetwork.apk",
            "DNS, TLS, IP and network diagnostics", "Διάγνωση δικτύων, DNS, TLS και IP",
            "NET", 0xFF8B5CF6, 0),
        new Item("ButSystem", "com.dedsec.butsystem", "ButSystem.apk",
            "Android utility suite", "Εργαλεία Android", "SYS", 0xFFF472B6, 1),
        new Item("Connections", "com.dedsec.connections", "Connections.apk",
            "Connection and network utilities", "Εργαλεία συνδέσεων και δικτύου",
            "LINK", 0xFF38BDF8, 2),
        new Item("Dead Man's Switch", "com.dedsec.deadmansswitch", "DeadMansSwitch.apk",
            "Safety check-in app", "Εφαρμογή ειδοποιήσεων ασφαλείας",
            "TIME", 0xFFF59E0B, 3),
        new Item("DedSec's Server", "com.dedsec.server", "DedSecsServer.apk",
            "Server utilities", "Εργαλεία εξυπηρετητή", "SRV", 0xFF34D399, 4),
        new Item("Devices Finder", "com.dedsec.devicesfinder", "DevicesFinder.apk",
            "Device discovery", "Εντοπισμός συσκευών", "SCAN", 0xFFFB7185, 5),
        new Item("Digital Footprint Finder", "com.dedsec.digitalfootprint",
            "DigitalFootprintFinder.apk",
            "Digital footprint checks", "Έλεγχοι ψηφιακού αποτυπώματος",
            "FOOT", 0xFFA78BFA, 6),
        new Item("Simple Websites Creator", "com.dedsec.webcreator",
            "SimpleWebsitesCreator.apk",
            "Simple website creation", "Δημιουργία απλών ιστοσελίδων",
            "WEB", 0xFF22D3EE, 7)
    ));

    static Item byPackage(String packageName) {
        for (Item item : APPS) if (item.packageName.equals(packageName)) return item;
        return null;
    }

    private DedSecCatalog() {}
}
