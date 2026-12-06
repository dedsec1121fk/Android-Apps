#!/usr/bin/env python3
"""Verify the exact packaged upstream module and license in both signed APKs."""
import hashlib
import json
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as apk:
    prefix = "assets/root_catalog/"
    manifest = json.loads(apk.read(prefix + "bindhosts.json"))
    data = apk.read(prefix + "bindhosts.zip")
    assert manifest["version"] == "v2.1.5"
    assert manifest["commit"] == "d3736af7105a476aaf2ab466ec7fa7ee2e138a03"
    assert len(data) == manifest["size"]
    assert hashlib.sha256(data).hexdigest() == manifest["sha256"]
    license_data = apk.read(prefix + "bindhosts-LICENSE.txt")
    assert hashlib.sha1(b"blob " + str(len(license_data)).encode() + b"\0" + license_data).hexdigest() == "5c93f45654687732c6b9b568186deb766f78a81c"
    print("[PASS] Offline bindhosts module bytes and license verified inside", sys.argv[1])
