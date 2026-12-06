#!/usr/bin/env python3
"""Verify the full archive asset was packaged byte-for-byte, without loading it into RAM."""
import hashlib,json,sys,tarfile,zipfile
from launcher_backup_sources import verify_full_archive
from pathlib import Path
def digest(stream):
    h=hashlib.sha256()
    for chunk in iter(lambda:stream.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()
apk,source=map(Path,sys.argv[1:3])
with zipfile.ZipFile(source) as z:
    index=json.loads(z.read("PRESERVATION.json"))
    objects=index["objects"]
    assert len(objects)==13 and len({o["path"] for o in objects})==13
    excluded={"pocket-ai-repository-snapshots","dedsec-project-backup-repository-snapshots","dedsec-website-mirror-repository-snapshots","corrupted-files-project-repository-snapshots"}
    assert not any(n.split("/")[0] in excluded for n in z.namelist())
    assert any(o["path"]=="dedsec-project-repository-snapshots/current-working-tree.tar.gz" for o in objects)
    tree=json.loads(z.read('dedsec-project-repository-snapshots/tracked-tree.json'))
    with z.open('dedsec-project-repository-snapshots/current-working-tree.tar.gz') as stream:
        count=verify_full_archive(stream,tree)
    print('[PASS] Every tracked main repository entry verified:',count)
    for o in objects:
        assert z.getinfo(o["path"]).file_size==o["bytes"],o["path"]
        with z.open(o["path"]) as stream:
            assert digest(stream)==o["sha256"],o["path"]
with source.open("rb") as stream:expected=digest(stream)
with zipfile.ZipFile(apk) as z:
    item=z.getinfo("assets/save_dedsec_project.zip")
    assert item.file_size==source.stat().st_size
    with z.open(item) as stream:assert digest(stream)==expected
print("[PASS] Complete 13-object preservation ZIP packaged unchanged:",source.stat().st_size,"bytes")
