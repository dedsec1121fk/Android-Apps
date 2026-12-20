#!/usr/bin/env python3
"""Bundle an immutable v86 npm release and smoke-test an actual Linux boot.
Bundle the guest and firmware at build time; Android never downloads them."""
import pathlib, subprocess, tempfile, tarfile, urllib.request, shutil, sys, json, hashlib
ROOT=pathlib.Path(__file__).resolve().parents[2]
DEST=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/linux-vm"
VERSION="0.5.476"
REF="9457e7a2f6890f3133bb6ac0f749e588f63c4c36"
FILES={"seabios.bin":"https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/seabios.bin","vgabios.bin":"https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/vgabios.bin","buildroot.bin":"https://i.copy.sh/buildroot-bzimage68.bin","tinycore.iso":"https://i.copy.sh/TinyCore-11.0.iso"}
SMOKE=r"""import { V86 } from './libv86.mjs';
import path from 'node:path';
const base=process.cwd();
const vm=new V86({wasm_path:path.join(base,'v86.wasm'),memory_size:128*1024*1024,vga_memory_size:2*1024*1024,bios:{url:path.join(base,'seabios.bin')},vga_bios:{url:path.join(base,'vgabios.bin')},bzimage:{url:path.join(base,'buildroot.bin'),async:false},filesystem:{},cmdline:'tsc=reliable random.trust_cpu=on',autostart:true,disable_keyboard:true,disable_mouse:true,disable_speaker:true});
let seen='',sent=false,finished=false;
const timeout=setTimeout(()=>{console.error('Linux VM boot timeout: '+seen.slice(-1800));process.exit(1)},90000);
vm.add_listener('serial0-output-byte',b=>{seen=(seen+String.fromCharCode(b)).slice(-8000);if(!sent&&/~% $/.test(seen)){sent=true;vm.serial0_send("uname -s\n");}
if(!finished&&sent&&/(?:^|\n)Linux\r?\n/.test(seen)){finished=true;clearTimeout(timeout);console.log('[PASS] Independent Linux kernel boot and uname command');vm.destroy().then(()=>process.exit(0));}});
"""
GRAPHICAL=r"""import { V86 } from './libv86.mjs';
import path from 'node:path';
const base=process.cwd();
const vm=new V86({wasm_path:path.join(base,'v86.wasm'),memory_size:Number(process.argv[2])*1024*1024,vga_memory_size:4*1024*1024,bios:{url:path.join(base,'seabios.bin')},vga_bios:{url:path.join(base,'vgabios.bin')},cdrom:{url:path.join(base,'tinycore.iso'),async:false},boot_order:0x123,autostart:true,disable_speaker:true});
let timer,dimensions,guestMarker='',desktopReady=false,videoReady=false,finished=false;
function done(){if(!finished&&desktopReady&&videoReady){finished=true;clearTimeout(timeout);console.log('[PASS] DedSec desktop guest extension initialized and graphical video mode sustained',dimensions);vm.destroy().then(()=>process.exit(0));}}
vm.add_listener('serial0-output-byte',byte=>{guestMarker=(guestMarker+String.fromCharCode(byte)).slice(-1024);if(guestMarker.includes('DEDSEC_DESKTOP_EXTENSION_READY')){desktopReady=true;done();}});
const timeout=setTimeout(()=>{console.error('Graphical boot did not reach expected video mode and desktop marker',dimensions,guestMarker);try{console.error('Guest text:',vm.screen_adapter.get_text_screen().join('\n'));}catch(_){}process.exit(1);},180000);
vm.add_listener('screen-set-size',size=>{dimensions=size;clearTimeout(timer);
if(size[0]>=640&&size[1]>=480&&size[2]>=8)timer=setTimeout(()=>{videoReady=true;done();},7000);});
"""
def fetch(url,path):
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"DedSec-Linux-VM/1.0"}),timeout=30) as response:
        data=response.read(25*1024*1024+1)
    if not 1024<=len(data)<=25*1024*1024: raise ValueError("Unexpected asset size: "+url)
    path.write_bytes(data)
