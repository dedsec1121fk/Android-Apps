#!/usr/bin/env python3
"""Bundle the selected public preservation repository snapshots.
No credentials, private repositories, extraction, or live Wayback crawl."""
from pathlib import Path
import hashlib
import http.client
import os
import shutil
import struct
import subprocess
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
"dedsec-project-repository-snapshots",
"dedsec-website-snapshots",
"github-profile-repository-snapshots",
"praying-project-repository-snapshots",
]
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

def download(url,path,limit,expected=None,attempts=6):
    # Cache only payloads with a known, validated digest. Metadata is refreshed
    # each run; never silently omit an object.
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
    for attempt in range(1,attempts+1):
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
            if attempt==attempts:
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
def write_download_index(bundle_path, inventory, destination):
    rows = []
    with zipfile.ZipFile(bundle_path) as bundle, bundle_path.open("rb") as stream:
        for record in inventory:
            path = record["path"]
            info = bundle.getinfo(path)
            stream.seek(info.header_offset)
            header = stream.read(30)
            if header[:4] != b"PK\x03\x04" or info.compress_type != zipfile.ZIP_STORED:
                raise ValueError(f"Expected a stored preservation member: {path}")
            name_length, extra_length = struct.unpack_from("<HH", header, 26)
            offset = stream.tell() + name_length + extra_length
            rows.append({"path": path, "offset": offset, "length": info.file_size})
    destination.write_text(json.dumps(rows), encoding="utf-8")

def main():
    DEST.parent.mkdir(parents=True,exist_ok=True)
    partial=DEST.with_suffix(".zip.part")
    total=0;inventory=[]
    try:
        with tempfile.TemporaryDirectory(prefix="dedsec-preservation-") as tmp,zipfile.ZipFile(partial,"w",compression=zipfile.ZIP_STORED,allowZip64=True) as bundle:
            work=Path(tmp)
            for item,files in [(n,["current-working-tree.tar.gz"]) for n in ITEMS]:
                if item=="dedsec-project-repository-snapshots":
                    # Never reuse a stale Internet Archive working tree for the
                    # main public project. Pin the current GitHub revision.
                    output=subprocess.check_output(
                        ["git","ls-remote","--exit-code","https://github.com/dedsec1121fk/DedSec-Project.git","refs/heads/main"],
                        text=True,timeout=90)
                    revision=output.split()[0]
                    if not re.fullmatch(r"[a-f0-9]{40}",revision):
                        raise RuntimeError("Invalid DedSec revision")
                    name="current-working-tree.tar.gz"
                    url="https://codeload.github.com/dedsec1121fk/DedSec-Project/tar.gz/"+revision
                    path=work/name
                    digest,size=download(url,path,LIMIT-total)
                    from launcher_backup_sources import tracked_tree, verify_full_archive
                    expected_tree=tracked_tree(revision)
                    with path.open('rb') as source:
                        count=verify_full_archive(source,expected_tree)
                    print('[PASS] Full tracked main repository:',count,'entries',flush=True)
                    bundle.writestr(item+'/tracked-tree.json',json.dumps(expected_tree,ensure_ascii=True,sort_keys=True))
                    total+=size;bundle.write(path,item+"/"+name);path.unlink()
                    bundle.writestr(item+"/SHA256SUMS.txt",f"{digest}  {name}\n")
                    bundle.writestr(item+"/manifest.json",json.dumps({"schema_version":1,"repository":"dedsec1121fk/DedSec-Project","revision":revision,"source_url":url,"files":{name:{"sha256":digest,"size":size}},"note":"Complete tracked working tree from the pinned GitHub revision; no file filtering. Git history and separate release assets are not included."},indent=2))
                    inventory.append({"path":item+"/"+name,"sha256":digest,"bytes":size,"source":url,"revision":revision})
                    print("[PRESERVED] latest DedSec source",revision,size,flush=True)
                    continue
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
            bundle.writestr("README.txt","Complete pinned DedSec GitHub working tree, archived snapshots of the website, dedsec1121fk profile and Praying Project. No Git history or live Wayback captures. GitHub Release binaries are separate, to avoid embedding the launcher within its own archive. Extract the nested archives only on demand.\n")
        if len(inventory)!=4 or {row["path"] for row in inventory}!={name+"/current-working-tree.tar.gz" for name in ITEMS}:raise RuntimeError("Incomplete preservation set")
        with zipfile.ZipFile(partial) as z:
            if z.testzip() is not None:raise RuntimeError("ZIP CRC verification failed")
        write_download_index(partial, inventory, DEST.with_name("preservation-index.json"))
        partial.replace(DEST)
    finally:
        partial.unlink(missing_ok=True)
if __name__=="__main__":main()
