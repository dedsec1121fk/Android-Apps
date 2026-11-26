#!/usr/bin/env python3
"""Bundle exactly the public preservation controller's current repository/APK archive objects.
No credentials, private repositories, extraction, or live Wayback crawl."""
from pathlib import Path
import hashlib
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
def request(url):
    return urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"DedSec-Preservation-APK/1.0"}),timeout=90)
def download(url,path,limit):
    digest=hashlib.sha256();total=0
    with request(url) as response,path.open("wb") as out:
        while True:
            chunk=response.read(1024*1024)
            if not chunk:break
            total+=len(chunk)
            if total>limit:raise RuntimeError("Preservation archive exceeds storage budget")
            digest.update(chunk);out.write(chunk)
    if not total:raise RuntimeError("Empty archive object: "+url)
    return digest.hexdigest(),total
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
            for item,files in [(n,["current-working-tree.tar.gz"]) for n in ITEMS]+[("dedsec-project-apk-backups",APKS)]:
                url="https://archive.org/download/dedsec1121fk-"+item+"/"
                for meta in ["SHA256SUMS.txt","manifest.json"]:
                    path=work/meta;digest,size=download(url+meta,path,32*1024*1024)
                    total+=size
                    if total>LIMIT:raise RuntimeError("Archive exceeds total storage budget")
                    bundle.write(path,item+"/"+meta)
                expected=checksums(work/"SHA256SUMS.txt")
                for name in files:
                    if name not in expected:raise RuntimeError("Missing published checksum: "+item+"/"+name)
                    path=work/name;digest,size=download(url+name,path,LIMIT-total)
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
