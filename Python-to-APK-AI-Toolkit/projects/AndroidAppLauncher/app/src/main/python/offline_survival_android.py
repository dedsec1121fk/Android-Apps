"""Run the original Offline Survival Command Center inside Chaquopy.
The original script's subprocess-based CLI launcher is inappropriate on Android,
so the embedded standard-library web component is executed in a Python thread.
"""
import pathlib
import re
import runpy
import threading

_SERVERS = {}
_LOCK = threading.RLock()

def start(root, port):
    root = str(pathlib.Path(root).resolve())
    port = int(port)
    with _LOCK:
        thread = _SERVERS.get(port)
        if thread and thread.is_alive():
            return True

        def serve():
            try:
                import os
                module = runpy.run_path(str(pathlib.Path(root) / "Offline Survival.py"),
                                        run_name="offline_survival_android")
                source = module["_consolidated_web_source"](module["_EMBEDDED_WEB_SOURCE"])
                source, count = re.subn(
                    r"(?m)^PROJECT_ROOT\s*=\s*Path\(__file__\)\.resolve\(\)\.parent\s*$",
                    "PROJECT_ROOT = Path(" + repr(root) + ")",
                    source, count=1,
                )
                if count != 1:
                    raise RuntimeError("Offline Survival server root could not be configured")
                ns = {"__name__": "dedsec_android_survival_server",
                      "__file__": str(pathlib.Path(root) / "Offline Survival.py")}
                exec(compile(source, ns["__file__"], "exec"), ns)
                ns["main"](["--host", "127.0.0.1", "--port", str(port), "--no-browser"])
            except Exception as exc:
                import traceback
                traceback.print_exc()
                _SERVERS.pop(port, None)

        thread = threading.Thread(target=serve, name="dedsec-survival-web", daemon=True)
        _SERVERS[port] = thread
        thread.start()
        return True
