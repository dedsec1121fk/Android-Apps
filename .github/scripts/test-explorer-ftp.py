"""Non-destructive interaction checks against the signed APKs on a disposable Android emulator."""
from pathlib import Path
import runpy
import time

qa = runpy.run_path(str(Path(__file__).with_name("test-launcher-home-memory.py")))
shell = qa["shell"]
pkg = qa["PKG"]
def text_node(text, starts=False):
    return qa["wait_nodes"](lambda nodes: next((node for node in nodes
        if (node.get("text", "").startswith(text) if starts else node.get("text", "") == text)), None), text, timeout=12)

def tap(node):
    x, y = qa["visible_center"](node)
    shell(f"input tap {x} {y}")

def back():
    shell("input keyevent KEYCODE_BACK")

def ftp_listing():
    # The server is private to the disposable runner. Android's 10.0.2.2
    # connects to the host loopback interface.
    import os, sys, tempfile, threading
    sys.path.insert(0,os.path.join(os.environ["RUNNER_TEMP"],"ftp-fixture"))
    from pyftpdlib.authorizers import DummyAuthorizer
    from pyftpdlib.handlers import FTPHandler
    from pyftpdlib.servers import FTPServer
    with tempfile.TemporaryDirectory() as tmp:
        (Path(tmp)/"qa-files.txt").write_text("DedSec FTP test")
        users=DummyAuthorizer()
        users.add_anonymous(tmp,perm="elr")
        class Handler(FTPHandler):
            authorizer=users
        server=FTPServer(("127.0.0.1",0),Handler)
        port=server.socket.getsockname()[1]
        thread=threading.Thread(target=server.serve_forever,daemon=True)
        thread.start()
        try:
            shell("am force-stop com.dedsec.fileexplorer")
            shell("am start -W -n com.dedsec.fileexplorer/.ExplorerActivity")
            def on_dashboard(nodes):
                return any(n.get("text")=="Remote" for n in nodes)
            if not on_dashboard(qa["layout"]().iter("node")):back()
            tap(text_node("Remote"))
            tap(text_node("FTP / FTPS"))
            def fields():
                return [n for n in qa["layout"]().iter("node") if n.get("class")=="android.widget.EditText"]
            def hide_keyboard():
                if "mInputShown=true" in shell("dumpsys input_method"):back()
            tap(fields()[0])
            shell("input text 10.0.2.2")
            hide_keyboard()
            tap(fields()[1])
            shell("input keyevent KEYCODE_MOVE_END; input keyevent KEYCODE_DEL; input keyevent KEYCODE_DEL; input text "+str(port))
            hide_keyboard()
            values=[n.get("text") for n in fields()]
            assert values[:2]==["10.0.2.2",str(port)],values
            tap(text_node("FTPS · TLS"))
            assert text_node("FTPS · TLS").get("checked")=="false"
            def positive():
                tap(qa["wait_nodes"](lambda nodes:next((n for n in nodes if n.get("resource-id")=="android:id/button1"),None),"confirm"))
            positive()
            text_node("Plain FTP sends your login and files without encryption.")
            positive()
            tap(text_node("qa-files.txt"))
            qa["wait_nodes"](lambda ns:True if any("documentsui" in n.get("package","") for n in ns) else None,"FTP Android save picker")
            tap(qa["wait_nodes"](lambda ns:next((n for n in ns if n.get("text","").lower()=="save" and n.get("clickable")=="true"),None),"Save file"))
            for _ in range(30):
                if shell("cat /sdcard/Download/qa-files.txt 2>/dev/null || true").strip()=="DedSec FTP test":break
                time.sleep(1)
            else:raise AssertionError("Downloaded bytes missing from Downloads")
        finally:
            server.close_all()
            thread.join(timeout=3)

qa["wait_android_ready"]()
ftp_listing()
