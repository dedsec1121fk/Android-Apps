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
assert len(records)==28 and len({r["module"] for r in records})==28
for r in records:
    p=P/(r["module"]+".py")
    assert p.is_file(),p
    compile(p.read_text(encoding="utf-8"),str(p),"exec")
    if "buzz" in r["module"]:
        tree=ast.parse(p.read_text(encoding="utf-8"))
        db=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=="_EMBEDDED_DB_B64" for k in n.targets))
        rows=[json.loads(x) for x in gzip.decompress(base64.b64decode(db,validate=True)).splitlines()]
        assert len(rows)==15000 and len({x["id"] for x in rows})==15000
# Validate the actual package used by dedsec_script_console, not only the flat files.
package=P/"dedsec_original_scripts"
for edition in ("en","el"):
    for key in ("ctfgod","detective","tamagotchi","buzz","qr","linkshield","tree","filetype","password","smartnotes","fileconverter","petfriends","terminalarcade","loadingscreen"):
        path=package/(key+"_"+edition+".py")
        assert path.is_file(),path
        source=path.read_text(encoding="utf-8")
        compile(source,str(path),"exec")
        if key=="buzz":
            db=next(ast.literal_eval(n.value) for n in ast.parse(source).body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=="_EMBEDDED_DB_B64" for k in n.targets))
            rows=[json.loads(x) for x in gzip.decompress(base64.b64decode(db,validate=True)).splitlines()]
            assert len(rows)==15000 and len({x["id"] for x in rows})==15000
print("[PASS] 28 flat and 28 actual packaged original editions compile; Buzz record counts verified")
# Exercise the actual packaged Python bridge with safe local game startup/cancel.
runner=r'''
import pathlib,sys,tempfile
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    seen=False
    finished=False
    def write(self,s): sys.__stderr__.write(s)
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
for key in ("ctfgod","detective","tamagotchi","buzz","qr","linkshield","tree","password"):
    for lang in ("en","el"):
        subprocess.run([sys.executable,"-c",runner,str(P),str(APP/"src/main/python"),key,lang],check=True,timeout=30)
        print("[PASS] Original console app startup/cancel",key,lang,flush=True)

# File Type Checker is intentionally a batch scanner, not an interactive menu.
# First run creates its folder, subsequent run scans imported files. Exercise
# both paths and verify that the original analyzer really reports the hash.
filetype_runner=r'''
import hashlib, pathlib, sys, tempfile
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    def __init__(self): self.frames=[]
    def write(self,s): self.frames.append(str(s))
    def clearOutput(self): pass
    def isCancelled(self): return False
    def readLine(self,*args): raise AssertionError("Batch scanner should not prompt")
with tempfile.TemporaryDirectory() as home:
    b=Bridge()
    console.run("filetype",sys.argv[3],home,b)
    folder=pathlib.Path(home)/"Downloads"/"File Type Checker"
    assert folder.is_dir(), "".join(b.frames)
    payload=b"DedSec local test fixture\\n"
    fixture=folder/"fixture.txt"
    fixture.write_bytes(payload)
    b.frames.clear()
    console.run("filetype",sys.argv[3],home,b)
    output="".join(b.frames)
    assert hashlib.sha256(payload).hexdigest() in output, output
    assert fixture.read_bytes()==payload,output
    assert "HASH_ERROR" not in output,output
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",filetype_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=30)
    print("[PASS] Original File Type Checker folder creation and actual imported-file SHA256 report",lang,flush=True)

# Exercise both Smart Notes menus with actual packaged source, not a rewrite.
notes_runner=r'''
import json, pathlib, sys, tempfile
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
lang=sys.argv[3]
name="Example" if lang=="en" else "Δοκιμή"
body="Hello" if lang=="en" else "Καλημέρα"
class Bridge:
    def __init__(self):
        self.commands=iter(["/enter",name,"/enter",body,"/save","/down","/enter",name,"/enter","v","b","b","/esc"])
        self.frames=[]; self.finished=False
    def clearOutput(self): pass
    def write(self,s): self.frames.append(s)
    def isCancelled(self): return self.finished
    def readLine(self,timeout,secret):
        try: return next(self.commands)
        except StopIteration:
            self.finished=True
            return None
with tempfile.TemporaryDirectory() as home:
    b=Bridge()
    console.run("smartnotes",lang,home,b)
    notes=json.loads((pathlib.Path(home)/".smart_notes.json").read_text())
    assert notes[name]==body,notes
    assert any(body in frame for frame in b.frames)
    assert not b.finished
    assert not (pathlib.Path(home)/".smart_notes_error.log").exists()
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",notes_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=30)
    print("[PASS] Smart Notes original add/search/view/Unicode persistence",lang,flush=True)

# Test the reminder bridge without changing the original note model or touching a real phone.
reminder_runner=r'''
import sys,datetime,importlib
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    def scheduleNoteReminder(self,title,iso,text,at):
        assert title=="Δοκιμή" and text=="Καλημέρα"
        assert iso=="2030-01-02T03:04:05+00:00"
        assert at==1893553445000
        return True
