package com.dedsec.butsystem;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public class MainActivity extends FragmentActivity {
    private static final int REQ_WEB_PERMS = 4101;
    private static final int REQ_FILE = 4102;
    private static final int REQ_NOTIFICATIONS = 4103;

    private WebView web;
    private LinearLayout rootLayout;
    private LinearLayout topBar;
    private Button linksButton;
    private TextView status;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingWebPermission;
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;
    private boolean localPageLoaded = false;
    private SecureTokenStore biometricStore;

    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        biometricStore = new SecureTokenStore(this);

        getWindow().setStatusBarColor(Color.rgb(10, 7, 16));
        getWindow().setNavigationBarColor(Color.rgb(10, 7, 16));

        buildUi();
        startServer();
        requestNotificationPermissionIfNeeded();
        handler.post(statusPoller);
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.rgb(10, 7, 16));

        topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(7), dp(8), dp(7));
        topBar.setBackgroundColor(Color.rgb(18, 12, 26));

        status = new TextView(this);
        status.setText("Starting ButSystem…");
        status.setTextColor(Color.rgb(220, 200, 235));
        status.setTextSize(13);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topBar.addView(status, new LinearLayout.LayoutParams(0, dp(42), 1f));

        linksButton = new Button(this);
        linksButton.setText("Links");
        linksButton.setAllCaps(false);
        linksButton.setOnClickListener(v -> showLinks());
        topBar.addView(linksButton, new LinearLayout.LayoutParams(dp(82), dp(44)));

        rootLayout.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        configureWebView(web);
        rootLayout.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f));

        setContentView(rootLayout);

        String splash =
                "<html><body style='margin:0;background:#0a0710;color:#d7b7ef;font-family:sans-serif;display:flex;height:100vh;align-items:center;justify-content:center'>" +
                "<div style='text-align:center;padding:24px'><img src='file:///android_res/drawable/butterfly_logo.jpg' style='width:45vw;max-width:280px;border-radius:26px'>" +
                "<h2>ButSystem</h2><p>Starting secure local server…</p><small>v1.0.0 • by dedsec1121fk</small></div></body></html>";
        web.loadDataWithBaseURL("file:///android_res/", splash, "text/html", "UTF-8", null);
    }

    private void configureWebView(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }
        s.setUserAgentString(s.getUserAgentString() + " ButSystemAndroid/1.0.0");

        w.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String host = u.getHost() == null ? "" : u.getHost();
                if ("127.0.0.1".equals(host) || "localhost".equals(host)) {
                    return false;
                }
                String scheme = u.getScheme();
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, u));
                    } catch (Throwable ignored) {}
                    return true;
                }
                return false;
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handleWebPermissionRequest(request));
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(
                    String origin,
                    GeolocationPermissions.Callback callback) {
                geoOrigin = origin;
                geoCallback = callback;
                if (hasLocationPermission()) {
                    callback.invoke(origin, true, false);
                    geoCallback = null;
                    geoOrigin = null;
                } else {
                    requestPermissions(new String[] {
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                    }, REQ_WEB_PERMS);
                }
            }

            @Override
            public boolean onShowFileChooser(
                    WebView webView,
                    ValueCallback<Uri[]> filePathCallback,
                    FileChooserParams fileChooserParams) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = filePathCallback;
                try {
                    Intent intent = fileChooserParams.createIntent();
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.putExtra(
                            Intent.EXTRA_ALLOW_MULTIPLE,
                            fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                    startActivityForResult(intent, REQ_FILE);
                    return true;
                } catch (Throwable t) {
                    fileCallback = null;
                    return false;
                }
            }
        });

        w.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            try {
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                String cookies = CookieManager.getInstance().getCookie(url);
                if (cookies != null) r.addRequestHeader("Cookie", cookies);
                if (userAgent != null) r.addRequestHeader("User-Agent", userAgent);
                if (mimetype != null && !mimetype.isEmpty()) r.setMimeType(mimetype);
                String name = URLUtil.guessFileName(url, contentDisposition, mimetype);
                r.setTitle(name);
                r.setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                } else {
                    r.setDestinationInExternalFilesDir(
                            MainActivity.this,
                            Environment.DIRECTORY_DOWNLOADS,
                            name);
                }
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                Toast.makeText(this, "Downloading " + name, Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show();
            }
        });
    }

    public final class AndroidBridge {
        @JavascriptInterface
        public void setSystemTheme(String mode) {
            final boolean light = "light".equalsIgnoreCase(mode);
            runOnUiThread(() -> applyNativeTheme(light));
        }

        @JavascriptInterface
        public boolean isBiometricAvailable() {
            return MainActivity.this.isBiometricAvailable();
        }

        @JavascriptInterface
        public boolean hasBiometricToken() {
            return biometricStore.has();
        }

        @JavascriptInterface
        public void requestBiometricEnrollment() {
            runOnUiThread(() -> showBiometricPrompt(
                    "Enable biometric login",
                    "Confirm your fingerprint or face to enable biometric login.",
                    () -> {
                        if (web != null) {
                            web.evaluateJavascript(
                                    "if(window.butAndroidCompleteBiometricEnrollment){window.butAndroidCompleteBiometricEnrollment();}",
                                    null);
                        }
                    }));
        }

        @JavascriptInterface
        public void commitBiometricToken(String token) {
            if (token == null || token.length() < 20) return;
            try {
                biometricStore.put(token);
            } catch (Throwable t) {
                runOnUiThread(() -> Toast.makeText(
                        MainActivity.this,
                        "Could not securely store biometric login",
                        Toast.LENGTH_LONG).show());
                return;
            }
            runOnUiThread(() -> Toast.makeText(
                    MainActivity.this,
                    "Fingerprint / face login enabled",
                    Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void clearBiometricToken() {
            biometricStore.clear();
            runOnUiThread(() -> Toast.makeText(
                    MainActivity.this,
                    "Biometric login disabled",
                    Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void biometricLogin(String csrfToken) {
            String token = biometricStore.get();
            if (token.length() < 20) {
                runOnUiThread(() -> Toast.makeText(
                        MainActivity.this,
                        "Biometric login is not enabled yet",
                        Toast.LENGTH_SHORT).show());
                return;
            }
            runOnUiThread(() -> showBiometricPrompt(
                    "Sign in to ButSystem",
                    "Use your fingerprint or face.",
                    () -> postBiometricLogin(token, csrfToken == null ? "" : csrfToken)));
        }
    }

    private void applyNativeTheme(boolean light) {
        int background = light ? Color.rgb(248, 246, 250) : Color.rgb(10, 7, 16);
        int bar = light ? Color.rgb(255, 255, 255) : Color.rgb(18, 12, 26);
        int foreground = light ? Color.rgb(45, 34, 52) : Color.rgb(220, 200, 235);

        getWindow().setStatusBarColor(bar);
        getWindow().setNavigationBarColor(background);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (light) flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        if (rootLayout != null) rootLayout.setBackgroundColor(background);
        if (topBar != null) topBar.setBackgroundColor(bar);
        if (status != null) status.setTextColor(foreground);
        if (web != null) web.setBackgroundColor(background);
    }

    private boolean isBiometricAvailable() {
        try {
            return BiometricManager.from(this).canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Throwable t) {
            return false;
        }
    }

    private void showBiometricPrompt(String title, String subtitle, Runnable onSuccess) {
        if (!isBiometricAvailable()) {
            Toast.makeText(
                    this,
                    "No fingerprint or face is enrolled in Android settings",
                    Toast.LENGTH_LONG).show();
            return;
        }

        Executor executor = ContextCompat.getMainExecutor(this);
        BiometricPrompt prompt = new BiometricPrompt(
                this,
                executor,
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        super.onAuthenticationSucceeded(result);
                        onSuccess.run();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        super.onAuthenticationError(errorCode, errString);
                        if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                                && errorCode != BiometricPrompt.ERROR_USER_CANCELED
                                && errorCode != BiometricPrompt.ERROR_CANCELED) {
                            Toast.makeText(
                                    MainActivity.this,
                                    errString,
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });

        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setNegativeButtonText("Cancel")
                .build();
        prompt.authenticate(info);
    }

    private void postBiometricLogin(String token, String csrfToken) {
        if (web == null) return;
        final String tokenJson = JSONObject.quote(token);
        final String csrfJson = JSONObject.quote(csrfToken == null ? "" : csrfToken);
        final String js =
                "(async function(){try{" +
                "const p=new URLSearchParams();" +
                "p.set('csrf_token'," + csrfJson + ");" +
                "p.set('token'," + tokenJson + ");" +
                "const r=await fetch('/android/biometric/login',{" +
                "method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'}," +
                "body:p.toString(),credentials:'same-origin'});" +
                "if(r.ok){window.location='/loading';}" +
                "else{let d={};try{d=await r.json();}catch(e){};alert(d.error||'Biometric login failed');}" +
                "}catch(e){alert('Biometric login failed: '+e);}})();";
        web.evaluateJavascript(js, null);
    }

    private void startServer() {
        Intent i = new Intent(this, ServerService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    private final Runnable statusPoller = new Runnable() {
        @Override
        public void run() {
            if (ServerState.error != null && !ServerState.error.isEmpty()) {
                status.setText("Startup error");
                String safe = android.text.TextUtils.htmlEncode(ServerState.error);
                web.loadData(
                        "<html><body style='background:#0a0710;color:#eee;font-family:monospace;padding:24px'><h2>ButSystem failed to start</h2><pre>" +
                                safe + "</pre></body></html>",
                        "text/html",
                        "UTF-8");
                return;
            }

            if (ServerState.ready
                    && ServerState.localUrl != null
                    && !ServerState.localUrl.isEmpty()) {
                if (ServerState.cloudflareUrl != null && !ServerState.cloudflareUrl.isEmpty()) {
                    status.setText("Worldwide HTTPS + Wi-Fi ready");
                } else if (ServerState.onionUrl != null && !ServerState.onionUrl.isEmpty()) {
                    status.setText("Tor + Wi-Fi ready • HTTPS starting");
                } else {
                    status.setText("Wi-Fi ready • worldwide links starting");
                }

                if (!localPageLoaded) {
                    localPageLoaded = true;
                    web.loadUrl(ServerState.localUrl + "/");
                }
                handler.postDelayed(this, 2000);
            } else {
                status.setText("Starting ButSystem…");
                handler.postDelayed(this, 500);
            }
        }
    };

    private void showLinks() {
        String lan = (ServerState.lanUrl == null || ServerState.lanUrl.isEmpty())
                ? "Starting…"
                : ServerState.lanUrl;
        String cloudflare = (ServerState.cloudflareUrl == null || ServerState.cloudflareUrl.isEmpty())
                ? "Starting normal HTTPS tunnel…"
                : ServerState.cloudflareUrl;
        String onion = (ServerState.onionUrl == null || ServerState.onionUrl.isEmpty())
                ? "Starting Tor private link…"
                : ServerState.onionUrl;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), 0);

        TextView info = new TextView(this);
        info.setText(
                "Same Wi-Fi / offline LAN\n" + lan +
                "\n\nWorldwide HTTPS / Cloudflare\n" + cloudflare +
                "\n\nWorldwide private Tor link\n" + onion +
                "\n\nThe Cloudflare link opens in normal browsers from anywhere while this phone is online. " +
                "The Tor link works in Tor Browser. Same-Wi-Fi access does not require internet.");
        info.setTextIsSelectable(true);
        info.setTextSize(15);
        box.addView(info);

        new AlertDialog.Builder(this)
                .setTitle("ButSystem v1.0.0 • dedsec1121fk")
                .setView(box)
                .setPositiveButton("Copy HTTPS", (d, which) -> copy(ServerState.cloudflareUrl))
                .setNeutralButton("Copy Wi-Fi", (d, which) -> copy(ServerState.lanUrl))
                .setNegativeButton("Close", null)
                .show();
    }

    private void copy(String text) {
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, "Link is still starting", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("ButSystem link", text));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    private void handleWebPermissionRequest(PermissionRequest request) {
        List<String> need = new ArrayList<>();
        for (String r : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)
                    && checkSelfPermission(Manifest.permission.CAMERA)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.CAMERA);
            }
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)
                    && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.RECORD_AUDIO);
            }
        }

        if (need.isEmpty()) {
            request.grant(request.getResources());
        } else {
            pendingWebPermission = request;
            requestPermissions(need.toArray(new String[0]), REQ_WEB_PERMS);
        }
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[] { Manifest.permission.POST_NOTIFICATIONS },
                    REQ_NOTIFICATIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQ_WEB_PERMS) {
            if (pendingWebPermission != null) {
                boolean ok = true;
                for (int g : grantResults) {
                    if (g != PackageManager.PERMISSION_GRANTED) ok = false;
                }
                if (ok) pendingWebPermission.grant(pendingWebPermission.getResources());
                else pendingWebPermission.deny();
                pendingWebPermission = null;
            }

            if (geoCallback != null) {
                boolean allowed = hasLocationPermission();
                geoCallback.invoke(geoOrigin, allowed, false);
                geoCallback = null;
                geoOrigin = null;
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) {
                        result[i] = data.getClipData().getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    result = new Uri[] { data.getData() };
                }
            }
            if (fileCallback != null) fileCallback.onReceiveValue(result);
            fileCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(statusPoller);
        if (web != null) {
            web.removeJavascriptInterface("AndroidBridge");
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
}
