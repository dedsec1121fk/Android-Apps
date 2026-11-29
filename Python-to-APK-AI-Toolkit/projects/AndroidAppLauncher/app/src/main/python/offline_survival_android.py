"""Run the original Offline Survival Command Center inside Chaquopy.
The original script's subprocess-based CLI launcher is inappropriate on Android,
so the embedded standard-library web component is executed in a Python thread.
"""
import pathlib
import re
import runpy
import threading

_SERVERS = {}
_HTTP = {}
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
                # Embedded assets are already offline; prevent stale service
                # worker/browser caches from serving a previous APK's JS.
                source = source.replace(
                    '"public, max-age=3600" if cache else "no-store"',
                    '"no-store"')
                exec(compile(source, ns["__file__"], "exec"), ns)
                # Android's Python installation may not include a complete
                # mime.types database. The server sends nosniff, so an unknown
                # JS MIME type makes every onclick handler unavailable.
                mime = ns["mimetypes"]
                for ext, media in {".js":"application/javascript",
                                   ".mjs":"application/javascript",
                                   ".css":"text/css", ".html":"text/html",
                                   ".json":"application/json",
                                   ".webmanifest":"application/manifest+json",
                                   ".svg":"image/svg+xml"}.items():
                    mime.add_type(media, ext, strict=True)
                base_server = ns["ThreadingHTTPServer"]
                class ManagedServer(base_server):
                    def serve_forever(self, *args, **kwargs):
                        with _LOCK:
                            _HTTP[port] = self
                        return super().serve_forever(*args, **kwargs)
                ns["ThreadingHTTPServer"] = ManagedServer
                ns["main"](["--host", "127.0.0.1", "--port", str(port), "--no-browser"])
            except Exception as exc:
                import traceback
                traceback.print_exc()
            finally:
                with _LOCK:
                    _HTTP.pop(port, None)
                    if _SERVERS.get(port) is threading.current_thread():
                        _SERVERS.pop(port, None)

        thread = threading.Thread(target=serve, name="dedsec-survival-web", daemon=True)
        _SERVERS[port] = thread
        thread.start()
        return True

def restart(root, port):
    """Refresh the original server's database caches without killing HOME or user state."""
    port = int(port)
    with _LOCK:
        thread = _SERVERS.get(port)
        server = _HTTP.get(port)
    if thread and thread.is_alive():
        if server is None:
            raise RuntimeError("Survival server is still starting")
        server.shutdown()
        thread.join(10)
        if thread.is_alive():
            raise RuntimeError("Survival server did not stop")
        server.server_close()
    return start(root, port)
