#!/usr/bin/env python3
"""Exercise restore boundaries in separate JVMs, plus provider readback failures."""
from pathlib import Path
import subprocess
import tempfile

root=Path(__file__).resolve().parents[2]
src=root/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/java/com/dedsec/applauncher"
vm=(src/"LinuxVirtualMachineActivity.java").read_text()
home=(src/"HomeActivity.java").read_text()
block=vm[vm.index("    static void verifySnapshot("):vm.index("    public final class SnapshotBridge")]
assert "verifySnapshot(original,saved)" in vm and "boolean admitGuest(int ram)" in vm
assert "IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS" in home
assert "IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS" in home
assert "if(privateNoteSearchAllowed(includeNotes.isChecked()))startModule" in home
assert "BuiltInDataBackup.recover(" in home
test=r'''package com.dedsec.applauncher;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class RecoveryBoundary {
''' + block + r'''
    static ByteArrayInputStream stream(String s){return new ByteArrayInputStream(s.getBytes());}
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[1]);
        String first="dedsec-os/workspace/existing", second="dedsec-os/workspace/new";
        if(args[0].equals("start")){
            Files.createDirectories(root.resolve(first).getParent());
            Files.writeString(root.resolve(first),"original");
            BuiltInDataBackup b=new BuiltInDataBackup(root.toFile());
            b.stage(first,stream("changed"));b.stage(second,stream("added"));
            b.apply();
            Files.writeString(root.resolve("id"),b.transaction());
            Runtime.getRuntime().halt(0);
        }
        boolean committed=args[0].equals("committed");
        String id=committed?Files.readString(root.resolve("id")):"";
        for(int i=0;i<2;i++)BuiltInDataBackup.recover(root.toFile(),id);
        if(!Files.readString(root.resolve(first)).equals(committed?"changed":"original")
            ||Files.exists(root.resolve(second))!=committed)throw new AssertionError("restore boundary");
        if(Files.exists(root.resolve(".built-in-restore.pending")))throw new AssertionError("journal");
        verifySnapshot(stream("abc"),stream("abc"));
        for(String invalid:new String[]{"","ab","abcd","axc"}){
            try{verifySnapshot(stream("abc"),stream(invalid));throw new AssertionError("snapshot");}
            catch(IOException expected){}
        }
        byte[] data=new byte[98307];new Random(7).nextBytes(data);
        verifySnapshot(new ByteArrayInputStream(data),new ByteArrayInputStream(data));
        try(BuiltInDataBackup b=new BuiltInDataBackup(root.toFile())){
            try{b.stage("dedsec-os/workspace/../escape",stream("bad"));throw new AssertionError("traversal");}
            catch(IOException expected){}
        }
    }
}
'''
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/"RecoveryBoundary.java"
    path.write_text(test)
    subprocess.run(["javac","-d",tmp,str(src/"BuiltInDataBackup.java"),str(path)],check=True,timeout=40)
    for result in ("rollback","committed"):
        for step in ("start",result):
            subprocess.run(["java","-cp",tmp,"com.dedsec.applauncher.RecoveryBoundary",step,str(Path(tmp)/result)],check=True,timeout=20)
print("[PASS] Restore process death before/after commit, repeat recovery, unsafe path and snapshot readback")
