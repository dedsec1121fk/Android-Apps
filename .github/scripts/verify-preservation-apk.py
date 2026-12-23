#!/usr/bin/env python3
"""Verify the full archive asset was packaged byte-for-byte, without loading it into RAM."""
import hashlib,json,sys,tarfile,zipfile
from launcher_backup_sources import verify_full_archive
from pathlib import Path
def report_size(archive, total):
    """Report download bytes without reading multi-hundred-MB payloads again."""
    entries = archive.infolist()
    groups = {}
    for entry in entries:
        parts = entry.filename.split("/")
        key = "/".join(parts[:2]) if len(parts) > 2 else parts[0]
        groups[key] = groups.get(key, 0) + entry.compress_size
    overhead = total - sum(groups.values())
    print("[APK SIZE] bytes", total, "ZIP headers, signing and padding", overhead)
    for name, size in sorted(groups.items(), key=lambda pair: -pair[1])[:20]:
        print("[APK SIZE] group", size, json.dumps(name))
    for entry in sorted(entries, key=lambda e: -e.compress_size)[:15]:
        print("[APK SIZE] entry", entry.compress_size, json.dumps(entry.filename))
    return groups, overhead

def digest(stream):
    h=hashlib.sha256()
    for chunk in iter(lambda:stream.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()
apk,source=map(Path,sys.argv[1:3])
with zipfile.ZipFile(source) as z:
    index=json.loads(z.read("PRESERVATION.json"))
    objects=index["objects"]
    sources={"dedsec-project-repository-snapshots","dedsec-website-snapshots",
             "github-profile-repository-snapshots","praying-project-repository-snapshots"}
    paths={name+"/current-working-tree.tar.gz" for name in sources}
    assert len(objects)==4 and {o["path"] for o in objects}==paths
    allowed=paths | {"README.txt","PRESERVATION.json","dedsec-project-repository-snapshots/tracked-tree.json"}
    allowed.update(name+"/"+meta for name in sources for meta in ("manifest.json","SHA256SUMS.txt"))
    assert set(z.namelist())==allowed and len(z.namelist())==len(allowed)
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
    report_size(z, apk.stat().st_size)
    rows=json.loads(z.read("assets/preservation-index.json"))
    assert len(rows)==4 and {row["path"] for row in rows}==paths
    with source.open("rb") as stream:
        for row in rows:
            stream.seek(row["offset"])
            obj=next(o for o in objects if o["path"]==row["path"])
            assert row["length"]==obj["bytes"]
            remaining=row["length"]
            h=hashlib.sha256()
            while remaining:
                chunk=stream.read(min(remaining,1024*1024))
                assert chunk
                h.update(chunk)
                remaining-=len(chunk)
            assert h.hexdigest()==obj["sha256"]
    item=z.getinfo("assets/save_dedsec_project.zip")
    assert item.file_size==source.stat().st_size
    with z.open(item) as stream:assert digest(stream)==expected
print("[PASS] Complete four-source preservation ZIP packaged unchanged:",source.stat().st_size,"bytes")
