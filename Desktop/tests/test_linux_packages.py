"""Offline checks of Debian packaging metadata and independent entry points."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import shutil
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import package_linux_deb as pkg

class LinuxPackagingTests(unittest.TestCase):
    def test_all_unique_apps(self):
        self.assertEqual(len(pkg.APPS), 12)
        self.assertEqual(len({pkg.package_name(a[0]) for a in pkg.APPS}), 12)
        with tempfile.TemporaryDirectory() as tmp:
            for key, en, el, _ in pkg.APPS:
                root = Path(tmp)/key
                pkg.app_tree(root, key, en, el)
                name = pkg.package_name(key)
                executable = root/"usr/bin"/name
                if sys.platform.startswith("linux"):
                    self.assertTrue(executable.stat().st_mode & 0o100)
                text = executable.read_text()
                self.assertIn(pkg.PREFIX+"/DedSecDesktop", text)
                if key != "suite":
                    self.assertIn("--app "+key, text)
                entry = (root/"usr/share/applications"/(name+".desktop")).read_text(encoding="utf-8")
                self.assertIn("Exec="+name+"\n", entry)
                self.assertIn("Name[el]="+el, entry)
                self.assertTrue((root/"usr/share/icons/hicolor/scalable/apps"/(name+".svg")).is_file())

    @unittest.skipUnless(sys.platform.startswith("linux") and shutil.which("dpkg-deb"), "Debian build tools required")
    def test_real_debs_shared_runtime(self):
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            binary = base/"bundle"/"DedSecDesktop"
            binary.parent.mkdir()
            binary.write_text("#!/bin/sh\nexit 0\n")
            binary.chmod(0o755)
            out = base/"release"
            files = pkg.build(binary.parent, out)
            self.assertEqual(len(files), 13)
            self.assertEqual(len((out/"DEB-SHA256SUMS.txt").read_text().splitlines()), 13)
            for item in files:
                name = subprocess.check_output(["dpkg-deb","-f",str(item),"Package"],text=True).strip()
                if name == pkg.RUNTIME:
                    self.assertIn("/opt/dedsec-desktop/DedSecDesktop", subprocess.check_output(["dpkg-deb","-c",str(item)],text=True))
                else:
                    depends = subprocess.check_output(["dpkg-deb","-f",str(item),"Depends"],text=True).strip()
                    self.assertEqual(depends, pkg.RUNTIME+" (= "+pkg.VERSION+")")

if __name__ == "__main__":
    unittest.main()
