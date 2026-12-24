#!/usr/bin/env python3
"""Validate the staged exact editions and Android console contracts before Gradle."""
import ast,hashlib,json,re,sys,xml.etree.ElementTree as ET
from pathlib import Path
root=Path(__file__).resolve().parents[2]
app=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app"
java=app/"src/main/java/com/dedsec/applauncher"
stage=app/"generated-embedded"
data=json.loads((stage/"script-app-inventory.json").read_text())
keys={x["app"] for x in data}
assert len(keys)==14 and len(data)==28
catalog=(java/"DedSecCatalog.java").read_text()
activity=(java/"OriginalScriptActivity.java").read_text()
host=(app/"src/main/python/dedsec_script_console.py").read_text()
assert set(re.findall(r'new Item\("[^"]+", "script\.([a-z]+)"',catalog))==keys-{'loadingscreen'}
for key in keys:
    assert '"'+key+'"' in activity and '"'+key+'"' in host
    assert {x["locale"] for x in data if x["app"]==key}=={"en","el"}
    for lang in ("en","el"):
        path=stage/"python/dedsec_original_scripts"/(key+"_"+lang+".py")
        record=next(x for x in data if x["app"]==key and x["locale"]==lang)
        assert re.fullmatch(r"[0-9a-f]{40}",record["git_blob"])
        assert hashlib.sha256(path.read_bytes()).hexdigest()==record["adapted_sha256"],str(path)
        text=path.read_text()
        ast.parse(text,feature_version=(3,11))
        compile(text,str(path),"exec")
for file in ("dedsec_script_console.py","dedsec_script_host.py","dedsec_curses_compat.py"):
    compile((app/"src/main/python"/file).read_text(),file,"exec")
assert "dedsec_original_scripts." in host
home=(java/"HomeActivity.java").read_text()
assert 'localActivity("com.dedsec.applauncher.OriginalScriptActivity").putExtra("script",packageName.substring(7))' in home
assert 'return new Intent().setClassName(getPackageName(),className);' in home
manifest=ET.parse(app/"src/main/AndroidManifest.xml")
ns="{http://schemas.android.com/apk/res/android}"
node=next(x for x in manifest.iter("activity") if x.get(ns+"name")==".OriginalScriptActivity")
assert node.get(ns+"exported")=="false" and node.get(ns+"process")==":scriptconsole"
assert 'LauncherLanguage.current(this)' in activity
assert "original_script_languages" not in activity
assert 'putExtra("launcher_language",greek()?"el":"en")' in (java/"HomeActivity.java").read_text()
assert "scroll.post(()->{updateTerminalGeometry();start(language);})" in activity
assert "public int terminalRows()" in activity and "public int terminalColumns()" in activity
network=(stage/"java/com/dedsec/network/MainActivity.java").read_text()
assert "LauncherLanguage.wrap(original)" in network and "Button language=button(" not in network
assert "ACTION_OPEN_DOCUMENT" in activity and "ACTION_CREATE_DOCUMENT" in activity
print("[PASS] thirteen visible built-ins and one terminal helper, 28 exact bilingual editions, Java catalog and console bridge agree")
