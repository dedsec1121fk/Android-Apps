"""Check the exact native commands and offline package data in each Android variant."""
import io
import json
import sys
import zipfile

all_abis = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
apk, target = sys.argv[1:]
expected = all_abis if target == "all" else set(target.split(","))
assert expected <= all_abis
with zipfile.ZipFile(apk) as archive:
    paths = set(archive.namelist())
    prefix = "assets/packages/"
    data = {n[len(prefix):] for n in paths if n.startswith(prefix) and not n.endswith("/")}
    assert data == {"common.zip"} | {abi + ext for abi in expected for ext in (".json", ".zip")}, data
    assert {n.split("/")[1] for n in paths if n.startswith("lib/") and n.endswith("/libdst_bash.so")} == expected
    with zipfile.ZipFile(io.BytesIO(archive.read(prefix + "common.zip"))) as shared:
        common = set(shared.namelist())
    for abi in sorted(expected):
        index = json.loads(archive.read(prefix + abi + ".json"))
        packages = index["packages"]
        assert len(packages) == 53 and {"7zip", "aria2", "xmlstarlet", "time", "dialog", "fastfetch", "mandoc", "micro", "which", "procps", "bat", "bash", "git", "python", "python-pip", "tmux"} <= packages.keys()
        binaries = set(index["files"].values()) | {"libdedsecpty.so", "libdst_bash.so"}
        for row in packages.values():
            binaries.update(row["commands"].values())
        missing = {f"lib/{abi}/{name}" for name in binaries} - paths
        assert not missing, sorted(missing)
        with zipfile.ZipFile(io.BytesIO(archive.read(prefix + abi + ".zip"))) as local:
            assert {"share/dedsec/repository.py", "share/dedsec/termux.gpg", "share/dedsec/sources.json",
                    "share/dedsec/commands.json"} <= common | set(local.namelist())
        print("Verified Terminal package catalog", abi, len(packages), "packages,", len(binaries), "native files")