# Tiny Core 11 x86 extensions, kept small and available offline. The root
# packages are pinned to the archive checksums; dependency bytes are verified
# against the same HTTPS archive. Preserve their original package format.
EXTENSION_REPO="https://distro.ibiblio.org/tinycorelinux/11.x/x86/tcz/"
EXTRA_APPS={
    "tree.tcz":"6bea914534b78db4e7d4ab5d32e759ec",
    "htop.tcz":"64aae82b27fd7f2fa5242ffd48d9bf87",
    "fluff.tcz":"6fae41e36975f99761d77cfc4c05150e",
    "flcalc.tcz":"cbda773202fc482f6d6d96532218aae6",
    "flviewer.tcz":"16a7ef2e1e67f599e2924df5918dc7b1",
    "nano.tcz":"1ac4842113e7661d8c475687a1acd687",
    "xsetroot.tcz":"8136894006dd447d3e5c2559ec3bd55c",
}
def extension_bytes(name,limit,optional=False):
    import time
    import urllib.error
    request=urllib.request.Request(EXTENSION_REPO+name,headers={"User-Agent":"DedSec-Linux-VM/1.0"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request,timeout=30) as response:
                data=response.read(limit+1)
            if len(data)>limit:raise ValueError("Extension exceeds limit: "+name)
            return data
        except urllib.error.HTTPError as error:
            if optional and error.code==404:return None
            if error.code not in (429, 500, 502, 503, 504) or attempt==2:raise
        except (urllib.error.URLError,TimeoutError):
            if attempt==2:raise
        time.sleep(2**attempt)

def make_extracted_tree_writable(root):
    """ISO Rock Ridge permissions are read-only; normalize only the private staging tree."""
    import os, stat
    root=pathlib.Path(root)
    if not root.is_dir() or root.is_symlink():
        raise ValueError("Invalid extracted extension directory")
    root.chmod(root.stat().st_mode | stat.S_IRWXU)
    def fail(error):
        raise error
    for directory, subdirs, files in os.walk(root, topdown=True, onerror=fail, followlinks=False):
        for name in subdirs+files:
            path=pathlib.Path(directory)/name
            if path.is_symlink():
                raise ValueError("Unexpected symlink in extension staging: "+str(path))
            mode=path.stat().st_mode
            if stat.S_ISDIR(mode):
                path.chmod(mode | stat.S_IRWXU)
            elif stat.S_ISREG(mode):
                path.chmod(mode | stat.S_IRUSR | stat.S_IWUSR)
            else:
                raise ValueError("Unexpected filesystem object in extension staging: "+str(path))

def test_extracted_permissions():
    import stat
    with tempfile.TemporaryDirectory(prefix="dedsec-iso-permissions-") as tmp:
        root=pathlib.Path(tmp)/"cde"
        optional=root/"optional"
        optional.mkdir(parents=True)
        dependency=optional/"fluff.tcz.dep"
        onboot=root/"onboot.lst"
        dependency.write_text("old\n",encoding="ascii")
        onboot.write_text("base.tcz\n",encoding="ascii")
        for file in (dependency,onboot):
            file.chmod(0o444)
        for directory in (optional,root):
            directory.chmod(0o555)
        make_extracted_tree_writable(root)
        assert root.stat().st_mode & stat.S_IWUSR
        assert optional.stat().st_mode & stat.S_IWUSR
        assert dependency.stat().st_mode & stat.S_IWUSR
        dependency.write_text("updated\n",encoding="ascii")
        onboot.write_text("base.tcz\nfluff.tcz\n",encoding="ascii")
        (optional/"new.tcz").write_bytes(b"test")
        assert dependency.read_text(encoding="ascii")=="updated\n"
    print("[PASS] Read-only ISO staging permissions normalized and tested")

def add_dedsec_desktop(work, optional):
    """Build a tiny original guest extension. All code runs inside Linux."""
    import os
    tree=work/"dedsec-desktop-extension"
    bin_dir=tree/"usr/local/bin"
    hooks=tree/"usr/local/tce.installed"
    data=tree/"usr/local/share/dedsec-desktop"
    for path in (bin_dir,hooks,data):path.mkdir(parents=True,exist_ok=True)
    quest=ROOT/".github/linux-desktop/dedsec-quest.sh"
    shutil.copyfile(quest,bin_dir/"dedsec-quest")
    (bin_dir/"dedsec-quest").chmod(0o755)
    assert subprocess.check_output(["sh",str(quest),"--self-test"],text=True,timeout=5).strip()=="DEDSEC_QUEST_OK"
    # Test the actual save/load path without touching any real player's data.
    with tempfile.TemporaryDirectory() as home:
        env=dict(os.environ,HOME=home)
        result=subprocess.run(["sh",str(quest)],input="5\n6\nn\n",text=True,capture_output=True,env=env,check=True,timeout=5)
        assert "Quest saved." in result.stdout
        result=subprocess.run(["sh",str(quest)],input="y\n6\nn\n",text=True,capture_output=True,env=env,check=True,timeout=5)
        assert "Load saved quest?" in result.stdout and "Level 1" in result.stdout and "Save invalid" not in result.stdout
    wrappers={
        "terminal":"exec aterm -bg black -fg '#c99ef1' -title 'DedSec Terminal' \"$@\"\n",
        "quest":"exec aterm -bg black -fg '#c99ef1' -title 'DedSec Quest' -e /usr/local/bin/dedsec-quest\n",
        "files":"exec fluff\n",
        "monitor":"exec aterm -bg black -fg '#c99ef1' -title 'System Monitor' -e htop\n",
        "editor":"exec aterm -bg black -fg white -title 'Text Editor' -e nano\n",
    }
    for key,body in wrappers.items():
        path=bin_dir/("dedsec-"+key+"-open")
        path.write_text("#!/bin/sh\n"+body)
        path.chmod(0o755)
    (data/"theme.sh").write_text("""#!/bin/sh
# Tiny Core runs ~/.X.d scripts after the default background is set.
if command -v xsetroot >/dev/null 2>&1; then
    xsetroot -solid '#060606'
fi
""")
    (data/"theme.sh").chmod(0o755)
    hook=hooks/"dedsec-desktop"
    hook.write_text("""#!/bin/sh
# The default Tiny Core graphical user is tc. The guest extension does not
# access Android data or invoke any Android root permissions.
home=/home/tc
[ -d "$home" ] || exit 0
mkdir -p "$home/.X.d" "$home/.wmx"
cp /usr/local/share/dedsec-desktop/theme.sh "$home/.X.d/90-dedsec-theme"
chown tc "$home/.X.d/90-dedsec-theme"
chmod 755 "$home/.X.d/90-dedsec-theme"
for item in terminal quest files monitor editor; do
    dest="$home/.wmx/DedSec-$item"
    printf '#!/bin/sh\\nexec /usr/local/bin/dedsec-%s-open\\n' "$item" > "$dest"
    chmod 755 "$dest"
    chown tc "$dest"
done
if /usr/local/bin/dedsec-quest --self-test >/dev/null; then
    ( printf 'DEDSEC_DESKTOP_EXTENSION_READY\\n' > /dev/ttyS0 ) 2>/dev/null &
fi
""")
    hook.chmod(0o755)
    name="dedsec-desktop.tcz"
    archive=optional/name
    subprocess.run(["mksquashfs",str(tree),str(archive),"-noappend","-all-root","-processors","1","-no-progress"],check=True,timeout=45)
    payload=archive.read_bytes()
    if len(payload)>256*1024:raise ValueError("Original desktop extension exceeds budget")
    checksum=hashlib.md5(payload).hexdigest()
    (optional/(name+".md5.txt")).write_text(checksum+"  "+name+"\n",encoding="ascii")
    (optional/(name+".dep")).write_text("xsetroot.tcz\n",encoding="ascii")
    actual=subprocess.check_output(["unsquashfs","-cat",str(archive),"usr/local/bin/dedsec-quest"],timeout=20)
    if actual!=quest.read_bytes():raise ValueError("Guest quest bytes differ")
    print("[PASS] Original guest desktop extension packaged; quest startup/save/load verified; bytes="+str(len(payload)))
    return name,{"bytes":len(payload),"sha256":hashlib.sha256(payload).hexdigest(),"source":".github/linux-desktop/dedsec-quest.sh","md5":checksum}

def bundle_desktop_apps(work):
    import re
    base=work/"tinycore.iso"
    cde=work/"cde"
    subprocess.run(["xorriso","-osirrox","on","-indev",str(base),"-extract","/cde",str(cde)],check=True,timeout=60)
    make_extracted_tree_writable(cde)
    optional=cde/"optional"
    onboot=cde/"onboot.lst"
    if not optional.is_dir() or not onboot.is_file():raise RuntimeError("Tiny Core CD extension directory not found")
    visiting=set()
    added={}
    total=0
    def include(name):
        nonlocal total
        if not re.fullmatch(r"[A-Za-z0-9_.+-]+\.tcz",name):raise ValueError("Unexpected extension name: "+name)
        if name in visiting:return
        visiting.add(name)
        if (optional/name).is_file():return
        if len(visiting)>80:raise ValueError("Too many extension dependencies")
        dep=extension_bytes(name+".dep",32768,True)
        if dep is not None:
            for dependency in dep.decode("ascii").splitlines():
                dependency=dependency.strip()
                if dependency:include(dependency)
            (optional/(name+".dep")).write_bytes(dep)
        checksum=extension_bytes(name+".md5.txt",1024).decode("ascii").split()[0].lower()
        if name in EXTRA_APPS and checksum!=EXTRA_APPS[name]:raise ValueError("Pinned package checksum changed: "+name)
        payload=extension_bytes(name,12*1024*1024)
        if payload[:4]!=b"hsqs" or hashlib.md5(payload).hexdigest()!=checksum:raise ValueError("Invalid extension "+name)
        total+=len(payload)
        if total>12*1024*1024:raise ValueError("Desktop extension budget exceeded")
        (optional/name).write_bytes(payload)
        (optional/(name+".md5.txt")).write_text(checksum+"  "+name+"\n",encoding="ascii")
        added[name]={"bytes":len(payload),"sha256":hashlib.sha256(payload).hexdigest(),"source":EXTENSION_REPO+name}
        info=extension_bytes(name+".info",32768,True)
        if info is not None:(optional/(name+".info")).write_bytes(info)
    for app in EXTRA_APPS:include(app)
    custom_name,custom_info=add_dedsec_desktop(work,optional)
    added[custom_name]=custom_info
    lines=onboot.read_text(encoding="ascii").splitlines()
    lines.extend(app for app in EXTRA_APPS if app not in lines)
    lines.append(custom_name)
    onboot.write_text("\n".join(lines)+"\n",encoding="ascii")
    output=work/"tinycore-desktop.iso"
    subprocess.run(["xorriso","-indev",str(base),"-outdev",str(output),"-boot_image","any","replay","-map",str(cde),"/cde","-commit","-end"],check=True,timeout=90)
    if not output.is_file() or output.stat().st_size>40*1024*1024:raise ValueError("Unexpected desktop ISO size")
    verify=work/"verify-cde"
    subprocess.run(["xorriso","-osirrox","on","-indev",str(output),"-extract","/cde",str(verify)],check=True,timeout=60)
    make_extracted_tree_writable(verify)
    installed=(verify/"onboot.lst").read_text(encoding="ascii").splitlines()
    for name,checksum in EXTRA_APPS.items():
        payload=(verify/"optional"/name).read_bytes()
        if name not in installed or hashlib.md5(payload).hexdigest()!=checksum:raise ValueError("Desktop application missing from remastered ISO: "+name)
    payload=(verify/"optional"/custom_name).read_bytes()
    if custom_name not in installed or hashlib.sha256(payload).hexdigest()!=custom_info["sha256"]:raise ValueError("DedSec desktop extension missing")
    output.replace(base)
    return added

def main():
    test_extracted_permissions()
    DEST.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="dedsec-linux-vm-") as tmp:
        work=pathlib.Path(tmp)
        result=subprocess.run(["npm","pack","v86@"+VERSION,"--ignore-scripts","--json"],cwd=work,check=True,text=True,capture_output=True,timeout=90)
        package=json.loads(result.stdout)[0]
        assert package["version"]==VERSION
        with tarfile.open(work/package["filename"],"r:gz") as archive:
            for name in ("libv86.js","libv86.mjs","v86.wasm","v86-fallback.wasm"):
                member=archive.extractfile("package/build/"+name)
                if member is None: raise RuntimeError("Missing "+name)
                (work/name).write_bytes(member.read())
            license=archive.extractfile("package/LICENSE")
            if license is None: raise RuntimeError("Missing v86 license")
            (DEST/"LICENSE.txt").write_bytes(license.read())
        for name in ("libv86.js","v86.wasm","v86-fallback.wasm"):
            shutil.copyfile(work/name,DEST/name)
        for name,url in FILES.items(): fetch(url,work/name)
        assert (work/"buildroot.bin").read_bytes()[0x202:0x206]==b"HdrS"
        (work/"smoke.mjs").write_text(SMOKE,encoding="utf-8")
        subprocess.run(["node","smoke.mjs"],cwd=work,check=True,timeout=110)
        assert (work/"tinycore.iso").stat().st_size==19922944, "Unexpected Tiny Core ISO size"
        extensions=bundle_desktop_apps(work)
        (work/"graphical.mjs").write_text(GRAPHICAL,encoding="utf-8")
        for mib in (192,160):
            print(f"Testing graphical boot with {mib} MiB",flush=True)
            subprocess.run(["node","graphical.mjs",str(mib)],cwd=work,check=True,timeout=200)
        manifest={}
        for name,url in FILES.items():
            shutil.copyfile(work/name,DEST/name)
            blob=(DEST/name).read_bytes()
            manifest[name]={"source":url,"bytes":len(blob),"sha256":hashlib.sha256(blob).hexdigest()}
        manifest["tinycore.iso"]["extensions"]=extensions
        manifest["tinycore.iso"]["preinstalled_apps"]=list(EXTRA_APPS)+["dedsec-desktop.tcz"]
        (DEST/"guest-manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
    print("[PASS] v86 assets bundled; actual guest boot tested; all firmware and guest assets bundled; no runtime downloads or Termux")
if __name__=="__main__": main()
