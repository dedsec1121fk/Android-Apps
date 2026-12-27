#!/usr/bin/env python3
"""Stage exact approved EN/EL editions from the user's supplied archive revision.
No broad script discovery or runtime downloads. Only platform compatibility edits."""
import ast, hashlib, urllib.parse, urllib.request, re, json, gzip, base64
from pathlib import Path

REV="fa48d937707d2b66331593748982d8525e76c9ef"
ROOT=Path(__file__).resolve().parents[2]
PY=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/generated-embedded/python"
# source blobs verified against the uploaded ZIP and official Git tree
APPS={
"detective":("Games/Detective.py","cdfa187cdea64e0e939c314991fe1567b32faf45","Παιχνίδια/Detective.py","7428b9bb6ad3b250bce47f8d80e4120578008eaf"),
"tamagotchi":("Games/Tamagotchi.py","d7965a5274f19df7dac5b8de67c491a0c54c91ea","Παιχνίδια/Tamagotchi.py","500f47253ef7f003f3e23002c3b4dd86db1ce24e"),
"buzz":("Games/Buzz.py","f82404c42f86b59991068020f436f8522f910a19","Παιχνίδια/Buzz.py","9ad1dc212e184b0fb84f10375a07e76bd6067add"),
"qr":("Network Tools/QR Code Generator.py","bfce17ddc129288f80a897201e73c834be6cc99b","Εργαλεία Δικτύου/QR Code Generator.py","7e74c3611ca3be4d154ef402a586a062a5bec87d"),
"ctfgod":("Games/CTF God.py","2fe7500c01833bd54472e427cb17aff4873e16c9","Παιχνίδια/CTF God.py","2be6233ff4b0c9ef6361f95a01a4069dc0354c30"),
"filetype":("Developer Base/File Type Checker.py","bace12b63952d84b5bbded51b624048cff7de9d1","Βάση Προγραμματιστή/File Type Checker.py","ee050be6db4464155d80899dee60c2fee8c3328b"),
"linkshield":("Network Tools/Link Shield.py","4d58abe0d24dbaa1af7fa32b7a05af6581f4b4fd","Εργαλεία Δικτύου/Link Shield.py","74f62aa481b247f6e526f7ba456dadc877f51d0e"),
"tree":("Developer Base/Tree Explorer.py","73f553d99639066758196301f451049c81f7e519","Βάση Προγραμματιστή/Tree Explorer.py","19e2aa39cf593c2f08be0dd934250a13d843756f"),
"password":("Other Tools/Password Master.py","90e747cc744f8e1f80f087ea975a50e7f4f8d7db","Άλλα Εργαλεία/Password Master.py","f26cdc04cb043038aa47816699cbb0c3b8eea1bb"),
"smartnotes":("Developer Base/Smart Notes.py","4ca0fb61ad66cf4458ce52276896ae3548bc7b6a","Βάση Προγραμματιστή/Smart Notes.py","754755c0cc07dd8480c8180995805b955a960eab"),
"fileconverter":("Developer Base/File Converter.py","1ec8d79b8d796bdfe8976763eed70603508c9803","Βάση Προγραμματιστή/File Converter.py","898f20b14b3f63541a2c501942a79f9d73b53a23"),
"petfriends":("Games/Pet Friends.py","7411959c971fbe16c7c416ee4aea9c8fe4b29622","Παιχνίδια/Pet Friends.py","61fe49ca818fc6831f40f691f50b7e7feb9f5508"),
"terminalarcade":("Games/Terminal Arcade.py","0a54c15855fdc4ed8e60cebdc7be62e4d77420fc","Παιχνίδια/Terminal Arcade.py","56c55938f9ebc4cec7b480abc0ccb6181bcb6f65"),
"loadingscreen":("Other Tools/Loading Screen.py","39e771b9e9c2f55920183237d132e30f34383e26","Άλλα Εργαλεία/Loading Screen.py","5855a7f23960d24cb5e7fcd1b6945d023346592d"),
}
def replace_function(source,name,body):
    tree=ast.parse(source)
    node=next(n for n in ast.walk(tree) if isinstance(n,ast.FunctionDef) and n.name==name)
    lines=source.splitlines(keepends=True)
    indent=" "*node.col_offset
    replacement="\n".join(indent+l if l else "" for l in body.splitlines())+"\n"
    return "".join(lines[:node.lineno-1])+replacement+"".join(lines[node.end_lineno:])
