#!/usr/bin/env python3
"""Extract the exact original DedSec OS server template without running Settings.py."""
import ast
import hashlib
import pathlib
import sys
import urllib.request

ROOT=pathlib.Path(__file__).resolve().parents[2]
OUT=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/generated-embedded/python/dedsec_os_payload.py"
REV="fa48d937707d2b66331593748982d8525e76c9ef"
BLOB="49c7a68f88b422ab9d154ea064991f68e831c051"
URL="https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/"+REV+"/Scripts/Settings.py"
def main():
    if len(sys.argv)>1:
        data=pathlib.Path(sys.argv[1]).read_bytes()
    else:
        with urllib.request.urlopen(urllib.request.Request(URL,headers={"User-Agent":"DedSec-Android-build"}),timeout=90) as r:
            data=r.read(4*1024*1024)
    actual=hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
    if actual!=BLOB: raise ValueError("Settings.py Git blob mismatch: "+actual)
    original=OUT.parent.parent/"assets/dedsec_os/Settings.py"
    original.parent.mkdir(parents=True,exist_ok=True)
    original.write_bytes(data)
    assert original.read_bytes()==data
    tree=ast.parse(data)
    fn=next(n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=="dedsec_os_server_source")
    assignment=next(n for n in fn.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="server_template" for t in n.targets))
    source=ast.literal_eval(assignment.value)
    # Keep the user's previously requested private TEST credits cleanup.
    source=source.replace("        'help_by': 'zyxen.gr Systems Engineered',\n","").replace("Help By: zyxen.gr Systems Engineered","")
    from dedsec_hardware_skin import apply
    source=apply(source)
    assert len(source)>1000000 and "INDEX_HTML" in source
    assert 'dedsec-hardware' in source and '#c99ef1' in source
    compile(source,"dedsec_os_original.py","exec")
    OUT.parent.mkdir(parents=True,exist_ok=True)
    OUT.write_text("SOURCE_BLOB = "+repr(BLOB)+"\nTEMPLATE = "+repr(source)+"\n",encoding="utf-8")
    print("[PASS] Extracted pinned original DedSec OS desktop and server; no Settings.py execution")
if __name__=="__main__":main()
