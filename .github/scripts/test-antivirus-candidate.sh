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
node=next(n for n in root.iter('node') if n.get('text')=='Scan installed apps')
x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)],check=True)
PY
for i in $(seq 1 15); do
  adb shell uiautomator dump /sdcard/av.xml >/dev/null
  adb pull /sdcard/av.xml /tmp/av.xml >/dev/null
  if python3 - <<'PY'
import re, xml.etree.ElementTree as ET
texts = [n.get('text', '') for n in ET.parse('/tmp/av.xml').iter('node')]
summary = next((t for t in texts if 'Confirmed malware: unknown' in t), '')
if not summary:
    raise SystemExit(1)
counts = re.search(r'Reviewed: (\d+) · Skipped/limited: (\d+) · Errors: (\d+)', summary)
if not counts:
    raise SystemExit(1)
reviewed, skipped, errors = map(int, counts.groups())
flagged = re.search(r'Items with suspicious indicators: (\d+)', summary)
has_findings = (flagged is not None and 0 < int(flagged.group(1)) <= reviewed)
no_findings = 'No suspicious indicators found in reviewed items.' in summary
assert reviewed > 0 and errors == 0 and skipped == 0, summary
assert 'Scan completed' in summary, summary
assert has_findings or no_findings, summary
print(summary)
PY
  then exit 0; fi
  # The completion report appears above the result cards; keep it in view.
  adb shell input swipe 500 600 500 1450 300 || true
  sleep 1
done
echo 'Expected completed scan report not observed'
cat /tmp/av.xml
adb logcat -d -s AndroidRuntime:E || true
exit 1
