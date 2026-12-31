import re, subprocess, time, xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(['adb',*args],text=True,timeout=180).strip()
def shell(*args):
    return adb('shell',*args)
def screen():
    result=shell('uiautomator dump /data/local/tmp/launcher-screen.xml >/dev/null 2>&1 && cat /data/local/tmp/launcher-screen.xml || true')
    if not result.startswith('<?xml'):return []
    return [(n.get('text') or n.get('content-desc') or n.get('resource-id'),n.get('bounds')) for n in ET.fromstring(result).iter('node')]
def tap(pattern,wait=45):
    until=time.monotonic()+wait
    while time.monotonic()<until:
        items=screen()
        for name,bounds in items:
            if name and re.fullmatch(pattern,name,re.I):
                print("Tap",name,bounds,flush=True)
                x,y,r,b=map(int,re.findall(r'\d+',bounds))
                shell('input','tap',str((x+r)//2),str((y+b)//2))
                time.sleep(1)
                return
        time.sleep(1)
    print(shell("logcat -d | grep -Ei 'documentsui|exception|launcherupgrade|packageinstaller|denied' | tail -35"))
    raise RuntimeError((pattern,[n for n,_ in items if n and ':id/' not in n]))

app='com.dedsec.applauncher'
helper='com.dedsec.launcherupgrade'
assert shell('getprop ro.kernel.qemu')=='1'
assert 'arm64-v8a' in shell('getprop ro.product.cpu.abilist')
def expect(phrase,timeout=90):
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        items=screen()
        if any(phrase in name for name,_ in items if name):
            print("PASS",phrase,flush=True)
            return
        time.sleep(1)
    print(shell("logcat -b crash -d | tail -40"))
    print(shell("logcat -d | grep -Ei 'INSTALL_FAILED|launcherupgrade|PackageInstaller|Permission Denial' | tail -28"))
    raise RuntimeError((phrase,items[:18]))

# Discard only the test installation on the disposable emulator.
assert 'Success' in adb('uninstall',app)
for apk in ('old.apk','Launcher-Update-1.2.apk'):
    assert 'Success' in adb('install','--no-streaming',apk)
def identity():
    dump=shell('dumpsys package '+app)
    start=re.search(r'firstInstallTime=([^\r\n]+)',dump)[1]
    uid=re.search(r'(?:appId|userId)=(\d+)',dump)[1]
    return start,uid
assert 'versionName=3.3.152' in shell('dumpsys package '+app)
before=identity()
shell('rm -f /sdcard/Download/Launcher153.apk')
shell('echo incomplete > /sdcard/Download/Incomplete.apk')
shell('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Incomplete.apk')
shell('am start -W -n '+helper+'/.Upgrade')
expect('Signing certificate matches')
tap('Choose downloaded APK')
tap('Incomplete(.apk)?')
expect("File mismatch")
assert 'versionName=3.3.152' in shell('dumpsys package '+app)
print('PASS short file rejected without installation permission',flush=True)
adb('push','dual.apk','/sdcard/Download/Full153.apk')
shell('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Full153.apk')
shell('appops set '+helper+' REQUEST_INSTALL_PACKAGES allow')
shell('am start -W -n '+helper+'/.Upgrade')
tap('Choose downloaded APK')
tap('Full153(.apk)?')
expect('File verified')
tap('Continue to Android installer')
tap('Update',110)
expect('Installed DedSec Launcher 3.3.153',120)
assert 'versionName=3.3.153' in shell('dumpsys package '+app)
assert identity()==before
print('PASS existing dual ARM download verified and installed over 3.3.152 with original app identity',flush=True)
