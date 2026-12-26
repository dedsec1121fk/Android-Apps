#!/usr/bin/env python3
"""Static guardrails for the icon, permissions and settings regressions seen on-device.

Runtime icon differentiation is verified separately with Android screenshots
in native-bilingual-feature-test.py --scope icon_visual.
"""
from pathlib import Path
import re

ROOT=Path(__file__).resolve().parents[2]
ANDROID=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main"
CODE=ANDROID/"java/com/dedsec/applauncher"
def read(name):
    return (CODE/name).read_text(encoding="utf-8")

catalog=read("DedSecCatalog.java")
icons=read("DedSecIconView.java")
themed=read("LauncherThemeIconGenerator.java")
styles=read("LauncherBuiltInIconStyles.java")
home=read("HomeActivity.java")
perms=read("LauncherPermissionsActivity.java")

# All built-ins have unique first-party icon IDs; never display a legacy
# signed APK's duplicate bundled artwork instead.
entries=re.findall(r'new Item\("([^"]+)",\s*"([^"]+)"[\s\S]*?0xFF[0-9A-Fa-f]{6},\s*(\d+)\)',catalog)
assert len(entries)==45,f"Catalog unexpectedly contains {len(entries)} icon entries"
ids=[int(entry[2]) for entry in entries]
assert ("DedSec Terminal","com.dedsec.terminal","46") in entries
palette=icons.split("COLORS={",1)[1].split("}",1)[0].split(",")
assert len(palette)>max(ids), "Missing full-color artwork"
assert sorted(ids)==[i for i in range(47) if i not in (14,30)], f"Built-in icon IDs are duplicated: {ids}"
cases=[int(number) for number in re.findall(r'case\s+(\d+)\s*:',icons)]
assert sorted(cases)==list(range(47)),f"Missing original glyphs: {cases}"

# The current frame must use original artwork and must not start bitmap
# scans on the UI thread, which caused plain violet squares and stutter.
draw=themed.split("private static final class ThemedIcon",1)[1]
assert "source.draw(canvas)" in draw
assert "drawIdentityMarker(canvas,bounds,size)" in draw
draw_body=draw.split("public void draw(Canvas canvas)",1)[1]
assert "makeMonochrome(" not in draw_body and "postDelayed(" not in draw_body
assert "ARTWORK_WORKER.execute" not in draw and "preparedArtwork" not in draw
style=styles.split("private static final class StyledIcon",1)[1]
assert "original.draw(c)" in style
assert "makeMonochrome(" not in style
assert "source.setColorFilter(artworkFilter)" in draw
assert "original.setColorFilter(artworkFilter)" in style
assert "LauncherIconArtwork.filter" in draw and "LauncherIconArtwork.filter" in style
assert "homeEditHandler.postDelayed(homeEditHold" in home
assert "root.addView(quick)" not in home
assert "new android.widget.AbsListView.LayoutParams(-1,tileHeight)" in home
assert "labelParams" in home

# A compact gear (never an app-width action bar) + first-run opt-in setup.
drawer=home.split("private void showDrawer()",1)[1].split("private void showCatalog()",1)[0]
assert 'drawerSettings=button("⚙")' in drawer
assert "dp(52),dp(52)" in drawer
assert "permission_dashboard_3_3_16_seen" in home
assert "startActivity(localActivity(\"com.dedsec.applauncher.LauncherPermissionsActivity\").putExtra(\"first_run_review\",true))" in home
assert "requestCommon()" in perms or "this::requestCommon" in perms
assert "restrictedGuide()" in perms or "this::restrictedGuide" in perms
assert "Settings.ACTION_APPLICATION_DETAILS_SETTINGS" in perms

# Validate the source illustration encoded from the user's uploaded picture.
# A new AI-generated image or vector surrogate would not match its source hash.
import hashlib
import base64
project=ROOT/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher"
original_chunks=[
    project/"launcher-art"/f"original-upload.part{part:02d}"
    for part in range(5)
]
assert all(part.is_file() for part in original_chunks)
encoded="".join(part.read_text(encoding="utf-8").strip()
                for part in original_chunks)
picture=base64.b64decode(encoded,validate=True)
assert picture.startswith(b"RIFF") and picture[8:12]==b"WEBP"
assert hashlib.sha256(picture).hexdigest()==(
    "9f49c251dc9a43e856b5cc7c6525928bb023c8993d42b86991ef2de97027db2f")
