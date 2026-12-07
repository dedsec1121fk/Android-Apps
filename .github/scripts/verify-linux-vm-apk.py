#!/usr/bin/env python3
"""Check the actual APK includes the boot-tested Linux guest and firmware."""
import hashlib,json,sys,zipfile
with zipfile.ZipFile(sys.argv[1]) as archive:
    prefix="assets/linux-vm/"
    for filename in ("index.html","vm.js","vm.css","libv86.js","v86.wasm","v86-fallback.wasm","LICENSE.txt","SOURCES.txt","guest-manifest.json"):
        assert archive.getinfo(prefix+filename).file_size>0,filename
    manifest=json.loads(archive.read(prefix+"guest-manifest.json"))
    for filename in ("seabios.bin","vgabios.bin","buildroot.bin","tinycore.iso"):
        payload=archive.read(prefix+filename)
        assert len(payload)==manifest[filename]["bytes"],filename
        assert hashlib.sha256(payload).hexdigest()==manifest[filename]["sha256"],filename
        if filename=="buildroot.bin":assert payload[0x202:0x206]==b"HdrS"
    assert set(manifest["tinycore.iso"]["preinstalled_apps"])==({"fluff.tcz","flcalc.tcz","flviewer.tcz","nano.tcz","htop.tcz","tree.tcz"}|{"xsetroot.tcz","dedsec-desktop.tcz"})
    print("[PASS] APK includes all offline Linux boot files with matching hashes")
