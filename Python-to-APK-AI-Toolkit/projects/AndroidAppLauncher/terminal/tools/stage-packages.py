"""Build a read-only Android command catalog. No package install scripts run."""
import base64
import concurrent.futures
import contextlib
import gzip
import hashlib
import email.utils
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile
import zipfile
import time

BASE = "https://packages.termux.dev/apt/termux-main/"
ARCHES = {"x86_64": "x86_64", "arm64-v8a": "aarch64", "armeabi-v7a": "arm", "x86": "i686"}
PREFIX = "data/data/com.termux/files/usr/"
OUT = Path(__file__).resolve().parents[1] / "build" / "packages"
KEY_HASH = "21c385d5a30107453bd60582d64e2f6e5f5ce11e340ac05e57f943f9c0235420"
# Explicitly select user-facing tools. Shared libraries come from the same signed snapshot.
TOOLS = set("""bash coreutils curl dash diffutils dos2unix ed findutils gawk git grep gzip jq less
lua54 make nano ncurses-utils patch python python-pip ripgrep sed sqlite tar tmux tree unzip xz-utils
zip zstd bzip2 file htop busybox xxd bc pv ncdu wget fd fzf micro which procps bat
7zip aria2 xmlstarlet time dialog fastfetch mandoc""".split())
# Additional packages contain only data or runtime libraries for this build.
DATA = {"termux-licenses", "ca-certificates", "termux-exec", "gpgv"}
ALIASES = {"awk":"gawk", "python3":"python", "python":"python", "lua":"lua5.4", "luac":"luac5.4",
           "git-remote-https":"git-remote-http", "sqlite":"sqlite3", "zipinfo":"unzip",
           "gunzip":"gzip", "zcat":"gzip", "bunzip2":"bzip2", "bzcat":"bzip2",
           "unxz":"xz", "xzcat":"xz", "unzstd":"zstd", "zstdcat":"zstd"}
IGNORE = {"termux-tools"}  # APK supplies Android integration and shell startup itself.

def check(data, digest):
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("SHA-256 mismatch for " + digest)
    return data

def fetch(path, refresh=0):
    if not re.fullmatch(r"[a-zA-Z0-9_./:+~%-]+", path) or ".." in path:
        raise ValueError(path)
    if refresh:
        path += "?snapshot=" + str(int(refresh))
    return subprocess.check_output(["curl", "--proto", "=https", "-fsSL", "--retry", "4",
                                    "--connect-timeout", "18", "--max-time", "120", BASE + path])

def release(temp, refresh=0):
    key = temp / "termux.gpg"
    key.write_bytes(check(base64.b64decode(Path(__file__).with_name("termux-autobuilds.gpg.b64").read_bytes()), KEY_HASH))
    signed = temp / "InRelease"
    signed.write_bytes(fetch("dists/stable/InRelease",refresh))
    verified = temp / "Release"
    verified.unlink(missing_ok=True)
    subprocess.run(["gpgv", "--keyring", str(key.resolve()), "--output", str(verified), str(signed)], check=True)
    contents = verified.read_text()
    if "Origin: termux-main stable\n" not in contents:
        raise ValueError("Unexpected repository")
    return {f:h for h,f in re.findall(r"^ ([0-9a-f]{64})\s+\d+\s+(\S+)$", contents, re.M)}

def packages(arch, hashes, refresh=0):
    path = "main/binary-" + arch + "/Packages.gz"
    contents = gzip.decompress(check(fetch("dists/stable/" + path, refresh), hashes[path])).decode()
    index = {}
    for stanza in contents.strip().split("\n\n"):
        row = dict(l.split(": ", 1) for l in stanza.splitlines() if ": " in l and not l.startswith(" "))
        if row.get("Architecture") in (arch, "all"):
            index[row["Package"]] = row
    selected = {}
    pending = list(TOOLS | DATA)
    while pending:
        name = pending.pop()
        if name in selected or name in IGNORE:
            continue
        row = selected[name] = index[name]
        for dep in row.get("Depends", "").split(","):
            if dep.strip():
                pending.append(dep.strip().split()[0].split(":")[0])
    return selected

def get_deb(item, temp):
    dest = temp / (item["SHA256"] + ".deb")
    if not dest.exists():
        dest.write_bytes(check(fetch(item["Filename"]), item["SHA256"]))
    return dest

