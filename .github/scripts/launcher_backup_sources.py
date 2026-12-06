"""Check a pinned, unmodified repository archive against Git's tracked tree."""
import hashlib
import os
import subprocess
import tempfile
from pathlib import PurePosixPath
import tarfile

PROJECT_URL = "https://github.com/dedsec1121fk/DedSec.git"

def tracked_tree(revision):
    # Fetch trees and commit metadata only; the archive supplies the blob bytes.
    with tempfile.TemporaryDirectory(prefix="dedsec-tree-") as work:
        subprocess.run(["git", "init", "-q", work], check=True)
        subprocess.run(["git", "-C", work, "fetch", "--quiet", "--depth=1",
                        "--filter=blob:none", "--no-tags", PROJECT_URL, revision],
                       check=True, timeout=180)
        actual = subprocess.check_output(["git", "-C", work, "rev-parse", "FETCH_HEAD"], text=True).strip()
        if actual != revision:
            raise ValueError("Unexpected fetched revision")
        raw = subprocess.check_output(["git", "-C", work, "ls-tree", "-r", "-z", revision])
    entries = {}
    for line in raw.split(b"\0"):
        if not line:
            continue
        meta, name = line.split(b"\t", 1)
        mode, kind, oid = meta.decode("ascii").split()
        path = os.fsdecode(name)
        if path in entries or kind not in ("blob", "commit"):
            raise ValueError("Invalid Git tree member")
        entries[path] = {"mode": mode, "oid": oid}
    if not entries or "README.md" not in entries:
        raise ValueError("Missing complete main repository tree")
    return entries

def verify_full_archive(stream, expected):
    if not expected or "README.md" not in expected:
        raise ValueError("Missing expected repository tree")
    seen = set()
    root = None
    with tarfile.open(fileobj=stream, mode="r|gz") as archive:
        for member in archive:
            parts = PurePosixPath(member.name).parts
            if not parts or member.name.startswith("/") or ".." in parts:
                raise ValueError("Invalid archive path")
            if root is None:
                root = parts[0]
            if parts[0] != root:
                raise ValueError("Multiple archive roots")
            if len(parts) == 1:
                if not member.isdir():
                    raise ValueError("Invalid archive root")
                continue
            path = "/".join(parts[1:])
            if member.isdir() and path not in expected:
                continue
            if path not in expected or path in seen:
                raise ValueError("Unexpected or duplicate archive path: " + path)
            record = expected[path]
            mode, oid = record["mode"], record["oid"]
            if mode == "160000":
                if not member.isdir():
                    raise ValueError("Invalid submodule placeholder: " + path)
                seen.add(path)
                continue
            if mode == "120000":
                if not member.issym():
                    raise ValueError("Missing symbolic link: " + path)
                data = os.fsencode(member.linkname)
                actual = hashlib.sha1(f"blob {len(data)}\0".encode() + data).hexdigest()
            else:
                if mode not in ("100644", "100755") or not member.isfile():
                    raise ValueError("Invalid tracked file: " + path)
                if bool(member.mode & 0o111) != (mode == "100755"):
                    raise ValueError("Executable bit mismatch: " + path)
                h = hashlib.sha1(f"blob {member.size}\0".encode())
                with archive.extractfile(member) as source:
                    for chunk in iter(lambda: source.read(1024 * 1024), b""):
                        h.update(chunk)
                actual = h.hexdigest()
            if actual != oid:
                raise ValueError("Git blob mismatch: " + path)
            seen.add(path)
    if seen != set(expected):
        missing = sorted(set(expected) - seen)
        raise ValueError(f"Archive omitted {len(missing)} tracked entries: {missing[:10]}")
    return len(seen)
