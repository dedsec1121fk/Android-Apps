"""Offline acceptance tests for FK and Windows/Linux DedSec Transfer."""
from __future__ import annotations
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import dedsec_transfer as transfer
import fk_assistant as fk

class FKTests(unittest.TestCase):
    def test_expanded_offline_commands(self):
        self.assertEqual(fk.respond('Hey FK calculate (12+8)*3'),('60',None))
        self.assertEqual(fk.respond('υπολόγισε 200*15%'),('30',None))
        self.assertIsNone(fk.respond('calculate 1/0')[1])
        self.assertIsNone(fk.respond('calculate 2**9999')[1])
        self.assertIsNone(fk.respond('system info')[1])
        self.assertEqual(fk.respond('open downloads')[1][0],'folder')

    def test_local_commands_are_explicit(self):
        self.assertIsNone(fk.respond("time")[1])
        self.assertEqual(fk.respond("transfer")[1][0],"transfer")
        self.assertEqual(fk.respond("open files")[1][0],"folder")
        self.assertEqual(fk.respond("search purple butterfly")[1][0],"url")
        self.assertEqual(fk.respond("run arbitrary_code --force")[1],None)

class TransferTests(unittest.TestCase):
    def test_roundtrip(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);src=root/"source";src.mkdir()
            (src/"image.jpg").write_bytes(b"\x00picture")
            (src/"notes.txt").write_text("αρχείο",encoding="utf-8")
            (src/"sub").mkdir()
            (src/"sub"/"memo.txt").write_text("hello",encoding="utf-8")
            archive=root/"transfer.zip"
            meta=transfer.export_archive([src],archive,include_inventory=False)
            self.assertEqual(len(meta["files"]),3)
            self.assertEqual(transfer.inspect_archive(archive)["format"],transfer.FORMAT)
            restored=root/"new-computer"
            result=transfer.import_archive(archive,restored)
            self.assertEqual(result["restored_files"],3)
            self.assertEqual((restored/"files"/"001-source"/"notes.txt").read_text(encoding="utf-8"), "αρχείο")
            self.assertEqual((restored/"files"/"001-source"/"sub"/"memo.txt").read_text(),"hello")
            with self.assertRaises((ValueError,FileExistsError)):
                transfer.import_archive(archive,restored)

    def test_excluded_secrets_symlinks(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);src=root/"source";src.mkdir()
            (src/"plain.txt").write_text("ok")
            (src/".ssh").mkdir()
            (src/".ssh"/"id_rsa").write_text("secret")
            (src/"cookie.pfx").write_text("secret")
            archive=root/"safe.zip"
            meta=transfer.export_archive([src],archive,include_inventory=False)
            self.assertEqual(len(meta["files"]),1)
            self.assertIn("plain.txt",meta["files"][0]["entry"])
            with self.assertRaises(ValueError):
                transfer.export_archive([src/".ssh"],root/"bad.zip",include_inventory=False)

    def test_rejects_zip_traversal(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);archive=root/"evil.zip"
            content=b"attack"
            name="files/001-data/../../secrets.txt"
            metadata={"format":transfer.FORMAT,"schema":transfer.SCHEMA,"files":[
                {"entry":name,"bytes":len(content),
                 "sha256":hashlib.sha256(content).hexdigest()}]}
            with zipfile.ZipFile(archive,"w") as bundle:
                bundle.writestr(name,content)
                bundle.writestr("manifest.json",json.dumps(metadata))
            with self.assertRaises(ValueError):
                transfer.import_archive(archive,root/"out")
            self.assertFalse((root/"secrets.txt").exists())

    def test_rejects_digest_tamper_without_leaking_file(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);archive=root/"invalid.zip"
            name="files/001-file.txt"
            metadata={"format":transfer.FORMAT,"schema":transfer.SCHEMA,"files":[
                {"entry":name,"bytes":3,"sha256":"0"*64}]}
            with zipfile.ZipFile(archive,"w") as bundle:
                bundle.writestr(name,b"abc")
                bundle.writestr("manifest.json",json.dumps(metadata))
            with self.assertRaises(ValueError):
                transfer.import_archive(archive,root/"destination")
            self.assertFalse((root/"destination"/name).exists())

    def test_archive_must_not_be_created_inside_source(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp)
            with self.assertRaises(ValueError):
                transfer.export_archive([root],root/"bad.zip",include_inventory=False)

if __name__=="__main__":
    unittest.main()
