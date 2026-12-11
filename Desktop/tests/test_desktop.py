"""Safe, offline desktop suite tests. No external network access."""
from __future__ import annotations
import base64
import io
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

DESKTOP = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(DESKTOP))
import dedsec_desktop as desktop
import prepare_desktop as prepare


class NativeToolsTests(unittest.TestCase):
    def test_modules_including_reader_and_savior(self):
        names = [entry[0] for entry in desktop.APP_LIST]
        self.assertEqual(len(names), 14)
        self.assertIn("reader", names)
        self.assertIn("savior", names)
        self.assertIn("survival", names)
        self.assertIn("fk", names)
        self.assertIn("transfer", names)
        self.assertEqual(len(names), len(set(names)))
        self.assertEqual(set(desktop.ENGINE_FILES),
                         {"butsystem", "connections", "server", "footprint",
                          "deadmansswitch"})

    def test_render_html_escapes_untrusted_user_input(self):
        html = desktop.render_website("<script>bad</script>", "Hello <h2>world</h2>")
        self.assertIn("&lt;script&gt;", html)
        self.assertIn("&lt;h2&gt;", html)
        self.assertNotIn("<script>", html)
        self.assertIn("<!doctype html>", html)

    def test_network_lookup_localhost_and_invalid_input(self):
        self.assertIn("Resolved addresses", desktop.network_lookup("localhost"))
        for value in ("", "example.com:80", "https://example.com", "a/b"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                desktop.network_lookup(value)

    def test_local_cidr_bounded_and_authorized(self):
        self.assertEqual(str(desktop.validate_local_cidr("192.168.1.15/24")),
                         "192.168.1.0/24")
        for cidr in ("0.0.0.0/0", "8.8.8.0/24",
                     "192.168.0.0/16", "2001:db8::/64", "not-a-cidr"):
            with self.subTest(cidr=cidr), self.assertRaises(ValueError):
                desktop.validate_local_cidr(cidr)
        with self.assertRaises(PermissionError):
            desktop.find_local_devices("192.168.1.0/30", consent=False)

    def test_bounded_scanner_with_fake_sockets(self):
        class FakeConnection:
            def __enter__(self): return self
            def __exit__(self, exc_type, exc, tb): pass
        def fake_connect(destination, timeout=None):
            ip, port = destination
            if ip == "192.168.5.1" and port == 80:
                return FakeConnection()
            raise OSError("No service")
        with mock.patch.object(desktop.socket, "create_connection",
                               side_effect=fake_connect):
            devices = desktop.find_local_devices("192.168.5.0/30",
                                                  consent=True)
        self.assertEqual(devices, ["192.168.5.1 · TCP 80 responds"])

    def test_hardware_info_offline(self):
        report = desktop.pc_report()
        self.assertIn("Operating system:", report)
        self.assertIn("Offline report", report)

    def test_cli_and_original_subprocess_path(self):
        self.assertEqual(desktop.main(["--list"]), 0)
        cmd = desktop.subprocess_command("connections")
        self.assertIn("--core-app", cmd)
        self.assertEqual(cmd[-1], "connections")


class ServiceShutdownTests(unittest.TestCase):
    def test_process_groups_are_isolated_on_linux(self):
        with mock.patch.object(desktop, "_is_windows", return_value=False):
            self.assertEqual(desktop.engine_spawn_options(),
                             {"start_new_session": True})

    def test_posix_stop_terminates_entire_service_group(self):
        process = mock.Mock(pid=4321)
        process.poll.return_value = None
        with mock.patch.object(desktop, "_is_windows", return_value=False), \
             mock.patch.object(desktop.os, "killpg", create=True) as kill:
            self.assertTrue(desktop.stop_engine_tree(process))
            kill.assert_called_once_with(4321, desktop.signal.SIGTERM)
            process.terminate.assert_not_called()

    def test_windows_process_group_flag(self):
        with mock.patch.object(desktop, "_is_windows", return_value=True):
            expected = getattr(desktop.subprocess, "CREATE_NEW_PROCESS_GROUP", 0x00000200)
            self.assertEqual(desktop.engine_spawn_options(),
                             {"creationflags": expected})

    def test_windows_stop_terminates_child_process_tree(self):
        process = mock.Mock(pid=7331)
        process.poll.return_value = None
        with mock.patch.object(desktop, "_is_windows", return_value=True), \
             mock.patch.object(desktop.subprocess, "run") as run:
            run.return_value.returncode = 0
            self.assertTrue(desktop.stop_engine_tree(process))
            command = run.call_args.args[0]
            self.assertEqual(command, ["taskkill", "/PID", "7331", "/T", "/F"])
            process.terminate.assert_not_called()

    def test_no_tree_kill_for_completed_process(self):
        process = mock.Mock()
        process.poll.return_value = 0
        with mock.patch.object(desktop.os, "killpg", create=True) as kill:
            self.assertFalse(desktop.stop_engine_tree(process))
            kill.assert_not_called()


class SourceStagingTests(unittest.TestCase):
    def test_stage_exact_original_engines_and_verify_checksums(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            projects = root / "Python-to-APK-AI-Toolkit" / "projects"
            for key, (project, member, filename) in prepare.ENGINES.items():
                dest = projects / project
                dest.mkdir(parents=True)
                text = "print('DedSec')\n"
                if key == "connections":
                    text = ('import sys\n'
                            'cmd = [sys.executable, __file__, "--server"]\n')
                if key == "butsystem":
                    src = dest / member
                    src.parent.mkdir(parents=True, exist_ok=True)
                    src.write_text(text, encoding="utf-8")
                    continue
                stream = io.BytesIO()
                with zipfile.ZipFile(stream, "w", zipfile.ZIP_DEFLATED) as z:
                    z.writestr(member, text)
                encoded = base64.b64encode(stream.getvalue()).decode("ascii")
                if key == "deadmansswitch":
                    (dest / (project + "-Android-Source.zip.b64")).write_text(
                        encoded, encoding="ascii")
                else:
                    (dest / (project + "-Android-Source.zip.b64.part00")).write_text(
                        encoded, encoding="ascii")
            out = root / "stage"
            inventory = prepare.stage(destination=out, root=root)
            self.assertEqual(set(inventory), set(prepare.ENGINES))
            self.assertEqual(prepare.verify(out), [])
            frozen_spawn = (out / "connections_core.py").read_text()
            self.assertIn('getattr(sys, "frozen", False)', frozen_spawn)
            (out / "butsystem.py").write_text("tampered\n",encoding="utf-8")
            self.assertTrue(any("SHA256 mismatch" in issue
                                for issue in prepare.verify(out)))


if __name__ == "__main__":
    unittest.main()
