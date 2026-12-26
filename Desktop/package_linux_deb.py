#!/usr/bin/env python3
"""Build Debian-family native application packages with one shared runtime."""
from __future__ import annotations
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import tempfile
from dedsec_desktop import check_linux_payload, APP_LIST, DESKTOP_VERSION

VERSION = DESKTOP_VERSION
RUNTIME = "dedsec-desktop-runtime"
PREFIX = "/opt/dedsec-desktop"
DESKTOP_ID = "dedsec"
APPS = [("suite", "DedSec Desktop", "DedSec Desktop", "suite"), *APP_LIST]

def write(root, relative, content, executable=False):
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    path.chmod(0o755 if executable else 0o644)
    return path

def package_name(key):
    return "dedsec-" + ("desktop" if key == "suite" else key)

def build_deb(root, target, name, arch, description, depends):
    control = f"""Package: {name}
Version: {VERSION}
Section: utils
Priority: optional
Architecture: {arch}
Maintainer: DedSec Project <https://github.com/dedsec1121fk/Android-Apps>
Depends: {depends}
Description: {description}
 Native DedSec Project desktop application (TEST).
"""
    write(root, "DEBIAN/control", control)
    output = target / f"{name}_{VERSION}_{arch}.deb"
    subprocess.run(["dpkg-deb", "--root-owner-group", "--build", str(root), str(output)], check=True)
    return output

def app_tree(root, key, en, el):
    name = package_name(key)
    args = "" if key == "suite" else " --app " + key
    write(root, "usr/bin/" + name,
          '#!/bin/sh\nexec ' + PREFIX + '/DedSecDesktop' + args + ' "$@"\n', True)
    write(root, "usr/share/applications/" + name + ".desktop",
          f"""[Desktop Entry]
Type=Application
Name={en}
Name[el]={el}
Exec={name}
Icon={name}
Terminal=false
Categories=Utility;
StartupNotify=true
StartupWMClass={name}
""")
    # Unique accessible icon; no external downloads or binary assets.
    symbol = {"suite":"DS","network":"NET","butsystem":"BS","connections":"CN",
              "deadmansswitch":"DM","server":"SV","devices":"DF","footprint":"FP",
              "webcreator":"WEB","phonespecs":"PC","fk":"FK","transfer":"TR","survival":"OSP","reader":"SRC","savior":"SAVE"}[key]
    write(root, "usr/share/icons/hicolor/scalable/apps/" + name + ".svg",
          f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="8" fill="#000"/><rect x="3" y="3" width="58" height="58" rx="7" fill="none" stroke="#c99ef1" stroke-width="2"/><text x="32" y="39" font-family="sans-serif" font-size="19" font-weight="bold" text-anchor="middle" fill="#c99ef1">{symbol}</text></svg>\n')

def build(folder, target):
    folder, target = folder.resolve(), target.resolve()
    if not (folder / "DedSecDesktop").is_file():
        raise FileNotFoundError("Frozen Linux executable required")
    check_linux_payload(folder)
    target.mkdir(parents=True, exist_ok=True)
    arch = subprocess.check_output(["dpkg", "--print-architecture"], text=True).strip()
    if arch not in {"amd64", "arm64"}:
        raise ValueError("Unsupported build architecture: " + arch)
    outputs = []
    with tempfile.TemporaryDirectory(prefix="dedsec-deb-") as temp:
        root = Path(temp)
        runtime = root / "runtime"
        shutil.copytree(folder, runtime / PREFIX.lstrip("/"), symlinks=True)
        outputs.append(build_deb(runtime, target, RUNTIME, arch, "DedSec Desktop shared runtime",
            "libc6 (>= 2.35), libx11-6, libxext6, libxcb1, libxrender1, libxft2, libfontconfig1, libfreetype6, libstdc++6, ca-certificates"))
        for key, en, el, kind in APPS:
            app = root / key
            app_tree(app, key, en, el)
            outputs.append(build_deb(app, target, package_name(key), "all", en.replace("—", "-"), RUNTIME + " (= " + VERSION + ")"))
    sums = "".join(hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name + "\n" for p in outputs)
    (target / "DEB-SHA256SUMS.txt").write_text(sums, encoding="ascii")
    return outputs

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--folder", type=Path, required=True)
    parser.add_argument("--target", type=Path, required=True)
    args = parser.parse_args()
    for artifact in build(args.folder, args.target):
        print(artifact)
