#!/usr/bin/env python3
"""Android Savior v0.1: local portable backups; no account/token extraction."""
import argparse, datetime, hashlib, json, os, re, shlex, shutil, stat, subprocess, sys, tempfile, zipfile
from pathlib import Path, PurePosixPath

FORMAT = "android-savior"
LIMIT = 16 * 1024**3
CHUNK = 1024 * 1024
PKG = re.compile(r"[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)+\Z")

def command(args, root=False):
    return ["su", "-c", shlex.join(args)] if root else args

def run(args, root=False):
    return subprocess.check_output(command(args, root), stderr=subprocess.DEVNULL, text=True, timeout=30)

def safe_name(name):
    p = PurePosixPath(name)
    if not name or "\\" in name or "\x00" in name or p.is_absolute() or any(x in ("", ".", "..") for x in name.split("/")):
        raise ValueError("Unsafe path: " + name)
    return p

def backup(out, sources, apks=False, root=False):
    out = Path(out).expanduser().resolve()
    if out.exists():
        raise FileExistsError(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    roots = [Path(x).expanduser().resolve(strict=True) for x in sources]
    if any(out == p or (p.is_dir() and out.is_relative_to(p)) for p in roots):
        raise ValueError("Choose a destination outside the selected source folders")
    if root and run(["id", "-u"], True).strip() != "0":
        raise RuntimeError("Root permission was not granted")
    manifest = {"format": FORMAT, "version": 1, "created": datetime.datetime.now(datetime.timezone.utc).isoformat(),
                "mode": "root-assisted" if root else "portable", "entries": [], "warnings": []}
    tmp = out.with_name(out.name + ".partial")
    total = 0
    used = set()
    def add(z, name, stream):
        nonlocal total
        safe_name(name)
        if name in used:
            raise ValueError("Duplicate archive entry " + name)
        used.add(name)
        h = hashlib.sha256(); size = 0
        with z.open(name, "w", force_zip64=True) as dst:
            while True:
                block = stream.read(CHUNK)
                if not block: break
                total += len(block); size += len(block)
                if total > LIMIT: raise ValueError("Backup exceeds 16 GiB limit")
                h.update(block); dst.write(block)
        manifest["entries"].append({"path": name, "size": size, "sha256": h.hexdigest()})
    def add_file(z, p, name):
        if p.is_symlink() or not p.is_file(): return
        with p.open("rb") as f: add(z, name, f)
    def walk_error(exc): raise exc
    try:
        # Exclusive creation prevents accidental replacement of an existing partial file.
        with tmp.open("xb") as raw, zipfile.ZipFile(raw, "w", zipfile.ZIP_DEFLATED, compresslevel=3, allowZip64=True) as z:
            for index, p in enumerate(roots):
                prefix = "files/" + str(index) + "/" + p.name
                if p.is_file(): add_file(z, p, prefix)
                elif p.is_dir():
                    for base, dirs, files in os.walk(p, followlinks=False, onerror=walk_error):
                        dirs[:] = [d for d in dirs if not (Path(base)/d).is_symlink()]
                        for name in sorted(files):
                            f = Path(base)/name
                            add_file(z, f, prefix + "/" + f.relative_to(p).as_posix())
            if apks:
                packages = sorted(set(x.removeprefix("package:").strip() for x in run(["pm","list","packages","-3"], root).splitlines()))
                manifest["packages"] = [p for p in packages if PKG.fullmatch(p)]
                for package in manifest["packages"]:
                    for i, line in enumerate(run(["pm","path",package], root).splitlines()):
                        if not line.startswith("package:"): continue
                        path = line[8:].strip()
                        if not path.startswith("/data/app/") or not path.endswith(".apk"):
                            manifest["warnings"].append("Unsupported APK location: " + package); continue
                        name = "apks/" + package + "/" + str(i) + "-" + Path(path).name
                        if root:
                            proc = subprocess.Popen(command(["cat",path], True), stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
                            try:
                                with proc.stdout as f: add(z,name,f)
                                if proc.wait() != 0: raise OSError("APK read failed: " + package)
                            finally:
                                if proc.poll() is None: proc.kill(); proc.wait()
                        else:
                            add_file(z, Path(path), name)
                if not manifest["packages"]: manifest["warnings"].append("No visible user packages; Android package visibility may restrict Termux.")
            if root:
                try:
                    manifest["magisk_module_names"] = [x for x in run(["ls","-1","/data/adb/modules"], True).splitlines() if re.fullmatch(r"[A-Za-z0-9_.-]+",x)]
                except (OSError,subprocess.SubprocessError): manifest["warnings"].append("Module inventory unavailable")
            if not manifest["entries"]: raise ValueError("No accessible files were selected")
            z.writestr("manifest.json", json.dumps(manifest,ensure_ascii=False,indent=2))
        verify(tmp)
        # Never overwrite an existing backup.
        # Android shared storage often does not support hard links.
        try:
            os.link(tmp,out)
        except FileExistsError:
            raise
        except OSError:
            created = False
            try:
                with out.open("xb") as dst, tmp.open("rb") as src:
                    created = True
                    shutil.copyfileobj(src,dst,CHUNK)
                verify(out)
            except Exception:
                if created: out.unlink(missing_ok=True)
                raise
        tmp.unlink()
    except Exception:
        # Only clean up a file we created, not an earlier partial file.
        if 'raw' in locals(): tmp.unlink(missing_ok=True)
        raise
    print("Verified backup:", out, len(manifest["entries"]), "files")
    for w in manifest["warnings"]: print("Warning:",w)

def verify(archive):
    with zipfile.ZipFile(archive) as z:
        infos = z.infolist()
        names = [i.filename for i in infos]
        if len(set(names)) != len(names) or len(names) > 200000: raise ValueError("Duplicate or too many entries")
        for i in infos:
            safe_name(i.filename)
            if i.is_dir() or stat.S_ISLNK(i.external_attr >> 16): raise ValueError("Unexpected archive entry")
        meta = z.getinfo("manifest.json")
        if meta.file_size > 64*1024**2: raise ValueError("Manifest too large")
        m = json.loads(z.read(meta))
        if m["format"] != FORMAT or m["version"] != 1: raise ValueError("Unsupported backup")
        entries = m["entries"]
        expected = {e["path"] for e in entries}
        if len(expected)!=len(entries) or expected | {"manifest.json"} != set(names): raise ValueError("Manifest mismatch")
        if sum(z.getinfo(n).file_size for n in expected)>LIMIT: raise ValueError("Archive exceeds size limit")
        for e in entries:
            n=e["path"]
            if not n.startswith(("files/","apks/")): raise ValueError("Invalid entry category")
            if z.getinfo(n).file_size != e["size"]: raise ValueError("Size mismatch: "+n)
            h=hashlib.sha256()
            with z.open(n) as f:
                for block in iter(lambda:f.read(CHUNK),b""): h.update(block)
            if h.hexdigest()!=e["sha256"]: raise ValueError("Checksum mismatch: "+n)
        return m

def restore(archive, destination):
    m=verify(archive)
    dest=Path(destination).expanduser().resolve()
    if dest.exists(): raise FileExistsError("Choose a new, empty destination path")
    dest.mkdir(parents=True)
    try:
        with zipfile.ZipFile(archive) as z:
            for e in m["entries"]:
                target=dest.joinpath(*safe_name(e["path"]).parts)
                target.parent.mkdir(parents=True,exist_ok=True)
                with z.open(e["path"]) as src,target.open("xb") as out:
                    shutil.copyfileobj(src,out,CHUNK)
    except Exception:
        shutil.rmtree(dest)
        raise
    print("Restored to",dest,"; APKs are extracted, not automatically installed.")

def vault(source, destination, decrypt=False):
    """Encrypt or decrypt an explicitly user-selected export, never read account databases."""
    import getpass
    try:
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        from cryptography.exceptions import InvalidTag
    except ImportError as e:
        raise RuntimeError("Install the cryptography Python package to use the vault") from e
    src = Path(source).expanduser().resolve(strict=True)
    dst = Path(destination).expanduser().resolve()
    if dst.exists(): raise FileExistsError(dst)
    max_size = 8 * 1024**2
    if src.stat().st_size > max_size + (48 if decrypt else 0):
        raise ValueError("Vault supports files up to 8 MiB")
    password = getpass.getpass("Vault passphrase (16–128 printable ASCII characters): ")
    if not 16 <= len(password) <= 128 or not all(32 <= ord(c) <= 126 for c in password):
        raise ValueError("Use 16–128 printable ASCII characters")
    if not decrypt and password != getpass.getpass("Confirm passphrase: "):
        raise ValueError("Passphrases do not match")
    with src.open("rb") as f: data = f.read(max_size + 49)
    if decrypt:
        if len(data) < 48 or len(data)>max_size+48 or data[:4] != b"ASV1":
            raise ValueError("Invalid Android Savior vault")
        header, payload = data[:32], data[32:]
        salt, nonce = header[4:20], header[20:32]
    else:
        if len(data)>max_size: raise ValueError("File too large")
        salt, nonce = os.urandom(16), os.urandom(12)
        header = b"ASV1" + salt + nonce
    key = hashlib.pbkdf2_hmac("sha256",password.encode("ascii"),salt,600000,32)
    try:
        result = AESGCM(key).decrypt(nonce,payload,header) if decrypt else header + AESGCM(key).encrypt(nonce,data,header)
    except InvalidTag as e:
        raise ValueError("Wrong passphrase or damaged vault") from e
    dst.parent.mkdir(parents=True,exist_ok=True)
    created = False
    try:
        with dst.open("xb") as f:
            created = True
            f.write(result)
            f.flush()
            os.fsync(f.fileno())
    except Exception:
        if created: dst.unlink(missing_ok=True)
        raise
    print("Vault decrypted — output is plaintext; import it and remove the plaintext copy." if decrypt else "Encrypted vault saved.")

def accounts():
    print("""Account migration (no root required):
1. Google Password Manager: https://passwords.google.com/
2. Official passwords/passkeys transfer: https://support.google.com/chrome/answer/13068232
3. Google Takeout: https://takeout.google.com/
4. Account recovery and security: https://myaccount.google.com/security
Use the official authenticated transfer. Do not select password CSVs, recovery codes,
tokens or private keys for the ordinary unencrypted backup. Keep credentials in an
encrypted password-manager vault, or encrypt a file you exported yourself with vault-encrypt. Reauthorize apps on the target device.
For private app data, use the app's supported export or a trusted root backup tool
such as Neo Backup, separately, after checking ROM compatibility.""")
    if shutil.which("termux-open-url"):
        subprocess.run(["termux-open-url","https://support.google.com/chrome/answer/13068232"],check=False)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest="action",required=True)
    b=sub.add_parser("backup"); b.add_argument("archive"); b.add_argument("sources",nargs="*"); b.add_argument("--apks",action="store_true"); b.add_argument("--root",action="store_true",help="Root-assisted APK export and module inventory only")
    v=sub.add_parser("verify"); v.add_argument("archive")
    r=sub.add_parser("restore"); r.add_argument("archive"); r.add_argument("destination")
    sub.add_parser("accounts")
    for action in ("vault-encrypt","vault-decrypt"):
        q=sub.add_parser(action); q.add_argument("source"); q.add_argument("destination")
    a=parser.parse_args()
    if a.action=="backup":
        print("Local unencrypted ZIP. Select only ordinary files; do not include credentials.")
        backup(a.archive,a.sources,a.apks,a.root)
    elif a.action=="verify":
        m=verify(a.archive); print("Verified",len(m["entries"]),"entries;",m.get("mode"))
    elif a.action=="restore": restore(a.archive,a.destination)
    elif a.action in ("vault-encrypt","vault-decrypt"): vault(a.source,a.destination,a.action=="vault-decrypt")
    else: accounts()

if __name__=="__main__":
    try: main()
    except (OSError,ValueError,RuntimeError,zipfile.BadZipFile,subprocess.SubprocessError) as e:
        print("Android Savior:",e,file=sys.stderr); sys.exit(1)
