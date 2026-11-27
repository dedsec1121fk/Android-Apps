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
const vm=new V86({wasm_path:path.join(base,'v86.wasm'),memory_size:192*1024*1024,vga_memory_size:4*1024*1024,bios:{url:path.join(base,'seabios.bin')},vga_bios:{url:path.join(base,'vgabios.bin')},cdrom:{url:path.join(base,'tinycore.iso'),async:false},boot_order:0x123,autostart:true,disable_speaker:true});
let timer,dimensions;
const timeout=setTimeout(()=>{console.error('Graphical boot did not reach expected video mode',dimensions);try{console.error('Guest text:',vm.screen_adapter.get_text_screen().join('\n'));}catch(_){}process.exit(1);},180000);
vm.add_listener('screen-set-size',size=>{dimensions=size;clearTimeout(timer);
if(size[0]>=640&&size[1]>=480&&size[2]>=8)timer=setTimeout(()=>{clearTimeout(timeout);console.log('[PASS] Tiny Core Lite (192 MiB, optical boot) reached sustained graphical video mode',size);vm.destroy().then(()=>process.exit(0));},7000);});
"""
def fetch(url,path):
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"DedSec-Linux-VM/1.0"}),timeout=30) as response:
        data=response.read(25*1024*1024+1)
    if not 1024<=len(data)<=25*1024*1024: raise ValueError("Unexpected asset size: "+url)
    path.write_bytes(data)
def main():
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
        (work/"graphical.mjs").write_text(GRAPHICAL,encoding="utf-8")
        subprocess.run(["node","graphical.mjs"],cwd=work,check=True,timeout=200)
        manifest={}
        for name,url in FILES.items():
            shutil.copyfile(work/name,DEST/name)
            blob=(DEST/name).read_bytes()
            manifest[name]={"source":url,"bytes":len(blob),"sha256":hashlib.sha256(blob).hexdigest()}
        (DEST/"guest-manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
    print("[PASS] v86 assets bundled; actual guest boot tested; all firmware and guest assets bundled; no runtime downloads or Termux")
if __name__=="__main__": main()
