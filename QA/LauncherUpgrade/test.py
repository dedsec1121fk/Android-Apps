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
for apk in ('old.apk','Launcher-Update-1.1.apk'):
    print(adb('install','--no-streaming',apk))
assert 'versionName=3.3.149' in shell('dumpsys package '+app)
shell('run-as '+app+' sh -c "mkdir -p files && echo retained > files/update-sentinel"')
shell('appops set '+helper+' REQUEST_INSTALL_PACKAGES allow')
shell('am start -W -n '+helper+'/.Upgrade')
tap('Download from GitHub')
tap('Download')
tap('Install|Update',240)
for _ in range(60):
    if 'versionName=3.3.150' in shell('dumpsys package '+app):break
    time.sleep(1)
else: raise RuntimeError(screen())
assert shell('run-as '+app+' cat files/update-sentinel')=='retained'
print('PASS 3.3.149 to 3.3.150 with app data retained')
