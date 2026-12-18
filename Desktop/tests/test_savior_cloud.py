import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[2] / "Android Savior.py"
SPEC = importlib.util.spec_from_file_location("android_savior", SCRIPT)
savior = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(savior)


class SaviorCloudTests(unittest.TestCase):
    def test_launcher_zip_roundtrip_and_rejection(self):
        import zipfile
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            layout = folder / "layout.zip"
            header = {"format":"dedsec-launcher-layout", "schema":3, "preferences":{},
                      "icons":{}, "widgets":[], "language":"el", "launcher_icon":0,
                      "terminal_display":{}, "built_in_files":1}
            path = "built-in/original_scripts/smartnotes/el/.smart_notes.json"
            with zipfile.ZipFile(layout, "w") as archive:
                archive.writestr("layout.json", json.dumps(header))
                archive.writestr(path, '{"Σημείωση":"Δοκιμή"}')
            copy = folder / "review"
            self.assertEqual(savior.launcher_backup(layout, copy)["built_in_files"], 1)
            self.assertEqual(json.loads((copy / path).read_text())["Σημείωση"], "Δοκιμή")
            with self.assertRaises(FileExistsError):
                savior.launcher_backup(layout, copy)
            with zipfile.ZipFile(layout, "a") as archive:
                archive.writestr("built-in/../../escape", "bad")
            with self.assertRaises(ValueError):
                savior.launcher_backup(layout, folder / "unsafe")
            self.assertFalse((folder / "unsafe").exists())

    def test_denied_root_still_transfers_and_checks_portable_zip(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            data = folder / "photos"
            data.mkdir()
            (data / "example.txt").write_text("test data")
            config = folder / "job.json"
            config.write_text(json.dumps({
                "sources": [str(data)],
                "directory": str(folder / "output"),
                "remote": "encrypted:phone",
                "root": True,
            }))
            with patch.object(savior, "run", side_effect=["encrypted: crypt", "2000"]), \
                 patch.object(savior.subprocess, "run") as transfer:
                with self.assertRaises(savior.RootBackupError) as error:
                    savior.cloud_workflow(config)
            saved = error.exception.folder
            savior.verify(saved / "portable.zip")
            self.assertFalse((saved / "root-assisted.zip").exists())
            destination = "encrypted:phone/" + saved.name
            self.assertEqual(
                [call.args[0] for call in transfer.call_args_list],
                [
                    ["rclone", "copy", "--immutable", str(saved), destination],
                    ["rclone", "check", "--download", str(saved), destination],
                ],
            )
