#!/usr/bin/env python3
"""Bundle an immutable v86 npm release and smoke-test an actual Linux boot.
The separately installed guest and firmware are downloaded from upstream on
user consent, rather than redistributed in the APK."""
import pathlib, subprocess, tempfile, tarfile, urllib.request, shutil, sys, json
ROOT=pathlib.Path(__file__).resolve().parents[2]
DEST=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/linux-vm"
VERSION="0.5.476"
REF="9457e7a2f6890f3133bb6ac0f749e588f63c4c36"
FILES={"seabios.bin":"https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/seabios.bin","vgabios.bin":"https://raw.githubusercontent.com/copy/v86/9457e7a2f6890f3133bb6ac0f749e588f63c4c36/bios/vgabios.bin","buildroot.bin":"https://i.copy.sh/buildroot-bzimage68.bin"}
SMOKE="""import { V86 } from './libv86.mjs';
import path from 'node:path';
const base=process.cwd();
const vm=new V86({wasm_path:path.join(base,'v86.wasm'),memory_size:128*1024*1024,vga_memory_size:2*1024*1024,bios:{url:path.join(base,'seabios.bin')},vga_bios:{url:path.join(base,'vgabios.bin')},bzimage:{url:path.join(base,'buildroot.bin'),async:false},filesystem:{},cmdline:'tsc=reliable random.trust_cpu=on',autostart:true,disable_keyboard:true,disable_mouse:true,disable_speaker:true});
let seen='',sent=false,finished=false;
const timeout=setTimeout(()=>{console.error('Linux VM boot timeout: '+seen.slice(-1800));process.exit(1)},90000);
vm.add_listener('serial0-output-byte',b=>{seen=(seen+String.fromCharCode(b)).slice(-8000);if(!sent&&/~% $/.test(seen)){sent=true;vm.serial0_send("printf 'DEDSEC_%s\\n' \\"$(uname -s)\\"\\n");}
if(!finished&&seen.includes('DEDSEC_Linux')){finished=true;clearTimeout(timeout);console.log('[PASS] Independent Linux kernel boot and uname command');vm.destroy().then(()=>process.exit(0));}});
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
    print("[PASS] v86 assets bundled; actual guest boot tested; no Termux dependency")
if __name__=="__main__": main()
