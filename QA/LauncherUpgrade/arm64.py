"""Build the single-ABI preview only from the verified 3.3.154 phone release."""
import hashlib, json, shutil, sys, zipfile
from pathlib import Path

source=Path("dual.apk")
with source.open("rb") as f:
    assert hashlib.file_digest(f,"sha256").hexdigest()=="e7d86158c89278502d550e797ff97016bc468442562302cb5a75ca27280696e0"
metadata="assets/chaquopy/build.json"

def skip(name):
    if name in {"META-INF/DEDSEC-T.SF","META-INF/DEDSEC-T.EC","META-INF/MANIFEST.MF"}:
        return True
    if "armeabi-v7a" not in name:return False
    assert name.startswith(("lib/armeabi-v7a/","assets/chaquopy/","assets/packages/armeabi-v7a."))
    return True

with zipfile.ZipFile(source) as src:
    keep={i.filename:i for i in src.infolist() if not skip(i.filename)}
    info=json.loads(src.read(metadata))
    info["assets"]={k:v for k,v in info["assets"].items() if "armeabi-v7a" not in k}
    if sys.argv[1]=="build":
        # Write new local headers and central directory. Keep compressed libraries
        # and stored resources/DEX for native extraction and direct memory mapping.
        with zipfile.ZipFile("unsigned.apk","w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as dst:
            for name,entry in keep.items():
                target=zipfile.ZipInfo(name,(2026,1,1,0,0,0))
                target.compress_type=entry.compress_type
                target.create_system=0
                target.external_attr=0x20
                if name==metadata:
                    dst.writestr(target,json.dumps(info,indent=4).encode())
                else:
                    with src.open(entry) as inf,dst.open(target,"w") as outf:
                        shutil.copyfileobj(inf,outf,1024*1024)
    elif sys.argv[1]=="check":
        def sha(z,name):
            with z.open(name) as f:return hashlib.file_digest(f,"sha256").digest()
        with zipfile.ZipFile(sys.argv[2]) as result:
            assert len(result.namelist())==len(set(result.namelist()))
            assert not any("armeabi-v7a" in n for n in result.namelist())
            assert {n for n in result.namelist() if not skip(n)}==set(keep)
            for n in keep:
                if n==metadata:
                    assert json.loads(result.read(n))==info
                else:
                    assert sha(result,n)==sha(src,n),n
                    assert result.getinfo(n).compress_type==keep[n].compress_type
            print("PASS signed ARM64 package retains every shared and ARM64 payload byte")
    else:raise ValueError("build or check")
