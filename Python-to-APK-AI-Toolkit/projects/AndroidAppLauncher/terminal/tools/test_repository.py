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

    def test_command_shortcuts(self):
        with patch.object(self.repo,"local") as local:
            self.repo.main(["se","--offline","bat"])
            local.assert_called_once_with(["search","bat"])
            self.repo.main(["list","--installed","git"])
            local.assert_called_with(["list-installed","git"])
        with patch.object(self.repo,"rows",return_value={"demo":{"Version":"1","Depends":"nano"}}),patch("builtins.print") as out:
            self.repo.main(["depends","demo"])
            out.assert_called_with("demo","·","nano")
            self.repo.main(["policy","demo"])
            out.assert_called_with("  Repository:","1")
        with patch.object(self.repo,"update",return_value={}),patch.object(self.repo,"install") as install:
            self.repo.main(["up","-y"])
            install.assert_called_once()

    def test_dpkg_queries(self):
        import contextlib
        out=io.StringIO()
        self.repo.base["example"]={"Version":"1.0-2"}
        with patch.dict(os.environ,{"DEDSEC_FRONTEND":"dpkg-query"}),contextlib.redirect_stdout(out):
            self.repo.main(["-W","-f=${Package} ${Version} ${db:Status-Status}\\n","example"])
            self.repo.main(["--print-architecture"])
            self.repo.main(["--compare-versions","1.0-2","gt","1.0-1"])
            with self.assertRaises(SystemExit):self.repo.main(["--compare-versions","1","ge","2"])
            with self.assertRaises(client.Problem):self.repo.main(["-s","missing"])
            with self.assertRaises(client.Problem):self.repo.main(["-i","test.deb"])
        self.assertEqual(out.getvalue(),"example 1.0-2 installed\nx86_64\n")

    def test_disabled_tools_are_not_installed(self):
        self.repo.base["tool"]={"Version":"1"}
        self.repo.catalog["tool"]={"commands":{"example":"bin"}}
        with self.assertRaises(client.Problem):self.repo.dpkg(["-s","tool"])
        file=self.repo.prefix/"bin/example"
        file.parent.mkdir()
        file.touch()
        with patch("builtins.print") as output:
            self.repo.dpkg(["-L","tool"])
            output.assert_called_once_with(file)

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


    def test_termux_architecture_names_and_isolated_aliases(self):
        rows=client.index_rows(
            "Package: qemu-system-x86_64\nArchitecture: x86_64\nVersion: 1\n"
            "Provides: qemu-system-x86_64-headless\n\n"
            "Package: hello\nArchitecture: all\nVersion: 1","x86_64")
        self.assertEqual(client.solve(["hello"],rows,{},{}),{"hello":[]})
        self.assertEqual(client.solve(["qemu-system-x86_64-headless"],rows,{},{}),
                         {"qemu-system-x86_64":[]})
        self.assertEqual(client.atom("qemu-system-x86_64:x86_64 (>= 1)"),("qemu-system-x86_64",">=","1"))
        rows["invalid"]={"Version":"1","Provides":"bad (>= 1), ../outside"}
        self.assertEqual(client.solve(["hello"],rows,{},{}),{"hello":[]})
        for name in ("bad","invalid"):
            with self.assertRaises(client.Problem):client.solve([name],rows,{},{})
        for name in ("../outside","..","_hidden","-option","bad name"):
            self.assertIsNone(client.NAME.fullmatch(name))
            with self.assertRaises(client.Problem):client.atom(name)

    def test_virtual_packages_and_alternatives(self):
        rows={"demo":{"Version":"1","Depends":"driver (>= 3) | other"},
              "driver":{"Version":"3","Depends":"absent"},
              "wrong":{"Version":"11","Provides":"driver"},
              "real":{"Version":"4","Provides":"driver (= 3)","Pre-Depends":"lib"},
              "lib":{"Version":"1","Depends":"demo"}}
        plan=client.solve(["demo"],rows,{}, {})
        self.assertEqual(plan,{"demo":["real"],"real":["lib"],"lib":["demo"]})
        self.assertEqual(client.solve(["demo"],rows,{"system":{"Version":"4","Provides":"driver (= 4)"}},{}),{"demo":["system"]})
        rows["real"]["Conflicts"]="demo"
        with self.assertRaises(client.Problem):client.solve(["demo"],rows,{}, {})
        rows["other"]={"Version":"2"}
        self.assertEqual(client.solve(["demo"],rows,{}, {})["demo"],["other"])

    def test_final_version_constraints(self):
        rows={"app":{"Version":"1","Depends":"runtime (<< 3)"},
              "runtime":{"Version":"3"}}
        installed={"runtime":{"Version":"2"}}
        self.assertEqual(client.solve(["app"],rows,{},installed),{"app":["runtime"]})
        with self.assertRaises(client.Problem):
            client.solve(["app","runtime"],rows,{},installed)
        with self.assertRaises(client.Problem):
            client.solve(["runtime"],rows,{},dict(installed,app=rows["app"]))
        with self.assertRaises(client.Problem):
            client.checked_state({"old":{"depends":["gone"]}},{})

    def test_best_candidate(self):
        rows=client.index_rows("\n\n".join(
            "Package: demo\nArchitecture: all\nVersion: "+v for v in ("1.10-2","1.10-1","1.9")),"x86_64")
        self.assertEqual(rows["demo"]["Version"],"1.10-2")

    def test_preview_reinstall_and_repair(self):
        deb=self.root/"file.deb"
        archive(deb,link="example")
        record={"SHA256":client.sha(deb),"Version":"1","Filename":"pool/example.deb","Size":str(deb.stat().st_size)}
        with patch.object(self.repo,"rows",return_value={"demo":record}),patch.object(client,"fetch") as fetch:
            fetch.side_effect=lambda _,dst,limit:dst.write_bytes(deb.read_bytes())
            self.repo.main(["install","--dry-run","demo"])
            fetch.assert_not_called()
            self.assertFalse(self.repo.live.exists())
            self.repo.main(["install","demo"])
            self.repo.main(["check"])
            self.repo.main(["-s","remove","demo"])
            binary=self.repo.live/"bin/example"
            self.assertEqual(binary.read_bytes(),b"content")
            old=os.readlink(self.repo.live)
            binary.write_bytes(b"edited")
            with self.assertRaisesRegex(client.Problem,"pkg reinstall"):self.repo.main(["check"])
            fetch.side_effect=lambda _,dst,limit:dst.write_bytes(b"bad")
            with self.assertRaisesRegex(client.Problem,"mismatch"):self.repo.main(["reinstall","demo"])
            self.assertEqual(os.readlink(self.repo.live),old)
            fetch.side_effect=lambda _,dst,limit:dst.write_bytes(deb.read_bytes())
            self.repo.main(["reinstall","demo"])
            self.assertEqual(binary.read_bytes(),b"content")
            client.Repo().check()
            self.assertEqual(len(list(self.repo.objects.iterdir())),1)
            (self.repo.live/"bin/alias").unlink()
            with self.assertRaisesRegex(client.Problem,"Damaged package"):self.repo.main(["check"])

    def test_cache_refresh_after_apk_upgrade(self):
        self.repo.index.touch()
        (self.repo.root/"InRelease").touch()
        with patch.object(self.repo,"verify_index",side_effect=client.Problem("old")),patch.object(self.repo,"update",return_value={"verified":True}):
            self.assertEqual(self.repo.rows(),{"verified":True})
        with patch.object(self.repo,"verify_index",side_effect=client.Problem("old")),patch.object(self.repo,"update",side_effect=client.Problem("invalid signature")):
            with self.assertRaisesRegex(client.Problem,"invalid signature"):self.repo.rows()

if __name__=="__main__":
    unittest.main()