console._bridge=Bridge()
dt=datetime.datetime(2030,1,2,3,4,5,tzinfo=datetime.timezone.utc)
assert console.schedule_note_reminder("Δοκιμή",dt,"Καλημέρα")
'''
subprocess.run([sys.executable,"-c",reminder_runner,str(P),str(APP/"src/main/python")],check=True,timeout=10)
print("[PASS] Smart Notes reminder bridge Unicode and epoch",flush=True)

for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",runner,str(P),str(APP/"src/main/python"),"fileconverter",lang],check=True,timeout=30)
    print("[PASS] File Converter original menu startup",lang,flush=True)

# Exercise the exact packaged converter functions using synthetic local files.
converter_runner=r'''
import csv, importlib, json, os, pathlib, sys, tempfile
from PIL import Image
sys.path[:0]=[sys.argv[1],sys.argv[2]]
with tempfile.TemporaryDirectory() as directory:
    os.environ["HOME"]=directory
    module=importlib.import_module("dedsec_original_scripts.fileconverter_"+sys.argv[3])
    module.setup_folders()
    root=pathlib.Path(module.BASE_CONVERTER_PATH)
    source=root/"PNG"/"sample.png"
    Image.new("RGB",(8,8),(201,158,241)).save(source)
    assert module.convert_file(None,str(source),"JPG")[0]
    assert Image.open(root/"JPG"/"sample.jpg").size==(8,8)
    assert module.convert_file(None,str(source),"PDF")[0]
    assert (root/"PDF"/"sample.pdf").read_bytes().startswith(b"%PDF")
    csvfile=root/"CSV"/"data.csv"
    csvfile.write_text("name,value\nexample,42\n",encoding="utf-8")
    assert module.convert_file(None,str(csvfile),"JSON")[0]
    result=root/"JSON"/"data.json"
    assert json.loads(result.read_text())==[{"name":"example","value":"42"}]
    csvfile.unlink()
    assert module.convert_file(None,str(result),"CSV")[0]
    with csvfile.open() as f: assert list(csv.DictReader(f))==[{"name":"example","value":"42"}]
    assert module.convert_file(None,str(csvfile),"TXT")[0]
    assert "example" in (root/"TXT"/"data.txt").read_text()
    import dedsec_script_console
    calls=[]
    class Bridge:
        def writeTextPdf(self,text,path):
            calls.append((text,path))
    dedsec_script_console._bridge=Bridge()
    txt=root/"TXT"/"test.txt"
    txt.write_text("Δοκιμή 42",encoding="utf-8")
    for item in (txt,csvfile,result):
        ok,msg=module.convert_file(None,str(item),"PDF")
        assert ok,msg
        assert calls[-1][1]==str(root/"PDF"/(item.stem+".pdf"))
    assert "Δοκιμή" in calls[0][0] and "example" in calls[1][0] and "example" in calls[2][0]
    txt.write_text("a"*262145)
    assert not module.convert_file(None,str(txt),"PDF")[0]
    assert not module.convert_file(None,str(csvfile),"MP4")[0]
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",converter_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=30)
    print("[PASS] File Converter image/PDF/CSV/JSON/text round trip and unsupported format gate",lang,flush=True)

