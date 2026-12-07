#!/usr/bin/env python3
"""Check the staged Android port's real presence and ROM-identification logic."""
import base64
import pathlib
import subprocess
import sys
import tempfile
import zipfile
import io
import re

ROOT = pathlib.Path(__file__).resolve().parents[2]
PROJECT = ROOT / "Python-to-APK-AI-Toolkit/projects/DevicesFinder"
HOST = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher"
STAGED = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/generated-embedded/java/com/dedsec/devicesfinder/MainActivity.java"
assert STAGED.is_file(), "Run integrated source preparation first"
source = STAGED.read_text(encoding="utf-8")
# Exact methods from the staged production Java source, not a duplicate implementation.
def method(start):
    pos = source.index(start)
    brace = source.index("{", pos)
    depth = 1
    end = brace + 1
    # These methods do not contain unbalanced braces in strings.
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[pos:end]

assert "boolean present=pingHost(ip)" in source
assert "if(answer!=0)present=true" in source
assert "neighborHosts(range)" in source
assert "range.first" in source and "range.last" in source
assert "No devices with the scanned TCP services answered." not in source

with tempfile.TemporaryDirectory() as work:
    root = pathlib.Path(work)
    build = root / "android/os/Build.java"
    build.parent.mkdir(parents=True)
    build.write_text('package android.os; public final class Build {public static final String MANUFACTURER="test",MODEL="test";}', encoding="utf-8")
    main = root / "Fixture.java"
    methods = "\n".join(method(prefix) for prefix in (
        "static long addressNumber(", "static String addressText(",
        "static final class ScanRange", "int probe("
    ))
    main.write_text("""
package com.dedsec.applauncher;
import java.net.*;
import java.util.*;
public class Fixture {
""" + methods + """
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        Fixture fixture=new Fixture();
        ScanRange small=new ScanRange("192.168.8.200",25);
        require(addressText(small.first).equals("192.168.8.129"),"narrow subnet first");
        require(addressText(small.last).equals("192.168.8.254"),"narrow subnet last");
        require(!small.contains("192.168.8.20"),"must not scan another subnet");
        ScanRange larger=new ScanRange("192.168.9.4",23);
        require(larger.contains("192.168.8.2")&&larger.contains("192.168.9.254"),"both halves of /23");
        ScanRange capped=new ScanRange("10.8.6.1",16);
        require(capped.prefix==22&&capped.last-capped.first+1==1022,"bounded scan");
        int port;
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            port=server.getLocalPort();
            require(fixture.probe(server.getInetAddress().getHostAddress(),port,1000)==1,"open service");
        }
        require(fixture.probe(InetAddress.getLoopbackAddress().getHostAddress(),port,1000)==2,"closed service is positive presence evidence");
        require(SystemUiIdentity.identify("Samsung","Galaxy A22",Map.of("ro.build.version.oneui","50100")).equals("One UI"),"One UI");
        require(SystemUiIdentity.identify("Samsung","Galaxy A22",Map.of("ro.lineage.version","21")).equals("LineageOS"),"ROM overrides OEM");
        require(SystemUiIdentity.identify("Google","Pixel 8",Map.of()).contains("Pixel UI"),"Pixel fallback");
        require(SystemUiIdentity.identify("TCL","60",Map.of()).contains("UI unknown"),"uncertain TCL UI");
        require(SystemUiIdentity.identify("Xiaomi","Test",Map.of("ro.mi.os.version.name","OS2")).equals("HyperOS"),"HyperOS");
        System.out.println("[PASS] Devices Finder open/refused presence and bounded subnet logic; firmware UI identity cases");
    }
}
""", encoding="utf-8")
    classes = root / "classes"
    subprocess.run(["javac","-encoding","UTF-8","-d",str(classes),str(build),str(HOST/"SystemUiIdentity.java"),str(main)],check=True)
    subprocess.run(["java","-cp",str(classes),"com.dedsec.applauncher.Fixture"],check=True,timeout=20)
