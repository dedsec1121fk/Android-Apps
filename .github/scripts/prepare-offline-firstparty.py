#!/usr/bin/env python3
"""Package pinned-at-build public website and Offline Survival source snapshots.
No credentials, private repositories, or external APKs are embedded.
"""
from pathlib import Path
import io
import os
import shutil
import subprocess
import tempfile
import urllib.request
import zipfile
import re

ROOT = Path(__file__).resolve().parents[2]
DEST = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets"
MAX_ARCHIVE = 240 * 1024 * 1024
REPOSITORIES = {
    "website": "dedsec1121fk.github.io",
    "survival": "Offline-Survival-Project",
}

def fetch(name, directory):
    url = f"https://codeload.github.com/dedsec1121fk/{name}/zip/refs/heads/main"
    request = urllib.request.Request(url, headers={"User-Agent": "DedSec-Android-offline-build"})
    with urllib.request.urlopen(request, timeout=100) as response:
        data = response.read(MAX_ARCHIVE + 1)
    if len(data) > MAX_ARCHIVE:
        raise RuntimeError(f"Repository archive too large: {name}")
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for member in archive.infolist():
            parts = Path(member.filename).parts
            if len(parts) < 2 or member.is_dir():
                continue
            relative = Path(*parts[1:])
            if relative.is_absolute() or ".." in relative.parts:
                raise RuntimeError("Invalid archive entry")
            target = directory / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(member) as source, target.open("wb") as output:
                shutil.copyfileobj(source, output)
    return directory

# Remove only the Zyxen credit from the OFFLINE APK snapshot. The
# production website repository and its deployed pages remain untouched.
ZXY_CREDIT = re.compile(
    rb'<p\b[^>]*>\s*<strong\b[^>]*\bdata-en=["\']Help By:["\'][^>]*>'
    rb'[^<]*</strong>\s*zyxen\.gr\s+Systems\s+Engineered\s*</p>',
    re.IGNORECASE,
)

def sanitize_offline_credits(publish: Path) -> None:
    pages = sorted(publish.rglob("contact-credits.html"))
    if len(pages) < 2:
        raise RuntimeError("Both English and Greek offline Credits pages must be present")
    removed = 0
    for page in pages:
        html = page.read_bytes()
        cleaned, count = ZXY_CREDIT.subn(b"", html)
        if b"zyxen" in cleaned.lower():
            raise RuntimeError(f"Unrecognized Zyxen reference in offline credits: {page}")
        if count:
            page.write_bytes(cleaned)
            removed += count
    # Fail closed if future production-site changes place the credit in
    # another bundled HTML page: never silently reintroduce that attribution.
    for html_file in publish.rglob("*.html"):
        if b"zyxen" in html_file.read_bytes().lower():
            raise RuntimeError(f"Zyxen still appears in packaged offline HTML: {html_file}")
    print(f"[OFFLINE CREDITS] Removed {removed} legacy helper entries from "
          f"{len(pages)} packaged credits pages; production source unchanged")

def pack(source, output):
    files = 0
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as bundle:
        for file in sorted(source.rglob("*")):
            if not file.is_file() or ".git" in file.relative_to(source).parts:
                continue
            relative = file.relative_to(source)
            bundle.write(file, relative.as_posix())
            files += 1
    if files < 3:
        raise RuntimeError("Incomplete offline content package")
    print(f"[OFFLINE CONTENT] {output.name}: {files} files, {output.stat().st_size} bytes")

def main():
    DEST.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="dedsec-android-content-") as temp:
        scratch = Path(temp)
        website = fetch(REPOSITORIES["website"], scratch / "website")
        publish = website / ".offline-publish"
        subprocess.run(["python3", "scripts/build_portable_site.py", "--target", "main",
                        "--output", str(publish)], cwd=website, check=True, timeout=300)
        if not (publish / "index.html").is_file():
            raise RuntimeError("Website publication lacks index.html")
        sanitize_offline_credits(publish)
        pack(publish, DEST / "dedsec_website_snapshot.zip")

        survival = fetch(REPOSITORIES["survival"], scratch / "survival")
        if not (survival / "Offline Survival.py").is_file():
            raise RuntimeError("Offline Survival source was not downloaded")
        if not (survival / "Offline Survival Database.json").is_file():
            raise RuntimeError("Offline Survival database is missing")
        if not (survival / "Offline Survival Reader.html").is_file():
            raise RuntimeError("Offline Survival bilingual Reader is missing")
        pack(survival, DEST / "dedsec_survival_snapshot.zip")

if __name__ == "__main__":
    main()
