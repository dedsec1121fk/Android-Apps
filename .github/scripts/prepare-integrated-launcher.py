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
                # The explicit auto-sharing preference is checked before opening
                # any tunnel. Wait for the original activity's loopback URL.
                content,count=re.subn(
                    r'(super\.onCreate\([^;]*\);)',
                    lambda m:m.group(1)+'new android.os.Handler(android.os.Looper.getMainLooper()).post(()->quickShare.offerConnectionsWhenReady(()->local));',
                    content,count=1)
                if count!=1:
                    raise ValueError("Connections startup anchor missing")
            if name=="SimpleWebsitesCreator" and java.name=="MainActivity.java":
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
                    dest.write_text(content,encoding="utf-8")
                    source_python+=1
                else:
                    shutil.copyfile(py,dest)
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
                    editor=file.read_text(encoding="utf-8")
                    button='<button onclick="exportHtml()">'
                    if button not in editor: raise ValueError("Website export control missing")
                    editor=editor.replace(button,'<button onclick="Android.sharePage(html())">Cloudflare</button>'+button,1)
                    target.write_text(editor,encoding="utf-8")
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
