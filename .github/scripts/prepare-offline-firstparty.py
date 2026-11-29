#!/usr/bin/env python3
"""Package pinned-at-build public website and Offline Survival source snapshots.
No credentials, private repositories, or external APKs are embedded.
"""
from pathlib import Path
import io
import hashlib
import json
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

def revision(name):
    request = urllib.request.Request(f"https://api.github.com/repos/dedsec1121fk/{name}/commits/main",
        headers={"User-Agent":"DedSec-Android-offline-build","Accept":"application/vnd.github+json"})
    with urllib.request.urlopen(request,timeout=30) as response:
        sha=json.loads(response.read(2*1024*1024))["sha"]
    if not re.fullmatch(r"[a-f0-9]{40}",sha):raise RuntimeError("Invalid public source revision")
    return sha

def git_blob(file):
    raw=file.read_bytes()
    return hashlib.sha1(("blob "+str(len(raw))+"\0").encode()+raw).hexdigest()

def fetch(name, directory, sha):
    url = f"https://codeload.github.com/dedsec1121fk/{name}/zip/{sha}"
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

# Modify only the disposable OFFLINE APK source and output directories,
# never the production website repository or deployed website.
ZYXEN_CREDIT = re.compile(
    rb'<p\b[^>]*>\s*<strong\b[^>]*\bdata-en=["\']Help By:["\'][^>]*>'
    rb'[^<]*</strong>\s*zyxen\.gr\s+Systems\s+Engineered\s*</p>',
    re.IGNORECASE,
)
LEGACY_AUDIT_LINE = re.compile(
    rb'(?m)^- Credits include .*?zyxen\.gr\s+Systems\s+Engineered.*(?:\r?\n|$)',
    re.IGNORECASE,
)
ENGLISH_METADATA_CREDIT = re.compile(
    rb'Help\s+By:?\s+zyxen\.gr\s+Systems\s+Engineered',
    re.IGNORECASE,
)
GREEK_METADATA_CREDITS = (
    "Βοήθεια zyxen.gr Systems Engineered".encode("utf-8"),
    "Βοήθεια από: zyxen.gr Systems Engineered".encode("utf-8"),
)

def sanitize_offline_credits(root: Path) -> None:
    """Remove the obsolete helper credit from pages AND generated search/LLM text.

    Run on fetched website SOURCE before generators run, and on the portable
    PUBLICATION afterwards. This ensures regenerated search indexes cannot
    reintroduce a credit that was removed from the displayed HTML.
    """
    pages = sorted(root.rglob("contact-credits.html"))
    if len(pages) < 2:
        raise RuntimeError("Both English and Greek offline Credits pages must be present")
    removed = 0
    touched = 0
    for page in pages:
        raw = page.read_bytes()
        clean, count = ZYXEN_CREDIT.subn(b"", raw)
        removed += count
        if b"zyxen" in clean.lower():
            raise RuntimeError(f"Unrecognized Zyxen reference in offline credit page: {page}")
        if clean != raw:
            page.write_bytes(clean)
            touched += 1

    # The production website publishes derived keyword indexes and LLM guides
    # containing copies of the now-removed credit. Sanitize only the temporary
    # APK snapshot, preserving the names and links of all other contributors.
    for file in root.rglob("*"):
        if not file.is_file() or file.suffix.lower() not in {
            ".html", ".htm", ".json", ".js", ".md", ".txt"
        }:
            continue
        raw = file.read_bytes()
        if b"zyxen" not in raw.lower():
            continue
        clean = LEGACY_AUDIT_LINE.sub(b"", raw)
        clean = ENGLISH_METADATA_CREDIT.sub(b"", clean)
        for phrase in GREEK_METADATA_CREDITS:
            clean = clean.replace(phrase, b"")
        if b"zyxen" in clean.lower():
            raise RuntimeError(f"Unrecognized Zyxen reference in offline APK content: {file}")
        if clean != raw:
            file.write_bytes(clean)
            touched += 1
    print(f"[OFFLINE CREDITS] {root.name}: removed {removed} visible helper entries, "
          f"sanitized {touched} offline files; production source unchanged", flush=True)

def adapt_offline_boot(publish):
    boot=publish/"assets/boot.js"
    source=boot.read_text(encoding="utf-8")
    # This WebView already serves all resources from a local ZIP. It has no
    # network service-worker origin and must never wait for PWA warming.
    anchor="if(!published){state.cache={ratio:1,status:'source'};return;}"
    if anchor not in source:raise RuntimeError("Website boot contract changed")
    source=source.replace(anchor,"if(location.hostname==='dedsec.offline'){state.cache={ratio:1,status:'embedded-zip'};return;}\n  "+anchor,1)
    source=source.replace("function failure(reason){if(done||failed)return;","function failure(reason){if(done||failed)return;if(location.hostname==='dedsec.offline'){state.errors.push(reason);dismiss('degraded');return;}",1)
    source=source.replace("if(root.dataset.accountEmbedded==='true')","if(location.hostname==='dedsec.offline')foreground=false;\nif(root.dataset.accountEmbedded==='true')",1)
    boot.write_text(source,encoding="utf-8")
    if "embedded-zip" not in boot.read_text():raise RuntimeError("Offline boot adaptation failed")
    print("[OFFLINE] Embedded startup bypasses PWA warming; normal browser boot untouched")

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
        website_revision=revision(REPOSITORIES["website"])
        website = fetch(REPOSITORIES["website"], scratch / "website", website_revision)
        sanitize_offline_credits(website / "DedSec-Project-Website")
        publish = website / ".offline-publish"
        subprocess.run(["python3", "scripts/build_portable_site.py", "--target", "main",
                        "--output", str(publish)], cwd=website, check=True, timeout=300)
        if not (publish / "index.html").is_file():
            raise RuntimeError("Website publication lacks index.html")
        sanitize_offline_credits(publish)
        adapt_offline_boot(publish)
        # Offline content is intentionally sanitized, so record the live site's
        # startup manifest version independently instead of comparing altered hashes.
        live_version=""
        try:
            request=urllib.request.Request("https://ded-sec.space/startup-manifest.json",headers={"User-Agent":"DedSec-Android-offline-build","Cache-Control":"no-cache"})
            with urllib.request.urlopen(request,timeout=15) as response:
                candidate=json.loads(response.read(2*1024*1024)).get("version","")
            if re.fullmatch(r"[a-f0-9]{24}",candidate):live_version=candidate
        except Exception as exc:
            print("[WEBSITE] live baseline unavailable:",type(exc).__name__,flush=True)
        (publish/".dedsec-source.json").write_text(json.dumps({"revision":website_revision,"liveVersionAtBuild":live_version}),encoding="utf-8")
        pack(publish, DEST / "dedsec_website_snapshot.zip")

        survival_revision=revision(REPOSITORIES["survival"])
        survival = fetch(REPOSITORIES["survival"], scratch / "survival", survival_revision)
        if not (survival / "Offline Survival.py").is_file():
            raise RuntimeError("Offline Survival source was not downloaded")
        if not (survival / "Offline Survival Database.json").is_file():
            raise RuntimeError("Offline Survival database is missing")
        if not (survival / "Offline Survival Reader.html").is_file():
            raise RuntimeError("Offline Survival bilingual Reader is missing")
        (survival/".dedsec-source.json").write_text(json.dumps({"revision":survival_revision,
            "databaseBlob":git_blob(survival/"Offline Survival Database.json"),
            "scriptBlob":git_blob(survival/"Offline Survival.py")}),encoding="utf-8")
        pack(survival, DEST / "dedsec_survival_snapshot.zip")

if __name__ == "__main__":
    main()
