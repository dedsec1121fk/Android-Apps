"""Install and open the retained builds on a disposable emulator. No user actions or grants."""
from pathlib import Path
import hashlib, os, re, subprocess, sys, time

release="https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.143-test-52010345833/"
pinned={
    "ButSystem.apk": "f2d812f95ddfda646870bde85da53058839413afe43c23952e9fc127fbf7bb84",
    "Connections.apk": "5bfd5fb3ba931ccf4a8c24ade187cf3d2062e13520079a47a552bd03bf1f247f",
    "DeadMansSwitch.apk": "ac7f80d0d4bfb757b8e0e4daab1ddad416749977919ae8f80a184a414a5abf3f",
    "DedSecsServer.apk": "2bb35a02c60f5569a3d2afc444394e283543e26441c9e4ecc42088e35577bb86",
    "DevicesFinder.apk": "cc1cb9136729bda68271593ac2897059eb7d6ce8f8e1381661281c31b6f571ea",
    "DigitalFootprintFinder.apk": "21f94d7ec37640ca4a445a7b2747b953f96858987beb5807374e838b9355baf8",
    "SimpleWebsitesCreator.apk": "bcd947fefca900032a3d85cd90c5faac819ba2378aac6404bc2e292bd0a804bd",
    "DedSecsNetwork-debug.apk": "45e0c296cbf0877fe8b80180d42a50b29db57f7e342ef9507756391c2fb1676d",
    "PhoneSpecs-debug.apk": "fd555ec3caa99f8cc7633b214867f82b528952e32218f9167e487c943fa38999"
}
tools=Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0"

def call(*args,timeout=90):
    return subprocess.check_output(args,timeout=timeout,stderr=subprocess.STDOUT,text=True,errors="replace").strip()

def phone(*args):
    return call("adb","shell",*args)

def verify(file,digest):
    with open(file,"rb") as stream:
        assert hashlib.file_digest(stream,"sha256").hexdigest()==digest,file
    details=call(tools/"aapt","dump","badging",file)
    name=re.search(r"^package: name='([a-zA-Z0-9._]+)'",details)[1]
    assert name.startswith("com.dedsec."),name
    return name,details

def fetch():
    for file,digest in pinned.items():
        subprocess.run(["curl","--fail","--silent","--show-error","--location","--proto","=https",
                        "--proto-redir","=https","--retry","3","-o",file,release+file],timeout=300,check=True)
        name,details=verify(file,digest)
        cert=call(tools/"apksigner","verify","--print-certs",file)
        print(file,details.splitlines()[0],flush=True)
        print([s for s in details.splitlines() if s.startswith(("native-code:","sdkVersion:","targetSdkVersion:"))])
        print(next(s for s in cert.splitlines() if "certificate SHA-256 digest:" in s))

def check():
    assert phone("getprop","ro.kernel.qemu")=="1"
    assert phone("getprop","ro.build.version.sdk")=="30"
    phone("svc","wifi","disable")
    phone("svc","data","disable")
    time.sleep(2)
    assert not phone("ip","route","show","default")
    failures=[]
    for file,digest in pinned.items():
        package,details=verify(file,digest)
        try:
            assert not phone("pm","list","packages",package),package
            for _ in range(2):
                result=call("adb","install","--no-streaming","-r",file)
                assert "Success" in result,result
            # Launch the actual exported component as Android launchers do.
            match=re.search(r"^launchable-activity: name='([a-zA-Z0-9._$]+)'",details,re.M)
            assert match,"No LAUNCHER activity"
            component=package+"/"+match[1]
            print(component,flush=True)
            result=phone("am","start","-W","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-n",component)
            assert "Status: ok" in result,result
            time.sleep(6)
            assert phone("pidof",package),package
            assert "Process: "+package not in phone("logcat","-d","-b","crash")
            print("PASS install, replacement and entry activity",file,flush=True)
        except (subprocess.SubprocessError,AssertionError) as error:
            print("FAIL",file,getattr(error,"output",None) or str(error),flush=True)
            failures.append(file)
        finally:
            phone("am","force-stop",package)
    assert not failures,failures

if __name__=="__main__":
    {"fetch":fetch,"check":check}[sys.argv[1]]()
