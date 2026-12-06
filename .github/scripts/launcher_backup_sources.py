"""Limit the main project's Android backup to the bilingual source inventory."""
import hashlib
import io
from pathlib import Path
import runpy
import tarfile


def approved_sources():
    inventory = runpy.run_path(str(Path(__file__).with_name("prepare-script-apps.py")))["APPS"]
    sources = {}
    for en, en_hash, el, el_hash in inventory.values():
        sources["Scripts/" + en] = en_hash
        sources["Scripts/Ελληνική Έκδοση/" + el] = el_hash
    return sources


def verify_source(source, expected):
    digest = hashlib.sha1(f"blob {len(source)}\0".encode() + source).hexdigest()
    if digest != expected:
        raise ValueError("Source differs from the launcher's reviewed revision")


def curate_project(path):
    approved = approved_sources()
    written = set()
    output = path.with_suffix(".curated")
    with tarfile.open(path, "r:gz") as src, tarfile.open(output, "w:gz") as dst:
        for member in src:
            name = member.name.partition("/")[2]
            if name not in approved:
                continue
            if not member.isfile() or member.size > 3_500_000 or name in written:
                raise ValueError("Unexpected project source entry")
            data = src.extractfile(member).read()
            verify_source(data, approved[name])
            entry = tarfile.TarInfo(name)
            entry.size = len(data)
            dst.addfile(entry, io.BytesIO(data))
            written.add(name)
    if written != approved.keys():
        raise ValueError("Missing reviewed project source files")
    output.replace(path)
