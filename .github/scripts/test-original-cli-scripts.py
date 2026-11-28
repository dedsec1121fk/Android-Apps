#!/usr/bin/env python3
"""Headless checks on staged original editions; no network or real-device modifications."""
import ast
import base64
import gzip
import json
from pathlib import Path
import subprocess
import sys
import tempfile
ROOT=Path(__file__).resolve().parents[2]
APP=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app"
P=APP/"generated-embedded/python"
records=json.loads((P/"dedsec_original_inventory.json").read_text(encoding="utf-8"))
assert len(records)==18 and len({r["module"] for r in records})==18
for r in records:
    p=P/(r["module"]+".py")
    assert p.is_file(),p
    compile(p.read_text(encoding="utf-8"),str(p),"exec")
    if "buzz" in r["module"]:
        tree=ast.parse(p.read_text(encoding="utf-8"))
        db=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=="_EMBEDDED_DB_B64" for k in n.targets))
        rows=[json.loads(x) for x in gzip.decompress(base64.b64decode(db,validate=True)).splitlines()]
        assert len(rows)==15000 and len({x["id"] for x in rows})==15000
print("[PASS] 18 original modules compile; each Buzz edition has 15,000 valid records")
# Exercise the actual packaged Python bridge with safe local game startup/cancel.
runner=r'''
import pathlib,sys,tempfile
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    seen=False
    finished=False
    def write(self,s): pass
    def clearOutput(self): pass
    def isCancelled(self): return self.finished
    def readLine(self,timeout,secret):
        self.seen=True;self.finished=True;return None
    def notifyMessage(self,*args): pass
    def getClipboard(self):return ""
    def setClipboard(self,*args):pass
with tempfile.TemporaryDirectory() as home:
    b=Bridge()
    console.run(sys.argv[3],sys.argv[4],home,b)
    assert b.seen, "Original game never reached its initial interactive prompt"
'''
for key in ("ctfgod","detective","tamagotchi","buzz"):
    for lang in ("en","el"):
        subprocess.run([sys.executable,"-c",runner,str(P),str(APP/"src/main/python"),key,lang],check=True,timeout=30)
        print("[PASS] Original console game startup",key,lang,flush=True)