def entries(deb):
    stream = subprocess.check_output(["dpkg-deb", "--fsys-tarfile", str(deb)])
    with tarfile.open(fileobj=io.BytesIO(stream), mode="r:") as tf:
        for member in tf:
            name = member.name.removeprefix("./")
            if not name.startswith(PREFIX) or member.isdir():
                continue
            path = name[len(PREFIX):]
            if not path or path.startswith("/") or ".." in path.split("/"):
                raise ValueError(name)
            if member.issym() or member.islnk():
                yield path, None, member.linkname.split("/")[-1]
            elif member.isfile():
                yield path, tf.extractfile(member).read(), None

def build(abi, selected, debs, snapshot):
    native = OUT/"jni"/abi
    native.mkdir(parents=True)
    assets = OUT/"assets"/"packages"
    assets.mkdir(parents=True, exist_ok=True)
    files, programs, links, catalog, needed = {}, {}, {}, {}, set()
    provenance, library_links = {}, {}
    # Only data goes into this zip. Executables are installed by Android itself.
    with zipfile.ZipFile(assets/(abi+".zip"), "w", zipfile.ZIP_DEFLATED, compresslevel=8) as z:
        for name, row in sorted(selected.items()):
            provenance[name] = {k:row.get(k,"") for k in ("Version","Homepage","Filename","SHA256","Provides")}
            if name in TOOLS:
                catalog[name] = {"version":row["Version"], "description":row["Description"], "commands":{}}
            for path, data, target in entries(debs[name]):
                if target is not None:
                    if name in TOOLS and path.startswith("bin/"):
                        links[path[4:]] = target
                    elif re.fullmatch(r"lib/[^/]+\.so(\.[0-9.]+)?", path):
                        library_links[path] = "lib/"+target
                    continue
                if data.startswith(b"\x7fELF"):
                    cmd = path.startswith("bin/") and name in TOOLS
                    helper = path in ("bin/gpgv","libexec/git-core/git-remote-http", "libexec/git-core/git-submodule--helper")
                    lib = re.fullmatch(r"lib/[^/]+\.so(\.[0-9.]+)?", path)
                    ext = re.fullmatch(r"lib/python[\d.]+/lib-dynload/[^/]+\.so", path)
                    if not (cmd or helper or lib or ext):
                        continue
                    entry = "libdst_bash.so" if path=="bin/bash" else "libdst_"+hashlib.sha256(data).hexdigest()[:24]+".so"
                    binary = native/entry
                    binary.write_bytes(data)
                    metadata = subprocess.check_output(["readelf","-d",str(binary)], text=True)
                    needed.update(re.findall(r"\(NEEDED\).+?\[(.+?)\]",metadata))
                    if cmd:
                        programs[path[4:]] = (name, entry)
                    else:
                        files["libexec/dedsec/gpgv" if path=="bin/gpgv" else path] = entry
                        if lib:
                            for soname in re.findall(r"\(SONAME\).+?\[([^/]+)\]",metadata):
                                files["lib/"+soname] = entry
                        if path.endswith("git-remote-http"):
                            files["libexec/git-core/git-remote-https"] = entry
                elif (path.startswith(("share/LICENSES/", "share/doc/", "share/terminfo/", "etc/tls/",
                                       "share/git-core/templates/", "share/nano/","share/man/")) or path.endswith("magic.mgc")
                      or re.match(r"lib/python[\d.]+/",path) and not path.endswith((".pyc",".a",".o"))):
                    z.writestr(path, data)
        for link,dest in library_links.items():
            if dest in files:
                files[link] = files[dest]
        for cmd,(owner,entry) in sorted(programs.items()):
            catalog[owner]["commands"][cmd] = entry
            if re.fullmatch(r"python3\.\d+",cmd):
                links["python"] = links["python3"] = cmd
        for cmd,dest in {**ALIASES,**links}.items():
            if dest in programs and cmd not in programs:
                owner, entry = programs[dest]
                catalog[owner]["commands"][cmd] = entry
        for cmd in ("pip", "pip3"):
            catalog["python-pip"]["commands"][cmd] = "libdedsecpty.so"
        # Skip any package containing only shell scripts, never expose an unimplemented name.
        empty = [name for name, row in catalog.items() if not row["commands"]]
        if empty:
            raise ValueError("No binary for "+str(empty))
        system = set("libc.so libm.so libdl.so liblog.so libz.so libandroid.so libstdc++.so libOpenSLES.so libcamera2ndk.so libjnigraphics.so libmediandk.so".split())
        missing = sorted(l for l in needed-system if "lib/"+l not in files)
        if missing:
            raise ValueError("Missing libraries "+str(missing))
        required = ["etc/tls/cert.pem","bin/bash","bin/git","bin/python","bin/jq","bin/tmux","bin/sqlite3","bin/ls"]
        for path in required:
            if path not in z.namelist() and path[4:] not in {k for p in catalog.values() for k in p["commands"]}:
                raise ValueError("Missing "+path)
        pyver=re.match(r"(\d+\.\d+)",catalog["python"]["version"])[1]
        stdlib="lib/python"+pyver+"/"
        if stdlib+"encodings/__init__.py" not in z.namelist():
            raise ValueError("Missing Python encodings")
        # Keep the startup codecs in the standard Python zip path as well, before site setup.
        codecs=io.BytesIO()
        with zipfile.ZipFile(codecs,"w",zipfile.ZIP_STORED) as storage:
            for path in z.namelist():
                if path.startswith(stdlib+"encodings/") and path.endswith(".py"):
                    storage.writestr(path[len(stdlib):],z.read(path))
        z.writestr("lib/python"+pyver.replace(".","")+".zip",codecs.getvalue())
        if not {"libexec/dedsec/gpgv","lib/libtermux-exec.so"} <= files.keys():
            raise ValueError("Incomplete package runtime")
        z.writestr("share/dedsec/package-names", "\n".join(sorted(set(catalog) | {"termux-api"}))+"\n")
        z.writestr("share/dedsec/arch", ARCHES[abi])
        z.writestr("share/dedsec/snapshot",str(snapshot))
        z.writestr("share/dedsec/termux.gpg",check(base64.b64decode(Path(__file__).with_name("termux-autobuilds.gpg.b64").read_bytes()), KEY_HASH))
        z.writestr("share/dedsec/repository.py",Path(__file__).with_name("repository.py").read_bytes())
        z.writestr("share/dedsec/commands.json", json.dumps(catalog,sort_keys=True))
        z.writestr("share/dedsec/sources.json",json.dumps(provenance,indent=2,sort_keys=True))
    (assets/(abi+".json")).write_text(json.dumps({"files":files,"packages":catalog},sort_keys=True))
    print("Verified", abi, len(selected),"packages and dependencies,",len(catalog),"tools,",
          sum(len(r["commands"]) for r in catalog.values()),"commands",flush=True)

