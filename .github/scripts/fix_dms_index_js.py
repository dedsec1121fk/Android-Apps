#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, sys

repo=Path(sys.argv[1] if len(sys.argv)>1 else ".").resolve()
d=repo/"Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src=d/"DeadMansSwitch-Android-Source.zip.b64"
work=Path("/tmp/dms-js-fix")
zin=Path("/tmp/dms-js-fix-in.zip")
zout=Path("/tmp/dms-js-fix-out.zip")

shutil.rmtree(work,ignore_errors=True)
work.mkdir(parents=True)
zin.write_bytes(base64.b64decode(src.read_text(encoding="utf-8")))
with zipfile.ZipFile(zin) as z:z.extractall(work)

html=work/"app/src/main/assets/index.html"
s=html.read_text(encoding="utf-8")

start=s.find("window.nativeResult=function(kind,json)")
end=s.find("applyTheme(currentTheme())", start)
if start < 0 or end < 0:
    raise RuntimeError("nativeResult/applyTheme anchors not found")

replacement=(
    "window.nativeResult=function(kind,json){"
    "el('progress').classList.remove('show');"
    "let o;"
    "try{o=JSON.parse(json)}catch(e){o={raw:json}}"
    "el('result').textContent=kind+':\\n'+JSON.stringify(o,null,2);"
    "if(o&&o.error)alert(o.error);"
    "if(kind==='github_oauth'&&o&&o.ok){"
    "el('githubDeviceCodeBox').style.display='none';"
    "alert('GitHub connected as '+(o.owner||'your account'))"
    "}"
    "setTimeout(refreshState,250)"
    "};\n"
)
s=s[:start]+replacement+s[end:]

ready="applyTheme(currentTheme());renderPersonal();refreshState();console.log('DMS_UI_READY');setInterval(refreshState,3000);"
old="applyTheme(currentTheme());renderPersonal();refreshState();setInterval(refreshState,3000);"
if old in s:
    s=s.replace(old,ready,1)
elif "DMS_UI_READY" not in s:
    raise RuntimeError("UI initialization anchor not found")

html.write_text(s,encoding="utf-8")

# Extract inline script for a real JavaScript syntax check using Node in CI.
check=html.read_text(encoding="utf-8")
if "kind+':\\n'+JSON.stringify" not in check:
    raise RuntimeError("escaped newline fix missing")
if "DMS_UI_READY" not in check:
    raise RuntimeError("UI-ready marker missing")
if "};setTimeout(refreshState,250)};" in check:
    raise RuntimeError("duplicate nativeResult tail still present")

if zout.exists():zout.unlink()
with zipfile.ZipFile(zout,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file():z.write(p,p.relative_to(work).as_posix())
src.write_text(base64.b64encode(zout.read_bytes()).decode("ascii"),encoding="utf-8")
print("Dead Man's Switch index JavaScript fixed.")
