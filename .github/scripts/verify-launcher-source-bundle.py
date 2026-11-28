#!/usr/bin/env python3
"""Fail the launcher build if it contains any nested APK installer assets.

The prior Offline edition embedded eight full APK files. The new edition
integrates source directly into one compiled Android/Python application.
"""
import json
import io
import sys
import zipfile
from pathlib import Path

if len(sys.argv)!=3:
    raise SystemExit("Usage: verify-launcher-source-bundle.py app.apk source-inventory.json")
apk=Path(sys.argv[1])
inventory=json.loads(Path(sys.argv[2]).read_text(encoding="utf-8"))
expected={
    "DedSecsNetwork","DevicesFinder","SimpleWebsitesCreator","Connections",
    "DedSecsServer","DigitalFootprintFinder","DeadMansSwitch","ButSystem",
}
assert set(inventory.get("source_projects",[]))==expected, "Embedded projects missing"
assert inventory.get("contains_apks") is False, "Source stage claims nested APKs"
assert inventory["java_files"]>=15, "Not enough original native Java sources"
assert inventory["python_files"]>=5, "Not enough embedded Python source files"
with zipfile.ZipFile(apk) as z:
    names=z.namelist()
    nested=[p for p in names if p.lower().endswith(".apk")]
    assert not nested, "Launcher must not include APKs: "+repr(nested)
    dex=[p for p in names if p.endswith(".dex")]
    assert dex, "Launcher does not contain compiled Android bytecode"
    python=[p for p in names if "chaquopy" in p.lower()]
    assert python, "Launcher does not contain integrated Chaquopy runtime"
    assert "assets/editor.html" in names, "Missing original Websites Creator source editor"
    assert "assets/index.html" in names, "Missing original Dead Man's Switch UI"
    cli=inventory.get("original_cli_modules",[])
    if cli:
        assert len(cli)==28 and len(set(cli))==28, "Expected all 28 original script editions"
        archives=[n for n in names if n.endswith(("chaquopy/app.imy","chaquopy/app.zip"))]
        assert archives, "Missing Chaquopy application source archive"
        with zipfile.ZipFile(io.BytesIO(z.read(archives[0]))) as inner:
            members=inner.namelist()
            for key in ("ctfgod","detective","tamagotchi","buzz","qr","linkshield","tree","filetype","password","smartnotes","fileconverter","petfriends","terminalarcade","loadingscreen"):
                for lang in ("en","el"):
                    assert any("dedsec_original_scripts/" in n and Path(n).stem==key+"_"+lang and n.endswith((".py",".pyc")) for n in members), "Missing runtime package: "+key+" "+lang
            for module in cli+["dedsec_script_console","dedsec_curses_compat"]:
                assert any(Path(n).stem==module and n.endswith((".py",".pyc")) for n in members), "Missing packaged original "+module
        print("[SOURCE BUNDLE] All 28 original bilingual editions and Android runner packaged")
    print(f"[SOURCE BUNDLE] {len(expected)} original module sources, {inventory['java_files']} Java, "
          f"{inventory['python_files']} Python sources; {len(dex)} compiled dex; "
          f"{len(python)} Python runtime files; 0 nested APK files.")
    print(f"[SOURCE BUNDLE] Finished launcher APK: {apk.stat().st_size} bytes")
