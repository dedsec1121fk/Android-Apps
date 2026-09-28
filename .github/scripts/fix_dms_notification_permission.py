#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, sys

repo=Path(sys.argv[1] if len(sys.argv)>1 else ".").resolve()
d=repo/"Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src=d/"DeadMansSwitch-Android-Source.zip.b64"
work=Path("/tmp/dms-notification-fix")
zin=Path("/tmp/dms-notification-fix-in.zip")
zout=Path("/tmp/dms-notification-fix-out.zip")

shutil.rmtree(work,ignore_errors=True)
work.mkdir(parents=True)
zin.write_bytes(base64.b64decode(src.read_text(encoding="utf-8")))
with zipfile.ZipFile(zin) as z:z.extractall(work)

main=work/"app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"
s=main.read_text(encoding="utf-8")

# Do not interrupt startup/loading with the Android 13+ notification permission
# dialog. Ask only when the user explicitly enables quick notification actions.
s=s.replace(
    "        readIntentAction(getIntent());\n        requestNotificationPermissionIfNeeded();\n",
    "        readIntentAction(getIntent());\n",
    1,
)

if "pendingQuickNotification" not in s:
    s=s.replace(
        "    private volatile boolean emergencyConfirmed = false;\n",
        "    private volatile boolean emergencyConfirmed = false;\n"
        "    private volatile boolean pendingQuickNotification = false;\n",
        1,
    )

old='''        @JavascriptInterface public void showQuickNotification() { runOnUiThread(() -> { NotificationHelper.showQuick(MainActivity.this); toast("Quick-action notification enabled."); }); }'''
new='''        @JavascriptInterface public void showQuickNotification() { runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                pendingQuickNotification = true;
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
                return;
            }
            NotificationHelper.showQuick(MainActivity.this);
            toast("Quick-action notification enabled.");
        }); }'''
if old not in s:
    raise RuntimeError("showQuickNotification anchor not found")
s=s.replace(old,new,1)

anchor='''        if (requestCode == REQ_EMERGENCY && emergencyConfirmed) {'''
insert='''        if (requestCode == REQ_NOTIFY && pendingQuickNotification) {
            pendingQuickNotification = false;
            if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                NotificationHelper.showQuick(MainActivity.this);
                toast("Quick-action notification enabled.");
            } else {
                toast("Notification permission was not granted.");
            }
            return;
        }
        if (requestCode == REQ_EMERGENCY && emergencyConfirmed) {'''
if "requestCode == REQ_NOTIFY && pendingQuickNotification" not in s:
    if anchor not in s: raise RuntimeError("permission result anchor not found")
    s=s.replace(anchor,insert,1)

main.write_text(s,encoding="utf-8")

check=main.read_text(encoding="utf-8")
if "readIntentAction(getIntent());\n        requestNotificationPermissionIfNeeded();" in check:
    raise RuntimeError("startup notification permission call remains")
for needle in [
    "pendingQuickNotification = true",
    "requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY)",
    "requestCode == REQ_NOTIFY && pendingQuickNotification",
]:
    if needle not in check: raise RuntimeError("notification fix validation missing: "+needle)

if zout.exists():zout.unlink()
with zipfile.ZipFile(zout,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file(): z.write(p,p.relative_to(work).as_posix())
src.write_text(base64.b64encode(zout.read_bytes()).decode("ascii"),encoding="utf-8")
print("Dead Man's Switch notification permission flow fixed.")
