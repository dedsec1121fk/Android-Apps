#!/usr/bin/env python3
"""Stage a version-pinned upstream release without executing any of its code."""
import hashlib
import io
import json
import os
import pathlib
import re
import urllib.parse
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/explorer/src/main/assets/root_catalog"
REPO = "bindhosts/bindhosts"
TAG = "v2.1.5"
COMMIT = "d3736af7105a476aaf2ab466ec7fa7ee2e138a03"
NAME = "bindhosts.zip"
MAX = 32 * 1024 * 1024

def fetch(url, limit):
    request = urllib.request.Request(url, headers={"User-Agent": "DedSec-Root-Catalog-Build", "Accept": "application/vnd.github+json"})
    token = os.environ.get("GH_TOKEN")
    if token and urllib.parse.urlsplit(url).netloc == "api.github.com":
        request.add_unredirected_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(request, timeout=30) as reply:
        data = reply.read(limit + 1)
    if len(data) > limit:
        raise ValueError("Upstream response exceeds limit")
    return data

OUT.mkdir(parents=True, exist_ok=True)
for old in ("bindhosts.zip", "bindhosts.json", "bindhosts-LICENSE.txt"):
    (OUT / old).unlink(missing_ok=True)

# Check the immutable revision before accepting the named release asset.
commit = json.loads(fetch(f"https://api.github.com/repos/{REPO}/commits/{TAG}", 2 * 1024 * 1024))
if commit.get("sha") != COMMIT:
    raise SystemExit("bindhosts tag does not resolve to the reviewed revision")
release = json.loads(fetch(f"https://api.github.com/repos/{REPO}/releases/tags/{TAG}", 2 * 1024 * 1024))
assets = [a for a in release.get("assets", []) if a.get("name") == NAME]
if len(assets) != 1:
    raise SystemExit("Expected exactly one bindhosts.zip release asset")
asset = assets[0]
digest = asset.get("digest") or ""
url = f"https://github.com/{REPO}/releases/download/{TAG}/{NAME}"
if asset.get("browser_download_url") != url or not re.fullmatch(r"sha256:[0-9a-f]{64}", digest):
    raise SystemExit("Upstream release does not provide a verifiable SHA-256 digest")
data = fetch(url, MAX)
if len(data) != asset.get("size") or hashlib.sha256(data).hexdigest() != digest[7:]:
    raise SystemExit("bindhosts release digest or size mismatch")
with zipfile.ZipFile(io.BytesIO(data)) as archive:
    names = archive.namelist()
    if len(names) != len(set(names)) or len(names) > 20000:
        raise SystemExit("Unexpected bindhosts ZIP directory")
    for name in names:
        if name.startswith("/") or "\\" in name or ".." in name.split("/"):
            raise SystemExit("Unsafe bindhosts ZIP path")
    meta = archive.getinfo("module.prop")
    if meta.file_size > 65536:
        raise SystemExit("Oversized module metadata")
    props = dict(line.split("=", 1) for line in archive.read(meta).decode().splitlines() if "=" in line and not line.startswith("#"))
    if props.get("id") != "bindhosts":
        raise SystemExit("Unexpected bindhosts module id")
license_data = fetch(f"https://raw.githubusercontent.com/{REPO}/{COMMIT}/LICENSE", 65536)
blob = b"blob " + str(len(license_data)).encode() + b"\0" + license_data
if hashlib.sha1(blob).hexdigest() != "5c93f45654687732c6b9b568186deb766f78a81c":
    raise SystemExit("License blob mismatch")
(OUT / NAME).write_bytes(data)
(OUT / "bindhosts-LICENSE.txt").write_bytes(license_data)
(OUT / "bindhosts.json").write_text(json.dumps({
    "name": NAME, "version": TAG, "source": url, "commit": COMMIT,
    "sha256": digest[7:], "size": len(data), "license": "WTFPL-2.0",
    "license_file": "bindhosts-LICENSE.txt", "installation": "Manual Magisk installation only"
}, indent=2) + "\n")
print(f"[PASS] Bundled original bindhosts {TAG}, {len(data)} bytes, SHA-256 {digest[7:]}, license verified")
