"""Offline regression fixtures for companion artwork. Android rendering is tested separately."""
import hashlib
import io
import json
import shutil
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

import prepare_companions as p


class ArtworkTests(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.apk = self.root / "TermuxAPI.apk"
        self.icon = self.root / "TermuxAPI.img"
        self.original = {"resources.arsc": b"table", "AndroidManifest.xml": b"manifest",
                         "res/mipmap-anydpi-v26/ic_launcher.xml": b"adaptive",
                         "res/drawable/foreground.xml": b"vector"}
        with zipfile.ZipFile(self.apk, "w") as archive:
            for name, data in self.original.items():
                archive.writestr(name, data)
            archive.writestr("classes.dex", b"excluded")
            archive.writestr("assets/private.txt", b"excluded")

    def render(self, badging="", metadata=None):
        def align(cmd, **kwargs):
            self.assertEqual(cmd[:3], ["zipalign", "-f", "4"])
            shutil.copyfile(*cmd[-2:])

        with patch.object(p, "android_tool", side_effect=lambda name: name), \
             patch.object(p.subprocess, "check_output", return_value=badging), \
             patch.object(p.subprocess, "run", side_effect=align):
            p.companion_icon(self.apk, self.icon, metadata or {})

    def test_vector_only(self):
        self.render("application-icon-320:'res/mipmap-anydpi-v26/ic_launcher.xml'")
        with zipfile.ZipFile(self.icon) as bundle:
            self.assertEqual({k: bundle.read(k) for k in bundle.namelist()}, self.original)

    def test_missing_raster_and_partial_layer(self):
        with zipfile.ZipFile(self.apk, "a") as archive:
            archive.writestr("res/drawable/ic_launcher_foreground.png", b"\x89PNGpartial")
        self.render("application-icon-320:'res/missing.png'")
        with zipfile.ZipFile(self.icon) as bundle:
            self.assertIn("res/mipmap-anydpi-v26/ic_launcher.xml", bundle.namelist())
            self.assertIn("res/drawable/ic_launcher_foreground.png", bundle.namelist())

    def test_raster_after_stale_entry(self):
        image = b"\x89PNGfull-icon"
        with zipfile.ZipFile(self.apk, "a") as archive:
            archive.writestr("res/mipmap-hdpi/ic_launcher.png", image)
        self.render("application-icon-320:'res/missing.png'")
        self.assertEqual(self.icon.read_bytes(), image)

    def test_signed_thumbnail(self):
        data = b"\x89PNGthumbnail"
        record = {"name": "/icons/padded==.png", "size": len(data),
                  "sha256": hashlib.sha256(data).hexdigest()}
        with patch.object(p.urllib.request, "urlopen", return_value=io.BytesIO(data)):
            self.render(metadata={"icon": {"en-US": record}})
        self.assertEqual(self.icon.read_bytes(), data)
        with patch.object(p.urllib.request, "urlopen", return_value=io.BytesIO(data[:-1]+b"x")):
            with self.assertRaisesRegex(ValueError, "checksum mismatch"):
                self.render(metadata={"icon": record})

    def test_inventory_cache(self):
        policy = json.loads((p.HERE / "companion-apks.json").read_text())
        records = {alias: {"package": item["package"], "name": alias+".apk",
                           "versionName": "fixture", "versionCode": 1,
                           "size": self.apk.stat().st_size, "sha256": p.sha256(self.apk)}
                   for alias, item in policy.items()}
        index = {"repo": {"timestamp": 1},
                 "packages": {v["package"]: {"metadata": {}} for v in records.values()}}
        def generate(apk, path, metadata):
            path.write_bytes(b"\x89PNG"+apk.name.encode())
        with patch.object(p, "signed_index", return_value=index) as fetch, \
             patch.object(p, "resolve", return_value=records), \
             patch.object(p, "download", side_effect=lambda n,t,*args: shutil.copyfile(self.apk,t)), \
             patch.object(p, "verify_apk") as verify, \
             patch.object(p, "companion_icon", side_effect=generate):
            p.prepare(self.root)
            p.prepare(self.root)
            self.assertEqual(fetch.call_count, 1)
            self.assertEqual(verify.call_count, 2 * len(policy))
            damaged = self.root / "companion-icons/TermuxAPI.img"
            damaged.write_bytes(b"damaged")
            p.prepare(self.root)
            self.assertEqual(damaged.read_bytes(), b"\x89PNGTermuxAPI.apk")


if __name__ == "__main__":
    unittest.main()
