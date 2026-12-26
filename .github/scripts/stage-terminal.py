"""Share the launcher's reviewed script console and pinned script sources with Terminal."""
from pathlib import Path
import json, hashlib, re, shutil
root = Path(__file__).resolve().parents[2] / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher"
app = root/"app/src/main"
generated = root/"app/generated-embedded"
out = root/"terminal/build/reviewed"
if out.exists():
    shutil.rmtree(out)
java = out/"java/com/dedsec/applauncher"
package = out/"python/dedsec_original_scripts"
for directory in (java,package):
    directory.mkdir(parents=True)
keys = re.findall(r'^\s*\{"([a-z]+)",', (root/"terminal/src/main/java/com/dedsec/terminal/TerminalTools.java").read_text(), re.M)
expected = {(k,l) for k in keys for l in ("en","el")}
assert len(expected)==26 and "loadingscreen" not in keys
for row in json.loads((generated/"script-app-inventory.json").read_text()):
    pair = row["app"],row["locale"]
    if pair not in expected:
        continue
    name = "_".join(pair)+".py"
    source = generated/"python/dedsec_original_scripts"/name
    data = source.read_bytes()
    assert hashlib.sha256(data).hexdigest()==row["adapted_sha256"]
    (package/name).write_bytes(data)
    expected.remove(pair)
assert not expected, expected
(package/"__init__.py").touch()
for name in ("dedsec_script_console.py","dedsec_script_host.py","dedsec_curses_compat.py"):
    shutil.copyfile(app/"python"/name,package.parent/name)
for name in ("LauncherSafeInsets","TerminalLoadingScreen","EmbeddedPythonRuntime","OriginalScriptActivity","SmartNotesReminderReceiver"):
    source = (app/"java/com/dedsec/applauncher"/(name+".java")).read_text()
    if name=="OriginalScriptActivity":
        source=source.replace("LauncherLanguage.current(this)","com.dedsec.terminal.TerminalTools.language(this)")
        source=source.replace('DedSecCatalog.byPackage("script."+key).name','com.dedsec.terminal.TerminalTools.title(key,language)')
        source=source.replace('ModuleNotifications.post(','com.dedsec.terminal.TerminalTools.notifyUser(')
        source=source.replace(',"loadingscreen"','')
    if name=="SmartNotesReminderReceiver":
        source=source.replace('new Intent(c,SmartNotesActivity.class)','new Intent(c,OriginalScriptActivity.class).putExtra("script","smartnotes")').replace('SmartNotesActivity.class.getName()','OriginalScriptActivity.class.getName()')
    (java/(name+".java")).write_text(source)
print("Verified and staged 26 reviewed editions for standalone Terminal")
