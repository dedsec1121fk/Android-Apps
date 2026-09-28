#!/usr/bin/env python3
from __future__ import annotations

import base64
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path

repo = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
source_dir = repo / "Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
archive_b64 = source_dir / "DeadMansSwitch-Android-Source.zip.b64"
work = Path("/tmp/dms-migrate")
zip_path = Path("/tmp/dms-migrate.zip")

shutil.rmtree(work, ignore_errors=True)
work.mkdir(parents=True, exist_ok=True)
zip_path.write_bytes(base64.b64decode(archive_b64.read_text(encoding="utf-8")))
with zipfile.ZipFile(zip_path) as z:
    z.extractall(work)

gradle = work / "app/build.gradle"
s = gradle.read_text(encoding="utf-8")
s = re.sub(r'versionCode\s+\d+', 'versionCode 1', s, count=1)
s = re.sub(r'versionName\s+"[^"]+"', 'versionName "1.0.0"', s, count=1)
s = re.sub(r'resValue "string", "app_version_display", "[^"]+"', 'resValue "string", "app_version_display", "1.0.0"', s, count=1)
gradle.write_text(s, encoding="utf-8")

manifest = work / "app/src/main/AndroidManifest.xml"
s = manifest.read_text(encoding="utf-8")
s = re.sub(r'(com\.dedsec\.deadmansswitch\.VERSION" android:value=")[^"]+(")', r'\g<1>1.0.0\2', s, count=1)
manifest.write_text(s, encoding="utf-8")

core = work / "app/src/main/python/dead_switch_core.py"
s = core.read_text(encoding="utf-8")
s = re.sub(r'DeadMansSwitch-Android/\d+\.\d+\.\d+', 'DeadMansSwitch-Android/1.0.0', s)
core.write_text(s, encoding="utf-8")

rd = work / "README-ANDROID.md"
if rd.exists():
    s = rd.read_text(encoding="utf-8").replace("1.1.0", "1.0.0")
    if "launch/loading screen" not in s:
        s += "\n- Includes an immediate launch/loading screen before the main WebView is shown.\n"
    rd.write_text(s, encoding="utf-8")

main = work / "app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"
s = main.read_text(encoding="utf-8")
if "private FrameLayout loadingOverlay;" not in s:
    s = s.replace(
        "import android.view.ViewGroup;\n",
        "import android.view.ViewGroup;\n"
        "import android.view.Gravity;\n"
        "import android.view.View;\n"
        "import android.widget.FrameLayout;\n"
        "import android.widget.ImageView;\n"
        "import android.widget.LinearLayout;\n"
        "import android.widget.ProgressBar;\n"
        "import android.widget.TextView;\n",
        1,
    )
    s = s.replace(
        "    private WebView web;\n",
        "    private WebView web;\n    private FrameLayout loadingOverlay;\n",
        1,
    )
    s = s.replace(
        "                pageReady = true;\n                runPendingAction();",
        "                pageReady = true;\n                hideLoadingScreen();\n                runPendingAction();",
        1,
    )

    old = '''        setContentView(web, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl("file:///android_asset/index.html");
    }

    private void runPendingAction() {'''
    new = '''        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        loadingOverlay = buildLoadingOverlay();
        root.addView(loadingOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl("file:///android_asset/index.html");
    }

    private FrameLayout buildLoadingOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.rgb(9, 7, 13));
        overlay.setClickable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(28), dp(28), dp(28), dp(28));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.dead_switch_logo);
        logo.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(156), dp(156));
        logoLp.bottomMargin = dp(22);
        content.addView(logo, logoLp);

        TextView title = new TextView(this);
        title.setText("Dead Man's Switch");
        title.setTextColor(Color.rgb(245, 239, 251));
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = dp(16);
        content.addView(title, titleLp);

        ProgressBar progress = new ProgressBar(this);
        if (progress.getIndeterminateDrawable() != null) {
            progress.getIndeterminateDrawable().setTint(Color.rgb(198, 155, 255));
        }
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        progressLp.bottomMargin = dp(14);
        content.addView(progress, progressLp);

        TextView status = new TextView(this);
        status.setText("Loading…");
        status.setTextColor(Color.rgb(198, 155, 255));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        content.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams contentLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overlay.addView(content, contentLp);
        return overlay;
    }

    private void hideLoadingScreen() {
        final FrameLayout overlay = loadingOverlay;
        if (overlay == null || overlay.getVisibility() != View.VISIBLE) return;
        overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> {
            overlay.setVisibility(View.GONE);
            loadingOverlay = null;
        }).start();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void runPendingAction() {'''
    if old not in s:
        raise RuntimeError("MainActivity loading-screen anchor not found")
    s = s.replace(old, new, 1)

main.write_text(s, encoding="utf-8")

html = work / "app/src/main/assets/index.html"
html_text = html.read_text(encoding="utf-8")
checks = {
    "version_name": 'versionName "1.0.0"' in gradle.read_text(encoding="utf-8"),
    "version_code": "versionCode 1" in gradle.read_text(encoding="utf-8"),
    "loading_screen": "buildLoadingOverlay()" in main.read_text(encoding="utf-8"),
    "github_login": "githubDeviceStart" in main.read_text(encoding="utf-8"),
    "themes": "Dark Purple" in html_text,
    "no_legacy_termux_ui": "Termux" not in html_text,
}
if not all(checks.values()):
    raise RuntimeError(f"Dead Man's Switch source validation failed: {checks}")

out_zip = Path("/tmp/dms-v100-normalized.zip")
if out_zip.exists():
    out_zip.unlink()
with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file():
            z.write(p, p.relative_to(work).as_posix())
archive_b64.write_text(base64.b64encode(out_zip.read_bytes()).decode("ascii"), encoding="utf-8")

apps = repo / "APPS"
apps.mkdir(exist_ok=True)
old_final = repo / "DeadMansSwitch"
new_final = apps / "DeadMansSwitch"
if old_final.exists():
    if new_final.exists():
        shutil.rmtree(new_final)
    shutil.move(str(old_final), str(new_final))

maintenance = new_final / "Maintenance"
if maintenance.exists():
    project = maintenance / "00-project.json"
    if project.exists():
        data = json.loads(project.read_text(encoding="utf-8"))
        data["version_name"] = "1.0.0"
        data["version_code"] = 1
        data["final_apk"] = "APPS/DeadMansSwitch/DeadMansSwitch.apk"
        project.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    arch = maintenance / "02-architecture.json"
    if arch.exists():
        data = json.loads(arch.read_text(encoding="utf-8"))
        data["loading_screen"] = "Native launch overlay shown until the offline WebView finishes loading."
        arch.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

patch = source_dir / "patch_v110.py"
if patch.exists():
    patch.unlink()

print(json.dumps({"ok": True, "checks": checks, "moved_to": "APPS/DeadMansSwitch"}, indent=2))
