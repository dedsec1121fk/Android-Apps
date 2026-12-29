"""Package-manager regression tests without running downloaded files."""
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import tarfile
import unittest
from unittest.mock import patch
import repository as client

def archive(path, name="bin/example", link=None, payload=b"content"):
    stream=io.BytesIO()
    with tarfile.open(fileobj=stream,mode="w:xz") as tar:
        member=tarfile.TarInfo("."+client.ORIGINAL+"/"+name)
        member.mode=0o755
        member.size=len(payload)
        tar.addfile(member,io.BytesIO(payload))
        if link:
            sym=tarfile.TarInfo("."+client.ORIGINAL+"/bin/alias")
            sym.type=tarfile.SYMTYPE
            sym.linkname=link
            tar.addfile(sym)
    data=stream.getvalue()
    path.write_bytes(b"!<arch>\n"+b"data.tar.xz".ljust(48)+str(len(data)).encode().ljust(10)+b"\x60\n"+data)

class RepositoryTests(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root=Path(tmp.name)
        env=patch.dict(os.environ, {"PREFIX":str(self.root/"usr"),"DEDSEC_REPOSITORY":str(self.root/"repo")})
        env.start()
        self.addCleanup(env.stop)
        share=self.root/"usr/share/dedsec"
        share.mkdir(parents=True)
        for file in ("commands.json","sources.json"):(share/file).write_text("{}")
        (share/"arch").write_text("x86_64")
        self.repo=client.Repo()

    def test_graph(self):
        rows={"tool":{"Version":"2","Depends":"dep (>= 1.2) | other"},"dep":{"Version":"1.10","Depends":"tool"}}
        self.assertEqual(set(client.solve(["tool"],rows,{},{})),{"dep","tool"})
        with self.assertRaises(client.Problem):client.solve(["tool"],rows,{"dep":{"Version":"0.1"}},{})
        self.assertLess(client.version_order("1.2~rc","1.2"),0)
        self.assertGreater(client.version_order("1:1","9.9"),0)

    def test_paths(self):
        for i,(name,link) in enumerate([("../other",None),("bin/good","../../escape"),("bin/good","/system/bin/sh")]):
            deb=self.root/"input"
            archive(deb,name,link)
            with self.assertRaises(client.Problem):client.unpack(deb,self.root/str(i),self.repo.live,10000)

    def test_transaction(self):
        deb=self.root/"file.deb"
        archive(deb,link="example")
        record={"SHA256":client.sha(deb),"Version":"1","Filename":"pool/example.deb","Size":str(deb.stat().st_size)}
        with patch.object(client,"fetch",lambda _,dst,limit:dst.write_bytes(deb.read_bytes())):
            with patch.object(os,"link",side_effect=AssertionError("Android has no os.link"),create=True):
                self.repo.install(["demo"],{"demo":record})
            self.assertTrue((self.repo.live/"bin/example").is_symlink())
            self.assertEqual((self.repo.live/"bin/alias").read_bytes(),b"content")
            self.assertEqual(client.Repo().current,self.repo.current)
            old=os.readlink(self.repo.live)
            damaged=dict(record,SHA256="0"*64,Version="2")
            with self.assertRaises(client.Problem):self.repo.install(["demo"],{"demo":damaged})
            self.assertEqual(old,os.readlink(self.repo.live))
            with self.assertRaises(client.Problem):self.repo.activate({"one":record,"two":record})
            self.assertEqual(old,os.readlink(self.repo.live))
            self.repo.activate({})
            self.assertFalse((self.repo.live/"bin/example").exists())

if __name__=="__main__":
    unittest.main()
