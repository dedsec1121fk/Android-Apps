package com.dedsec.applauncher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.Signature;
import android.os.Build;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Read-only offline inspector of Android package declarations and optional SDK fingerprints.
 * This is not malware detection: a declared permission or embedded string is not evidence of misuse.
 */
final class AppInspector {
    private static final int MAX_DEX_BYTES = 24 * 1024 * 1024;
    private static final String[][] SDK_MARKERS = {
        {"Google Mobile Ads", "com/google/android/gms/ads"},
        {"Firebase Analytics", "com/google/firebase/analytics"},
        {"AppsFlyer", "com/appsflyer"},
        {"Adjust", "com/adjust/sdk"},
        {"Meta App Events", "com/facebook/appevents"},
        {"Segment", "com/segment/analytics"},
        {"Mixpanel", "com/mixpanel/android"},
        {"OneSignal", "com/onesignal"}
    };

    private AppInspector() {}

    static String analyze(Context context, String packageName, boolean greek) throws Exception {
        PackageManager pm = context.getPackageManager();
        int flags = PackageManager.GET_PERMISSIONS;
        if (Build.VERSION.SDK_INT >= 28) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
        else flags |= PackageManager.GET_SIGNATURES;
        PackageInfo info = pm.getPackageInfo(packageName, flags);
        ApplicationInfo app = pm.getApplicationInfo(packageName, 0);
        StringBuilder out = new StringBuilder(8192);
        out.append(greek ? "ΑΝΑΦΟΡΑ ΕΦΑΡΜΟΓΗΣ" : "APPLICATION REPORT").append("\n");
        out.append("================================\n");
        out.append(greek ? "Πακέτο: " : "Package: ").append(packageName).append("\n");
        out.append(greek ? "Έκδοση: " : "Version: ")
                .append(info.versionName == null ? "?" : info.versionName).append("\n");
        if (Build.VERSION.SDK_INT >= 28) {
            out.append("Version code: ").append(info.getLongVersionCode()).append("\n");
        } else {
            out.append("Version code: ").append(info.versionCode).append("\n");
        }
        out.append("Target SDK: ").append(app.targetSdkVersion).append("\n");
        if (Build.VERSION.SDK_INT >= 24) {
            out.append("Minimum SDK: ").append(app.minSdkVersion).append("\n");
        }
        out.append(greek ? "Συστήματος: " : "System app: ")
                .append((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        ? (greek ? "Ναι" : "Yes") : (greek ? "Όχι" : "No")).append("\n");
        DateFormat date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        out.append(greek ? "Εγκατάσταση: " : "Installed: ")
                .append(date.format(new Date(info.firstInstallTime))).append("\n");
        out.append(greek ? "Ενημέρωση: " : "Updated: ")
                .append(date.format(new Date(info.lastUpdateTime))).append("\n");
        File base = app.sourceDir == null ? null : new File(app.sourceDir);
        if (base != null && base.exists()) {
            long total = base.length();
            if (app.splitSourceDirs != null) {
                for (String split : app.splitSourceDirs) total += new File(split).length();
            }
            out.append(greek ? "Μέγεθος εγκατάστασης APK: " : "Installed APK size: ")
                    .append(String.format(Locale.US, "%.1f MiB", total / 1048576.0)).append("\n");
        }
        out.append("APK splits: ")
                .append(app.splitSourceDirs == null ? 0 : app.splitSourceDirs.length).append("\n");

        String signer = certificateDigest(info);
        if (signer != null) {
            out.append(greek ? "SHA-256 υπογραφής: " : "Signing SHA-256: ")
                    .append(signer).append("\n");
        } else {
            out.append(greek ? "Υπογραφή: μη διαθέσιμη" : "Signing certificate: unavailable").append("\n");
        }

        out.append("\n").append(greek ? "ΔΙΚΑΙΩΜΑΤΑ" : "PERMISSIONS").append("\n");
        out.append("--------------------------------\n");
        int dangerous = 0;
        int grantedDangerous = 0;
        if (info.requestedPermissions == null || info.requestedPermissions.length == 0) {
            out.append(greek ? "Δεν δηλώθηκαν δικαιώματα.\n" : "No permissions declared.\n");
        } else {
            for (int i = 0; i < info.requestedPermissions.length; i++) {
                String permission = info.requestedPermissions[i];
                if (permission == null) continue;
                boolean granted = info.requestedPermissionsFlags != null
                    && i < info.requestedPermissionsFlags.length
                    && (info.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                boolean sensitive = false;
                try {
                    PermissionInfo detail = pm.getPermissionInfo(permission, 0);
                    sensitive = (detail.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                        == PermissionInfo.PROTECTION_DANGEROUS;
                } catch (PackageManager.NameNotFoundException ignored) {
                    // Unknown or vendor-specific permissions are not automatically classified as dangerous.
                }
                if (sensitive) {
                    dangerous++;
                    if (granted) grantedDangerous++;
                }
                String simple = permission.substring(permission.lastIndexOf('.') + 1);
                out.append("• ").append(simple).append("\n  ")
                    .append(sensitive ? (greek ? "Δικαίωμα με ευαίσθητη πρόσβαση" : "Sensitive access permission")
                                      : (greek ? "Κανονικό/ειδικό/άγνωστο" : "Normal/special/unknown"))
                    .append(" · ")
                    .append(granted ? (greek ? "Παραχωρήθηκε" : "Granted")
                                    : (greek ? "Δεν παραχωρήθηκε ή άγνωστο" : "Not granted or unknown"))
                    .append("\n");
            }
            out.append("\n").append(greek ? "Ευαίσθητα δηλωμένα: " : "Sensitive declarations: ")
                .append(dangerous).append(" (")
                .append(greek ? "παραχωρημένα " : "granted ")
                .append(grantedDangerous).append(")\n");
        }

        out.append("\n").append(greek ? "ΕΝΔΕΙΞΕΙΣ SDK ΣΤΑ APK" : "SDK FINGERPRINT HINTS").append("\n");
        out.append("--------------------------------\n");
        out.append(greek ? "Τοπική ανάγνωση μέρους του DEX, χωρίς σύνδεση δικτύου.\n"
                         : "Local, bounded DEX read; no network connection.\n");
        try {
            Set<String> hints = scanDex(app);
            if (hints.isEmpty()) {
                out.append(greek ? "Δεν βρέθηκαν γνωστές συμβολοσειρές στο δείγμα.\n"
                                 : "No known markers found in sampled data.\n");
            } else {
                for (String h : hints) out.append("• ").append(h).append("\n");
            }
        } catch (Exception exc) {
            out.append(greek ? "Δεν ήταν δυνατή η ανάγνωση του APK.\n"
                             : "APK scan unavailable.\n");
        }

        out.append("\n").append(greek
            ? "ΣΗΜΕΙΩΣΗ: Οι δηλώσεις δικαιωμάτων και οι συμβολοσειρές SDK δεν αποδεικνύουν κακόβουλη συμπεριφορά. Μπορεί να υπάρχουν λανθασμένα ή ελλιπή αποτελέσματα."
            : "NOTE: Permission declarations and SDK strings do not prove malicious behavior. Obfuscation, dynamic loading, and limited sampling can cause omissions.");
        return out.toString();
    }

    private static String certificateDigest(PackageInfo packageInfo) {
        try {
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= 28 && packageInfo.signingInfo != null) {
                signatures = packageInfo.signingInfo.hasMultipleSigners()
                    ? packageInfo.signingInfo.getApkContentsSigners()
                    : packageInfo.signingInfo.getSigningCertificateHistory();
            } else {
                signatures = packageInfo.signatures;
            }
            if (signatures == null || signatures.length == 0) return null;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray());
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format(Locale.US, "%02X", b & 0xff));
            return hex.toString();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Set<String> scanDex(ApplicationInfo app) throws Exception {
        Set<String> found = new LinkedHashSet<>();
        int[] budget = { MAX_DEX_BYTES };
        if (app.sourceDir != null) scanOneApk(app.sourceDir, found, budget);
        if (app.splitSourceDirs != null) {
            for (String path : app.splitSourceDirs) {
                if (budget[0] <= 0) break;
                scanOneApk(path, found, budget);
            }
        }
        return found;
    }

    private static void scanOneApk(String apk, Set<String> found, int[] budget) throws Exception {
        try (ZipFile zip = new ZipFile(apk)) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements() && budget[0] > 0
                    && found.size() < SDK_MARKERS.length) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().matches("classes[0-9]*\\.dex")) continue;
                byte[] bytes = new byte[8192];
                String tail = "";
                try (InputStream input = zip.getInputStream(entry)) {
                    int size;
                    while (budget[0] > 0 && (size = input.read(bytes, 0,
                            Math.min(bytes.length, budget[0]))) != -1) {
                        budget[0] -= size;
                        String sample = (tail + new String(bytes, 0, size, StandardCharsets.ISO_8859_1))
                            .toLowerCase(Locale.ROOT);
                        for (String[] fingerprint : SDK_MARKERS) {
                            if (sample.contains(fingerprint[1])) found.add(fingerprint[0]);
                        }
                        tail = sample.substring(Math.max(0, sample.length() - 120));
                    }
                }
            }
        }
    }
}
