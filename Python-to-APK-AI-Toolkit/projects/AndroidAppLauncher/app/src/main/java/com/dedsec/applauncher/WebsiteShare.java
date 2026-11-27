package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

public final class WebsiteShare {
    private final Activity activity;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Session active;
    private AlertDialog sharingDialog;
    public WebsiteShare(Activity activity) { this.activity = activity; }

    private static final class Session {
        ServerSocket server;
        Process tunnel;
        String url;
        boolean closed;
        boolean workspace;
        synchronized void close() {
            closed = true;
            try { if (server != null) server.close(); } catch (IOException ignored) {}
            if (tunnel != null) tunnel.destroy();
        }
    }

    public void show(String html) {
        show(html, null);
    }

    private static final String AUTO_PREF = "connections_auto_public_share";
    private boolean waitingForWorkspace;
    private boolean autoOffered;
    private boolean stopped;
    private android.content.SharedPreferences preferences() {
        return activity.getSharedPreferences("website_share_preferences", Context.MODE_PRIVATE);
    }
    private boolean validWorkspace(String local) {
        return local != null && local.matches("http://127\\.0\\.0\\.1:[0-9]{1,5}/");
    }
    public void showConnections(String local) {
        if (!validWorkspace(local)) {
            Toast.makeText(activity, "Workspace is not ready yet.", Toast.LENGTH_SHORT).show();
            return;
        }
        stopped = false;
        show(null, local);
    }
    /** Called once on entry; only an explicitly opted-in workspace is published. */
    public void offerConnectionsWhenReady(java.util.function.Supplier<String> local) {
        if (waitingForWorkspace || autoOffered || stopped) return;
        if (!preferences().getBoolean(AUTO_PREF, false)) return;
        waitingForWorkspace = true;
        pollWorkspace(local, 60);
    }
    private void pollWorkspace(java.util.function.Supplier<String> local, int attempts) {
        if (stopped || activity.isFinishing() || activity.isDestroyed()) {
            waitingForWorkspace = false; return;
        }
        if (active != null) { waitingForWorkspace = false; return; }
        String origin = local.get();
        if (validWorkspace(origin)) {
            waitingForWorkspace = false;
            autoOffered = true;
            start(null, origin);
            return;
        }
        if (attempts > 0) handler.postDelayed(() -> pollWorkspace(local, attempts - 1), 500);
        else {
            waitingForWorkspace = false;
            Toast.makeText(activity, "Workspace not ready; use Generate Cloudflare link to retry.", Toast.LENGTH_LONG).show();
        }
    }

