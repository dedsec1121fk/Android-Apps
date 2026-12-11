#!/usr/bin/env python3
"""Stage original, first-party Python engines for Windows/Linux desktop builds.

Never unpacks arbitrary files from ZIPs, mutates Android sources or fetches code
from the network. Only the explicitly declared engines are staged.
"""
from __future__ import annotations
import argparse
import base64
import hashlib
import io
import json
from pathlib import Path
import re
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[1]
DEST = Path(__file__).resolve().parent / ".generated"
PROJECTS = ROOT / "Python-to-APK-AI-Toolkit" / "projects"

ENGINES = {
    "butsystem": ("ButSystem", "app/src/main/python/ButSystem.py", "butsystem.py"),
    "connections": ("Connections", "app/src/main/python/connections_core.py", "connections_core.py"),
    "server": ("DedSecsServer", "app/src/main/python/dedsec_server_core.py", "dedsec_server_core.py"),
    "footprint": ("DigitalFootprintFinder", "app/src/main/python/digital_footprint_core.py", "digital_footprint_core.py"),
    "deadmansswitch": ("DeadMansSwitch", "app/src/main/python/dead_switch_core.py", "dead_switch_core.py"),
}

def _read_archive(folder: Path, name: str) -> zipfile.ZipFile:
    stem = name + "-Android-Source.zip.b64"
    single = folder / stem
    chunks = sorted(folder.glob(stem + ".part*"))
    if single.exists() and chunks:
        raise ValueError("Ambiguous source archive: " + name)
    if single.exists():
        encoded = single.read_text(encoding="ascii")
    else:
        if not chunks:
            raise FileNotFoundError("Original source archive missing: " + name)
        numbers = [int(p.name.rsplit("part", 1)[-1]) for p in chunks]
        if numbers != list(range(len(chunks))):
            raise ValueError("Missing or duplicated archive chunk: " + name)
        encoded = "".join(p.read_text(encoding="ascii") for p in chunks)
    raw = base64.b64decode(re.sub(r"\s+", "", encoded), validate=True)
    return zipfile.ZipFile(io.BytesIO(raw))

def adapt_engine(key: str, raw: bytes, member: str) -> str:
    source_text = raw.decode("utf-8-sig")
    compile(source_text, member, "exec")
    # Connections spawns its own server interpreter. A frozen desktop
    # launcher must re-enter the same executable with explicit arguments.
    if key == "connections":
        old = 'cmd = [sys.executable, __file__, "--server"]'
        replacement = ('cmd = ([sys.executable, "--core-app", "connections", "--server"] '
                       'if getattr(sys, "frozen", False) '
                       'else [sys.executable, __file__, "--server"])')
        if source_text.count(old) != 1:
            raise ValueError("Connections server bootstrap changed; review before packaging")
        source_text = source_text.replace(old, replacement)
        compile(source_text, member, "exec")
    return source_text

def stage(destination: Path = DEST, root: Path = ROOT) -> dict:
    destination.mkdir(parents=True, exist_ok=True)
    inventory = {}
    for key, (project, member, filename) in ENGINES.items():
        folder = root / "Python-to-APK-AI-Toolkit" / "projects" / project
        if key == "butsystem":
            source = folder / member
            raw = source.read_bytes()
        else:
            with _read_archive(folder, project) as archive:
                if member not in archive.namelist():
                    raise ValueError(f"{project} lacks {member}")
                entry = archive.getinfo(member)
                if entry.file_size > 4_000_000 or entry.is_dir():
                    raise ValueError("Invalid original Python engine")
                raw = archive.read(member)
        source_text = adapt_engine(key, raw, member)
        target = destination / filename
        target.write_text(source_text, encoding="utf-8")
        inventory[key] = {
            "source": f"{project}/{member}",
            "file": filename,
            "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
            "original_sha256": hashlib.sha256(raw).hexdigest(),
            "adaptation": "frozen Connections process bootstrap" if key=="connections" else "UTF-8 source staging",
            "bytes": target.stat().st_size,
        }
    (destination / "inventory.json").write_text(
        json.dumps({"schema": 1, "engines": inventory}, indent=2) + "\n",
        encoding="utf-8",
    )
    return inventory

def verify(destination: Path = DEST, root: Path | None = None) -> list[str]:
    inventory_file = destination / "inventory.json"
    if not inventory_file.is_file():
        return ["No prepared engines; run prepare_desktop.py first"]
    try:
        data = json.loads(inventory_file.read_text(encoding="utf-8"))
    except (ValueError, OSError) as exc:
        return [str(exc)]
    issues = []
    if set(data.get("engines", {})) != set(ENGINES):
        issues.append("Missing or additional desktop engines")
    for key, engine in data.get("engines", {}).items():
        if key not in ENGINES:
            continue
        name = engine.get("file", "")
        if name != ENGINES[key][2]:
            issues.append(key + ": unexpected engine path")
            continue
        path = destination / name
        if not path.is_file():
            issues.append(key + ": missing file")
            continue
        try:
            compile(path.read_bytes(), str(path), "exec")
        except (SyntaxError, UnicodeError) as exc:
            issues.append(key + ": invalid Python: " + str(exc))
        if hashlib.sha256(path.read_bytes()).hexdigest() != engine.get("sha256"):
            issues.append(key + ": SHA256 mismatch")
        if root is not None:
            project,member,_=ENGINES[key]
            folder=root/"Python-to-APK-AI-Toolkit"/"projects"/project
            try:
                if key=="butsystem":raw=(folder/member).read_bytes()
                else:
                    with _read_archive(folder,project) as archive:raw=archive.read(member)
                if hashlib.sha256(raw).hexdigest()!=engine.get("original_sha256"):
                    issues.append(key+": original source SHA256 mismatch")
                if path.read_text(encoding="utf-8")!=adapt_engine(key,raw,member):
                    issues.append(key+": staged code differs from expected source adaptation")
            except (OSError,ValueError,KeyError,zipfile.BadZipFile) as exc:
                issues.append(key+": original source verification failed: "+str(exc))
    return issues

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    if not args.check:
        import shutil
        import subprocess
        import sys
        staged = stage()
        shutil.copyfile(ROOT / "Android Savior.py", DEST / "Android Savior.py")
        shutil.copyfile(PROJECTS / "AndroidAppLauncher/app/src/main/python/fk_chatgpt.py", DEST / "fk_chatgpt.py")
        reader = PROJECTS / "AndroidAppLauncher" / "reader" / "build_reader.py"
        subprocess.run([sys.executable, str(reader), str(DEST)], check=True)
        print("Staged", len(staged), "original Python engines")
    problems = verify(root=ROOT)
    if problems:
        for issue in problems:
            print("FAIL:", issue)
        raise SystemExit(1)
    print("PASS: original engine staging, syntax and SHA256")
