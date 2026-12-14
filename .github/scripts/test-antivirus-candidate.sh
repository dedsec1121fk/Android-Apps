#!/usr/bin/env bash
set -euo pipefail
apk=Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/antivirus/build/outputs/apk/debug/antivirus-debug.apk
adb install -r "$apk"
adb shell am start -W -n com.dedsec.antivirus/.AntiVirusActivity
adb shell uiautomator dump /sdcard/av.xml >/dev/null
adb pull /sdcard/av.xml /tmp/av.xml >/dev/null
python3 - <<'PY'
import re, subprocess, xml.etree.ElementTree as ET
root=ET.parse('/tmp/av.xml')
node=next(n for n in root.iter('node') if n.get('text')=='Review installed apps')
x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)],check=True)
PY
for i in $(seq 1 15); do
  adb shell uiautomator dump /sdcard/av.xml >/dev/null
  adb pull /sdcard/av.xml /tmp/av.xml >/dev/null
  if grep -Fq 'Packages visible/reviewed:' /tmp/av.xml; then exit 0; fi
  # The summary may be below the scroll viewport; swipe within results.
  adb shell input swipe 500 1450 500 600 300 || true
  sleep 1
done
echo 'Inventory summary not observed'
exit 1
