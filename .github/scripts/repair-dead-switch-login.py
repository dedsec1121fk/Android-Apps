#!/usr/bin/env python3
"""Shared repair for the original device-code account setup UI."""
from pathlib import Path
import sys

project = Path(sys.argv[1])
root = project / "app/src/main"
html_path = root / "assets/index.html"
java_path = root / "java/com/dedsec/deadmansswitch/MainActivity.java"
html = html_path.read_text(encoding="utf-8")
java = java_path.read_text(encoding="utf-8")
def replace_required(text, old, new):
    if old not in text:
        raise SystemExit("Dead Switch login repair anchor missing: " + old[:80])
    return text.replace(old, new, 1)

if "DMS_DEVICE_APPROVAL_VISIBLE_V2" not in html:
    html = replace_required(html, "window.githubDeviceCode=function(json){",
        "window.githubDeviceCode=function(json){\n  // DMS_DEVICE_APPROVAL_VISIBLE_V2: approval needs an interactive screen.\n  el('progress').classList.remove('show');")
    html = replace_required(html, "if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Waiting for approval…';",
        "if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Waiting for approval in your browser. Return here after approving.';")
    html_path.write_text(html, encoding="utf-8")
if "oauthInFlight" not in java:
    java = replace_required(java, "private ExecutorService oauthWorker;",
        "private ExecutorService oauthWorker;\n    private final java.util.concurrent.atomic.AtomicBoolean oauthInFlight = new java.util.concurrent.atomic.AtomicBoolean(false);")
    java = replace_required(java, '        jsProgress("Requesting GitHub verification code…");',
        '        if (!oauthInFlight.compareAndSet(false,true)) { toast("A verification request is already running. Complete it in your browser."); return; }\n        jsProgress("Requesting GitHub verification code…");')
    java = replace_required(java, 'jsResult("github_oauth", new JSONObjectSafe().put("ok", false).put("error", t.toString()).toString());\n            }\n        });',
        'jsResult("github_oauth", new JSONObjectSafe().put("ok", false).put("error", t.toString()).toString());\n            } finally { oauthInFlight.set(false); }\n        });')
    java_path.write_text(java, encoding="utf-8")
print("[PASS] Device approval controls visible while polling; duplicate requests blocked")

# Apply the same explicit two-color standalone icon after source expansion.
import subprocess
subprocess.run([sys.executable,str(Path(__file__).with_name("apply-standalone-icon.py")),str(project)],check=True)
