"""Offline behavior checks for shared launcher and Terminal editions, using synthetic data."""
from pathlib import Path
from unittest.mock import patch
import tempfile,importlib,os,sys,socket
from PIL import Image

def check(lang):
    def module(name):
        return importlib.import_module("dedsec_original_scripts."+name+"_"+lang)
    root=Path.home()/"Downloads"
    root.mkdir()
    with patch("builtins.input",return_value="https://example.invalid/δοκιμή"):
        module("qr").generate_qr_for_link()
    image,=list(root.rglob("*.png"))
    with Image.open(image) as qr:
        assert qr.format=="PNG" and qr.width==qr.height and qr.width>=21
        qr.verify()
    import dedsec_script_console as console
    class Denied:
        def isCancelled(self):return False
        def publishOutput(self,path):raise PermissionError
        def privateOutputMessage(self):return "private"
    with patch.object(console, "_bridge", Denied()):
        for suffix in ("one","two"):
            with patch("builtins.input",return_value="https://example.test/"+"a"*60+suffix):
                module("qr").generate_qr_for_link()
        variants=sorted((root/"QR Codes").glob("example.test*.png"))
        assert len(variants)==2 and variants[0].read_bytes()!=variants[1].read_bytes()
        for item in variants:
            with Image.open(item) as qr:qr.verify()
        report=root/"tree.txt"
        report.write_text("original")
        module("tree").export_text(lang,str(report),"updated")
        assert report.read_text()=="original" and (root/"tree (1).txt").read_text()=="updated"
        print("PASS",lang,"private QR collisions and repeated Tree Explorer exports")
    (root/"sub").mkdir()
    for path in ["first.txt","sub/second.txt",".hidden.txt"]:
        (root/path).write_text("δοκιμή 42")
    (root/"other.txt").write_text("δοκιμή 43")
    duplicates=module("tree").find_duplicates(root,max_depth=5,include_hidden=False,
        follow_symlinks=False,ignore=[],min_size=1,algo="sha256")
    assert len(duplicates)==1 and set(next(iter(duplicates.values())))=={root/"first.txt",root/"sub/second.txt"},duplicates
    clean,removed=module("linkshield").clean_tracking_params(
        "https://example.invalid/path?utm_source=x&refid=9&fbclid=z&refid=10#top")
    assert clean=="https://example.invalid/path?refid=9&refid=10#top" and set(removed)=={"fbclid","utm_source"}
    pet=module("tamagotchi")
    state=pet.load_pet()
    state.update(name="Ίριδα",stardust=42)
    pet.save_pet(state)
    assert pet.load_pet()["stardust"]==42 and pet.load_pet()["name"]=="Ίριδα"
    buzz=module("buzz")
    buzz.ensure_dirs()
    buzz.install_db_if_missing()
    assert len(buzz.load_db())==15000
    buzz.get_or_create_player(buzz.init_profiles(),"Αριάδνη")
    assert "Αριάδνη" in buzz.init_profiles()["players"]
    print("PASS",lang,"QR PNG, hidden file filtering and duplicate detection, link cleanup, pet save, quiz data and profiles")

if __name__=="__main__":
    app=Path(__file__).resolve().parents[2]/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app"
    sys.path[:0]=[str(app/"generated-embedded/python"),str(app/"src/main/python")]
    for lang in ("en","el"):
        with tempfile.TemporaryDirectory() as home,patch.dict(os.environ,HOME=home),patch.object(
                socket.socket,"connect",side_effect=AssertionError("network not allowed")):
            check(lang)
