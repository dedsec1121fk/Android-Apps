package com.dedsec.network;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded, read-only web diagnostics. No credentials, exploits, or bulk crawling. */
final class NetworkExtraTools {
    private NetworkExtraTools() {}

    static URL httpsUrl(String input) throws Exception {
        String text = input.trim();
        if (text.length() == 0 || text.length() > 2048) {
            throw new IllegalArgumentException("Enter a valid HTTPS host/URL");
        }
        URL url = new URL(text.contains("://") ? text : "https://" + text);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null) {
            throw new IllegalArgumentException("Only HTTPS URLs without credentials are supported");
        }
        return url;
    }

    private static HttpURLConnection connect(URL url, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(7000);
        c.setReadTimeout(7000);
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod(method);
        c.setRequestProperty("User-Agent", "DedSecNetworkAndroid/1.1");
        return c;
    }

    private static String readAtMost(HttpURLConnection c, int maximum) throws Exception {
        try (InputStream stream = c.getInputStream();
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] part = new byte[4096];
            int remaining = maximum;
            while (remaining > 0) {
                if (Thread.currentThread().isInterrupted())
                    throw new InterruptedException("Cancelled");
                int count = stream.read(part, 0, Math.min(part.length, remaining));
                if (count < 0) break;
                bytes.write(part, 0, count);
                remaining -= count;
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static String securityHeaders(String input, boolean greek) throws Exception {
        URL url = httpsUrl(input);
        HttpURLConnection conn = connect(url, "HEAD");
        try {
            int status = conn.getResponseCode();
            StringBuilder out = new StringBuilder();
            out.append(greek ? "Κεφαλίδες ασφάλειας HTTPS" : "HTTPS security headers")
                .append("\n").append(url).append("\nHTTP ").append(status).append("\n\n");
            String[][] headers = {
                {"Strict-Transport-Security", "HSTS"},
                {"Content-Security-Policy", "CSP"},
                {"X-Frame-Options", "Frame policy"},
                {"X-Content-Type-Options", "MIME sniffing"},
                {"Referrer-Policy", "Referrer policy"},
                {"Permissions-Policy", "Permissions policy"},
                {"Cross-Origin-Opener-Policy", "Origin isolation"}
            };
            for (String[] header : headers) {
                String value = conn.getHeaderField(header[0]);
                out.append(header[1]).append(" (").append(header[0]).append("):\n")
                    .append(value == null || value.isEmpty()
                            ? (greek ? "  Δεν επιστράφηκε" : "  Not returned")
                            : "  " + value)
                    .append("\n\n");
            }
            out.append(greek
                ? "Η απουσία ή παρουσία κεφαλίδων από μόνη της δεν αποδεικνύει ευπάθεια ή ασφάλεια. Το HEAD μπορεί να διαφέρει από το GET."
                : "Headers alone do not establish vulnerability or safety. HEAD responses may differ from GET.");
            return out.toString();
        } finally {
            conn.disconnect();
        }
    }

    static String robots(String input, boolean greek) throws Exception {
        URL root = httpsUrl(input);
        URL url = new URL(root.getProtocol(), root.getHost(), root.getPort(), "/robots.txt");
        HttpURLConnection conn = connect(url, "GET");
        try {
            int status = conn.getResponseCode();
            StringBuilder out = new StringBuilder("GET ").append(url).append("\nHTTP ")
                .append(status).append("\n\n");
            if (status >= 200 && status < 300) {
                out.append(readAtMost(conn, 16 * 1024));
            } else if (status >= 300 && status < 400) {
                out.append("Location: ").append(conn.getHeaderField("Location"));
            } else {
                out.append(greek ? "Δεν επιστράφηκε αρχείο robots.txt." : "No robots.txt content returned.");
            }
            out.append("\n\n").append(greek
                ? "Το robots.txt είναι οδηγία για crawlers, όχι ρύθμιση ελέγχου πρόσβασης."
                : "robots.txt is crawler guidance, not an access-control mechanism.");
            return out.toString();
        } finally {
            conn.disconnect();
        }
    }

    static String links(String input, boolean greek) throws Exception {
        URL url = httpsUrl(input);
        HttpURLConnection conn = connect(url, "GET");
        try {
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                return "HTTP " + status + "\n" + conn.getHeaderField("Location");
            }
            String type = conn.getContentType();
            if (type != null && !type.toLowerCase(Locale.ROOT).contains("text/html")) {
                throw new IllegalArgumentException("The URL did not return HTML");
            }
            String page = readAtMost(conn, 256 * 1024);
            Matcher matcher = Pattern.compile(
                "href\\s*=\\s*([\"'])(.*?)\\1",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(page);
            Set<String> found = new LinkedHashSet<>();
            while (matcher.find() && found.size() < 30) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Cancelled");
                String href = matcher.group(2).trim().replace("&amp;", "&");
                if (href.length() == 0 || href.length() > 2048 || href.startsWith("#")) continue;
                try {
                    URL link = new URL(url, href);
                    if (!"https".equalsIgnoreCase(link.getProtocol())
                            || !link.getHost().equalsIgnoreCase(url.getHost())
                            || link.getPort() != url.getPort()
                            || link.getUserInfo() != null) continue;
                    found.add(new URL(link.getProtocol(), link.getHost(),
                            link.getPort(), link.getPath()).toExternalForm());
                } catch (Exception ignored) { /* Skip invalid links. */ }
            }
            StringBuilder out = new StringBuilder()
                .append(greek ? "Σύνδεσμοι ίδιας ιστοσελίδας (μόνο αρχική)" : "Same-site links (homepage only)")
                .append("\n").append(url).append("\n\n");
            if (found.isEmpty()) out.append(greek ? "Δεν βρέθηκαν σύνδεσμοι." : "No links found.");
            else for (String link : found) out.append("• ").append(link).append("\n");
            out.append("\n").append(greek
                ? "Όριο: 256 KiB HTML και έως 30 σύνδεσμοι. Δεν ανοίγονται άλλες σελίδες."
                : "Limit: 256 KiB of HTML and 30 links. No additional pages are fetched.");
            return out.toString();
        } finally {
            conn.disconnect();
        }
    }

    static String smallDownloadSample(boolean greek) throws Exception {
        final int max = 512 * 1024;
        URL url = new URL("https://speed.cloudflare.com/__down?bytes=" + max);
        HttpURLConnection conn = connect(url, "GET");
        try {
            int status = conn.getResponseCode();
            if (status != 200) throw new IllegalStateException("HTTP " + status);
            long start = System.nanoTime();
            long bytes = 0;
            byte[] block = new byte[8192];
            try (InputStream in = conn.getInputStream()) {
                while (bytes < max) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Cancelled");
                    int n = in.read(block, 0, (int) Math.min(block.length, max - bytes));
                    if (n < 0) break;
                    bytes += n;
                }
            }
            double seconds = Math.max(0.001, (System.nanoTime() - start) / 1.0e9);
            double speed = (bytes * 8.0) / (seconds * 1000000.0);
            return (greek ? "Μικρή δοκιμή λήψης" : "Small download sample") + "\n"
                + "Source: speed.cloudflare.com\n"
                + (greek ? "Ληφθέντα: " : "Downloaded: ") + bytes + " bytes\n"
                + (greek ? "Χρόνος: " : "Time: ")
                + String.format(Locale.US, "%.2f s", seconds) + "\n"
                + (greek ? "Εκτιμώμενη ταχύτητα: " : "Estimated throughput: ")
                + String.format(Locale.US, "%.2f Mbps", speed) + "\n\n"
                + (greek
                    ? "Απλή δοκιμή 512 KiB, όχι επίσημη μέτρηση ταχύτητας. Χρησιμοποιεί δεδομένα κινητής/Wi-Fi."
                    : "Small 512 KiB sample, not a certified speed test. Uses mobile/Wi-Fi data.");
        } finally {
            conn.disconnect();
        }
    }
}
