#!/usr/bin/env python3
"""Package one desktop suite executable with per-app Windows/Linux entry scripts."""
from __future__ import annotations
import argparse
from hashlib import sha256
from pathlib import Path
import tarfile
import zipfile

from dedsec_desktop import check_linux_payload, APP_LIST


def package(folder: Path, target: Path, system: str) -> Path:
    folder = folder.resolve()
    target.mkdir(parents=True, exist_ok=True)
    binary = folder / ("DedSecDesktop.exe" if system == "Windows" else "DedSecDesktop")
    if not binary.is_file():
        raise FileNotFoundError(str(binary))
    if system == "Linux":
        check_linux_payload(folder)
    names = [("suite", None)] + [(key, key) for key, *_ in APP_LIST]
    for label, app in names:
        if system == "Windows":
            filename = "Launch-" + label + ".cmd"
            args = "" if app is None else " --app " + app
            content = '@echo off\r\n"%~dp0DedSecDesktop.exe"' + args + ' %*\r\n'
        else:
            filename = "Launch-" + label + ".sh"
            args = "" if app is None else " --app " + app
            content = (
                '#!/usr/bin/env bash\n'
                'HERE="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"\n'
                'exec "$HERE/DedSecDesktop"' + args + ' "$@"\n'
            )
        entry = folder / filename
        entry.write_text(content, encoding="utf-8", newline="")
        if system != "Windows":
            entry.chmod(0o755)
    readme = folder / "READ-ME-FIRST.txt"
    readme.write_text(
        "DedSec Desktop — Linux testing build\n"
        "This suite contains the original tools, FK assistant and Transfer.\n"
        "Launch the suite or individual app shortcuts. Apps open in independent windows.\n"
        "Stop local services inside their own app before exiting that app.\n"
        "Local 'Dead Man's Switch' is NOT an emergency alarm or recorder.\n"
        "Default passwords in inherited server cores must be changed.\n"
        "Do not expose local server ports without configuring authentication.\n"
        "A successful build is not proof of complete Android feature parity.\n"
        "Run only on systems and networks that you own or administer.\n",
        encoding="utf-8")
    archive = target / ("DedSecDesktop-Windows.zip" if system == "Windows"
                        else "DedSecDesktop-Linux.tar.gz")
    if system == "Windows":
        with zipfile.ZipFile(archive,"w",zipfile.ZIP_DEFLATED,compresslevel=6) as z:
            for item in folder.rglob("*"):
                if item.is_file():
                    z.write(item, arcname="DedSecDesktop/" + item.relative_to(folder).as_posix())
    else:
        with tarfile.open(archive,"w:gz") as tar:
            tar.add(folder,arcname="DedSecDesktop",recursive=True)
    digest = sha256(archive.read_bytes()).hexdigest()
    (target / (archive.name + ".sha256")).write_text(
        digest + "  " + archive.name + "\n", encoding="ascii")
    return archive


if __name__ == "__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--folder",type=Path,required=True)
    parser.add_argument("--target",type=Path,required=True)
    parser.add_argument("--system",choices=("Windows","Linux"),required=True)
    args=parser.parse_args()
    print(package(args.folder,args.target,args.system))
