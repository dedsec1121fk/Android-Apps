#!/usr/bin/env python3
"""Create one small native standalone Phone Specs APK from the identical launcher source."""
from pathlib import Path
import xml.etree.ElementTree as ET
import shutil

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main"
TARGET=ROOT/"Python-to-APK-AI-Toolkit/projects/PhoneSpecs/app/generated"

def main():
    source_java=SOURCE/"java/com/dedsec/applauncher/PhoneSpecsActivity.java"
    if not source_java.is_file():raise FileNotFoundError(source_java)
    if TARGET.exists():shutil.rmtree(TARGET)
    java=TARGET/"java/com/dedsec/phonespecs/PhoneSpecsActivity.java"
    java.parent.mkdir(parents=True,exist_ok=True)
    src=source_java.read_text(encoding="utf-8")
    expected="package com.dedsec.applauncher;"
    if not src.startswith(expected):raise ValueError("Phone Specs package changed; inspect")
    java.write_text(src.replace(expected,"package com.dedsec.phonespecs;",1),encoding="utf-8")
    for language,basename in (("values","en"),("values-el","el")):
        original=SOURCE/"res"/language/"strings.xml"
        tree=ET.parse(original)
        keep=ET.Element("resources")
        app=ET.SubElement(keep,"string",{"name":"app_name"})
        app.text="DedSec Phone Specs"
        count=0
        for child in tree.getroot():
            name=child.get("name","")
            if name.startswith("phone_specs_"):
                keep.append(child)
                count+=1
        if count<40:raise ValueError("Missing translated Phone Specs resources "+language)
        dest=TARGET/"res"/language/"strings.xml"
        dest.parent.mkdir(parents=True,exist_ok=True)
        ET.ElementTree(keep).write(dest,encoding="unicode",xml_declaration=True)
        print("[Phone Specs] "+basename+" translations "+str(count),flush=True)
    print("[Phone Specs] standalone uses the exact launcher source, API 26+, no native ABI",flush=True)
if __name__=="__main__":
    main()
