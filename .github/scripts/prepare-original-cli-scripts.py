#!/usr/bin/env python3
"""Stage explicitly reviewed original script editions, verified against the supplied ZIP.
No changes to gameplay, algorithms, menus, or source translations. Only Android adapters.
"""
from pathlib import Path
import hashlib, urllib.parse, urllib.request, json, ast, base64, gzip
REV="fa48d937707d2b66331593748982d8525e76c9ef"
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/generated-embedded/python"
# Each digest is taken from the user's supplied ZIP, not from a mutable branch.
ROWS=[
("ctfgod","Games","Παιχνίδια","CTF God","ac6abdaebf04ce489956cf2cfbffe4d3920c59ec51d840c8225cbe5a3ed78deb","3bc74603673880426418b920a1af71760f74243c5176cdd0bce6da03cc81df8c"),
("detective","Games","Παιχνίδια","Detective","428239d84b9d4eb64f7c7ae0e9b38f9a93acfe9e8f210e72e4cf52654cc5ba4d","1f616957ffd19834d8ff42bd2abce04990d3658e812099a404860bb24ed282b0"),
("tamagotchi","Games","Παιχνίδια","Tamagotchi","91587ed5c52893ffa2d4de2a9a376583f41b7a20cc5241bc52b4aa940bd4654a","b1f219b5b48057161d7785357016baac6cf8e9a97b7c7ac4b0888ed0c3c3e79e"),
("buzz","Games","Παιχνίδια","Buzz","a7754e8f1861ea04f4d72c7ed137995dca16313ddc840ce661cd16574f9e4e80","c7cba062dc1e1bea249605f4c1d5deb05da9b55b56c243e7f47dc8d68ffde5b7"),
("qr","Network Tools","Εργαλεία Δικτύου","QR Code Generator","46b5538ed465ffcdab3945ecd295dc89f9bdf34380d0a7b28a184d1411010624","4af4a2e86783b653b5f59ac7cbef6823dd44566cd7e8310016817e26959d2cd4"),
("linkshield","Network Tools","Εργαλεία Δικτύου","Link Shield","90014a9df3e3b180581a86110e3f390d13e71fd2bd4f3c0509b76c83e8c8458a","a2094c720e1f823f95846b023c151d4d64f598edbbf5fd31fc3bbdf2586be4d8"),
("tree","Developer Base","Βάση Προγραμματιστή","Tree Explorer","f25757eb37838ad693ce2b86bbaa7eb9c83808149a19e7b47ad31277781d04a8","c80879b356f2d578db772fe28d21fe471ca701bcc6b60e51b50f3634b67d15d3"),
("filechecker","Developer Base","Βάση Προγραμματιστή","File Type Checker","ef30ab34591978e6e3134ad04ad3d16d4f80592b9ac2b6e0b2cbc0f10d0f2ff5","0add522ac03ee9cd483f6855dcff2e85b8702dfb3072a4c91baec8ee463291e1"),
("password","Other Tools","Άλλα Εργαλεία","Password Master","d369f111505874837c69be464fc7732d9659c16d7032169ed88dd4edc81f7480","a24e8f1c54cbeabcac05f182b915cc5301cf1bd50c1dd0b242db2f21a2b2b0b0"),
("smartnotes","Developer Base","Βάση Προγραμματιστή","Smart Notes","8f935b52b4327bd2b2c7e7df7dd62ca123392212732e98e2414da49f23fecb44","681270be6c20586124d0fe0b0bbb5c90d15f360d420294655c003f60ab7d561b"),
("fileconverter","Developer Base","Βάση Προγραμματιστή","File Converter","6730a9421925074637275044fa2ee2dc954c90a67ffac4adaf3167456c599e7d","15663375664cd5d61781234b4e9a36c2a8b091b9935a4f13fb148fa416d203b3"),
("petfriends","Games","Παιχνίδια","Pet Friends","9685b5bdcc498022e97ec8a340013dc823302c61f9b3ea31b46796ceae2f9de8","62ed11949a5ac71a53385ea741db3db86cfd602121c2564a62c24548cc23500c"),
("terminalarcade","Games","Παιχνίδια","Terminal Arcade","fcda2987977122a018e1aeb9e0476d9d45af2b83d9cf2af026a5969b38a8d95a","ef5479f0169b8936ecbd78893bc14719a2116dbeb33faefab4f4ce61ca63e314"),
("loadingscreen","Other Tools","Άλλα Εργαλεία","Loading Screen","41e03f0a1b7c5b9691bc771dd89b2b943e6d7fc40c7b9267983ad27313a534e9","053c38e5401c5cdc98a21b9df722d7a071e7e28e6dbbd12c8d77d880880704f0"),
]
# These are the only modules the Android console can run.
PACKAGES={"qrcode":"qrcode","pillow":"Pillow","requests":"requests","rich":"rich","exifread":"ExifRead","colorama":"colorama","zxcvbn":"zxcvbn","cryptography":"cryptography"}

