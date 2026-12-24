"""Bundle the latest stable F-Droid releases from the signed v2 index, not store redirects."""
import zipfile
import hashlib
import http.client
import signal
from contextlib import contextmanager
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = "https://f-droid.org/repo/"
FINGERPRINT = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"

def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

@contextmanager
def transfer_budget(seconds):
    # The Linux build runs on the main thread. A socket timeout alone allows
    # a transfer that drips a few bytes at a time to block the entire job.
    if not hasattr(signal, "setitimer"):
        yield
        return
    def expired(*_):
        raise TimeoutError("Transfer exceeded wall-clock budget")
    previous = signal.signal(signal.SIGALRM, expired)
    signal.setitimer(signal.ITIMER_REAL, seconds)
    try:
        yield
    finally:
        signal.setitimer(signal.ITIMER_REAL, 0)
        signal.signal(signal.SIGALRM, previous)

MIRROR = "https://ftp.fau.de/fdroid/repo/"

def download(name, target, limit, expected=None, repositories=(REPO, MIRROR, "https://mirror.cyberbits.eu/fdroid/repo/")):
    if not re.fullmatch(r"[a-zA-Z0-9._+-]+", name) or name in (".", ".."):
        raise ValueError("Invalid repository file name")
    for number, repo in enumerate(repositories):
        print("[FETCH]", repo + name, flush=True)
        try:
            with transfer_budget(180 if limit > 8*1024**2 else 35):
                with urllib.request.urlopen(repo + name, timeout=30) as src, target.open("wb") as out:
                    size = 0
                    while chunk := src.read(65536):
                        size += len(chunk)
                        if size > limit:
                            raise ValueError("Repository download exceeds expected size")
                        out.write(chunk)
            if expected and (size != expected["size"] or sha256(target) != expected["sha256"]):
                raise ValueError("Signed index checksum mismatch for " + name)
            return
        except (OSError, http.client.HTTPException, ValueError) as error:
            target.unlink(missing_ok=True)
            print("[FETCH] Failed", name, str(error)[:180], flush=True)
            if number+1 == len(repositories):
                raise

def reuse_companion(previous, alias, target, rec):
    # Only use a prior asset if it matches the freshly authenticated index.
    # The caller also runs the normal package, ABI and certificate checks.
    if not previous:
        return False
    try:
        with zipfile.ZipFile(previous) as bundle:
            info = bundle.getinfo("assets/companions/" + alias + ".apk")
            if info.file_size != rec["size"]:
                return False
            with bundle.open(info) as source, target.open("wb") as dest:
                shutil.copyfileobj(source, dest, length=256*1024)
        if target.stat().st_size == rec["size"] and sha256(target) == rec["sha256"]:
            print("[REUSE] Matched signed index:", alias, flush=True)
            return True
    except (OSError, KeyError, zipfile.BadZipFile) as error:
        print("[REUSE] Cache miss", alias, str(error)[:160], flush=True)
    target.unlink(missing_ok=True)
    return False

def signed_index(work):
    # Fetch entry and index as a pair, even while the mirror is syncing.
    repositories = (REPO, MIRROR, "https://mirror.cyberbits.eu/fdroid/repo/")
    for repo in repositories:
        try:
            return fetch_index(work, repo)
        except (OSError, http.client.HTTPException, ValueError, subprocess.SubprocessError) as error:
            if repo == repositories[-1]:
                raise
            print("[INDEX] Retrying with mirror:", str(error)[:180], flush=True)

def fetch_index(work, repo):
    jar, entry, index = (work / n for n in ("entry.jar", "entry.json", "index-v2.json"))
    entry.unlink(missing_ok=True)
    download("entry.jar", jar, 8 * 1024**2, repositories=(repo,))
    subprocess.run(["java", str(HERE / "VerifyFdroidEntry.java"), str(jar), str(entry)],
                   check=True, timeout=60)
    descriptor = json.loads(entry.read_text())["index"]
    if not 0 < int(descriptor["size"]) <= 500 * 1024**2:
        raise ValueError("Invalid index size")
    download(descriptor["name"].lstrip("/"), index, descriptor["size"], descriptor, repositories=(repo,))
    data = json.loads(index.read_text())
    timestamp = int(data["repo"]["timestamp"]) / 1000
    if not -86400 <= time.time() - timestamp <= 14 * 86400:
        raise ValueError("Stale or future-dated signed repository index")
    return data

