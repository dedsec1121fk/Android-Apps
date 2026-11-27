#!/usr/bin/env python3
"""Verify original signed ButSystem executable assets survive Launcher integration."""
from __future__ import annotations

import sys
from pathlib import Path
from zipfile import ZipFile

SUPPORTED=("arm64-v8a","armeabi-v7a","x86","x86_64")
def verify(original: Path, integrated: Path, abi: str = "all") -> list[str]:
    if abi != "all" and abi not in SUPPORTED:raise ValueError("Unknown ABI: "+abi)
    with ZipFile(original) as source, ZipFile(integrated) as target:
        src=set(source.namelist())
        dst=set(target.namelist())
        expected=[f"lib/{abi}/libcloudflared.so" for abi in SUPPORTED
                  if f"lib/{abi}/libcloudflared.so" in src]
        if abi!="all":expected=[name for name in expected if name.split("/")[1]==abi]
        if not expected:
            raise ValueError("Original signed ButSystem APK has no supported native tunnel libraries")
        missing=[name for name in expected if name not in dst]
        if missing:
            raise ValueError("Original ButSystem native ABIs missing from launcher: "+repr(missing))
        altered=[]
        for name in expected:
            src_info=source.getinfo(name)
            dst_info=target.getinfo(name)
            if src_info.file_size != dst_info.file_size or src_info.CRC != dst_info.CRC:
                altered.append(name)
        if altered:
            raise ValueError("Native libraries differ from original signed APK: "+repr(altered))
        return expected

def main()->int:
    if len(sys.argv) not in (3,4):
        print("Usage: verify-butsystem-native-abis.py ORIGINAL.apk LAUNCHER.apk",file=sys.stderr)
        return 2
    try:
        found=verify(Path(sys.argv[1]),Path(sys.argv[2]),sys.argv[3] if len(sys.argv)==4 else "all")
    except (OSError, ValueError) as error:
        print("FAILED ButSystem ABI parity:",str(error),file=sys.stderr)
        return 1
    print("VERIFIED ButSystem native ABI parity:",", ".join(found))
    return 0

if __name__=="__main__":
    raise SystemExit(main())