pet_runner=r'''
import os, pathlib, sys, tempfile, json, wave, threading
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    def __init__(self):
        self.commands=iter([None,"f",None,"p",None,"b",None,"t",None,"n","Buddy2","/enter",None,"q"])
        self.frames=[]
    def isTimedGame(self):return True
    def isCancelled(self):return False
    def readLine(self,timeout,secret):return next(self.commands)
    def renderFrame(self,frame):self.frames.append(frame)
    def write(self,text):sys.__stderr__.write(text)
    def clearOutput(self):pass
    def playGameAudio(self,path,loop):
        with wave.open(path) as wav:assert wav.getnframes()>0
        return True
    def stopGameAudio(self,loop):pass
    def openGameUrl(self,url):return False
with tempfile.TemporaryDirectory() as home:
    bridge=Bridge()
    console.run("petfriends",sys.argv[3],home,bridge)
    save=pathlib.Path(home)/"Pet Friends/petfriends_save.json"
    data=json.loads(save.read_text())
    assert data["pets"][0]["nickname"]=="Buddy2",data["pets"][0]
    assert len(bridge.frames)>3
    assert not [t.name for t in threading.enumerate() if t.name.startswith('dedsec-pet-')], 'Audio worker survived game shutdown'
    for path in (pathlib.Path(home)/'Pet Friends/sounds').glob('*.wav'):
        with wave.open(str(path)) as audio:assert audio.getnframes()>0, path
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",pet_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=45)
    print("[PASS] Pet Friends original care actions, Unicode-capable input and persistent rename",lang,flush=True)

for lang in ("en","el"):
    import os
    with tempfile.TemporaryDirectory() as home:
        env=dict(os.environ,HOME=home)
        arcade=P/"dedsec_original_scripts"/("terminalarcade_"+lang+".py")
        subprocess.run([sys.executable,str(arcade),"--selftest"],env=env,check=True,timeout=30)
        result=subprocess.run([sys.executable,str(arcade)],input="q\n",env=env,check=True,capture_output=True,text=True,timeout=20)
        assert "Terminal Arcade" in result.stdout
        print("[PASS] Terminal Arcade all 45 modules, 40 entrypoints, logic sanity and menu exit",lang,flush=True)

archive_runner=r'''
import bz2,gzip,importlib,io,os,pathlib,sys,tarfile,tempfile,zipfile
sys.path[:0]=[sys.argv[1],sys.argv[2]]
with tempfile.TemporaryDirectory() as directory:
    os.environ["HOME"]=directory
    module=importlib.import_module("dedsec_original_scripts.fileconverter_"+sys.argv[3])
    module.setup_folders()
    root=pathlib.Path(module.BASE_CONVERTER_PATH)
    data="Καλημέρα".encode("utf-8")
    for ext in ("zip","tar","tar.gz","tar.bz2","gz","bz2"):
        suffix=ext.split(".")[-1]
        folder=root/suffix.upper()
        source=folder/("sample."+ext)
        if ext=="zip":
            with zipfile.ZipFile(source,"w") as archive:archive.writestr("folder/data.txt",data)
        elif ext.startswith("tar"):
            with tarfile.open(source,"w"+(":"+suffix if "." in ext else "")) as archive:
                info=tarfile.TarInfo("folder/data.txt");info.size=len(data);archive.addfile(info,io.BytesIO(data))
        else:
            with (gzip.open if ext=="gz" else bz2.open)(source,"wb") as archive:archive.write(data)
        ok,message=module.convert_file(None,str(source),suffix.upper())
        assert ok,message
        dest=pathlib.Path(message.split(": ",1)[1])
        assert next(x for x in dest.rglob("*") if x.is_file()).read_bytes()==data
    source=root/"ZIP"/"bad.zip"
    with zipfile.ZipFile(source,"w") as archive:archive.writestr("../escape.txt",b"bad")
    assert not module.convert_file(None,str(source),"ZIP")[0]
    source=root/"TAR"/"bad.tar"
    with tarfile.open(source,"w") as archive:
        info=tarfile.TarInfo("link");info.type=tarfile.SYMTYPE;info.linkname="/tmp";archive.addfile(info)
    assert not module.convert_file(None,str(source),"TAR")[0]
    assert not list(root.rglob("escape.txt")) and not list(root.rglob(".extract-*"))
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",archive_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=30)
    print("[PASS] File Converter portable archive extraction, traversal and symlink rejection",lang,flush=True)

loading_runner=r'''
import importlib,sys,tempfile,os
sys.path[:0]=[sys.argv[1],sys.argv[2]]
import dedsec_script_console as console
class Bridge:
    banner=None
    def setTerminalBanner(self,art,seconds):
        if not 0<=seconds<=30 or not art.strip() or len(art)>8000:return False
        self.banner=(art,seconds);return True
    def updateTerminalBannerDelay(self,seconds):
        if self.banner is None or not 0<=seconds<=30:return False
        self.banner=(self.banner[0],seconds);return True
    def removeTerminalBanner(self):
        self.banner=None;return True
with tempfile.TemporaryDirectory() as directory:
    os.environ["HOME"]=directory
    bridge=Bridge();console._bridge=bridge
    app=importlib.import_module("dedsec_original_scripts.loadingscreen_"+sys.argv[3])
    app.install_loading_screen(10)
    assert bridge.banner[1]==10 and len(bridge.banner[0])>100
    art=bridge.banner[0]
    app.update_delay(5);assert bridge.banner==(art,5)
    app.update_delay(-1);assert bridge.banner==(art,5)
    app.remove_loading_screen();assert bridge.banner is None
    values=iter(["Custom ASCII",""])
    app.input=lambda:next(values)
    app.install_custom_loading_screen(10)
    assert "Custom ASCII" in bridge.banner[0]
    assert not os.path.exists(os.path.join(directory,".bashrc"))
'''
for lang in ("en","el"):
    subprocess.run([sys.executable,"-c",loading_runner,str(P),str(APP/"src/main/python"),lang],check=True,timeout=15)
    print("[PASS] Loading Screen original art, custom art, delay and removal bridge",lang,flush=True)
