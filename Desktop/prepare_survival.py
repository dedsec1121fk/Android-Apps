#!/usr/bin/env python3
"""Stage the unmodified original Offline Survival desktop project from one public revision."""
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import tempfile

ROOT=Path(__file__).resolve().parents[1]
DEST=Path(__file__).resolve().parent/".generated"/"survival"
spec=importlib.util.spec_from_file_location("offline_sources", ROOT/".github/scripts/prepare-offline-firstparty.py")
source=importlib.util.module_from_spec(spec)
spec.loader.exec_module(source)

def stage():
    repo="Offline-Survival-Project"
    rev=source.revision(repo)
    with tempfile.TemporaryDirectory() as tmp:
        staged=source.fetch(repo,Path(tmp)/"survival",rev)
        names=("Offline Survival.py","Offline Survival Database.json","Offline Survival Reader.html","web/index.html","web/app.js")
        hashes={}
        for name in names:
            p=staged/name
            if not p.is_file() or p.stat().st_size==0:raise RuntimeError("Missing original "+name)
            hashes[name]=hashlib.sha256(p.read_bytes()).hexdigest()
        (staged/".dedsec-source.json").write_text(json.dumps({"revision":rev,"sha256":hashes},indent=2))
        DEST.parent.mkdir(parents=True,exist_ok=True)
        if DEST.exists():shutil.rmtree(DEST)
        shutil.copytree(staged,DEST)
        source.pack(staged,DEST.parent.parent/"survival-test-snapshot.zip")
        print("[PASS] Original desktop Survival files staged at",rev,flush=True)
def verify():
    data=json.loads((DEST/".dedsec-source.json").read_text())
    for name,digest in data["sha256"].items():
        if hashlib.sha256((DEST/name).read_bytes()).hexdigest()!=digest:raise RuntimeError("Survival source mismatch "+name)
    print("[PASS] Desktop Survival original source checksums",flush=True)
if __name__=="__main__":
    import sys
    if "--check" not in sys.argv:stage()
    verify()
