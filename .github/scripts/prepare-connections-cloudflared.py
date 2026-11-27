#!/usr/bin/env python3
"""Package the existing verified first-party cloudflared native dependency."""
from pathlib import Path
import os, subprocess, sys, zipfile, shutil

repo=Path(__file__).resolve().parents[2]
project=Path(sys.argv[1])
apk=repo/"APPS/ButSystem/ButSystem.apk"
sdk=Path(os.environ["ANDROID_HOME"])
signers=sorted((sdk/"build-tools").glob("*/apksigner"))
if not signers: raise SystemExit("apksigner unavailable")
subprocess.run([str(signers[-1]),"verify",str(apk)],check=True)
count=0
with zipfile.ZipFile(apk) as archive:
    for abi in ("arm64-v8a","armeabi-v7a","x86","x86_64"):
        entry=f"lib/{abi}/libcloudflared.so"
        if entry not in archive.namelist(): continue
        target=project/"app/src/main/jniLibs"/abi/"libcloudflared.so"
        target.parent.mkdir(parents=True,exist_ok=True)
        with archive.open(entry) as src,target.open("wb") as dst: shutil.copyfileobj(src,dst)
        with target.open("rb") as f: assert f.read(4)==b"\x7fELF"
        count+=1
if not count: raise SystemExit("No verified native cloudflared executable found")
gradle=project/"app/build.gradle"
text=gradle.read_text(encoding="utf-8")
if "useLegacyPackaging" not in text:
    # The executable must be extracted into nativeLibraryDir.
    if "android {" not in text: raise SystemExit("Android packaging anchor missing")
    text=text.replace("android {","android {\n    packaging { jniLibs { useLegacyPackaging = true } }\n",1)
    gradle.write_text(text,encoding="utf-8")
print(f"[PASS] {count} verified cloudflared ABIs packaged")