def resolve(data, policy):
    selected = {}
    for alias, rule in policy.items():
        pkg = rule["package"]
        record = data["packages"][pkg]
        preferred = record["metadata"].get("preferredSigner")
        candidates = []
        for v in record["versions"].values():
            m = v["manifest"]
            version = int(m["versionCode"])
            sdk = int(m.get("usesSdk", {}).get("minSdkVersion", 1))
            signers = m.get("signer", {}).get("sha256", [])
            file = v["file"]
            if v.get("releaseChannels") or version < rule["minVersionCode"] or len(signers) != 1:
                continue
            if preferred and preferred != signers[0]:
                continue
            if not re.fullmatch(re.escape(pkg) + r"_\d+\.apk", file["name"].lstrip("/")):
                continue
            if not 0 < file["size"] <= 300 * 1024**2 or not re.fullmatch(r"[0-9a-f]{64}", file["sha256"]):
                continue
            if file["name"] == rule.get("name") and file["sha256"] != rule.get("sha256"):
                raise ValueError("Previously pinned APK changed: " + pkg)
            # All current companions must retain support for the Android 11
            # ARM64 upgrade test.
            if rule.get("requiredAbi") and rule["requiredAbi"] not in (m.get("nativecode") or []):
                continue
            if sdk > rule.get("maxSdkFloor",30) or (m.get("nativecode") and "arm64-v8a" not in m["nativecode"]):
                continue
            candidates.append((version, file["name"], {
                "package": pkg, "versionCode": version, "versionName": m["versionName"],
                "minSdk": sdk, "name": file["name"], "sha256": file["sha256"],
                "size": file["size"], "signer": signers[0],
                "source": v.get("src"), "license": record["metadata"].get("license"),
            }))
        if not candidates:
            raise ValueError("No compatible stable signed release for " + pkg)
        selected[alias] = max(candidates, key=lambda x: (x[0], x[1]))[2]
    family = {v["signer"] for k, v in selected.items() if k.startswith("Termux")}
    if len(family) > 1:
        raise ValueError("Termux and add-ons have incompatible signing certificates")
    return selected

def android_tool(name):
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    return str(sdk / "build-tools" / "36.0.0" / name)

def verify_apk(path, rec):
    if path.stat().st_size != rec["size"] or sha256(path) != rec["sha256"]:
        raise ValueError("APK hash mismatch: " + rec["package"])
    info = subprocess.check_output([android_tool("aapt"), "dump", "badging", str(path)], text=True, timeout=60)
    if not re.search(r"^package: name='" + re.escape(rec["package"]) +
                     r"' versionCode='" + str(rec["versionCode"]) + r"'", info, re.M):
        raise ValueError("APK identity mismatch: " + rec["package"])
    if rec["package"]=="org.mozilla.fennec_fdroid":
        with zipfile.ZipFile(path) as archive:
            if not any(n.startswith("lib/arm64-v8a/") and n.endswith(".so") for n in archive.namelist()):
                raise ValueError("Fennec must include ARM64 Gecko")
    verified = subprocess.check_output([android_tool("apksigner"), "verify", "--print-certs", str(path)], text=True, timeout=60)
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)$", verified, re.M)
    if certs != [rec["signer"]]:
        raise ValueError("APK signing certificate mismatch: " + rec["package"])

def companion_icon(apk, path, metadata):
    # Prefer the official raster for this package from the signed F-Droid index.
    icons = metadata.get("icon") or {}
    icon = icons if "name" in icons else icons.get("en-US") or next(iter(icons.values()), None)
    if isinstance(icon, dict):
        name = icon["name"].lstrip("/")
        if (re.fullmatch(r"[a-zA-Z0-9._+=/-]+", name) and ".." not in name.split("/")
                and 0 < icon["size"] <= 4*1024**2):
            try:
                with transfer_budget(10), urllib.request.urlopen(REPO + name, timeout=8) as src:
                    data = src.read(icon["size"]+1)
                if len(data)!=icon["size"] or hashlib.sha256(data).hexdigest()!=icon["sha256"]:
                    raise ValueError("Signed icon checksum mismatch: "+name)
                if data.startswith((b"\x89PNG",b"RIFF",b"\xff\xd8")):
                    path.write_bytes(data)
                    return
            except (OSError, http.client.HTTPException) as error:
                print("[ICON] Using verified APK fallback:",error,flush=True)
    print("[ICON] Checking APK resources for",apk.name,repr(icon)[:300],flush=True)
    info = subprocess.check_output([android_tool("aapt"), "dump", "badging", str(apk)], text=True, timeout=60)
    sources = re.findall(r"application-icon-(\d+):'([^']+)'", info)
    with zipfile.ZipFile(apk) as archive:
        entries = archive.namelist()
        for entry in entries:
            match=re.fullmatch(r"res/(?:mipmap|drawable)(?:-([a-z]+dpi))?(?:-v\d+)?/(?:ic_launcher|ic_launcher_round|ic_app|icon|ic_launcher_legacy)\.(?:png|webp)",entry)
            if match:
                sources.append(({"mdpi":160,"hdpi":240,"xhdpi":320,"xxhdpi":480,"xxxhdpi":640}.get(match[1],160),entry))
        for density, entry in sorted(sources,key=lambda item:abs(int(item[0])-320)):
            if not entry.endswith((".png", ".webp")) or entry not in entries:
                continue
            if archive.getinfo(entry).file_size <= 4194304:
                image = archive.read(entry)
                if image.startswith(b"\x89PNG") or (image.startswith(b"RIFF") and image[8:12] == b"WEBP"):
                    path.write_bytes(image)
                    return
    # Adaptive and vector icons can refer to compiled XML, colors, and layers.
    # Preserve the original resource IDs. Do not copy any executable or installer.
    with tempfile.TemporaryDirectory() as work:
        raw = Path(work)/"resources.zip"
        with zipfile.ZipFile(apk) as src,zipfile.ZipFile(raw,"w") as out:
            for name in src.namelist():
                if name in ("AndroidManifest.xml","resources.arsc") or (name.startswith("res/") and name.endswith((".xml",".png",".jpg",".webp"))):
                    out.writestr(name,src.read(name),compress_type=zipfile.ZIP_STORED if name=="resources.arsc" else zipfile.ZIP_DEFLATED)
        subprocess.run([android_tool("zipalign"),"-f","4",str(raw),str(path)],check=True,timeout=60)
        print("[ICON] Retained original compiled resources for "+apk.name,flush=True)

