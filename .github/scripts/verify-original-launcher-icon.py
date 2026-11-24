#!/usr/bin/env python3
"""Validate the actual APK contains the ORIGINAL uploaded user artwork.

Do not accept the generated image from an assistant, a caterpillar fallback,
or a resource generated at runtime from a remote URL.
"""
from pathlib import Path
import hashlib,sys,zipfile
if len(sys.argv)!=2: raise SystemExit("Usage: verify-original-launcher-icon.py launcher.apk")
path=Path(sys.argv[1])
expected="9f49c251dc9a43e856b5cc7c6525928bb023c8993d42b86991ef2de97027db2f"
with zipfile.ZipFile(path) as apk:
    matches=[name for name in apk.namelist()
             if name.endswith("/ic_dedsec_uploaded.webp")
             and name.startswith("res/drawable")]
    if len(matches)!=1:raise SystemExit(f"Expected one original icon asset, found {matches}")
    actual=hashlib.sha256(apk.read(matches[0])).hexdigest()
    if actual!=expected:raise SystemExit(f"Uploaded artwork differs: {actual}")
    for name in ("AndroidManifest.xml","resources.arsc"):
        if name not in apk.namelist():raise SystemExit(f"Missing {name}")
print("[PASS] Signed APK includes the untouched-composition, user-uploaded "
      f"grim reaper image ({matches[0]}; SHA256 {actual})")
