package com.dedsec.butsystem;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;
import android.system.Os;

import com.chaquo.python.android.AndroidPlatform;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.torproject.jni.TorService;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ServerService extends Service {
    private static final String TAG = "ButSystemServer";
    private static final String CHANNEL_ID = "butsystem_server";
    private static final int NOTIFY_ID = 6969;

    private PowerManager.WakeLock wakeLock;
    private PyObject pyEntry;
    private volatile boolean destroyed = false;
    private boolean torBound = false;
    private volatile Process cloudflaredProcess;

    private final ServiceConnection torConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.i(TAG, "Embedded Tor service connected");
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            torBound = false;
            Log.w(TAG, "Embedded Tor service disconnected");
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(NOTIFY_ID, notification("Starting ButSystem…"));

        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ButSystem:OnlineServer");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        } catch (Throwable t) {
            Log.w(TAG, "WakeLock unavailable", t);
        }

        if (!ServerState.starting && !ServerState.ready) {
            ServerState.starting = true;
            new Thread(this::startStack, "ButSystem-Startup").start();
        }
    }

    private void startStack() {
        try {
            if (!Python.isStarted()) {
                Python.start(new AndroidPlatform(this));
            }

            Python py = Python.getInstance();
            pyEntry = py.getModule("android_entry");
            String wifiIp = findWifiIpv4();
            PyObject result = pyEntry.callAttr("start", getFilesDir().getAbsolutePath(), wifiIp);

            ServerState.localUrl = stringValue(result, "local_url");
            ServerState.lanUrl = stringValue(result, "lan_url");
            ServerState.localPort = intValue(result, "local_port");
            ServerState.lanPort = intValue(result, "lan_port");
            ServerState.error = "";
            ServerState.ready = true;
            ServerState.starting = false;

            updateNotification();
            startEmbeddedTor();
            startCloudflared();
            startNetworkMonitor(wifiIp);
        } catch (Throwable t) {
            Log.e(TAG, "Server startup failed", t);
            ServerState.error = t.toString();
            ServerState.ready = false;
            ServerState.starting = false;
            notifyNow("Startup failed — open the app for details");
        }
    }

    private void startCloudflared() {
        new Thread(() -> {
            final Pattern urlPattern = Pattern.compile("https://[a-zA-Z0-9-]+\\.trycloudflare\\.com");
            int retry = 0;

            while (!destroyed) {
                try {
                    File binary = new File(getApplicationInfo().nativeLibraryDir, "libcloudflared.so");
                    if (!binary.isFile()) {
                        Log.w(TAG, "Embedded cloudflared binary not found: " + binary);
                        return;
                    }

                    String local = "http://127.0.0.1:" + ServerState.localPort;
                    ProcessBuilder pb = new ProcessBuilder(
                            binary.getAbsolutePath(),
                            "tunnel",
                            "--no-autoupdate",
                            "--protocol", "http2",
                            "--url", local
                    );
                    pb.redirectErrorStream(true);
                    pb.environment().put("HOME", getFilesDir().getAbsolutePath());
                    pb.environment().put("XDG_CONFIG_HOME", getFilesDir().getAbsolutePath());

                    Log.i(TAG, "Starting embedded cloudflared for " + local);
                    cloudflaredProcess = pb.start();
                    retry = 0;

                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(cloudflaredProcess.getInputStream()))) {
                        String line;
                        while (!destroyed && (line = br.readLine()) != null) {
                            Log.i(TAG, "cloudflared: " + line);
                            Matcher m = urlPattern.matcher(line);
                            if (m.find()) {
                                String url = m.group();
                                if (!url.equals(ServerState.cloudflareUrl)) {
                                    ServerState.cloudflareUrl = url;
                                    if (pyEntry != null) {
                                        try {
                                            pyEntry.callAttr("set_cloudflared_url", url);
                                        } catch (Throwable ignored) {}
                                    }
                                    updateNotification();
                                }
                            }
                        }
                    }

                    int exit = cloudflaredProcess.waitFor();
                    Log.w(TAG, "cloudflared exited with code " + exit);
                    ServerState.cloudflareUrl = "";
                    if (pyEntry != null) {
                        try {
                            pyEntry.callAttr("set_cloudflared_url", "");
                        } catch (Throwable ignored) {}
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Throwable t) {
                    Log.e(TAG, "Cloudflare tunnel failed", t);
                    ServerState.cloudflareUrl = "";
                } finally {
                    cloudflaredProcess = null;
                    updateNotification();
                }

                if (destroyed) return;
                retry++;
                long waitMs = Math.min(60000L, 5000L * Math.max(1, retry));
                try {
                    Thread.sleep(waitMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "ButSystem-Cloudflared").start();
    }

    private void startEmbeddedTor() {
        try {
            File hsDir = new File(getFilesDir(), "tor_hidden_service");
            if (!hsDir.exists() && !hsDir.mkdirs()) {
                throw new IOException("Cannot create hidden-service directory");
            }
            hsDir.setReadable(true, true);
            hsDir.setWritable(true, true);
            hsDir.setExecutable(true, true);
            try {
                Os.chmod(hsDir.getAbsolutePath(), 0700);
            } catch (Throwable t) {
                Log.w(TAG, "Could not enforce Tor hidden-service directory mode", t);
            }

            File torrc = TorService.getTorrc(this);
            File parent = torrc.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("Cannot create Tor configuration directory");
            }

            String config =
                    "HiddenServiceDir " + hsDir.getAbsolutePath() + "\n" +
                    "HiddenServiceVersion 3\n" +
                    "HiddenServicePort 80 127.0.0.1:" + ServerState.localPort + "\n" +
                    "ClientOnly 0\n" +
                    "SocksPort 0\n" +
                    "HTTPTunnelPort 0\n";
            try (FileOutputStream fos = new FileOutputStream(torrc, false)) {
                fos.write(config.getBytes(StandardCharsets.UTF_8));
            }

            Intent torIntent = new Intent(this, TorService.class);
            torBound = bindService(torIntent, torConnection, Context.BIND_AUTO_CREATE);
            if (!torBound) {
                throw new IllegalStateException("Could not bind embedded Tor service");
            }

            new Thread(() -> waitForOnion(hsDir), "ButSystem-TorHost").start();
        } catch (Throwable t) {
            Log.e(TAG, "Tor startup failed", t);
            ServerState.onionUrl = "";
            updateNotification();
        }
    }

    private void waitForOnion(File hsDir) {
        File hostname = new File(hsDir, "hostname");
        for (int i = 0; i < 300 && !destroyed; i++) {
            try {
                if (hostname.isFile() && hostname.length() > 10) {
                    String host = readText(hostname).trim();
                    if (host.endsWith(".onion")) {
                        ServerState.onionUrl = "http://" + host;
                        Log.i(TAG, "Tor onion ready: http://" + host);
                        if (pyEntry != null) {
                            try {
                                pyEntry.callAttr("set_onion_hostname", host);
                            } catch (Throwable ignored) {}
                        }
                        updateNotification();
                        return;
                    }
                }
                Thread.sleep(1000);
            } catch (Throwable ignored) {}
        }
        updateNotification();
    }

    private static String readText(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toString("UTF-8");
        }
    }

    private String stringValue(PyObject map, String key) {
        try {
            PyObject v = map.callAttr("get", key);
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private int intValue(PyObject map, String key) {
        try {
            PyObject v = map.callAttr("get", key);
            if (v == null) return 0;
            Integer i = v.toJava(Integer.class);
            return i == null ? 0 : i;
        } catch (Throwable t) {
            return 0;
        }
    }

    private void startNetworkMonitor(String initialIp) {
        new Thread(() -> {
            String last = initialIp == null ? "" : initialIp;
            while (!destroyed) {
                try {
                    Thread.sleep(5000);
                    String current = findWifiIpv4();
                    if (current != null && !current.isEmpty() && !current.equals(last)) {
                        last = current;
                        if (pyEntry != null) {
                            try {
                                PyObject updated = pyEntry.callAttr("set_lan_ip", current);
                                if (updated != null) ServerState.lanUrl = updated.toString();
                            } catch (Throwable t) {
                                Log.w(TAG, "Could not update LAN address", t);
                            }
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Throwable ignored) {}
            }
        }, "ButSystem-NetworkMonitor").start();
    }

    private String findWifiIpv4() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return "";
            Network[] networks = cm.getAllNetworks();
            for (Network network : networks) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                LinkProperties lp = cm.getLinkProperties(network);
                if (lp == null) continue;
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress a = la.getAddress();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not determine Wi-Fi IPv4 address", t);
        }
        return "";
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.server_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            c.setDescription(getString(R.string.server_channel_description));
            c.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
    }

    private Notification notification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this,
                1,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setContentTitle("ButSystem")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentIntent(pi)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOnlyAlertOnce(true);
        return b.build();
    }

    private void notifyNow(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIFY_ID, notification(text));
    }

    private void updateNotification() {
        if (!ServerState.ready) return;
        if (ServerState.cloudflareUrl != null && !ServerState.cloudflareUrl.isEmpty()) {
            notifyNow("Worldwide HTTPS + same-Wi‑Fi access active");
        } else if (ServerState.onionUrl != null && !ServerState.onionUrl.isEmpty()) {
            notifyNow("Tor + same-Wi‑Fi active • HTTPS tunnel starting");
        } else {
            notifyNow("Same-Wi‑Fi active • worldwide links starting");
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        destroyed = true;

        try {
            if (pyEntry != null) pyEntry.callAttr("stop");
        } catch (Throwable ignored) {}

        if (cloudflaredProcess != null) {
            try {
                cloudflaredProcess.destroy();
                cloudflaredProcess.destroyForcibly();
            } catch (Throwable ignored) {}
            cloudflaredProcess = null;
        }

        if (torBound) {
            try {
                unbindService(torConnection);
            } catch (Throwable ignored) {}
            torBound = false;
        }

        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}

        ServerState.ready = false;
        ServerState.starting = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
