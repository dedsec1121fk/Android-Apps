#!/usr/bin/env python3
"""Bundle exactly the public preservation controller's current repository/APK archive objects.
No credentials, private repositories, extraction, or live Wayback crawl."""
from pathlib import Path
import hashlib
import http.client
import os
import shutil
import time
import urllib.error
import json
import re
import tempfile
import urllib.request
import zipfile
from datetime import datetime, timezone

ROOT=Path(__file__).resolve().parents[2]
DEST=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/save_dedsec_project.zip"
ITEMS=[
"dedsec-project-repository-snapshots","dedsec-project-backup-repository-snapshots",
"dedsec-website-snapshots","dedsec-website-mirror-repository-snapshots",
"github-profile-repository-snapshots","corrupted-files-project-repository-snapshots",
"pocket-ai-repository-snapshots","praying-project-repository-snapshots",
"offline-survival-project-repository-snapshots","hacking-guide-project-repository-snapshots",
"language-project-repository-snapshots","ghost-project-repository-snapshots",
"save-dedsec-project-repository-snapshots"]
APKS=["F-Droid.apk","Termux.apk","Termux_API.apk","Termux_Styling.apk"]
LIMIT=1536*1024*1024
CACHE=Path(os.environ.get('DEDSEC_PRESERVATION_CACHE', str(ROOT/'.cache/dedsec-preservation-v2')))
RETRYABLE={408,425,429,500,502,503,504}
def request(url):
    return urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"DedSec-Preservation-APK/1.0"}),timeout=90)
def hash_file(path,limit):
    digest=hashlib.sha256();size=0
    with path.open("rb") as source:
        for chunk in iter(lambda:source.read(1024*1024),b""):
            size+=len(chunk)
            if size>limit:raise RuntimeError("Preservation archive exceeds storage budget")
            digest.update(chunk)
    return digest.hexdigest(),size

def download(url,path,limit,expected=None):
    # Cache only payloads with a known, validated digest. Metadata is refreshed
    # each run; never substitute a different APK or silently omit an object.
    cached=CACHE/expected if expected else None
    if cached is not None and cached.is_file():
        try:
            digest,size=hash_file(cached,limit)
            if digest==expected and size:
                shutil.copyfile(cached,path)
                print("[CACHE HIT]",url,size,flush=True)
                return digest,size
            cached.unlink()
        except OSError:
            pass
    for attempt in range(1,7):
        digest=hashlib.sha256();total=0
        try:
            print("[DOWNLOAD]",url,"attempt",attempt,flush=True)
            with request(url) as response,path.open("wb") as out:
                declared=response.headers.get("Content-Length")
                if declared and int(declared)>limit:
                    raise RuntimeError("Preservation archive exceeds storage budget")
                while True:
                    chunk=response.read(1024*1024)
                    if not chunk:break
                    total+=len(chunk)
                    if total>limit:raise RuntimeError("Preservation archive exceeds storage budget")
                    digest.update(chunk);out.write(chunk)
                if declared and total!=int(declared):
                    raise OSError("Incomplete response")
            actual=digest.hexdigest()
            if not total or (expected and actual!=expected):
                raise OSError("Empty response or SHA-256 mismatch")
            if cached is not None:
                CACHE.mkdir(parents=True,exist_ok=True)
                temp=cached.with_suffix(".part")
                shutil.copyfile(path,temp)
                temp.replace(cached)
            return actual,total
        except (urllib.error.URLError,OSError,http.client.HTTPException) as error:
            path.unlink(missing_ok=True)
            if isinstance(error,urllib.error.HTTPError) and error.code not in RETRYABLE:
                raise RuntimeError("Archive download failed: "+url) from error
            if attempt==6:
                raise RuntimeError("Archive download exhausted retries: "+url) from error
            delay=min(90,5*(2**(attempt-1)))
            if isinstance(error,urllib.error.HTTPError):
                retry_after=error.headers.get("Retry-After","")
                if retry_after.isdigit():delay=min(120,max(delay,int(retry_after)))
            print("[RETRY]",url,str(error),"delay",delay,flush=True)
            time.sleep(delay)

def checksums(path):
    entries={}
    for line in path.read_text(encoding="utf-8").splitlines():
        m=re.fullmatch(r"([0-9a-fA-F]{64})\s+\*?(.+)",line.strip())
        if m:entries[m[2].removeprefix("./")]=m[1].lower()
    return entries
def main():
    DEST.parent.mkdir(parents=True,exist_ok=True)
    partial=DEST.with_suffix(".zip.part")
    total=0;inventory=[]
    try:
        with tempfile.TemporaryDirectory(prefix="dedsec-preservation-") as tmp,zipfile.ZipFile(partial,"w",compression=zipfile.ZIP_STORED,allowZip64=True) as bundle:
            work=Path(tmp)
            for item,files in [("dedsec-project-apk-backups",APKS)]+[(n,["current-working-tree.tar.gz"]) for n in ITEMS]:
                url="https://archive.org/download/dedsec1121fk-"+item+"/"
                for meta in ["SHA256SUMS.txt","manifest.json"]:
                    path=work/meta;digest,size=download(url+meta,path,32*1024*1024)
                    total+=size
                    if total>LIMIT:raise RuntimeError("Archive exceeds total storage budget")
                    bundle.write(path,item+"/"+meta)
                expected=checksums(work/"SHA256SUMS.txt")
                for name in files:
                    if name not in expected:raise RuntimeError("Missing published checksum: "+item+"/"+name)
                    path=work/name;digest,size=download(url+name,path,LIMIT-total,expected[name])
                    if digest!=expected[name]:raise RuntimeError("Checksum mismatch: "+item+"/"+name)
                    total+=size;bundle.write(path,item+"/"+name);path.unlink()
                    inventory.append({"path":item+"/"+name,"sha256":digest,"bytes":size,"source":url+name})
                    print("[PRESERVED]",item,name,size,flush=True)
            bundle.writestr("PRESERVATION.json",json.dumps({"source":"https://github.com/dedsec1121fk/Save-DedSec-Project","built_at":datetime.now(timezone.utc).isoformat(),"objects":inventory},indent=2))
            bundle.writestr("README.txt","Current working-tree snapshots and APK dependencies; no Git history or live Wayback captures. Extract the nested archives only on demand.\n")
        if len(inventory)!=17:raise RuntimeError("Incomplete preservation set")
        with zipfile.ZipFile(partial) as z:
            if z.testzip() is not None:raise RuntimeError("ZIP CRC verification failed")
        partial.replace(DEST)
    finally:
        partial.unlink(missing_ok=True)
if __name__=="__main__":main()