def patch(key,source):
    if key=="loadingscreen":
        from adapt_loading_screen import adapt
        return adapt(source)
    if key=="petfriends":
        from adapt_pet_friends import adapt
        return adapt(source)
    if key=="fileconverter":
        from adapt_file_converter import adapt
        return adapt(source)
    # retain original game rules, content, menus and storage formats
    source=re.sub(r"os\.system\((?:\"clear\"|'clear')(?: if os\.name != (?:\"nt\"|'nt') else (?:\"cls\"|'cls'))?\)",'__import__("dedsec_script_host").clear()',source)
    if key=="smartnotes":
        source=source.replace("import curses","import dedsec_curses_compat as curses",1)
        source=source.replace("0 <= ch <= 255","32 <= ch <= 0x10ffff")
        source=replace_function(source,"ensure_termux_api","def ensure_termux_api():\n    return False")
        source=replace_function(source,"schedule_termux_notification","def schedule_termux_notification(title, dt, text):\n    from dedsec_script_console import schedule_note_reminder\n    return schedule_note_reminder(title, dt, text)")
    if key=="tamagotchi":
        source=replace_function(source,"notify","def notify(title, text):\n    __import__('dedsec_script_host').notify(title, text)")
    if key=="buzz":
        # Repair only the confirmed damaged base64 fragment in the Greek edition.
        damaged="HkEHnxXtrrOK5YH3N7UZU48w+QvZMUέφτασεMTEII1iS42DyxSu3rgMUrFopf"
        if damaged in source:
            source=source.replace(damaged,"HkEHnxXtrrOK5YH3N7UZU48w+QvZMUhitMTEII1iS42DyxSu3rgMUrFopf",1)
            db=next(ast.literal_eval(n.value) for n in ast.parse(source).body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=="_EMBEDDED_DB_B64" for k in n.targets))
            payload=gzip.decompress(base64.b64decode(db,validate=True))
            if hashlib.sha256(payload).hexdigest()!="3c7e3fab5029d82ecbca30869701675704f2d67540ff846c2b27ae9839ea730e":
                raise ValueError("Greek Buzz recovery checksum")
            rows=[json.loads(row) for row in payload.splitlines()]
            if len(rows)!=15000 or len({row["id"] for row in rows})!=15000:
                raise ValueError("Greek Buzz recovery record count")
        source=replace_function(source,"timed_input","def timed_input(prompt, timeout):\n    return __import__('dedsec_script_host').timed_input(prompt, timeout)")
    if key=="ctfgod":
        source=re.sub(r"ANDROID_ROOT = [^\n]+",'ANDROID_ROOT = Path.home() / "Downloads" / "CTF God"',source,count=1)
    if key in ("qr", "tree"):
        from adapt_downloads import adapt_downloads
        source = adapt_downloads(key, source)
    if key=="qr":
        source=replace_function(source,"install_and_import","def install_and_import(package):\n    __import__(package)")
    if key=="filetype":
        # Original Rich markup incorrectly uses a CSS font-size attribute.
        # Rich styles have no size parameter. Preserve text and verdict color.
        source=source.replace("[bold {color} size=16]","[bold {color}]")
        # Original binary header check compared ASCII hex instead of MZ bytes.
        source=source.replace("self.data[:2] != b'4D5A'","self.data[:2] != b'MZ'")
        source=replace_function(source,"get_target_dir","def get_target_dir():\n    return os.path.join(os.path.expanduser('~'), 'Downloads', FOLDER_NAME)")
        source=replace_function(source,"install_dependencies","def install_dependencies():\n    for lib in ('rich','requests','exifread'):\n        __import__(lib)")
    if key=="linkshield":
        source=replace_function(source,"termux_clipboard_get","def termux_clipboard_get():\n    return __import__('dedsec_script_console').clipboard_get() or None")
        source=replace_function(source,"whois_lookup","def whois_lookup(domain):\n    return __import__('dedsec_script_host').whois(domain)")
        source=replace_function(source,"install_requests","def install_requests():\n    __import__('requests')")
    if key=="tree":
        # Explicitly imported copies only, never navigate or trash launcher private files.
        source=source.replace('Path("/sdcard")','Path.home() / "Downloads"')
        source=source.replace('return Path(p).expanduser() if p else default','return __import__("dedsec_script_host").workspace_path(p or default)')
        source=source.replace('p = Path(export_path).expanduser()','p = __import__("dedsec_script_host").workspace_path(export_path)')
        source=source.replace('cur = prompt_path(lang, Path(".")).expanduser()','cur = __import__("dedsec_script_host").workspace_path(prompt_path(lang, Path(".")))')
        source=source.replace('if parent != cur:', 'if parent != cur and parent.is_relative_to(Path.home()):')
        source=replace_function(source,"termux_prefix","def termux_prefix():\n    return None")
        source=replace_function(source,"ensure_pip_package","def ensure_pip_package(pkg, import_name=None):\n    try:\n        __import__(import_name or pkg)\n        return True\n    except ImportError:\n        return False")
    if key=="password":
        source=replace_function(source,"copy_clipboard","def copy_clipboard(text):\n    return __import__('dedsec_script_host').copy_clipboard(text)")
        # Private backup folder; export only through the Android file picker.
        source=re.sub(r'backup_dir = "/storage/emulated/0/Download/[^"]+"','backup_dir = os.path.join(os.path.expanduser("~"), "Downloads", "Password Master Backup")',source)
        source=source.replace("'Αντίγραφο Ασφαλείας Password Master'","'Password Master Backup'")
        source=source.replace('getpass.getpass(', '__import__("dedsec_script_host").secret_input(')
        source=source.replace('subprocess.check_call([sys.executable, "-m", "pip", "install", "--upgrade", "pip"])','raise RuntimeError("Packaged password dependencies missing")')
    compile(source,key+".py","exec")
    return source
