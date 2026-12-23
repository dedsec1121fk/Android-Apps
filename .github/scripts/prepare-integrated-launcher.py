#!/usr/bin/env python3
"""Materialize eight ORIGINAL DedSec Android source projects as in-package modules.

Standalone APKs remain untouched. All source is copied into generated directories
at build-time; no APK is repackaged, embedded, extracted or installed by launcher.

This stage combines one Chaquopy runtime, assigns unique Python entrypoint names,
prefixes colliding Android resources and leaves sources in original Java packages.
"""
from __future__ import annotations
import base64
import json
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path
import xml.etree.ElementTree as ET

REPO=Path(__file__).resolve().parents[2]
PROJECTS=REPO/"Python-to-APK-AI-Toolkit/projects"
LAUNCHER=PROJECTS/"AndroidAppLauncher/app"
GENERATED=LAUNCHER/"generated-embedded"
JAVA=GENERATED/"java"
PYTHON=GENERATED/"python"
ASSETS=GENERATED/"assets"
RES=GENERATED/"res"
SOURCES=[
    ("DedSecsNetwork","net","com.dedsec.network"),
    ("DevicesFinder","devices","com.dedsec.devicesfinder"),
    ("SimpleWebsitesCreator","webcreator","com.dedsec.webcreator"),
    ("Connections","connections","com.dedsec.connections"),
    ("DedSecsServer","server","com.dedsec.server"),
    ("DigitalFootprintFinder","footprint","com.dedsec.digitalfootprint"),
    ("DeadMansSwitch","dead","com.dedsec.deadmansswitch"),
    ("ButSystem","butsystem","com.dedsec.butsystem"),
]

def unpack(project:Path,name:str)->None:
    if (project/"app/src/main/java").exists():
        return
    chunks=sorted(project.glob(name+"-Android-Source.zip.b64.part*"))
    if chunks:
        encoded=b"".join(x.read_bytes() for x in chunks)
    else:
        file=project/(name+"-Android-Source.zip.b64")
        if not file.is_file():
            raise FileNotFoundError("Source archive absent: "+name)
        encoded=file.read_bytes()
    import io
    archive=zipfile.ZipFile(io.BytesIO(base64.b64decode(encoded)))
    total=0
    for member in archive.infolist():
        p=Path(member.filename)
        if p.is_absolute() or ".." in p.parts:
            raise ValueError("Unsafe zip path "+member.filename)
        total+=member.file_size
        if total>75_000_000:
            raise ValueError("Source expansion limit reached for "+name)
        if not member.filename.startswith("app/"):
            continue
        output=project/p
        if member.is_dir():
            output.mkdir(parents=True,exist_ok=True)
        else:
            output.parent.mkdir(parents=True,exist_ok=True)
            output.write_bytes(archive.read(member))

def stage_resource_values(src:Path,prefix:str)->dict[str,set[str]]:
    mapping:dict[str,set[str]]={}
    if not src.is_dir():return mapping
    for directory in ("values","values-el"):
        folder=src/directory
        if not folder.exists():continue
        for filename in ("strings.xml",):
            xml=folder/filename
            if not xml.is_file():continue
            tree=ET.parse(xml)
            root=tree.getroot()
            # No duplicated Android resource ids between modules or launcher.
            names={}
            for child in root:
                if "name" not in child.attrib:continue
                old=child.attrib["name"]
                new="embedded_"+prefix+"_"+old
                child.set("name",new)
                names[old]=new
                mapping.setdefault(child.tag,set()).add(old)
            for child in root.iter():
                if child.text:
                    for old,new in names.items():
                        child.text=child.text.replace("@string/"+old,"@string/"+new)
            out=RES/directory/f"embedded_{prefix}.xml"
            out.parent.mkdir(parents=True,exist_ok=True)
            tree.write(out,encoding="unicode",xml_declaration=True)
    return mapping

def stage_original_icon(src:Path,prefix:str)->bool:
    """Preserve the standalone application's authored launcher icon when present."""
    for folder in ("drawable-nodpi","drawable","drawable-xxxhdpi","drawable-xxhdpi","drawable-xhdpi","drawable-hdpi","drawable-mdpi","mipmap-anydpi-v26","mipmap-xxxhdpi","mipmap-xxhdpi",
                   "mipmap-xhdpi","mipmap-hdpi","mipmap-mdpi"):
        base=src/folder
        if not base.is_dir():continue
        for basename in ("butterfly_logo","ic_launcher","dead_switch_logo","app_icon"):
            for extension in (".png",".webp",".jpg",".jpeg",".xml"):
                original=base/(basename+extension)
                if not original.is_file():continue
                # Adaptive icon XMLs refer to other drawables; only standalone
                # vectors or complete raster files are safe to copy directly.
                if extension==".xml":
                    content=original.read_text(encoding="utf-8")
                    if "<vector" not in content or "@drawable/" in content or "@mipmap/" in content:
                        continue
                target=RES/"drawable"/("original_"+prefix+"_icon"+extension)
                target.parent.mkdir(parents=True,exist_ok=True)
                shutil.copyfile(original,target)
                print("[ICON] Reused original source icon:",original,flush=True)
                return True
    return False