def patch_function(source,name,body):
    """Replace a platform-dependent function body only; preserve declaration."""
    tree=ast.parse(source)
    matches=[n for n in ast.walk(tree) if isinstance(n,(ast.FunctionDef,ast.AsyncFunctionDef)) and n.name==name]
    if len(matches)!=1:raise ValueError("Unexpected function anchor "+name)
    node=matches[0]
    lines=source.splitlines(keepends=True)
    indent=" "*(node.col_offset+4)
    lines[node.body[0].lineno-1:node.end_lineno]=[indent+x+"\n" for x in body.splitlines()]
    return "".join(lines)

def adapt(key,source):
    if key=="loadingscreen":
        from adapt_loading_screen import adapt
        return adapt(source)
    if key=="petfriends":
        from adapt_pet_friends import adapt
        return adapt(source)
    if key=="fileconverter":
        from adapt_file_converter import adapt
        return adapt(source)
    if key=="buzz":
        # The uploaded Greek edition accidentally translated 3 Base64 bytes
        # into a Greek word. Recover the exact original stream: brute-force
        # reconstruction matched the original gzip CRC/size and 15,000 IDs.
        if "HkEHnxXtrrOK5YH3N7UZU48w+QvZMUέφτασεMTEII1iS42DyxSu3rgMUrFopf" in source:
            source=source.replace("HkEHnxXtrrOK5YH3N7UZU48w+QvZMUέφτασεMTEII1iS42DyxSu3rgMUrFopf","HkEHnxXtrrOK5YH3N7UZU48w+QvZMUhitMTEII1iS42DyxSu3rgMUrFopf",1)
            db=next(ast.literal_eval(n.value) for n in ast.parse(source).body if isinstance(n,ast.Assign) and any(isinstance(k,ast.Name) and k.id=="_EMBEDDED_DB_B64" for k in n.targets))
            data=gzip.decompress(base64.b64decode(db,validate=True))
            if hashlib.sha256(data).hexdigest()!="3c7e3fab5029d82ecbca30869701675704f2d67540ff846c2b27ae9839ea730e":raise ValueError("Greek Buzz recovery checksum")
            rows=[json.loads(row) for row in data.splitlines()]
            if len(rows)!=15000 or len({row["id"] for row in rows})!=15000:raise ValueError("Greek Buzz question recovery incomplete")
            print("[ORIGINAL CLI] Greek Buzz database recovered; 15000 original rows; CRC verified",flush=True)
        source=patch_function(source,"timed_input","from dedsec_script_console import timed_input as android_timed_input\nreturn android_timed_input(prompt, timeout)")
    if key=="smartnotes":
        source=source.replace("import curses","import dedsec_curses_compat as curses",1)
        source=source.replace("0 <= ch <= 255","32 <= ch <= 0x10ffff")
        # Native Android reminder adapter; original note storage is unchanged.
        source=patch_function(source,"ensure_termux_api","return False")
        source=patch_function(source,"schedule_termux_notification","from dedsec_script_console import schedule_note_reminder\nreturn schedule_note_reminder(title, dt, text)")
    if key=="tamagotchi":
        source=patch_function(source,"notify","from dedsec_script_console import notify\nnotify(title, text)")
    if key=="filechecker":
        source=patch_function(source,"get_target_dir","return os.path.join(os.path.expanduser('~'), 'Downloads', FOLDER_NAME)")
        source=patch_function(source,"install_dependencies","import rich, requests, exifread")
    if key in ("qr", "tree"):
        from adapt_downloads import adapt_downloads
        source = adapt_downloads(key, source)
    if key=="qr":
        source=patch_function(source,"install_and_import","__import__(package)")
    if key=="linkshield":
        source=patch_function(source,"termux_clipboard_get","from dedsec_script_console import clipboard_get\nreturn clipboard_get()")
        source=patch_function(source,"install_requests","import requests")
        source=patch_function(source,"pkg_install","print('System package installation is unavailable in the Android app.')")
    if key=="tree":
        # Keep the original tree commands inside this tool's imported workspace.
        source=source.replace('return Path(p).expanduser() if p else default', 'return android_workspace_path(Path(p).expanduser() if p else default)')
        source=source.replace('if parent != cur:', 'if parent != cur and parent.resolve().is_relative_to(Path.home().resolve()):')
        source=source.replace('p = Path(export_path).expanduser()', 'p = android_workspace_path(Path(export_path).expanduser())')
        source=source.replace('def prompt_path(lang:', 'def android_workspace_path(p):\n    root=Path.home().resolve()\n    p=Path(p).resolve()\n    if not p.is_relative_to(root):\n        raise ValueError("Select an imported file or folder in this app workspace")\n    return p\n\ndef prompt_path(lang:',1)
        # Do not install shell aliases in the Android application sandbox.
        source=patch_function(source,"install_self","print('Already installed inside DedSec Launcher.')\nreturn 0")
        source=source.replace('Path("/sdcard")','(Path.home() / "Downloads")')
    if key=="ctfgod":
        source=source.replace('if IS_TERMUX else Path.home() / "Downloads" / "CTF God"','if False else Path.home() / "Downloads" / "CTF God"')
    if key=="password":
        source=patch_function(source,"copy_clipboard","from dedsec_script_console import clipboard_set\nclipboard_set(text)")
        source=source.replace('if not os.path.exists("/storage/emulated/0"):','if True:')
        # Dependencies are prepackaged; a runtime pip or process restart is not supported.
        source=source.replace('    subprocess.check_call([sys.executable, "-m", "pip", "install", "--upgrade", "pip"])','    raise RuntimeError("Bundled password dependencies unavailable")')
    # The original clear-screen actions are handled by the in-app console.
    return source

