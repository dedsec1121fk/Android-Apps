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
        synchronized void close() {
            closed = true;
            try { if (server != null) server.close(); } catch (IOException ignored) {}
            if (tunnel != null) tunnel.destroy();
        }
    }

    public void show(String html) {
        show(html, null);
    }

    public void showConnections(String local) {
        if (!local.matches("http://127\\.0\\.0\\.1:[0-9]{1,5}/")) return;
        show(null, local);
    }

    private void show(String html, String workspace) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        Session current = active;
        if (current != null) {
            AlertDialog.Builder panel = new AlertDialog.Builder(activity)
                .setTitle("Cloudflare").setMessage(current.url == null ? "Connecting…" : current.url)
                .setNegativeButton("Stop sharing", (d,w) -> stop());
            if (current.url != null) panel.setPositiveButton("Copy link", (d,w) -> {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("Website", current.url));
            });
            if (sharingDialog != null) sharingDialog.dismiss();
            sharingDialog = panel.show();
            return;
        }
        new AlertDialog.Builder(activity).setTitle("Share this page?")
            .setMessage(workspace == null
                ? "Anyone with the link can open the exported HTML while this editor is running."
                : "Create a temporary public address for your Connections workspace. Share the address and workspace key only with your intended guests.")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Share", (d,w) -> {
                if (active != null) return;
                Session session = new Session();
                active = session;
                new Thread(() -> run(session, html, workspace), "WebsiteShare").start();
                show("");
                handler.postDelayed(() -> {
                    if (active != session || session.url != null) return;
                    stop();
                    Toast.makeText(activity, "Cloudflare did not connect. Check your network and try again.", Toast.LENGTH_LONG).show();
                }, 45000);
            }).show();
    }

    public void stop() {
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