    private void show(String html, String workspace) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        Session current = active;
        if (current != null) {
            AlertDialog.Builder panel = new AlertDialog.Builder(activity)
                .setTitle("Cloudflare").setMessage(current.url == null ? "Connecting…" : current.url)
                .setNegativeButton("Stop sharing", (d,w) -> stop());
            if (current.workspace && preferences().getBoolean(AUTO_PREF, false)) panel.setNeutralButton("Disable auto-share", (d,w) -> {
                preferences().edit().putBoolean(AUTO_PREF, false).apply();
                stop();
            });
            if (current.url != null) panel.setPositiveButton("Copy link", (d,w) -> {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Website", current.url));
            });
            if (sharingDialog != null) sharingDialog.dismiss();
            sharingDialog = panel.show();
            return;
        }
        AlertDialog.Builder confirm = new AlertDialog.Builder(activity).setTitle("Share publicly?")
            .setMessage(workspace == null
                ? "Anyone with the link can open the exported HTML while this editor is running."
                : "Create a temporary public address for your Connections workspace. Only share the address and workspace key with intended guests. Auto-share creates a fresh public link on every new workspace session until disabled.")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Share once", (d,w) -> start(html, workspace));
        if (workspace != null) confirm.setNeutralButton(
            preferences().getBoolean(AUTO_PREF, false) ? "Disable auto-share" : "Auto-share on start", (d,w) -> {
                boolean enable = !preferences().getBoolean(AUTO_PREF, false);
                preferences().edit().putBoolean(AUTO_PREF, enable).apply();
                if (enable) start(null, workspace);
            });
        confirm.show();
    }

    private void start(String html, String workspace) {
        if (active != null || activity.isFinishing() || activity.isDestroyed()) return;
        stopped = false;
        Session session = new Session();
        session.workspace = workspace != null;
        active = session;
        new Thread(() -> run(session, html, workspace), "WebsiteShare").start();
        show("");
        handler.postDelayed(() -> {
            if (active != session || session.url != null) return;
            stop();
            Toast.makeText(activity, "Cloudflare did not connect. Check your network and try again.", Toast.LENGTH_LONG).show();
        }, 45000);
    }

    public void stop() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        waitingForWorkspace = false;
        Session session = active;
        active = null;
        if (session != null) session.close();
        if (sharingDialog != null) sharingDialog.dismiss();
        sharingDialog = null;
    }

    private void run(Session session, String html, String workspace) {
        String failure = "Cloudflare disconnected.";
        try {
            byte[] page = html == null ? null : html.getBytes(StandardCharsets.UTF_8);
            synchronized (session) {
                if (session.closed) return;
                String origin = workspace;
                if (origin == null) {
                    session.server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
                    origin = "http://127.0.0.1:" + session.server.getLocalPort();
                }
                File bin = new File(activity.getApplicationInfo().nativeLibraryDir, "libcloudflared.so");
                session.tunnel = new ProcessBuilder(bin.getAbsolutePath(), "tunnel",
                    "--no-autoupdate", "--url", origin).redirectErrorStream(true).start();
            }
            if (session.server != null) new Thread(() -> serve(session, page), "WebsitePreview").start();
            Pattern link = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com\\b");
            try (BufferedReader log = new BufferedReader(new InputStreamReader(session.tunnel.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                String generatedUrl = null;
                boolean registered = false;
                while ((line = log.readLine()) != null) {
                    Matcher match = link.matcher(line);
                    if (match.find()) generatedUrl = match.group();
                    if (line.contains("Registered tunnel connection")) registered = true;
                    if (generatedUrl == null || !registered) continue;
                    String url = generatedUrl;
                    activity.runOnUiThread(() -> {
                        if (active == session && session.url == null) {
                            session.url = url;
                            show("");
                        }
                    });
                }
            }
        } catch (IOException e) { failure = e.getMessage(); }
        finally {
            session.close();
            String detail = failure;
            activity.runOnUiThread(() -> {
                if (active == session) {
                    stop();
                    Toast.makeText(activity, detail, Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private static void serve(Session session, byte[] page) {
        while (!session.server.isClosed()) {
            try (Socket client = session.server.accept()) {
                client.setSoTimeout(2500);
                InputStream input = client.getInputStream();
                ByteArrayOutputStream header = new ByteArrayOutputStream();
                for (int i = 0; i < 2048; i++) {
                    int b = input.read();
                    if (b < 0 || b == 10) break;
                    header.write(b);
                }
                String request = header.toString("US-ASCII");
                int lineLength = 0;
                boolean complete = false;
                for (int i = 0; i < 16384; i++) {
                    int b = input.read();
                    if (b < 0) break;
                    if (b == 10 && lineLength == 0) { complete = true; break; }
                    if (b == 10) lineLength = 0;
                    else if (b != 13) lineLength++;
                }
                if (!complete) continue;
                boolean root = request.startsWith("GET / HTTP/");
                OutputStream output = client.getOutputStream();
                String status = root ? "200 OK" : "404 Not Found";
                String headers = "HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Length: "
                    + (root ? page.length : 0) + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
                output.write(headers.getBytes(StandardCharsets.US_ASCII));
                if (root) output.write(page);
                output.flush();
            } catch (IOException ignored) { }
        }
    }
}
