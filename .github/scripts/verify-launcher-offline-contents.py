#!/usr/bin/env python3
"""Check that the signed launcher APK truly embeds each exact original companion APK.

Streaming verification only, no decompression to disk and no special permissions.
"""
import hashlib
import pathlib
import sys
import zipfile

if len(sys.argv) != 2:
    raise SystemExit("Usage: verify-launcher-offline-contents.py launcher-offline.apk")
archive_path=pathlib.Path(sys.argv[1])
expected_names={
    "ButSystem.apk",
    "Connections.apk",
    "DeadMansSwitch.apk",
    "DedSecsServer.apk",
    "DevicesFinder.apk",
    "DigitalFootprintFinder.apk",
    "SimpleWebsitesCreator.apk",
    "DedSecsNetwork.apk",
}
with zipfile.ZipFile(archive_path) as package:
    available=set(package.namelist())
    manifest_name="assets/apk_inventory.tsv"
    assert manifest_name in available, "Missing signed-build APK inventory"
    lines=package.read(manifest_name).decode("utf-8").strip().splitlines()
    included={}
    for line in lines:
        parts=line.split("\t")
        assert len(parts)==3, "Invalid manifest entry"
        name,digest,count=parts
        assert name in expected_names and name not in included, "Unexpected/duplicate APK"
        included[name]=(digest,int(count))
    assert set(included)==expected_names, "Missing or surplus bundled apps"
    embedded={path.removeprefix("assets/apk/") for path in available
        if path.startswith("assets/apk/") and path.endswith(".apk")}
    assert embedded==expected_names, f"Asset APK mismatch: {embedded ^ expected_names}"
    total=0
    for name,(digest,size) in included.items():
        sha=hashlib.sha256()
        read=0
        with package.open("assets/apk/"+name) as stream:
            while True:
                chunk=stream.read(1<<20)
                if not chunk:break
                read+=len(chunk)
                sha.update(chunk)
        assert read==size and sha.hexdigest()==digest, "Bundle checksum failed: "+name
        total+=size
        print(f"[BUNDLE VERIFIED] {name}: {size} bytes, SHA-256 {digest}",flush=True)
    print(f"[BUNDLE VERIFIED] {len(included)} distinct signed APK assets, {total} bytes",flush=True)
