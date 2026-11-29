#!/usr/bin/env python3
"""Structural source parity for original first-party modules versus integrated launcher.

This checks source, resources and Android permission declarations. Behavioral
parity still requires the emulator and real-device checks.
"""
from __future__ import annotations
import json
import hashlib
import os
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

REPO=Path(__file__).resolve().parents[2]
ROOT=REPO/"Python-to-APK-AI-Toolkit/projects"
LAUNCHER=ROOT/"AndroidAppLauncher/app"
GENERATED=LAUNCHER/"generated-embedded"
ANDROID="{http://schemas.android.com/apk/res/android}name"
MODULES=[
    ("DedSecsNetwork","net","com.dedsec.network"),
    ("DevicesFinder","devices","com.dedsec.devicesfinder"),
    ("SimpleWebsitesCreator","webcreator","com.dedsec.webcreator"),
    ("Connections","connections","com.dedsec.connections"),
    ("DedSecsServer","server","com.dedsec.server"),
    ("DigitalFootprintFinder","footprint","com.dedsec.digitalfootprint"),
    ("DeadMansSwitch","dead","com.dedsec.deadmansswitch"),
    ("ButSystem","butsystem","com.dedsec.butsystem"),
]
def main():
    manifest=ET.parse(LAUNCHER/"src/main/AndroidManifest.xml").getroot()
    declared={p.get(ANDROID) for p in manifest.findall("uses-permission")}
    component_types=("activity","service","receiver","provider")
    components={typ:set() for typ in component_types}
    application=manifest.find("application")
    for typ in component_types:
        for c in application.findall(typ):
            components[typ].add(c.get(ANDROID))
    issues=[]
    report={"modules":[],"android_min_api":26,"source_integrated":True}
    for name,prefix,module_package in MODULES:
        source=ROOT/name/"app/src/main"
        entry={"module":name,"prefix":prefix,"java":0,"python":0,
               "assets":0,"resources":0,"permissions":0,
               "missing_permissions":[],"missing_components":[],"source_hashes":[]}
        if not source.is_dir():
            issues.append(name+": original source not unpacked")
            continue
        for java in sorted((source/"java").rglob("*.java")):
            relative=java.relative_to(source/"java")
            target=GENERATED/"java"/relative
            if not target.is_file():
                issues.append(name+": missing Java source "+str(relative))
            else:
                entry["java"]+=1
                entry["source_hashes"].append({"kind":"java","path":str(relative),"original":hashlib.sha256(java.read_bytes()).hexdigest(),"integrated":hashlib.sha256(target.read_bytes()).hexdigest()})
        for py in sorted((source/"python").rglob("*.py")):
            relative=py.relative_to(source/"python")
            if relative.name=="android_entry.py":
                relative=relative.with_name("embedded_"+prefix+"_android_entry.py")
            target=GENERATED/"python"/relative
            if not target.is_file():
                issues.append(name+": missing Python module "+str(relative))
            else:
                entry["python"]+=1
                entry["source_hashes"].append({"kind":"python","path":str(relative),"original":hashlib.sha256(py.read_bytes()).hexdigest(),"integrated":hashlib.sha256(target.read_bytes()).hexdigest()})
        if (source/"assets").exists():
            for asset in (source/"assets").rglob("*"):
                if asset.is_file():
                    relative=asset.relative_to(source/"assets")
                    if not (GENERATED/"assets"/relative).is_file():
                        issues.append(name+": missing asset "+str(relative))
                    else:entry["assets"]+=1
        for kind in ("values","values-el"):
            original=source/"res"/kind/"strings.xml"
            if not original.is_file():continue
            translated=GENERATED/"res"/kind/("embedded_"+prefix+".xml")
            if not translated.is_file():
                issues.append(name+": missing translated resources "+kind)
                continue
            original_xml=ET.parse(original).getroot()
            packaged_xml=ET.parse(translated).getroot()
            actual={item.get("name") for item in packaged_xml
                    if item.get("name")}
            for item in original_xml:
                old=item.get("name")
                if old and "embedded_"+prefix+"_"+old not in actual:
                    issues.append(name+": missing Android "+kind+" resource "+old)
                else:entry["resources"]+=1
        original_manifest=source/"AndroidManifest.xml"
        if original_manifest.is_file():
            src=ET.parse(original_manifest).getroot()
            asked={p.get(ANDROID) for p in src.findall("uses-permission")
                   if p.get(ANDROID)}
            entry["permissions"]=len(asked)
            missing=sorted(asked-declared)
            entry["missing_permissions"]=missing
            # Missing permissions can hide Android runtime features even when
            # Java/Python sources are present. Require an explicit fix/exception.
            if missing:issues.append(name+": Android permissions not declared "+", ".join(missing))
            original_app=src.find("application")
            if original_app is not None:
                for typ in component_types:
                    for component in original_app.findall(typ):
                        value=component.get(ANDROID)
                        package=src.get("package","") or module_package
                        if not value:continue
                        if value.startswith("."):value=package+value
                        elif "." not in value:value=package+"."+value
                        if value not in components[typ]:
                            entry["missing_components"].append(typ+":"+value)
        if entry["java"]==0:issues.append(name+": no original Java staged")
        if entry["missing_components"]:
            issues.append(name+": Android components not registered: "+
                          ", ".join(entry["missing_components"]))
        report["modules"].append(entry)
        print("[PARITY] "+name+": "+str(entry["java"])+" Java, "+
              str(entry["python"])+" Python, "+str(entry["assets"])+" assets, "+
              str(entry["resources"])+" strings; missing permissions "+
              str(len(entry["missing_permissions"]))+"; component gaps "+
              str(entry["missing_components"]),flush=True)
    report["user_original_launcher_icon"]=(
        (LAUNCHER/"src/main/res/drawable/ic_uploaded_foreground.xml").is_file()
        and all((LAUNCHER/"launcher-art"/f"original-upload.part{i:02d}").is_file()
                for i in range(5)))
    report["phone_specs_embedded"]=(LAUNCHER/"src/main/java/com/dedsec/applauncher/PhoneSpecsActivity.java").is_file()
    # Detect startup-health regression in both generated server bridges.
    for prefix in ("connections","server"):
        entry=GENERATED/"python"/("embedded_"+prefix+"_android_entry.py")
        if not entry.is_file() or "_ANDROID_START_LOCK" not in entry.read_text(encoding="utf-8"):
            issues.append(prefix+": missing serialized, checked server startup")
    # Confirm catalog routing and manifest coverage for all eight modules.
    home=(LAUNCHER/"src/main/java/com/dedsec/applauncher/HomeActivity.java").read_text(encoding="utf-8")
    catalog=(LAUNCHER/"src/main/java/com/dedsec/applauncher/DedSecCatalog.java").read_text(encoding="utf-8")
    for name,prefix,pkg in MODULES:
        if ('"'+pkg+'"') not in catalog:
            issues.append(name+": missing launcher catalog entry")
    if 'setClassName(getPackageName(),packageName+".MainActivity")' not in home:
        issues.append("Missing integrated activity routing")
    connections=GENERATED/"java/com/dedsec/connections/MainActivity.java"
    dead=GENERATED/"assets/index.html"
    if not connections.is_file() or "showManagedTunnel" not in connections.read_text(encoding="utf-8"):
        issues.append("Connections: managed tunnel controls not staged")
    if connections.is_file():
        generated_connections=connections.read_text(encoding="utf-8")
        for contract in ('quickShare.offerConnectionsWhenReady(()->local)', 'quickShare.stop()', 'Generate Cloudflare link'):
            if contract not in generated_connections:
                issues.append("Connections: missing tunnel lifecycle contract "+contract)
        ready=generated_connections.find('local=j.getString("localhost_url");')
        startup=generated_connections.find('quickShare.offerConnectionsWhenReady(()->local)')
        if ready<0 or startup<ready:
            issues.append("Connections: auto-tunnel called before workspace readiness")
    host=LAUNCHER/"src/main/java/com/dedsec/applauncher"
    share=(host/"WebsiteShare.java").read_text(encoding="utf-8")
    if 'getBoolean(AUTO_PREF, false)' not in share or 'Disable auto-share' not in share:
        issues.append("Connections: explicit auto-share opt-in or opt-out missing")
    ghost=(host/"GhostModeActivity.java").read_text(encoding="utf-8")
    manifest=(LAUNCHER/"src/main/AndroidManifest.xml").read_text(encoding="utf-8")
    for contract in ('snapshot("camera"', 'snapshot("mic"', 'snapshot("location"', 'isDeviceOwnerApp', 'setLocationEnabled'):
        if contract not in ghost:
            issues.append("Ghost Mode: missing reversible policy contract "+contract)
    for contract in ('choice("wifi"', 'choice("bluetooth"', 'setWifiEnabled(enabled)', 'verifyRadio(', 'chooseApp()', 'BLUETOOTH_CONNECT'):
        if contract not in ghost:
            issues.append("Ghost Mode: missing extended privacy control "+contract)
    for contract in ('chooseProtectedApps()', 'choosePermissionTypes()', 'PERMISSION_GRANT_STATE_DENIED', 'PERMISSION_GRANT_STATE_DEFAULT', 'PROTECTION_DANGEROUS', 'FLAG_UPDATED_SYSTEM_APP'):
        if contract not in ghost:
            issues.append("Ghost Mode: missing managed app permission contract "+contract)
    if 'GhostAdminReceiver' not in manifest or 'BIND_DEVICE_ADMIN' not in manifest:
        issues.append("Ghost Mode: device administrator declaration missing")
    if not dead.is_file() or "DMS_DEVICE_APPROVAL_VISIBLE_V2" not in dead.read_text(encoding="utf-8"):
        issues.append("DeadMansSwitch: device approval visibility repair not staged")
    for prefix,core in (("connections","connections_core"),("server","dedsec_server_core"),("footprint","digital_footprint_core")):
        entry=GENERATED/"python"/("embedded_"+prefix+"_android_entry.py")
        english=GENERATED/"python"/(core+"_en.py")
        if not english.is_file() or not entry.is_file() or core+"_en" not in entry.read_text(encoding="utf-8"):
            issues.append(prefix+": official English edition selection missing")
    if not (GENERATED/"assets/editor-el.html").is_file():
        issues.append("Website editor Greek edition missing")
    if 'bindWorkspaceStatus' not in share or 'Enable automatic Cloudflare links?' not in share:
        issues.append("First-start automatic Cloudflare consent/status missing")
    server=GENERATED/"java/com/dedsec/server/MainActivity.java"
    if not server.is_file() or not all(s in server.read_text(encoding="utf-8") for s in ("public_allowed","fileShare.stop()","offerConnectionsWhenReady")):
        issues.append("Protected file-server tunnel lifecycle missing")
    reservation=host/"GhostCameraReservationService.java"
    if not reservation.is_file() or not all(s in reservation.read_text(encoding="utf-8") for s in ("manager.openCamera","device.close()","START_NOT_STICKY")):
        issues.append("Ghost camera reservation lifecycle missing")
    if 'setMicrophoneMute(desired)' not in ghost or 'MODIFY_AUDIO_SETTINGS' not in manifest:
        issues.append("Ghost AudioManager microphone mute capability missing")
    report["official_script_revision"]="fa48d937707d2b66331593748982d8525e76c9ef"
    report["coverage"]="Source existence, hashes, resources, permissions and routing; not proof of exhaustive behavior parity"
    report["issues"]=issues
    out=Path(sys.argv[1] if len(sys.argv)>1 else "android-parity-audit.json")
    out.parent.mkdir(parents=True,exist_ok=True)
    out.write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    for issue in issues:print("[PARITY ERROR] "+issue,flush=True)
    print("[PARITY] report: "+str(out),flush=True)
    if issues:raise SystemExit(1)
if __name__=="__main__":
    main()
