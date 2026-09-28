#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, sys

repo=Path(sys.argv[1] if len(sys.argv)>1 else ".").resolve()
d=repo/"Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src=d/"DeadMansSwitch-Android-Source.zip.b64"
work=Path("/tmp/dms-startup-logs")
zin=Path("/tmp/dms-startup-logs-in.zip")
zout=Path("/tmp/dms-startup-logs-out.zip")
shutil.rmtree(work,ignore_errors=True)
work.mkdir(parents=True)
zin.write_bytes(base64.b64decode(src.read_text(encoding="utf-8")))
with zipfile.ZipFile(zin) as z:z.extractall(work)

main=work/"app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"
s=main.read_text(encoding="utf-8")

if "import android.util.Log;" not in s:
    s=s.replace("import android.provider.OpenableColumns;\n","import android.provider.OpenableColumns;\nimport android.util.Log;\n",1)

if 'STARTUP_TAG = "DMSStartup"' not in s:
    s=s.replace(
        "    private static final long MIN_LOADING_MS = 1500L;\n",
        "    private static final long MIN_LOADING_MS = 1500L;\n    private static final String STARTUP_TAG = \"DMSStartup\";\n",
        1
    )

shown='        loadingStartedAt = SystemClock.uptimeMillis();\n'
shown_new=shown+'        Log.i(STARTUP_TAG, "LOADING_SCREEN_SHOWN at_ms=" + loadingStartedAt);\n'
if "LOADING_SCREEN_SHOWN" not in s:
    if shown not in s: raise RuntimeError("loading start anchor missing")
    s=s.replace(shown,shown_new,1)

py_anchor='''                if (!Python.isStarted()) {
                    Python.start(new AndroidPlatform(getApplicationContext()));
                }'''
py_new=py_anchor+'''
                Log.i(STARTUP_TAG, "PYTHON_READY elapsed_ms=" + (SystemClock.uptimeMillis() - loadingStartedAt));'''
if "PYTHON_READY elapsed_ms" not in s:
    if py_anchor not in s: raise RuntimeError("python ready anchor missing")
    s=s.replace(py_anchor,py_new,1)

page_anchor='''                if (url != null && url.startsWith("file:///android_asset/index.html")) {
                    pageReady = true;
                    hideLoadingScreen();
                    runPendingAction();
                }'''
page_new='''                if (url != null && url.startsWith("file:///android_asset/index.html")) {
                    pageReady = true;
                    Log.i(STARTUP_TAG, "MAIN_WEBVIEW_READY elapsed_ms=" + (SystemClock.uptimeMillis() - loadingStartedAt));
                    hideLoadingScreen();
                    runPendingAction();
                }'''
if "MAIN_WEBVIEW_READY elapsed_ms" not in s:
    if page_anchor not in s: raise RuntimeError("page ready anchor missing")
    s=s.replace(page_anchor,page_new,1)

hide_anchor='''        if (overlay == null || overlay.getVisibility() != View.VISIBLE) return;
        overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> {'''
hide_new='''        if (overlay == null || overlay.getVisibility() != View.VISIBLE) return;
        long visibleMs = SystemClock.uptimeMillis() - loadingStartedAt;
        Log.i(STARTUP_TAG, "LOADING_SCREEN_HIDDEN visible_ms=" + visibleMs);
        overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> {'''
if "LOADING_SCREEN_HIDDEN visible_ms" not in s:
    if hide_anchor not in s: raise RuntimeError("hide anchor missing")
    s=s.replace(hide_anchor,hide_new,1)

main.write_text(s,encoding="utf-8")

check=main.read_text(encoding="utf-8")
for needle in ["DMSStartup","LOADING_SCREEN_SHOWN","PYTHON_READY elapsed_ms","MAIN_WEBVIEW_READY elapsed_ms","LOADING_SCREEN_HIDDEN visible_ms"]:
    if needle not in check: raise RuntimeError("missing startup marker: "+needle)

if zout.exists():zout.unlink()
with zipfile.ZipFile(zout,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file(): z.write(p,p.relative_to(work).as_posix())
src.write_text(base64.b64encode(zout.read_bytes()).decode("ascii"),encoding="utf-8")
print("Startup diagnostics added.")
