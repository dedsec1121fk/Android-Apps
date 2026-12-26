from pathlib import Path
import hashlib, sys, tempfile, unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import dedsec_desktop as desktop
import package_linux_deb, package_desktop

class PcPackaging(unittest.TestCase):
    def test_android_bundles_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)/"source"
            (root/"assets").mkdir(parents=True)
            (root/"DedSecDesktop").write_bytes(b"fixture")
            for name in ("App.APK","bundle.aab","apps.xapk","classes.dex","AndroidManifest.xml"):
                bad=root/"assets"/name
                bad.touch()
                with self.assertRaises(ValueError):
                    package_linux_deb.build(root, Path(tmp)/"deb")
                with self.assertRaises(ValueError):
                    package_desktop.package(root, Path(tmp)/"portable","Linux")
                bad.unlink()
            desktop.check_linux_payload(root)

    def test_signature_not_extension(self):
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"sample.jpg"
            for data,kind in [(b"", "Unknown / Άγνωστο"),(b"%PDF-1.6"+b"a"*600000,"PDF"),
                              (bytes.fromhex("89504e470d0a1a0a"),"PNG"),(b"GIF89a","GIF")]:
                path.write_bytes(data)
                self.assertEqual(desktop.inspect_local_file(path),(kind,len(data),hashlib.sha256(data).hexdigest()))
            with self.assertRaises(ValueError):
                desktop.inspect_local_file(path.parent)