def restore_butsystem_offline_assets(apk:Path)->None:
    """Copy the signed standalone app's complete self-contained static bundle.

    The ButSystem release build fetches Bootstrap, MediaPipe and butterfly logos
    before packaging. Those generated assets are not present in source control.
    Copy them from the signed first-party APK, never a downloaded third-party zip.
    """
    import io
    required={
        "bootstrap.min.css","bootstrap.bundle.min.js",
        "butterfly_logo.jpg","butterfly_logo_light.jpg",
        "mediapipe/face_mesh/face_mesh.js",
        "mediapipe/face_mesh/face_mesh_solution_simd_wasm_bin.wasm",
    }
    root=PYTHON/"android_static"
    root.mkdir(parents=True,exist_ok=True)
    copied=set()
    with zipfile.ZipFile(apk) as outer:
        names=outer.namelist()
        # Chaquopy places packaged app Python modules in app.zip.
        # Chaquopy uses app.imy (ZIP-compatible) for compiled code and
        # app data, not app.zip on current Android releases.
        nested=[n for n in names if n.endswith(("chaquopy/app.imy","chaquopy/app.zip"))]
        if not nested:
            nested=[n for n in names if "chaquopy" in n and n.endswith(("/app.imy","/app.zip"))]
        if not nested:
            raise ValueError("Original signed ButSystem APK has no Chaquopy app.imy; found "+repr([n for n in names if "chaquopy" in n][:25]))
        with zipfile.ZipFile(io.BytesIO(outer.read(nested[0]))) as app:
            for member in app.infolist():
                if member.is_dir():continue
                name=member.filename.replace("\\","/")
                marker="android_static/"
                start=name.find(marker)
                if start<0:continue
                relative=name[start+len(marker):]
                if not relative or relative.startswith("/") or ".." in Path(relative).parts:
                    continue
                destination=root/relative
                destination.parent.mkdir(parents=True,exist_ok=True)
                with app.open(member) as inp, destination.open("wb") as out:
                    shutil.copyfileobj(inp,out)
                copied.add(relative)
        # AAPT packages the original bitmap icon as a normal Android resource.
        icon_candidates=[n for n in names if n.endswith("/butterfly_logo.jpg")
                         and n.startswith("res/")]
        if not icon_candidates and (root/"butterfly_logo.jpg").is_file():
            original=root/"butterfly_logo.jpg"
            icon_bytes=original.read_bytes()
        elif icon_candidates:
            icon_bytes=outer.read(icon_candidates[0])
        else:
            raise ValueError("Original ButSystem butterfly icon absent")
        target=RES/"drawable/original_butsystem_icon.jpg"
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_bytes(icon_bytes)
    missing=required-copied
    if missing:
        raise ValueError("Signed original ButSystem is missing offline resources: "+
                         ", ".join(sorted(missing)))
    print(f"[Butsystem parity] {len(copied)} offline first-party assets restored; "+
          f"original butterfly icon {target.stat().st_size} bytes",flush=True)

def stage_dead_layout(src:Path,prefix:str)->None:
    for typ,filename in [("layout","widget_dead_switch.xml"),("xml","dead_switch_widget_info.xml")]:
        inp=src/typ/filename
        if not inp.exists():continue
        content=inp.read_text(encoding="utf-8")
        for field in ("widget_help","widget_update"):
            content=content.replace("@+id/"+field,"@+id/embedded_dead_"+field)
            content=content.replace("@id/"+field,"@id/embedded_dead_"+field)
        content=content.replace("@layout/widget_dead_switch","@layout/embedded_dead_widget_dead_switch")
        content=content.replace("@drawable/dead_switch_logo","@drawable/dedsec_dead_icon")
        content=content.replace("@string/","@string/embedded_dead_")
        dest=RES/typ/("embedded_dead_"+filename)
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_text(content,encoding="utf-8")

OFFICIAL_REV="fa48d937707d2b66331593748982d8525e76c9ef"
OFFICIAL_ENGLISH={
    "Connections":("Scripts/Network Tools/Connections.py","a8677999689bbfcb53177acd6f6a2fee159ca08a","connections_core"),
    "DedSecsServer":("Scripts/Developer Base/DedSec's Server.py","d5009c647c92f23ef6c630319a90228164a8d4ca","dedsec_server_core"),
    "DigitalFootprintFinder":("Scripts/Network Tools/Digital Footprint Finder.py","7067190f861e42d716bf2c8b9f1806e74337006c","digital_footprint_core"),
}
def stage_english_core(name:str,prefix:str)->None:
    """Use the exact official English edition, not machine-translated HTML.
    Keep the Android port's private home and compatibility patches.
    """
    import hashlib
    import urllib.request
    import urllib.parse
    original,blob,module=OFFICIAL_ENGLISH[name]
    url="https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/"+OFFICIAL_REV+"/"+urllib.parse.quote(original)
    with urllib.request.urlopen(url,timeout=45) as response:
        data=response.read(1_000_001)
    actual=hashlib.sha1(("blob "+str(len(data))+"\0").encode()+data).hexdigest()
    if actual!=blob:raise ValueError("Official English script hash mismatch: "+name)
    source=data.decode("utf-8")
    key="DEDSEC_"+prefix.upper()+"_HOME"
    if name=="Connections":
        source=source.replace("pathlib.Path.home()",f'pathlib.Path(os.environ["{key}"])')
        original_signals="signal.signal(signal.SIGINT, graceful_shutdown)\nsignal.signal(signal.SIGTERM, graceful_shutdown)"
        if original_signals not in source:raise ValueError("Official Connections signal anchor missing")
        source=source.replace(original_signals,"try:\n    signal.signal(signal.SIGINT, graceful_shutdown)\n    signal.signal(signal.SIGTERM, graceful_shutdown)\nexcept (ValueError, OSError):\n    pass",1)
        source=source.replace("document.querySelector('.close-fullscreen-btn')?.remove();",
            "var closeFullscreenButton=document.querySelector('.close-fullscreen-btn');if(closeFullscreenButton)closeFullscreenButton.remove();")
        if "?.remove()" in source:raise ValueError("English Connections WebView compatibility regression")
        for old,new in (("--bg-color-main: #121212;","--bg-color-main: #000000;"),
            ("--bg-color-header: #1e1e1e;","--bg-color-header: #120D19;"),
            ("--bg-color-input: #1e1e1e;","--bg-color-input: #120D19;"),
            ("--bg-color-input-field: #2c2c2c;","--bg-color-input-field: #1A1325;"),
            ("--bg-color-bubble-self: #3737a1;","--bg-color-bubble-self: #6D4BEF;"),
            ("--text-color-header: #9c27b0;","--text-color-header: #C4B5FD; --accent-purple: #8B5CF6;"),
            ("--border-color: #333;","--border-color: #4D2B66;"),("--link-color: #90caf9;","--link-color: #C4B5FD;")):
            source=source.replace(old,new,1)
    else:
        source=source.replace("Path.home()",f'Path(os.environ["{key}"])')
        if name=="DedSecsServer":
            # Keep the old integrated app's private profile and files.
            source=source.replace('EDITION_HOME = APP_HOME / "English"','EDITION_HOME = APP_HOME / "Greek"',1)
    if name=="DigitalFootprintFinder":
        # Python 3.11 (Chaquopy) disallows backslash escapes inside f-string
        # expressions. Keep the HTML and URL escaping exactly equivalent.
        old = r"""('<a href\"' + html.escape(e['source_url'], quote=True) + '\">source</a>')"""
        # The official expression includes '=' before the quoted attribute.
        old = old.replace('href', 'href=', 1)
        new = """('<a href=' + chr(34) + html.escape(e['source_url'], quote=True) + chr(34) + '>source</a>')"""
        if old not in source:
            raise ValueError("Official Digital Footprint report compatibility anchor missing")
        source=source.replace(old,new,1)
        from footprint_report import patch_report
        source=patch_report(source, greek=False)
    compile(source,module+"_en.py","exec")
    (PYTHON/(module+"_en.py")).write_text(source,encoding="utf-8")
    print("[LOCALE] Verified official English source:",original,blob,flush=True)