def stage():
    OUT.mkdir(parents=True,exist_ok=True)
    records=[]
    for key,en,el,name,sha_en,sha_el in ROWS:
        for lang,folder,expected in (("en",en,sha_en),("el","Ελληνική Έκδοση/"+el,sha_el)):
            path="Scripts/"+folder+"/"+name+".py"
            url="https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/"+REV+"/"+urllib.parse.quote(path)
            from release_input import read_input
            data=read_input(url,4_000_001)
            if hashlib.sha256(data).hexdigest()!=expected:raise ValueError("Uploaded ZIP source mismatch: "+path)
            raw=data.decode("utf-8-sig")
            if key=="terminalarcade":
                from adapt_arcade import adapt as arcade
                if lang=="en":english_arcade=raw
                source=arcade(raw,english_arcade if lang=="el" else None)
            else:source=adapt(key,raw)
            module="dedsec_original_"+key+"_"+lang
            compile(source,module+".py","exec")
            (OUT/(module+".py")).write_text(source,encoding="utf-8")
            records.append({"module":module,"original_path":path,"original_sha256":expected})
            print("[ORIGINAL CLI]",key,lang,expected,flush=True)
    (OUT/"dedsec_original_inventory.json").write_text(json.dumps(records,indent=2,ensure_ascii=False),encoding="utf-8")
    return PACKAGES
if __name__=="__main__":
    stage()
    # The preflight must stage the exact package the Java console imports,
    # not just the flat legacy inventory used by the APK verifier.
    import subprocess, sys
    subprocess.run([sys.executable,str(ROOT/".github/scripts/prepare-script-apps.py")],check=True)
