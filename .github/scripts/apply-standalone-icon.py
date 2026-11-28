#!/usr/bin/env python3
"""Install fixed two-color artwork after expanding each standalone Android project."""
import re,sys
from pathlib import Path
def apply(project):
    project=Path(project)
    root=project/"app/src/main"
    art=project/"branding/dedsec_fixed_icon.xml"
    target=root/"res/drawable/dedsec_fixed_icon.xml"
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_bytes(art.read_bytes())
    manifest=root/"AndroidManifest.xml"
    text=manifest.read_text(encoding="utf-8")
    text,count=re.subn(r'android:icon="[^"]+"','android:icon="@drawable/dedsec_fixed_icon"',text,count=1)
    if count!=1:raise ValueError("Missing standalone application icon declaration")
    text=re.sub(r'android:roundIcon="[^"]+"','android:roundIcon="@drawable/dedsec_fixed_icon"',text)
    manifest.write_text(text,encoding="utf-8")
if __name__=="__main__":apply(sys.argv[1])