NATIVE_LABELS={
    "Copy key": "Αντιγραφή κλειδιού",
    "Copy LAN link": "Αντιγραφή συνδέσμου LAN",
    "One-time key: ": "Κλειδί μίας χρήσης: ",
    "Local workspace": "Τοπικός χώρος εργασίας",
    "Copy one-time key": "Αντιγραφή κλειδιού μίας χρήσης",
    "Reload workspace": "Ανανέωση χώρου εργασίας",
    "Cloudflared (managed tunnel)": "Cloudflared (διαχειριζόμενη σήραγγα)",
    "Generate Cloudflare link": "Δημιουργία συνδέσμου Cloudflare",
    "Opening local workspace…": "Άνοιγμα τοπικού χώρου εργασίας…",
    "Local workspace ready": "Ο τοπικός χώρος εργασίας είναι έτοιμος",
    "Trusted LAN only — the LAN link uses HTTP. Keep the one-time key private and do not expose this port to the internet.": "Μόνο έμπιστο LAN — ο σύνδεσμος χρησιμοποιεί HTTP. Κράτησε το κλειδί ιδιωτικό και μην εκθέτεις τη θύρα στο διαδίκτυο.",
    "Starting local file server…": "Εκκίνηση τοπικού διακομιστή αρχείων…",
    "Copy admin login": "Αντιγραφή στοιχείων διαχειριστή",
    "Opening local file workspace…": "Άνοιγμα τοπικού χώρου αρχείων…",
    "Local file workspace ready": "Ο τοπικός χώρος αρχείων είναι έτοιμος",
    "Trusted LAN only — this file server uses HTTP. Do not expose the LAN link or port to the public internet.": "Μόνο έμπιστο LAN — ο διακομιστής χρησιμοποιεί HTTP. Μην εκθέτεις τον τοπικό σύνδεσμο ή τη θύρα στο διαδίκτυο.",
    "Cloudflare: local only — protected profile and strong administrator credential required": "Cloudflare: μόνο τοπικά — απαιτείται προστατευμένο προφίλ και ισχυρός κωδικός διαχειριστή",
    "Preparing local-network scanner…": "Προετοιμασία σάρωσης τοπικού δικτύου…",
    "Scans your connected private IPv4 LAN (up to 1022 addresses).": "Σάρωση συνδεδεμένου ιδιωτικού δικτύου IPv4 (έως 1022 διευθύνσεις).",
    "Scanning local IPv4 /": "Σάρωση τοπικού IPv4 /",
    "No devices responded to available discovery methods. Android or the Wi-Fi network may block discovery.": "Δεν βρέθηκαν συσκευές με τις διαθέσιμες μεθόδους. Το Android ή το Wi-Fi μπορεί να περιορίζει την ανίχνευση.",
    "Unsupported local subnet": "Μη υποστηριζόμενο τοπικό υποδίκτυο",
    "Scan network": "Σάρωση δικτύου",
    "Stop": "Διακοπή",
    "Save CSV": "Αποθήκευση CSV",
    "Local IP: ": "Τοπική IP: ",
    "Ready.": "Έτοιμο.",
    "Ready": "Έτοιμο",
    "Scan stopped.": "Η σάρωση διακόπηκε.",
    "Connect to a private Wi-Fi/hotspot first": "Συνδέσου πρώτα σε ιδιωτικό Wi-Fi ή hotspot",
    "CSV saved": "Το CSV αποθηκεύτηκε",
    "Preparing public-source research workspace…": "Προετοιμασία έρευνας δημόσιων πηγών…",
    "Public-source OSINT only. Verify important findings independently.": "Μόνο έρευνα δημόσιων πηγών. Επαλήθευσε ανεξάρτητα τα σημαντικά ευρήματα.",
    "Investigate": "Έρευνα",
    "Export HTML": "Εξαγωγή HTML",
    "Enter a target": "Εισαγωγή στόχου",
    "Researching public sources…": "Έρευνα δημόσιων πηγών…",
    "Report exported": "Η αναφορά εξήχθη",
    "Opening visual editor…": "Άνοιγμα οπτικού επεξεργαστή…",
    "Project saved in app": "Το έργο αποθηκεύτηκε στην εφαρμογή",
    "HTML exported": "Το HTML εξήχθη",
    "Saved projects": "Αποθηκευμένα έργα",
    "New project": "Νέο έργο",
    "Open menu": "Άνοιγμα μενού",
    "Cancel": "Ακύρωση",
    "Start": "Έναρξη",
    "Close": "Κλείσιμο",
    "Copy": "Αντιγραφή",
    "Loading…": "Φόρτωση…"
}
def localize_native(content:str)->str:
    # Translate UI call arguments only; leave protocol values and IDs unchanged.
    for en,el in NATIVE_LABELS.items():
        raw=json.dumps(en,ensure_ascii=False)
        replacement='hostText('+raw+','+json.dumps(el,ensure_ascii=False)+')'
        pattern=r'((?:\b(?:tv|tx|t|b|button|setText|setHint|setTitle|setMessage|setContentDescription)\s*\(\s*|\badd\(0,\d+,\d+,\s*|Toast\.makeText\([^,]+,\s*))'+re.escape(raw)
        content=re.sub(pattern,lambda m:m.group(1)+replacement,content)
    end=content.rindex("}")
    return content[:end]+'private String hostText(String en,String el){return "el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage())?el:en;}'+content[end:]

