"""Verify publication happens at the output boundary, not on import or cancel."""
from pathlib import Path
from unittest.mock import patch
import importlib, os, sys, tempfile, zipfile

app = Path(__file__).resolve().parents[2]/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app"
sys.path[:0] = [str(app/"generated-embedded/python"), str(app/"src/main/python")]
import dedsec_script_console as console

class Device:
    def __init__(self):
        self.items = []
        self.denied = False
    def isCancelled(self):
        return False
    def publishOutput(self, path):
        if self.denied:
            raise OSError("permission")
        file = Path(path)
        assert file.is_file()
        self.items.append((file.relative_to(Path.home()).as_posix(), file.read_bytes()))
        return self.items[-1][0]
    def privateOutputMessage(self):
        return "private"

def check(lang):
    bridge = Device()
    console._bridge = bridge
    converter = importlib.import_module("dedsec_original_scripts.fileconverter_" + lang)
    converter.setup_folders()
    root = Path(converter.BASE_CONVERTER_PATH)
    src = root/"CSV"/"Δοκιμή.csv"
    src.write_text("test,value\nnumber,42\n")
    assert not bridge.items
    ok, dest = converter.convert_file(None, str(src), "JSON")
    assert ok and dest == "Downloads/File Converter/JSON/Δοκιμή.json", dest
    assert b"42" in bridge.items[-1][1]
    ok, dest = converter.convert_file(None, str(src), "JSON")
    assert ok and dest.endswith("Δοκιμή (1).json")
    archive = root/"ZIP"/"data.zip"
    with zipfile.ZipFile(archive, "w") as out:
        out.writestr("nested/data.txt", b"42")
    assert converter.convert_file(None, str(archive), "ZIP")[0]
    assert bridge.items[-1] == ("Downloads/File Converter/ZIP/data_extracted/nested/data.txt", b"42")
    assert len(bridge.items) == 3
    assert not converter.convert_file(None, str(src), "MP4")[0]
    bridge.denied = True
    assert converter.convert_file(None, str(src), "TXT") == (True,"private")
    assert (root/"TXT"/"Δοκιμή.txt").exists()
    assert len(bridge.items) == 3
    # Neither a missing permission nor a partial write can destroy the last copy.
    first = root/"test.png"
    first.write_bytes(b"old")
    second = console.save_unique(first, lambda f: f.write(b"new"))
    assert first.read_bytes()==b"old" and second.read_bytes()==b"new"
    assert second.name=="test (1).png"
    def fail(stream):
        stream.write(b"partial")
        raise OSError("no space")
    try:
        console.save_unique(first,fail)
        raise AssertionError("Expected failed write")
    except OSError:
        assert not (root/"test (2).png").exists()
    console._bridge = None
    print("PASS", lang, "completed files only, Unicode names, duplicates, nested extraction, private fallback")

for language in ("en","el"):
    with tempfile.TemporaryDirectory() as home, patch.dict(os.environ, HOME=home):
        check(language)