launcher=(ANDROID/"res/mipmap-anydpi-v26/ic_launcher.xml").read_text()
legacy=(ANDROID/"res/drawable/ic_launcher.xml").read_text()
foreground=(ANDROID/"res/drawable/ic_uploaded_foreground.xml").read_text()
build=(project/"app/build.gradle").read_text()
assert "@drawable/ic_uploaded_foreground" in launcher
assert "@drawable/ic_uploaded_foreground" in legacy
assert "@drawable/ic_dedsec_uploaded" in foreground
assert "@drawable/ic_caterpillar" not in launcher+legacy+foreground
assert "materializeOriginalLauncherIcon" in build
assert "originalIconOutput.bytes = binary" in build
version=re.search(r'versionName\s+"(\d+)\.(\d+)\.(\d+)"',build)
assert version and tuple(map(int,version.groups())) >= (3,3,17), "Launcher version must be 3.3.17 or newer"
code=re.search(r"versionCode\s+(\d+)",build)
assert code and int(code.group(1)) >= 37, "Launcher versionCode must be at least 37"
print("[PASS] original uploaded icon checksum and Android icon wiring; "
      "40 distinct catalog glyphs; external artwork; icon frame performance; "
      "compact settings gear; explicit permission onboarding")

assert 'com.dedsec.os' not in catalog
classification=home.split("private boolean preInstalled(",1)[1].split("private void addDrawerSection(",1)[0]
assert 'if(entry.pkg.startsWith("embedded:"))return true;' in classification
assert 'if(!entry.pkg.startsWith("folder:"))return false;' in classification
assert 'if(!pkg.startsWith("embedded:"))return false;' in classification
assert 'members==null||members.isEmpty()' in classification
assert 'text("DedSec Project"' in home
assert 'com.dedsec.applauncher.LinuxVirtualMachineActivity' in home
mascot=read("ButterflyWidget.java")
assert 'drawWing(canvas, flap,' in mascot and 'drawWing(canvas, -flap,' in mascot
assert 'canvas.drawPath(body, ink)' in mascot
vm=(ANDROID/"assets/linux-vm/vm.js").read_text()
assert 'screen_set_scale' in vm and 'setVmExpanded' in vm and 'keyboard_send_text' in vm

# Settings changes must be independently persisted and reversible.
assert 'config.getBoolean("hardware_tile_frames",true)' in home
assert 'putBoolean("hardware_tile_frames",on)' in home
assert 'putBoolean("show_fk_bar",on)' in home
assert 'config.getBoolean("show_fk_bar",true)?View.VISIBLE:View.GONE' in home
assert 'settingRow(content,bar' in home and 'settingRow(content,box' in home
assert 'settingRow(body,choice' in home
assert 'gridPreview.setGrid(next,rows)' in home and 'gridPreview.setGrid(columns,next)' in home
preview=read("LauncherGridPreview.java")
assert 'row<rows' in preview and 'col<columns' in preview
assert 'accent=color' in icons and 'p.setColor(0xFF000000)' in icons
assert 'LauncherAdvanced.iconColor(this,app.pkg,LauncherHardwareSkin.LAVENDER)' in home
assert 'if(borders)' in icons
assert all(color=="C99EF1" for color in re.findall(r'0xFF([0-9A-Fa-f]{6}),\s*\d+\)',catalog))
assert 'case 1:' in icons and 'case 3:' in icons
status=read("LauncherStatusStrip.java")
for field in ("UPTIME","ANDROID","DISPLAY","RADIOS"):
    assert field in status
print("[PASS] independent borders/FK preferences, grid preview, reset controls, fixed palette, extended telemetry source contracts")

# Pure black icon backgrounds must not change the grey launcher panels.
assert icons.count('p.setColor(0xFF000000)')==2
assert 'paint.setColor(0xff000000)' in preview
for project in ('ButSystem','Connections','DeadMansSwitch','DedSecsNetwork','DedSecsServer','DevicesFinder','DigitalFootprintFinder','PhoneSpecs','SimpleWebsitesCreator'):
    art=ROOT/'Python-to-APK-AI-Toolkit/projects'/project/'branding/dedsec_fixed_icon.xml'
    assert '#FFFFFF' in art.read_text() and '#000000"' not in art.read_text() and 'android:pathData=' in art.read_text(), project
assert "if(fullColor)" in icons and "COLORS[iconId]" in icons
assert 'pm.getApplicationIcon(info.applicationInfo)' in home and 'companion-icons/' in home
assert 'if(chosen==null && item!=null && defaultArtwork()' in home

# Shape changes preserve the original icon extent instead of scaling it down.
frame=home.split("private final class BadgeFrame",1)[1].split("private void refreshBadgeTree",1)[0]
assert "new FrameLayout.LayoutParams(size,size,Gravity.CENTER)" in frame
assert "canvas.clipPath(shapePath)" in frame and "canvas.drawPath(shapePath,shapePaint)" in frame
assert ".76f" not in frame and ".76f" not in icons
assert 'iconWithBadge(drawerButton,"",centerSize)' in home
assert "int centerSize=dp(dockIconSize)" in home and "new android.graphics.drawable.AdaptiveIconDrawable" in home
assert "dock_drawer_icon" in read("LauncherPortableBackup.java")
print("[PASS] Full-size icon masking and matching dock icon source contracts")