def stage():
    dest=PY/"dedsec_original_scripts"
    dest.mkdir(parents=True,exist_ok=True)
    (dest/"__init__.py").write_text("",encoding="utf-8")
    inventory=[]
    for key,(en,enhash,el,elhash) in APPS.items():
        for lang,path,expected in (("en",en,enhash),("el","Ελληνική Έκδοση/"+el,elhash)):
            path="Scripts/"+path
            url="https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/"+REV+"/"+urllib.parse.quote(path)
            from release_input import read_input
            data=read_input(url,3_500_001)
            actual=hashlib.sha1(("blob "+str(len(data))+"\0").encode()+data).hexdigest()
            if actual!=expected:raise ValueError("Uploaded revision mismatch: "+path)
            raw=data.decode("utf-8-sig")
            if key=="terminalarcade":
                from adapt_arcade import adapt as arcade
                if lang=="en":english_arcade=raw
                source=arcade(raw,english_arcade if lang=="el" else None)
            else:source=patch(key,raw)
            (dest/(key+"_"+lang+".py")).write_text(source,encoding="utf-8")
            inventory.append({"app":key,"locale":lang,"source":path,"git_blob":actual,"adapted_sha256":hashlib.sha256((dest/(key+"_"+lang+".py")).read_bytes()).hexdigest()})
    (PY.parent/"script-app-inventory.json").write_text(json.dumps(inventory,ensure_ascii=False,indent=2),encoding="utf-8")
    print("[SCRIPT APPS] verified",len(inventory),"original editions",flush=True)

if __name__=="__main__":stage()
