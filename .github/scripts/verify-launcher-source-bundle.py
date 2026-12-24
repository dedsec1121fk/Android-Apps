#!/usr/bin/env python3
"""Verify compiled modules and the exact offline restore installer inventory."""
import hashlib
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
    restore_names = expected | {"FileExplorer", "PhoneSpecs"}
    project = Path(__file__).resolve().parents[2] / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher"
    policy = json.loads((project / "companion-apks.json").read_text())
    embedded = z.read("assets/companions/manifest.json")
    assert embedded == (project / "app/build/generated/companion-assets/companions/manifest.json").read_bytes(), "Embedded manifest differs from verified build inputs"
    manifest = json.loads(embedded)
    assert manifest["policySha256"] == hashlib.sha256((project / "companion-apks.json").read_bytes()).hexdigest()
    assert manifest["repositorySigner"] == "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"
    companions = manifest["apps"]
    assert set(companions) == set(policy) == set(manifest["artworkSha256"]) == {"FDroid","UnstoppableWallet"}
    assert {n for n in z.namelist() if n.startswith("assets/companion-icons/") and not n.endswith("/")} == {f"assets/companion-icons/{alias}.img" for alias in policy}
    remote={"Fennec","HeliBoard","Thunderbird","UnstoppableWallet","Termux","TermuxAPI","TermuxFloat","TermuxStyling","TermuxWidget"}
    assert {n for n in names if n.startswith("assets/repository-icons/") and not n.endswith("/")}=={"assets/repository-icons/"+a+".img" for a in remote}
    for alias in remote:
        raw=z.read("assets/repository-icons/"+alias+".img")
        assert len(raw)>32
        if raw.startswith(b"PK"):
            with zipfile.ZipFile(io.BytesIO(raw)) as art:
                assert all(n in ("resources.arsc","AndroidManifest.xml") or n.startswith("res/") for n in art.namelist())
        else:
            assert raw.startswith((b"\x89PNG",b"RIFF",b"\xff\xd8"))
    for name, metadata in companions.items():
        assert metadata["package"] == policy[name]["package"] and metadata["versionCode"] >= policy[name]["minVersionCode"]
    print("[PASS] F-Droid and Unstoppable Wallet have verified artwork metadata")
    expected_apks = {f"assets/restore/{n}.apk" for n in restore_names}
    for name, metadata in companions.items():
        image = z.read(f"assets/companion-icons/{name}.img")
        assert hashlib.sha256(image).hexdigest() == manifest["artworkSha256"][name], name
        if image.startswith(b"PK"):
            with zipfile.ZipFile(io.BytesIO(image)) as resources,zipfile.ZipFile(io.BytesIO(z.read(f"assets/companions/{name}.apk"))) as original:
                assert {"AndroidManifest.xml","resources.arsc"}<=set(resources.namelist())
                for entry in resources.namelist():
                    assert entry in ("AndroidManifest.xml","resources.arsc") or (entry.startswith("res/") and entry.endswith((".xml",".png",".jpg",".webp")))
                    assert resources.read(entry)==original.read(entry),entry
        else:
            assert image.startswith((b"\x89PNG",b"RIFF",b"\xff\xd8")),name
        path = f"assets/companions/{name}.apk"
        expected_apks.add(path)
        assert z.getinfo(path).file_size == metadata["size"], "Bundled APK size mismatch: " + path
        with z.open(path) as stream:
            assert hashlib.file_digest(stream, "sha256").hexdigest() == metadata["sha256"], path
        print(f"[PASS] Physical offline APK: {path} · {metadata['versionName']} ({metadata['versionCode']}) · {metadata['size']} bytes")
    assert len(nested) == len(expected_apks) and set(nested) == expected_apks, nested
    for name in nested:
        with zipfile.ZipFile(io.BytesIO(z.read(name))) as installer:
            assert "AndroidManifest.xml" in installer.namelist() and "classes.dex" in installer.namelist(), name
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
          f"{len(python)} Python runtime files; {len(nested)} offline restore installers.")
    print(f"[SOURCE BUNDLE] Finished launcher APK: {apk.stat().st_size} bytes")