def prepare(destination):
    folder = destination / "companions"
    folder.mkdir(parents=True, exist_ok=True)
    policy = json.loads((HERE / "companion-apks.json").read_text())
    artwork = destination / "companion-icons"
    artwork.mkdir(exist_ok=True)
    # A smaller policy must also shrink incremental builds with a warm cache.
    for directory, pattern in ((folder, "*.apk"), (artwork, "*.img")):
        for old in directory.glob(pattern):
            if old.stem not in policy:
                old.unlink()
    manifest = folder / "manifest.json"
    # Both ABI builds in one invocation should use identical bytes.
    if manifest.is_file() and time.time() - manifest.stat().st_mtime < 3600:
        cached = json.loads(manifest.read_text())
        if (cached.get("policySha256") == sha256(HERE / "companion-apks.json")
                and set(cached["apps"]) == set(policy)
                and all((artwork / (alias+".img")).is_file()
                        and cached.get("artworkSha256", {}).get(alias) == sha256(artwork / (alias+".img"))
                        for alias in policy)):
            for alias, rec in cached["apps"].items():
                verify_apk(folder / (alias + ".apk"), rec)
            return
    with tempfile.TemporaryDirectory() as temp:
        data = signed_index(Path(temp))
        records = resolve(data, policy)
        for alias, rec in records.items():
            target = folder / (alias + ".apk")
            if not target.is_file() or target.stat().st_size != rec["size"] or sha256(target) != rec["sha256"]:
                with tempfile.NamedTemporaryFile(dir=folder, delete=False) as stream:
                    tmp = Path(stream.name)
                try:
                    if not reuse_companion(os.environ.get("DEDSEC_PRIOR_LAUNCHER"), alias, tmp, rec):
                        download(rec["name"].lstrip("/"), tmp, rec["size"], rec)
                    verify_apk(tmp, rec)
                    tmp.replace(target)
                finally:
                    tmp.unlink(missing_ok=True)
            else:
                verify_apk(target, rec)
            companion_icon(target,artwork/(alias+".img"),data["packages"][rec["package"]]["metadata"])
            print(f"[COMPANION] {alias} {rec['versionName']} ({rec['versionCode']}) verified", flush=True)
        result = {"repository": REPO, "repositorySigner": FINGERPRINT,
                  "artworkSha256": {a: sha256(artwork / (a+".img")) for a in policy},
                  "indexTimestamp": data["repo"]["timestamp"],
                  "policySha256": sha256(HERE / "companion-apks.json"), "apps": records}
        manifest.write_text(json.dumps(result, indent=2) + "\n")

def repository_icons(destination):
    # Reuse the exact original artwork. Only the verified companion policy supplies offline installers.
    icons=destination/"repository-icons"
    icons.mkdir(exist_ok=True)
    names={"Termux","TermuxAPI","TermuxFloat","TermuxWidget","TermuxStyling","Fennec","HeliBoard","Thunderbird","UnstoppableWallet"}
    previous=os.environ.get("DEDSEC_PRIOR_LAUNCHER")
    if previous:
        with zipfile.ZipFile(previous) as z:
            if all("assets/repository-icons/"+name+".img" in z.namelist() for name in names):
                for name in names:
                    (icons/(name+".img")).write_bytes(z.read("assets/repository-icons/"+name+".img"))
                return
    with tempfile.TemporaryDirectory() as work:
        source=Path(work)/"original.apk"
        url="https://github.com/dedsec1121fk/Android-Apps/releases/download/dedsec-launcher-v3.3.130-test-50872224084/DedSec-Launcher-3.3.130-ARM64-test.apk"
        subprocess.run(["curl","-fsSL","--retry","3","--max-time","300",url,"-o",str(source)],check=True)
        if sha256(source)!="26aa078cc15c8a63c9bd0c4a29718bcb799eaa1453bf79af61df06da3c9fbcfc":
            raise ValueError("Original icon source mismatch")
        with zipfile.ZipFile(source) as z:
            hashes=json.loads(z.read("assets/companions/manifest.json"))["artworkSha256"]
            for name in names:
                data=z.read("assets/companion-icons/"+name+".img")
                if hashlib.sha256(data).hexdigest()!=hashes[name]:
                    raise ValueError("Icon mismatch: "+name)
                (icons/(name+".img")).write_bytes(data)
        print("[PASS] Original artwork for all nine repository shortcuts",flush=True)

if __name__ == "__main__":
    prepare(Path(sys.argv[1]))
    repository_icons(Path(sys.argv[1]))
