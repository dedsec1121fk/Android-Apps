"""Bundle unmodified upstream installers, verifying each pinned artifact before use."""
import hashlib
import json
import shutil
import sys
import tempfile
import urllib.request
from pathlib import Path

def prepare(destination):
    folder = destination / "companions"
    folder.mkdir(parents=True, exist_ok=True)
    records = json.loads(Path(__file__).with_name("companion-apks.json").read_text())
    for name, record in records.items():
        target = folder / (name + ".apk")
        def matches(path):
            with path.open("rb") as stream:
                return path.stat().st_size == record["size"] and hashlib.file_digest(stream, "sha256").hexdigest() == record["sha256"]
        if target.is_file() and matches(target):
            continue
        with tempfile.NamedTemporaryFile(dir=folder, delete=False) as stream:
            tmp = Path(stream.name)
        try:
            with urllib.request.urlopen("https://f-droid.org/repo" + record["name"], timeout=180) as src, tmp.open("wb") as out:
                shutil.copyfileobj(src, out)
            if not matches(tmp):
                raise ValueError(f"{name} APK checksum mismatch")
            tmp.replace(target)
        finally:
            tmp.unlink(missing_ok=True)

if __name__ == "__main__":
    prepare(Path(sys.argv[1]))