def share_data():
    # Keep one copy of architecture-neutral Python modules, licenses, CA roots and editor data.
    assets = OUT/"assets"/"packages"
    with contextlib.ExitStack() as stack:
        archives = {abi:stack.enter_context(zipfile.ZipFile(assets/(abi+".zip"))) for abi in ARCHES}
        first = next(iter(archives.values()))
        common = set.intersection(*(set(z.namelist()) for z in archives.values()))
        kept = set()
        with zipfile.ZipFile(assets/"common.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=8) as shared:
            for path in sorted(common):
                data = first.read(path)
                if all(z.read(path)==data for z in archives.values() if z is not first):
                    shared.writestr(path, data)
                    kept.add(path)
        for abi,source in archives.items():
            dest=assets/(abi+".tmp")
            with zipfile.ZipFile(dest,"w",zipfile.ZIP_DEFLATED,compresslevel=8) as rest:
                for path in source.namelist():
                    if path not in kept:
                        rest.writestr(path,source.read(path))
    for abi in ARCHES:
        (assets/(abi+".tmp")).replace(assets/(abi+".zip"))
    print("Shared",len(kept),"identical data files across Android architectures",flush=True)

def verified_indexes(temp):
    # A mirror may rotate between requests. Discard the whole set on
    # mismatch and verify a fresh signed Release before selecting any debs.
    for attempt in range(4):
        refresh = time.time_ns() if attempt else 0
        hashes = release(temp, refresh)
        try:
            with concurrent.futures.ThreadPoolExecutor(len(ARCHES)) as pool:
                return dict(zip(ARCHES, pool.map(
                    lambda arch: packages(arch, hashes, refresh), ARCHES.values())))
        except ValueError as exc:
            if not str(exc).startswith("SHA-256 mismatch") or attempt == 3:
                raise
            print("Index mismatch. Retrying the complete signed snapshot.", flush=True)
            time.sleep(5 * (attempt + 1))

def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    with tempfile.TemporaryDirectory() as work:
        temp = Path(work)
        indexes = verified_indexes(temp)
        snapshot=int(email.utils.parsedate_to_datetime(re.search("^Date: (.+)$",(temp/"Release").read_text(),re.M)[1]).timestamp())
        for abi,arch in ARCHES.items():
            selected = indexes[abi]
            with concurrent.futures.ThreadPoolExecutor(5) as pool:
                debs = dict(zip(selected,pool.map(lambda row:get_deb(row,temp), selected.values())))
            build(abi, selected, debs, snapshot)
        share_data()

if __name__=="__main__":
    main()
