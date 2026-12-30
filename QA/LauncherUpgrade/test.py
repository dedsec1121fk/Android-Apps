import re, subprocess, time, xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(['adb',*args],text=True,timeout=180).strip()
def shell(*args):
    return adb('shell',*args)
def screen():
    result=shell('uiautomator dump /data/local/tmp/launcher-screen.xml >/dev/null && cat /data/local/tmp/launcher-screen.xml || true')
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
for apk in ('old.apk','Launcher-Update-1.0.apk'):
    print(adb('install','--no-streaming',apk))
assert 'versionName=3.3.139' in shell('dumpsys package '+app)
shell('run-as '+app+' sh -c "mkdir -p files && echo retained > files/update-sentinel"')
path='/sdcard/Download/Launcher149.apk'
print(adb('push','ARM64.apk',path))
shell('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://'+path)
shell('logcat -c')
shell('appops set '+helper+' REQUEST_INSTALL_PACKAGES allow')
shell('am start -W -n '+helper+'/.Upgrade')
tap('Choose APK')
if not any(n and 'launcher149' in n.lower() for n,_ in screen()):
    tap('Show roots|Open navigation drawer|Show navigation drawer')
    tap('Downloads')
tap('Launcher149.*')
time.sleep(2)
if any(n and n.startswith('Launcher149') for n,_ in screen()):
    print(shell("logcat -d | grep -iE 'documentsui|exception|denied|launcherupgrade|grant' | tail -35"))
    tap('Launcher149.*')
    shell("input keyevent KEYCODE_ENTER")
tap('Install|Update',65)
for _ in range(60):
    if 'versionName=3.3.149' in shell('dumpsys package '+app):break
    time.sleep(1)
else: raise RuntimeError(screen())
assert shell('run-as '+app+' cat files/update-sentinel')=='retained'
print('PASS 3.3.139 to 3.3.149 with app data retained')
