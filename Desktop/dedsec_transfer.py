#!/usr/bin/env python3
"""Portable, opt-in Windows/Linux file migration and application inventory.
Never copies passwords, sessions or protected application data automatically.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import sys
import time
import zipfile

FORMAT = "dedsec-desktop-transfer"
SCHEMA = 1
MAX_FILES = 100000
MAX_FILE = 8 * 1024**3
MAX_TOTAL = 24 * 1024**3
SENSITIVE = {
    ".ssh", ".gnupg", ".aws", ".azure", ".kube", ".docker",
    "google-chrome", "chrome", "chromium", "firefox", "keyrings",
    "credential", "credentials", "cookies", "login data",
    "tokens", "secrets", "wallet.dat", "id_rsa", "id_ed25519",
    "ntuser.dat", ".password-store",
}
SENSITIVE_EXT = {".pem", ".p12", ".pfx", ".key", ".kdbx"}

class TransferError(ValueError):
    pass

def is_sensitive(path: Path) -> bool:
    return any(p.casefold() in SENSITIVE for p in path.parts) or path.suffix.casefold() in SENSITIVE_EXT

def safe_name(text: str) -> str:
    value = re.sub(r"[^\w .()_-]+", "_", text, flags=re.UNICODE).strip(" .")
    return (value[:100] or "item")

def inventory() -> dict:
    commands = ([["winget", "list", "--disable-interactivity"]]
                if sys.platform == "win32"
                else [["dpkg-query", "-W"], ["rpm", "-qa"],
                      ["flatpak", "list", "--app", "--columns=application"]])
    results = {}
    for args in commands:
        if not shutil.which(args[0]):
            continue
        try:
            p = subprocess.run(args, capture_output=True, text=True, errors="replace",
                               timeout=15, check=False)
            if p.returncode == 0:
                results[args[0]] = p.stdout[:500_000]
        except (OSError, subprocess.TimeoutExpired):
            pass
    return {"system": sys.platform, "tools": results,
            "note": "List only: install compatible software manually."}

def source_files(sources):
    seen = set()
    for index, source in enumerate(sources, 1):
        path = Path(source).expanduser().absolute()
        if not path.exists() or path.is_symlink() or is_sensitive(path):
            raise TransferError(f"Missing, symlinked or sensitive source: {path}")
        name = f"files/{index:03d}-{safe_name(path.name)}"
        if path.is_file():
            if path not in seen:
                seen.add(path)
                yield path, name
        elif path.is_dir():
            for root, dirs, files in os.walk(path, followlinks=False):
                base = Path(root)
                dirs[:] = sorted(x for x in dirs if not (base/x).is_symlink()
                                 and not is_sensitive(base/x))
                for entry in sorted(files):
                    f = base / entry
                    if f.is_symlink() or not f.is_file() or is_sensitive(f) or f in seen:
                        continue
                    seen.add(f)
                    yield f, name + "/" + "/".join(f.relative_to(path).parts)
        else:
            raise TransferError("Unsupported file type")

def export_archive(sources, destination, include_inventory=True):
    dest = Path(destination).expanduser().absolute()
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists() or dest.is_symlink():
        raise FileExistsError("Archive exists: refusing overwrite")
    sources = [Path(x).expanduser().absolute() for x in sources]
    if any(src == dest or (src.is_dir() and dest.is_relative_to(src)) for src in sources):
        raise TransferError("Do not save the archive inside the selected source")
    manifest = {"format": FORMAT, "schema": SCHEMA, "created_unix": int(time.time()),
                "files": [], "inventory": inventory() if include_inventory else {},
                "warning": "Not encrypted. No passwords or private account sessions."}
    total = 0
    try:
        with zipfile.ZipFile(dest, "x", compression=zipfile.ZIP_DEFLATED,
                             compresslevel=5, allowZip64=True) as bundle:
            for file, name in source_files(sources):
                if len(manifest["files"]) >= MAX_FILES:
                    raise TransferError("Too many files")
                size = file.stat().st_size
                total += size
                if size > MAX_FILE or total > MAX_TOTAL:
                    raise TransferError("Archive size exceeds safe limits")
                digest = hashlib.sha256()
                with file.open("rb") as source, bundle.open(name, "w", force_zip64=True) as target:
                    while data := source.read(1024*1024):
                        digest.update(data)
                        target.write(data)
                manifest["files"].append({"entry": name, "bytes": size,
                                          "sha256": digest.hexdigest()})
            manifest["total_bytes"] = total
            bundle.writestr("manifest.json", json.dumps(
                manifest, indent=2, ensure_ascii=False))
        return manifest
    except BaseException:
        dest.unlink(missing_ok=True)
        raise

def safe_entry(name: str) -> Path:
    if not isinstance(name, str) or "\\" in name or "\0" in name or name.startswith("/"):
        raise TransferError("Unsafe ZIP entry")
    parts = PurePosixPath(name).parts
    if len(parts) < 2 or parts[0] != "files" or any(
        p in (".", "..", "") or ":" in p for p in parts
    ):
        raise TransferError("Unexpected archive path")
    path = Path(*parts)
    if is_sensitive(path):
        raise TransferError("Archive includes credential-sensitive path")
    return path

def inspect_archive(archive_path):
    source = Path(archive_path)
    if not source.is_file() or source.is_symlink():
        raise TransferError("Archive must be a regular file")
    try:
        with zipfile.ZipFile(source) as bundle:
            entries = bundle.infolist()
            if "manifest.json" not in bundle.namelist():
                raise TransferError("Transfer manifest missing")
            if bundle.getinfo("manifest.json").file_size > 2*1024*1024:
                raise TransferError("Manifest exceeds limit")
            manifest = json.loads(bundle.read("manifest.json"))
            if manifest.get("format") != FORMAT or manifest.get("schema") != SCHEMA:
                raise TransferError("Wrong archive format")
            files = manifest.get("files")
            if not isinstance(files, list) or len(files) > MAX_FILES:
                raise TransferError("Invalid file index")
            if len(entries) != len(files) + 1:
                raise TransferError("Unexpected or duplicate ZIP entries")
            total = 0
            names = set()
            for item in files:
                if not isinstance(item, dict):
                    raise TransferError("Malformed metadata")
                name, size, digest = (item.get("entry"), item.get("bytes"),
                                       item.get("sha256"))
                safe_entry(name)
                if name in names:
                    raise TransferError("Duplicate ZIP path")
                names.add(name)
                try:
                    info = bundle.getinfo(name)
                except KeyError as exc:
                    raise TransferError("Missing ZIP member") from exc
                mode = info.external_attr >> 16
                if info.is_dir() or stat.S_ISLNK(mode):
                    raise TransferError("Symbolic link or directory in ZIP")
                if (type(size) is not int or size < 0 or size > MAX_FILE
                    or size != info.file_size or not isinstance(digest, str)
                    or not re.fullmatch(r"[a-f0-9]{64}", digest)):
                    raise TransferError("File metadata mismatch")
                total += size
                if total > MAX_TOTAL:
                    raise TransferError("ZIP larger than allowed")
            return manifest
    except (zipfile.BadZipFile, json.JSONDecodeError) as exc:
        raise TransferError(f"Invalid archive: {exc}") from exc

def import_archive(archive_path, destination):
    manifest = inspect_archive(archive_path)
    root = Path(destination).expanduser().absolute()
    root.mkdir(parents=True, exist_ok=True)
    if root.is_symlink():
        raise TransferError("Destination must not be a symlink")
    root = root.resolve()
    for item in manifest["files"]:
        path = root / safe_entry(item["entry"])
        if not path.resolve().is_relative_to(root) or path.exists() or path.is_symlink():
            raise TransferError(f"Unsafe or existing destination: {path}")
    created = []
    try:
        with zipfile.ZipFile(archive_path) as bundle:
            for item in manifest["files"]:
                path = root / safe_entry(item["entry"])
                path.parent.mkdir(parents=True, exist_ok=True)
                if not path.parent.resolve().is_relative_to(root):
                    raise TransferError("Destination path changed")
                total = 0
                digest = hashlib.sha256()
                with bundle.open(item["entry"]) as source, path.open("xb") as target:
                    created.append(path)
                    while data := source.read(1024*1024):
                        total += len(data)
                        if total > item["bytes"] or total > MAX_FILE:
                            raise TransferError("ZIP entry exceeds its declared size")
                        digest.update(data)
                        target.write(data)
                if total != item["bytes"] or digest.hexdigest() != item["sha256"]:
                    raise TransferError("Content checksum mismatch")
        return {"restored_files": len(created), "folder": str(root),
                "inventory": manifest.get("inventory", {})}
    except BaseException:
        for file in reversed(created):
            file.unlink(missing_ok=True)
        raise

def main(argv=None):
    parser = argparse.ArgumentParser(description="DedSec Transfer / Windows & Linux")
    parser.add_argument("action", choices=["export", "import", "inspect"])
    parser.add_argument("archive", type=Path)
    parser.add_argument("sources", type=Path, nargs="*")
    parser.add_argument("--to", type=Path)
    args = parser.parse_args(argv)
    try:
        if args.action == "export":
            result = export_archive(args.sources, args.archive)
        elif args.action == "inspect":
            result = inspect_archive(args.archive)
        else:
            if args.to is None:
                parser.error("import requires --to DESTINATION")
            result = import_archive(args.archive, args.to)
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return 0
    except (OSError, ValueError) as exc:
        print(f"DedSec Transfer: {exc}", file=sys.stderr)
        return 1

if __name__ == "__main__":
    raise SystemExit(main())