def stage_all()->None:
    if GENERATED.exists():shutil.rmtree(GENERATED)
    for directory in (JAVA,PYTHON,ASSETS,RES):directory.mkdir(parents=True,exist_ok=True)
    pip_specs={}
    java_files=0
    source_python=0
    for name,prefix,package in SOURCES:
        project=PROJECTS/name
        unpack(project,name)
        if name in ("Connections","DedSecsServer","DevicesFinder",
                    "DigitalFootprintFinder","SimpleWebsitesCreator"):
            subprocess.run([
                sys.executable,
                str(REPO/".github/scripts/polish-standalone-android.py"),
                str(project),name
            ],check=True)
        if name=="DeadMansSwitch":
            subprocess.run([sys.executable,str(REPO/".github/scripts/repair-dead-switch-login.py"),str(project)],check=True)
        src=project/"app/src/main"
        if not (src/"java").is_dir():
            raise FileNotFoundError("No real Java source for "+name)
        mapping=stage_resource_values(src/"res",prefix)
        if name!="ButSystem":stage_original_icon(src/"res",prefix)
        if name=="DeadMansSwitch":
            stage_dead_layout(src/"res",prefix)
            extra=RES/"values/embedded_dead_extra.xml"
            extra.parent.mkdir(parents=True,exist_ok=True)
            extra.write_text('<?xml version="1.0"?><resources><string name="embedded_dead_app_author">dedsec1121fk</string><string name="embedded_dead_app_version_display">1.0.0</string></resources>',encoding="utf-8")
        if name=="ButSystem":
            extra=RES/"values/embedded_butsystem_extra.xml"
            extra.parent.mkdir(parents=True,exist_ok=True)
            extra.write_text('<?xml version="1.0"?><resources><string name="embedded_butsystem_app_version_display">1.0.0</string></resources>',encoding="utf-8")
        for java in (src/"java").rglob("*.java"):
            relative=java.relative_to(src/"java")
            content=java.read_text(encoding="utf-8")
            # All source modules share one Python interpreter. Its startup is
            # serialized across Activity/Service worker threads.
            content=re.sub(
                r'Python\.start\(new AndroidPlatform\((this|getApplicationContext\(\))\)\)',
                lambda m:'com.dedsec.applauncher.EmbeddedPythonRuntime.start('+m.group(1)+')',
                content)
            if 'Python.start(new AndroidPlatform(' in content:
                raise ValueError("Unprotected Python.start in "+str(java))
            # The Android application generates one R class under the launcher namespace.
            if "import com.dedsec.applauncher.R;" not in content:
                content=re.sub(r"(^package [^;]+;)",r"\1\nimport com.dedsec.applauncher.R;",content,count=1,flags=re.M)
            # Honor the host's explicit language selection in each integrated
            # native Activity, without changing standalone application sources.
            if name=="DedSecsNetwork" and java.name=="MainActivity.java":
                # Standalone Network retains its picker; only the integrated
                # Activity is forced to use the launcher language.
                start=content.index("    @Override protected void attachBaseContext(Context original)")
                end=content.index("    @Override protected void onCreate",start)
                content=content[:start]+("    @Override protected void attachBaseContext(Context original) { "
                    "super.attachBaseContext(com.dedsec.applauncher.LauncherLanguage.wrap(original)); }\n\n")+content[end:]
                start=content.index("        Button language=button(")
                end=content.index("        tool=new Spinner(this);",start)
                content=content[:start]+content[end:]
            if java.name=="MainActivity.java" and "attachBaseContext(" not in content:
                pattern=r'(\bclass\s+MainActivity\s+extends\s+[\w.]+\s*\{)'
                content=re.sub(pattern,lambda m:m.group(1)+
                    '\n    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(com.dedsec.applauncher.LauncherLanguage.wrap(base)); }\n',
                    content,count=1)
            # SharedPreferences names are scoped to an APK in Android, not to a
            # Java package. Preserve independent module state in the host APK.
            content=re.sub(r'getSharedPreferences\(\s*"([^"]+)"\s*,',
                lambda m:'getSharedPreferences("embedded_'+prefix+'_'+m.group(1)+'",',
                content)
            # The authored splash icon should not resolve to the host icon.
            if name=="ButSystem" or any((RES/"drawable").glob("original_"+prefix+"_icon.*")):
                content=re.sub(r'(?<![\w.])R\.(?:drawable|mipmap)\.ic_launcher\b',
                               "R.drawable.original_"+prefix+"_icon",content)
            # Unique resource IDs per formerly standalone package.
            for kind,names in mapping.items():
                if kind not in ("string","string-array"):continue
                field="array" if kind=="string-array" else kind
                for old in names:
                    content=re.sub(r"(?<![\w.])R\."+field+r"\."+re.escape(old)+r"\b",
                        "R."+field+".embedded_"+prefix+"_"+old,content)
            if name=="DeadMansSwitch" and java.name=="MainActivity.java":
                # The original fade-out overlay can linger as a fully opaque
                # dark surface on Android emulators with animations disabled.
                # Remove it immediately when the actual HTML page is ready;
                # don't rely on the animator end callback for safety UI.
                original='''overlay.animate().alpha(0f).setDuration(260).withEndAction(() -> {
            overlay.setVisibility(View.GONE);
            loadingOverlay = null;
            loadingStatus = null;
        }).start();'''
                replacement='''overlay.animate().cancel();
        overlay.setVisibility(View.GONE);
        android.view.ViewParent parent = overlay.getParent();
        if (parent instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) parent).removeView(overlay);
        }
        loadingOverlay = null;
        loadingStatus = null;'''
                if original not in content:
                    raise ValueError("Dead Switch loading overlay anchor changed")
                content=content.replace(original,replacement)
            if name=="DeadMansSwitch":
                for kind,field in (("layout","widget_dead_switch"),("xml","dead_switch_widget_info"),("id","widget_help"),("id","widget_update")):
                    content=content.replace("R."+kind+"."+field,"R."+kind+".embedded_dead_"+field)
                content=content.replace("R.drawable.dead_switch_logo","R.drawable.dedsec_dead_icon")
                content=content.replace("R.string.app_author","R.string.embedded_dead_app_author")
                content=content.replace("R.string.app_version_display","R.string.embedded_dead_app_version_display")
            if name=="ButSystem":
                content=content.replace("R.string.app_version_display","R.string.embedded_butsystem_app_version_display")
                content=content.replace("R.string.server_channel_name","R.string.embedded_butsystem_server_channel_name")
                content=content.replace("R.string.server_channel_description","R.string.embedded_butsystem_server_channel_description")
            if name=="ButSystem":
                # Its background service is independent of the other modules;
                # never let its HOME/SQLite/secret files share the launcher root.
                content=content.replace("getFilesDir()", 'getDir("embedded_butsystem",0)')
            if name in ("Connections","DedSecsServer","DigitalFootprintFinder","ButSystem"):
                entry="embedded_"+prefix+"_android_entry"
                content=content.replace('getModule("android_entry")','getModule("'+entry+'")')
                # Original modules use getFilesDir() as a shared state root.
                # Keep each module's databases and exports isolated.
                if name in ("Connections","DedSecsServer","DigitalFootprintFinder"):
                    content=content.replace("getFilesDir().getAbsolutePath()",
                        'getDir("embedded_'+prefix+'",0).getAbsolutePath()')
            if name in OFFICIAL_ENGLISH:
                # Use the same explicitly selected locale as the native UI.
                marker='getDir("embedded_'+prefix+'",0).getAbsolutePath()'
                content=content.replace('callAttr("initialize",'+marker+')',
                    'callAttr("initialize",'+marker+',getResources().getConfiguration().getLocales().get(0).getLanguage())')
            destination=JAVA/relative
            destination.parent.mkdir(parents=True,exist_ok=True)
            if name=="Connections" and java.name=="MainActivity.java":
                menu='pm.getMenu().add(0,6,5,"Cloudflared (managed tunnel)");'
                action='case 6:showManagedTunnel();return true;'
                cleanup='void onDestroy(){'
                if not all(anchor in content for anchor in (menu,action,cleanup)):
                    raise ValueError("Connections tunnel menu or lifecycle anchor missing")
                content=content.replace(menu,menu+'pm.getMenu().add(0,7,6,"Generate Cloudflare link");',1)
                content=content.replace(action,action+'case 7:quickShare.showConnections(local);return true;',1)
                content=content.replace('private void showManagedTunnel(){',
                    'private final com.dedsec.applauncher.WebsiteShare quickShare = new com.dedsec.applauncher.WebsiteShare(this);\n    private void showManagedTunnel(){',1)
                content=content.replace(cleanup,cleanup+'quickShare.stop();',1)
                # The polished standalone source declares local in buildUi,
                # after android_entry has verified the loopback listener.
                ready='local=j.getString("localhost_url");'
                if ready not in content:
                    raise ValueError("Connections ready-workspace anchor missing")
                content=content.replace(ready,ready+
                    'new android.os.Handler(android.os.Looper.getMainLooper()).post(()->quickShare.offerConnectionsWhenReady(()->local));',1)
                status_anchor='root.addView(webStatus);'
                if status_anchor not in content:raise ValueError("Connections status anchor missing")
                content=content.replace(status_anchor,status_anchor+
                    'TextView publicStatus=tv("Cloudflare",12);publicStatus.setTextIsSelectable(true);root.addView(publicStatus);quickShare.bindWorkspaceStatus(publicStatus);',1)
            if name=="DedSecsServer" and java.name=="MainActivity.java":
                # Only protected profiles with a non-default credential may be
                # publicly shared. Never tunnel an open file-server profile.
                marker='r.addView(webStatus);'
                if marker not in content:raise ValueError("Server status anchor missing")
                content=content.replace(marker,marker+
                    'TextView cloudStatus=t("Cloudflare",12);cloudStatus.setTextIsSelectable(true);r.addView(cloudStatus);fileShare.bindWorkspaceStatus(cloudStatus);'
                    'Button publicLink=b("Generate Cloudflare link");r.addView(publicLink);'
                    'boolean protectedProfile=j.optBoolean("public_allowed",false);'
                    'String origin="http://127.0.0.1:8080/";'
                    'if(protectedProfile){publicLink.setOnClickListener(v->fileShare.showConnections(origin));new android.os.Handler(android.os.Looper.getMainLooper()).post(()->fileShare.offerConnectionsWhenReady(()->origin));}'
                    'else {publicLink.setEnabled(false);cloudStatus.setText("Cloudflare: local only — protected profile and strong administrator credential required");}',1)
                end=content.rindex("}")
                declaration='private final com.dedsec.applauncher.WebsiteShare fileShare=new com.dedsec.applauncher.WebsiteShare(this,true);'
                if "void onDestroy(" in content:
                    content,count=re.subn(r'(void onDestroy\(\)\s*\{)',r'\1fileShare.stop();',content,count=1)
                    if not count:raise ValueError("Server cleanup anchor missing")
                    end=content.rindex("}")
                    content=content[:end]+declaration+content[end:]
                else:
                    content=content[:end]+declaration+'@Override protected void onDestroy(){fileShare.stop();super.onDestroy();}'+content[end:]
            if name=="SimpleWebsitesCreator" and java.name=="MainActivity.java":
                content=content.replace('"file:///android_asset/editor.html"',
                    '("el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage())?"file:///android_asset/editor-el.html":"file:///android_asset/editor.html")')
                anchor="class Bridge{"
                if anchor not in content:
                    raise ValueError("Website editor bridge missing")
                content=content.replace(anchor, "final com.dedsec.applauncher.WebsiteShare share = new com.dedsec.applauncher.WebsiteShare(this); "+anchor+
                    "@android.webkit.JavascriptInterface public void sharePage(String page){runOnUiThread(()->share.show(page));}",1)
                if "void onDestroy(" in content:
                    content,count=re.subn(r'(void onDestroy\(\)\s*\{)',r'\1share.stop();',content,count=1)
                    if not count: raise ValueError("Website cleanup missing")
                else:
                    end=content.rindex("}")
                    content=content[:end]+"@Override protected void onDestroy(){share.stop();super.onDestroy();}"+content[end:]
            if name=="DevicesFinder" and java.name=="MainActivity.java":
                anchor='csv=c.toString();'
                if anchor not in content:raise ValueError("Devices Finder completion anchor missing")
                content=content.replace(anchor,anchor+'if(!cancel.get())com.dedsec.applauncher.ModuleNotifications.post(this,"com.dedsec.devicesfinder","Devices Finder",("el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage())?"Η σάρωση ολοκληρώθηκε. Συσκευές: ":"Scan complete. Devices: ")+found.size());',1)
                content=content.replace(' No root, Termux or nmap required.','').replace(' No root, Termux or Nmap required.','')
            if java.name=="MainActivity.java" and name in ("Connections","DedSecsServer","DevicesFinder","DigitalFootprintFinder","SimpleWebsitesCreator","DeadMansSwitch"):
                content=localize_native(content)
            if name=="ButSystem" and java.name=="ServerService.java":
                marker='pyEntry.callAttr("start", getDir("embedded_butsystem",0).getAbsolutePath(), wifiIp)'
                if marker not in content:raise ValueError("ButSystem locale start anchor missing")
                content=content.replace(marker,'pyEntry.callAttr("start", getDir("embedded_butsystem",0).getAbsolutePath(), wifiIp, com.dedsec.applauncher.LauncherLanguage.current(this))',1)
            destination.write_text(content,encoding="utf-8")
            java_files+=1
        pythonroot=src/"python"
        if pythonroot.exists():
            for py in pythonroot.rglob("*"):
                if not py.is_file():continue
                relative=py.relative_to(pythonroot)
                if relative.name=="android_entry.py":
                    relative=relative.with_name("embedded_"+prefix+"_android_entry.py")
                dest=PYTHON/relative
                dest.parent.mkdir(parents=True,exist_ok=True)
                if dest.exists() and dest.read_bytes()!=py.read_bytes():
                    raise ValueError("Different Python modules collide: "+str(relative))
                if relative.suffix==".py":
                    content=py.read_text(encoding="utf-8")
                    # One Chaquopy interpreter means os.environ['HOME'] is
                    # PROCESS-wide. Eliminate cross-app HOME mutation in the
                    # independently running Connections, Server and Footprint.
                    # Each core always resolves its private, fixed home path.
                    if name in ("Connections","DedSecsServer","DigitalFootprintFinder"):
                        root_key="DEDSEC_"+prefix.upper()+"_HOME"
                        if py.name=="android_entry.py":
                            rewritten=content.replace(
                                "os.environ['HOME']=home",
                                f'os.environ["{root_key}"]=home').replace(
                                'os.environ["HOME"]=home',
                                f'os.environ["{root_key}"]=home')
                            if rewritten==content:
                                raise ValueError("No HOME initialization found for "+name)
                            content=rewritten
                        elif name=="Connections" and py.name=="connections_core.py":
                            if "pathlib.Path.home()" not in content:
                                raise ValueError("Connections home anchor missing")
                            content=content.replace("pathlib.Path.home()",
                                f'pathlib.Path(os.environ["{root_key}"])')
                        elif name=="DedSecsServer" and py.name=="dedsec_server_core.py":
                            if "Path.home()" not in content:
                                raise ValueError("Server home anchor missing")
                            content=content.replace("Path.home()",
                                f'Path(os.environ["{root_key}"])')
                        elif name=="DigitalFootprintFinder" and py.name=="digital_footprint_core.py":
                            if "Path.home()" not in content:
                                raise ValueError("Footprint home anchor missing")
                            content=content.replace("Path.home()",
                                f'Path(os.environ["{root_key}"])')
                    if name=="ButSystem" and py.name=="android_entry.py":
                        content=content.replace('def start(files_dir: str, preferred_lan_ip: str = ""):',
                            'def start(files_dir: str, preferred_lan_ip: str = "", language: str = "en"):')
                        content=content.replace('        os.environ["HOME"] = files_dir',
                            '        os.environ["DEDSEC_BUTSYSTEM_LANG"] = "el" if language == "el" else "en"\n        os.environ["HOME"] = files_dir',1)
                    elif name=="ButSystem" and py.name=="ButSystem.py":
                        marker='lang = session.get("lang", "en")'
                        if marker not in content:raise ValueError("ButSystem locale default anchor missing")
                        content=content.replace(marker,'lang = session.get("lang", os.environ.get("DEDSEC_BUTSYSTEM_LANG", "en"))',1)
                    if name=="DedSecsServer" and py.name=="android_entry.py":
                        # New Android profiles start protected with the original
                        # random credential. Existing open profiles stay local.
                        content=content.replace("'access_mode':'open'","'access_mode':'protected'",1)
                        old="'password':_credentials.get('password',''),'running':"
                        new="'password':_credentials.get('password',''),'public_allowed':_public_allowed(),'running':"
                        if old not in content:raise ValueError("Server public-sharing status anchor missing")
                        content=content.replace(old,new,1)
                        content+="\n\ndef _public_allowed():\n    try:\n        p=_core.ACTIVE_PROFILE\n        admins=p.get('admins',[])\n        return bool(_core.profile_is_protected(p) and admins and all(len(str(a.get('termux_password',''))) >= 12 for a in admins))\n    except Exception:\n        return False\n"
                    if name in OFFICIAL_ENGLISH and py.name=="android_entry.py":
                        module=OFFICIAL_ENGLISH[name][2]
                        if "def initialize(home):" not in content:raise ValueError("Locale initialization anchor missing: "+name)
                        content=content.replace("def initialize(home):","def initialize(home, language='el'):",1)
                        # Keep the edition fixed for a live server; a process restart
                        # after changing language is necessary to avoid mixed responses.
                        content=content.replace("importlib.import_module('"+module+"')",
                            "importlib.import_module('"+module+"_en' if language=='en' else '"+module+"')",1)
                    dest.write_text(content,encoding="utf-8")
                    source_python+=1
                else:
                    shutil.copyfile(py,dest)
        if name in OFFICIAL_ENGLISH:
            stage_english_core(name,prefix)
            source_python+=1
        # No APKs are ever included. Only source UI assets are copied.
        assets=src/"assets"
        if assets.is_dir():
            for file in assets.rglob("*"):
                if not file.is_file():continue
                relative=file.relative_to(assets)
                target=ASSETS/relative
                target.parent.mkdir(parents=True,exist_ok=True)
                if target.exists() and target.read_bytes()!=file.read_bytes():
                    raise ValueError("Conflicting source UI asset "+str(relative))
                if name=="SimpleWebsitesCreator" and relative.as_posix()=="editor.html":
                    editor=file.read_text(encoding="utf-8").replace(" — no Termux required.",".").replace("a standalone responsive HTML page","a responsive HTML page")
                    button='<button onclick="exportHtml()">'
                    if button not in editor: raise ValueError("Website export control missing")
                    editor=editor.replace(button,'<button onclick="Android.sharePage(html())">Cloudflare</button>'+button,1)
                    target.write_text(editor,encoding="utf-8")
                    translated=editor.replace("<html>","<html lang=\"el\">",1)
                    for en,el in {"Create, preview, save, reopen and export a responsive HTML page.":"Δημιούργησε, προεπισκόπησε, αποθήκευσε και εξήγαγε προσαρμοζόμενη σελίδα HTML.","Website title":"Τίτλος ιστοτόπου","Navigation labels (comma separated)":"Στοιχεία πλοήγησης (με κόμμα)","Main heading":"Κύρια επικεφαλίδα","Content":"Περιεχόμενο","Background":"Φόντο","Accent":"Χρώμα έμφασης","Text color":"Χρώμα κειμένου","Font":"Γραμματοσειρά","Footer":"Υποσέλιδο","Preview":"Προεπισκόπηση","Save project":"Αποθήκευση έργου","Export HTML":"Εξαγωγή HTML","Saved projects":"Αποθηκευμένα έργα","New project":"Νέο έργο","Load project":"Φόρτωση έργου","Delete project":"Διαγραφή έργου","Cloudflare":"Cloudflare","Build something simple and beautiful.":"Δημιούργησε κάτι απλό και όμορφο."}.items():
                        translated=translated.replace(">"+en+"<",">"+el+"<")
                    for en,el in (("My Website","Ο ιστότοπός μου"),("Home,About,Contact","Αρχική,Σχετικά,Επικοινωνία"),("Welcome","Καλώς ήρθες"),("Made with Simple Websites Creator","Δημιουργήθηκε με Simple Websites Creator")):
                        translated=translated.replace('value="'+en+'"','value="'+el+'"')
                    (ASSETS/"editor-el.html").write_text(translated,encoding="utf-8")
                else:
                    shutil.copy2(file,target)
        gradle=project/"app/build.gradle"
        if gradle.exists():
            for spec in re.findall(r'\binstall\s*["\']([^"\']+)["\']',gradle.read_text(encoding="utf-8")):
                base=re.split(r'(?=[<>=!~])',spec)[0].strip().lower().replace("_","-")
                if base in pip_specs and pip_specs[base]!=spec:
                    print(f"[EMBED] Python constraint conflict {base}: {pip_specs[base]} vs {spec}; using original first",flush=True)
                pip_specs.setdefault(base,spec)
        print(f"[EMBED] Linked original source: {name} ({package})",flush=True)
    # Additional original bilingual CLI scripts, checked against the uploaded archive.
    import importlib.util
    cli_spec=importlib.util.spec_from_file_location("prepare_original_cli",REPO/".github/scripts/prepare-original-cli-scripts.py")
    cli_stage=importlib.util.module_from_spec(cli_spec)
    cli_spec.loader.exec_module(cli_stage)
    for base,spec in cli_stage.stage().items():
        pip_specs.setdefault(base,spec)
    source_python+=2*len(cli_stage.ROWS)
    # ButSystem's original Java ServerService invokes a native cloudflared
    # executable in nativeLibraryDir. Carry only this verified native code
    # dependency from the original signed APK, never the APK container.
    native_apk=REPO/"APPS/ButSystem/ButSystem.apk"
    if not native_apk.is_file():
        raise FileNotFoundError("Missing signed ButSystem native binary source")
    android_home=__import__("os").environ.get("ANDROID_HOME","")
    signer=Path(android_home)/"build-tools/36.0.0/apksigner"
    if not signer.is_file():
        raise FileNotFoundError("Android apksigner required for native binary extraction")
    subprocess.run([str(signer),"verify",str(native_apk)],check=True,
        stdout=subprocess.DEVNULL)
    extracted=0
    with zipfile.ZipFile(native_apk) as z:
        files=set(z.namelist())
        # Preserve all verified native architectures shipped by the original
        # signed universal APK; do not silently drop 32-bit Android 8 devices.
        for abi in ("arm64-v8a","armeabi-v7a","x86","x86_64"):
            entry=f"lib/{abi}/libcloudflared.so"
            if entry not in files:
                print(f"[EMBED] Native Cloudflare tunnel unavailable for {abi}",flush=True)
                continue
            size=z.getinfo(entry).file_size
            if size<=0 or size>150_000_000:
                raise ValueError("Unexpected cloudflared native library size")
            output=GENERATED/"jniLibs"/abi/"libcloudflared.so"
            output.parent.mkdir(parents=True,exist_ok=True)
            with z.open(entry) as fp, output.open("wb") as dest:
                shutil.copyfileobj(fp,dest,1024*1024)
            with output.open("rb") as binary:
                if binary.read(4)!=b"\x7fELF":
                    raise ValueError("Unrecognized native cloudflared binary")
            extracted+=1
            print(f"[EMBED] Native ButSystem tunnel code for {abi}: {size} bytes",flush=True)
    if extracted==0:
        print("[EMBED] Warning: original signed ButSystem APK contains no native tunnel library",flush=True)
    restore_butsystem_offline_assets(native_apk)
    # Fail before Gradle if resource source sets would define the same ID twice.
    for locale in ("values","values-el"):
        claimed={}
        for file in sorted((RES/locale).glob("*.xml")):
            resource_root=ET.parse(file).getroot()
            for child in resource_root:
                rid=child.attrib.get("name")
                if not rid:continue
                key=(child.tag,rid)
                if key in claimed:
                    raise ValueError(f"Duplicate Android resource {key} in {claimed[key]} and {file}")
                claimed[key]=str(file)
    print("[EMBED] Android resources have no conflicting IDs",flush=True)
    # Materialize only explicitly supported original editions from the verified revision.
    subprocess.run([sys.executable,str(REPO/".github/scripts/prepare-script-apps.py")],check=True)
    for spec in ("qrcode==8.2","Pillow","rich","ExifRead","colorama","zxcvbn","cryptography","PyJWT==2.10.1"):
        base=re.split(r'(?=[<>=!~])',spec)[0].strip().lower().replace("_","-")
        pip_specs.setdefault(base,spec)
    # Extras: these packaged resources are used by directly embedded Java WebViews.
    # A single Python runtime serves every Python-based module.
    dependencies=["implementation 'androidx.biometric:biometric:1.1.0'",
        "implementation 'androidx.core:core:1.15.0'",
        "implementation 'androidx.lifecycle:lifecycle-service:2.8.7'",
        "implementation 'androidx.camera:camera-core:1.4.2'",
        "implementation 'androidx.camera:camera-camera2:1.4.2'",
        "implementation 'androidx.camera:camera-lifecycle:1.4.2'",
        "implementation 'androidx.camera:camera-video:1.4.2'",
        "implementation 'info.guardianproject:tor-android:0.4.8.17.2'",
        "implementation 'info.guardianproject:jtorctl:0.4.5.7'"]
    gradle_lines=[
        "// Generated from the original maintained standalone projects.",
        "chaquopy { defaultConfig { version = '3.11'; pip {",
    ]
    gradle_lines.extend(f'    install "{value}"' for value in pip_specs.values())
    gradle_lines.extend(["} } }","dependencies {",*(f"    {d}" for d in dependencies),"}"])
    output=GENERATED/"dependencies.gradle"
    output.write_text("\n".join(gradle_lines)+"\n",encoding="utf-8")
    (GENERATED/"source-inventory.json").write_text(json.dumps({
        "source_projects":[name for name,_,_ in SOURCES],
        "original_cli_modules":[r["module"] for r in json.loads((PYTHON/"dedsec_original_inventory.json").read_text(encoding="utf-8"))],
        "java_files":java_files,"python_files":source_python,
        "python_packages":list(pip_specs.values()),
        "contains_apks":False
    },indent=2)+"\n",encoding="utf-8")
    if list(GENERATED.rglob("*.apk")):
        raise ValueError("Embedded source bundle cannot include APK binaries")
    print(f"[EMBED] Complete: {len(SOURCES)} original source modules, {java_files} Java, {source_python} Python scripts, {len(pip_specs)} Python dependencies; ZERO nested APK files",flush=True)
    print(f"[EMBED] Dependencies: {list(pip_specs.values())}",flush=True)

if __name__=="__main__":
    stage_all()
