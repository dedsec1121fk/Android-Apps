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
