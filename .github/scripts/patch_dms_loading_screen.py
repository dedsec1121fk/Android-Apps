#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, re, sys

repo = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
d = repo / "Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src_b64 = d / "DeadMansSwitch-Android-Source.zip.b64"
work = Path("/tmp/dms-loading-fix")
zip_in = Path("/tmp/dms-loading-fix-in.zip")
zip_out = Path("/tmp/dms-loading-fix-out.zip")

shutil.rmtree(work, ignore_errors=True)
work.mkdir(parents=True)
zip_in.write_bytes(base64.b64decode(src_b64.read_text(encoding="utf-8")))
with zipfile.ZipFile(zip_in) as z:
    z.extractall(work)

main = work / "app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"
s = main.read_text(encoding="utf-8")

# Imports for a non-blocking startup sequence and minimum visible loading duration.
if "import android.os.Handler;" not in s:
    s = s.replace(
        "import android.os.Bundle;\n",
        "import android.os.Bundle;\nimport android.os.Handler;\nimport android.os.Looper;\nimport android.os.SystemClock;\n",
        1,
    )

# Startup fields.
s = s.replace(
    "    private FrameLayout loadingOverlay;\n",
    "    private FrameLayout loadingOverlay;\n"
    "    private TextView loadingStatus;\n"
    "    private Handler uiHandler;\n"
    "    private long loadingStartedAt = 0L;\n"
    "    private static final long MIN_LOADING_MS = 1500L;\n",
    1,
) if "MIN_LOADING_MS" not in s else s

# The previous implementation started Python before any UI was drawn, so users could
# see only a blank/dark window. Build the UI first, then start Python in the worker.
old_boot = """        worker = Executors.newSingleThreadExecutor();
        ensureDefaults();
        if (!Python.isStarted()) Python.start(new AndroidPlatform(this));
        buildWeb();
        readIntentAction(getIntent());
        requestNotificationPermissionIfNeeded();"""
new_boot = """        worker = Executors.newSingleThreadExecutor();
        uiHandler = new Handler(Looper.getMainLooper());
        ensureDefaults();
        buildWeb();
        startRuntimeAndLoadUi();
        readIntentAction(getIntent());
        requestNotificationPermissionIfNeeded();"""
if old_boot not in s:
    raise RuntimeError("onCreate startup anchor not found")
s = s.replace(old_boot, new_boot, 1)

# Only mark the real app page ready. This prevents splash/placeholder pages from
# triggering pending actions or hiding the loading screen.
old_finish = """            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                hideLoadingScreen();
                runPendingAction();
            }"""
new_finish = """            public void onPageFinished(WebView view, String url) {
                if (url != null && url.startsWith("file:///android_asset/index.html")) {
                    pageReady = true;
                    hideLoadingScreen();
                    runPendingAction();
                }
            }"""
if old_finish not in s:
    raise RuntimeError("onPageFinished anchor not found")
s = s.replace(old_finish, new_finish, 1)

# Do not load the main page immediately. The native loading screen must be painted
# first, and the main UI is loaded only after Python is ready.
old_load = """        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl("file:///android_asset/index.html");
    }

    private FrameLayout buildLoadingOverlay() {"""
new_load = """        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        loadingStartedAt = SystemClock.uptimeMillis();
    }

    private void startRuntimeAndLoadUi() {
        if (loadingStatus != null) loadingStatus.setText("Preparing app...");
        worker.execute(() -> {
            Throwable bootError = null;
            try {
                if (!Python.isStarted()) {
                    Python.start(new AndroidPlatform(getApplicationContext()));
                }
            } catch (Throwable t) {
                bootError = t;
            }

            final Throwable finalBootError = bootError;
            long elapsed = SystemClock.uptimeMillis() - loadingStartedAt;
            long remaining = Math.max(0L, MIN_LOADING_MS - elapsed);

            uiHandler.postDelayed(() -> {
                if (finalBootError != null) {
                    showStartupError(finalBootError);
                    return;
                }
                if (loadingStatus != null) loadingStatus.setText("Opening app...");
                if (web != null) web.loadUrl("file:///android_asset/index.html");
            }, remaining);
        });
    }

    private void showStartupError(Throwable error) {
        if (loadingStatus != null) {
            loadingStatus.setText("Startup failed. Close and reopen the app.");
            loadingStatus.setTextColor(Color.rgb(255, 111, 145));
        }
        Toast.makeText(this, "Dead Man's Switch could not start: " + error.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
    }

    private FrameLayout buildLoadingOverlay() {"""
if old_load not in s:
    raise RuntimeError("main-page load anchor not found")
s = s.replace(old_load, new_load, 1)

# Replace the old near-instant loading label and keep a reference for progress text.
s = re.sub(
    r"""        TextView status = new TextView\(this\);
        status\.setText\(".*?"\);
        status\.setTextColor\(Color\.rgb\(198, 155, 255\)\);
        status\.setTextSize\(15\);
        status\.setGravity\(Gravity\.CENTER\);
        content\.addView\(status, new LinearLayout\.LayoutParams\(
                ViewGroup\.LayoutParams\.WRAP_CONTENT, ViewGroup\.LayoutParams\.WRAP_CONTENT\)\);""",
    """        TextView status = new TextView(this);
        status.setText("Preparing app...");
        status.setTextColor(Color.rgb(198, 155, 255));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        loadingStatus = status;
        content.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView version = new TextView(this);
        version.setText("v" + getString(R.string.app_version_display) + "  -  by dedsec1121fk");
        version.setTextColor(Color.rgb(137, 123, 152));
        version.setTextSize(12);
        version.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams versionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionLp.topMargin = dp(12);
        content.addView(version, versionLp);""",
    s,
    count=1,
    flags=re.S,
)

# Clear status reference when the screen disappears.
s = s.replace(
    """            overlay.setVisibility(View.GONE);
            loadingOverlay = null;""",
    """            overlay.setVisibility(View.GONE);
            loadingOverlay = null;
            loadingStatus = null;""",
    1,
)

main.write_text(s, encoding="utf-8")

# Keep the source README explicit about startup behavior.
rd = work / "README-ANDROID.md"
if rd.exists():
    t = rd.read_text(encoding="utf-8")
    marker = "- Includes an immediate launch/loading screen before the main WebView is shown."
    replacement = "- Includes an immediate native loading screen shown before Python starts; it remains visible for at least 1.5 seconds and until the main WebView finishes loading."
    if marker in t:
        t = t.replace(marker, replacement)
    elif replacement not in t:
        t += "\n" + replacement + "\n"
    rd.write_text(t, encoding="utf-8")

# Validate the behavior we depend on before repacking.
check = main.read_text(encoding="utf-8")
required = [
    "MIN_LOADING_MS = 1500L",
    "startRuntimeAndLoadUi()",
    "Python.start(new AndroidPlatform(getApplicationContext()))",
    'url.startsWith("file:///android_asset/index.html")',
    'status.setText("Preparing app...")',
    'version.setText("v" + getString(R.string.app_version_display)',
]
missing = [x for x in required if x not in check]
if missing:
    raise RuntimeError("Loading screen patch validation failed: " + repr(missing))

if zip_out.exists():
    zip_out.unlink()
with zipfile.ZipFile(zip_out, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file():
            z.write(p, p.relative_to(work).as_posix())

src_b64.write_text(base64.b64encode(zip_out.read_bytes()).decode("ascii"), encoding="utf-8")
print("Dead Man's Switch loading screen updated and source archive repacked.")
