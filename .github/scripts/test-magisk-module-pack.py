#!/usr/bin/env python3
"""Exercise the actual Java module pack through a local-file ContentResolver fixture."""
import hashlib
import pathlib
import subprocess
import tempfile
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SOURCE = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/explorer/src/main/java/com/dedsec/fileexplorer/ModulePack.java"

STUBS = {
    "android/net/Uri.java": """
package android.net;
public final class Uri {
    public final String path;
    public Uri(String path){this.path=path;}
    @Override public boolean equals(Object other){return other instanceof Uri && path.equals(((Uri)other).path);}
    @Override public int hashCode(){return path.hashCode();}
}""",
    "android/content/ContentResolver.java": """
package android.content;
import android.net.Uri;
import java.io.*;
public final class ContentResolver {
    public InputStream openInputStream(Uri uri)throws IOException{return new FileInputStream(uri.path);}
    public OutputStream openOutputStream(Uri uri,String mode)throws IOException{return new FileOutputStream(uri.path);}
}""",
    "android/content/Context.java": """
package android.content;
import java.io.File;
public final class Context {
    private final File cache;
    public Context(File cache){this.cache=cache;}
    public ContentResolver getContentResolver(){return new ContentResolver();}
    public File getCacheDir(){return cache;}
}""",
    "android/provider/DocumentsContract.java": """
package android.provider;
import android.net.Uri;
import android.content.ContentResolver;
import java.io.File;
public final class DocumentsContract {
    public static boolean deleteDocument(ContentResolver r,Uri uri){return new File(uri.path).delete();}
}""",
    "com/dedsec/fileexplorer/PackFixture.java": """
package com.dedsec.fileexplorer;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.util.ArrayList;
public final class PackFixture {
    public static void main(String[] args)throws Exception{
        ArrayList<Uri> sources=new ArrayList<>();
        for(int i=2;i<args.length;i++)sources.add(new Uri(args[i]));
        System.out.println(ModulePack.export(new Context(new File(args[0])),sources,new Uri(args[1])));
    }
}""",
}


def make_zip(path, ident, extra="system/etc/test.txt"):
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as z:
        z.writestr("module.prop", f"id={ident}\nname=Test fixture\nversion=1\n")
        z.writestr(extra, b"fixture only: do not execute")


with tempfile.TemporaryDirectory() as work:
    root = pathlib.Path(work)
    cache = root / "cache"
    cache.mkdir()
    java_sources = [SOURCE]
    for name, value in STUBS.items():
        dest = root / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(value, encoding="utf-8")
        java_sources.append(dest)
    classes = root / "classes"
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(classes), *map(str, java_sources)], check=True)
    a, b = root / "a.zip", root / "b.zip"
    make_zip(a, "test_one")
    make_zip(b, "test_two")
    out = root / "pack.zip"

    def run(destination, *sources):
        return subprocess.run(
            ["java", "-cp", str(classes), "com.dedsec.fileexplorer.PackFixture",
             str(cache), str(destination), *map(str, sources)], capture_output=True, text=True, timeout=30
        )

    valid = run(out, a, b)
    assert valid.returncode == 0, valid.stderr
    assert valid.stdout.strip() == "2"
    with zipfile.ZipFile(out) as z:
        assert set(z.namelist()) == {"test_one.zip", "test_two.zip", "SHA256SUMS.txt", "README.txt"}
        expected = {}
        for file, name in [(a, "test_one.zip"), (b, "test_two.zip")]:
            data = file.read_bytes()
            assert z.read(name) == data
            expected[name] = hashlib.sha256(data).hexdigest()
        actual = dict((line.split("  ")[1], line.split("  ")[0]) for line in z.read("SHA256SUMS.txt").decode().splitlines())
        assert actual == expected
        assert b"NOT a flashable" in z.read("README.txt")
    bad = root / "invalid.zip"
    make_zip(bad, "bad_id", "../escape")
    missing = root / "missing.zip"
    with zipfile.ZipFile(missing, "w") as z:
        z.writestr("file", "not a Magisk module")
    for number, sources in enumerate([(a, a), (bad,), (missing,)]):
        target = root / f"bad-{number}.zip"
        failure = run(target, *sources)
        assert failure.returncode != 0, failure.stdout
        assert not target.exists(), "Invalid input produced an archive"
    assert not list(cache.iterdir()), "Staging data was not cleaned up"
    print("[PASS] Magisk pack preserves original module bytes and checksums; rejects duplicate IDs, unsafe paths and missing metadata")
