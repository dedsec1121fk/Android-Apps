"""Android compatibility adapter around the original Settings.py desktop.

The desktop is served only to a private, authenticated WebView. No root,
Termux package changes, shell spawning, or LAN listeners are enabled.
"""
import hmac
import json
import os
import secrets
import threading
import types
import urllib.parse
from http.cookies import SimpleCookie
from http.server import ThreadingHTTPServer
from dedsec_os_payload import TEMPLATE, SOURCE_BLOB

_LOCK=threading.RLock()
_SERVER=None
_THREAD=None
_TOKEN=None
_MODULE=None

GET_ROUTES={"/","/manifest.webmanifest","/pwa-icon.svg","/api/auth/status","/api/info",
    "/api/config","/api/jobs","/api/status","/api/settings/meta","/api/files",
    "/api/files/search","/api/trash","/api/programs","/api/system/scratchpad",
    "/api/calendar","/api/gallery","/api/search","/api/media","/api/download","/api/view",
    "/api/archives/inspect"}
POST_ROUTES={"/api/config","/api/system/scratchpad","/api/notepad/save","/api/calendar/save",
    "/api/fs/read","/api/fs/write","/api/fs/rename","/api/fs/upload","/api/office/open",
    "/api/office/save","/api/pdf/save","/api/fs/mkdir","/api/fs/newfile","/api/fs/delete",
    "/api/trash/restore","/api/trash/empty","/api/fs/copy","/api/fs/move"}
COSMETIC={"display_name","appearance_mode","terminal_theme","accent_color","visual_preset",
    "icon_pack","icon_shape","desktop_icon_size","window_style","taskbar_style","font_family",
    "cursor_style","sound_scheme","panel_opacity","glass_blur","ui_scale","ui_density",
    "animations_enabled","interface_mode","desktop_icons","desktop_widgets","taskbar_position",
    "taskbar_autohide","clock_24h","ui_sounds","notification_sounds","master_volume",
    "wallpaper_dim","wallpaper_blur","wallpaper_fit","taskbar_search","taskbar_task_view",
    "taskbar_labels","notification_badges","region_locale","time_zone"}

def _module(root, language):
    home=os.path.join(root,"workspace")
    os.makedirs(home,exist_ok=True)
    values={"HOME_DIR":home,"LANGUAGE_JSON_PATH":os.path.join(root,"Language.json"),
        "ENGLISH_BASE_PATH":home,"GREEK_PATH_FULL":os.path.join(home,"Greek"),
        "HIDDEN_GREEK_PATH":os.path.join(home,".Greek"),"SETTINGS_SCRIPT_PATH":"",
        "SETTINGS_PYTHON_BIN":"","BASHRC_PATH":os.path.join(root,"disabled-bashrc"),
        "REPO_URL_SOURCE_1":"","REPO_URL_SOURCE_2":"","BASHRC_START_MARKER":"",
        "BASHRC_END_MARKER":"","SPONSORS_TIERS":{},"SPONSORS_TIER_ORDER":[],
        "SPONSORS_ENGLISH_FOLDER_NAME":"","SPONSORS_GREEK_FOLDER_NAME":"",
        "DEDSEC_OS_ROOT":os.path.join(root,"desktop")}
    source=TEMPLATE
    for k,v in values.items():
        source=source.replace("__"+k+"__",repr(v))
    source=source.replace("PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 18888","PORT = 0")
    mod=types.ModuleType("dedsec_os_embedded")
    exec(compile(source,"dedsec_os_original.py","exec"),mod.__dict__)
    mod.allowed_roots=lambda:[os.path.realpath(home)]
    mod.common_shared_storage_roots=lambda:[]
    mod.user_workspace_path=lambda username=None:home
    mod.get_preferred_dedsec_root=lambda:home
    # Shell is intentionally not started in the Android compatibility mode.
    mod.ensure_setup()
    mod.save_language_preference_server("greek" if language=="el" else "english")
    cfg=mod.load_global_config();cfg["login_enabled"]=False;cfg["totp_enabled"]=False
    mod.save_global_config(cfg)
    orig_list=mod.list_directory
    def list_dir(path):
        result=orig_list(path)
        result["roots"]=[{"label":"Workspace","path":home}]
        return result
    mod.list_directory=list_dir
    mod.collect_battery_status=lambda:{"ok":False,"percentage":None,"status":"See Android launcher"}
    mod.get_program_catalog=lambda:[]
    orig_info=mod.collect_info
    def collect_info():
        info=orig_info()
        info["username"]="DedSec";info["termux_prefix"]="Unavailable in Android workspace"
        return info
    mod.collect_info=collect_info
    mod.INDEX_HTML=mod.INDEX_HTML.replace("state.filesPath='/storage/emulated/0';","state.filesPath=state.info.home_dir;").replace("state.filesHistory=['/storage/emulated/0'];","state.filesHistory=[state.info.home_dir];")
    note=('<div id="androidPortNote" style="position:fixed;top:0;left:0;right:0;z-index:999999;'
          'background:#10222b;color:#c1f6df;font:12px sans-serif;padding:5px 12px;text-align:center">'
          'DedSec OS · Android workspace · Open the native Terminal from the top bar. GNU/Linux package management and privileged bridges unavailable'
          '<button style="margin-left:8px" onclick="this.parentNode.remove()">×</button></div>')
    mod.INDEX_HTML=mod.INDEX_HTML.replace("</body>",note+"</body>",1)
    return mod

def start(root,language="en"):
    global _SERVER,_THREAD,_TOKEN,_MODULE
    with _LOCK:
        if _SERVER is not None:
            return json.dumps({"url":"http://127.0.0.1:"+str(_SERVER.server_port)+"/","token":_TOKEN})
        mod=_module(root,language)
        token=secrets.token_urlsafe(32)
        class PrivateHandler(mod.Handler):
            def end_headers(self):
                self.send_header("Content-Security-Policy","connect-src 'self'; frame-src 'self' blob: data:; img-src 'self' blob: data:; object-src 'none'")
                super().end_headers()
            def _authorized(self):
                try:
                    cookie=SimpleCookie(self.headers.get("Cookie",""))
                    val=cookie["dedsec_launcher_session"].value
                    return hmac.compare_digest(val,token)
                except Exception:return False
            def _guard(self,allowed):
                if not self._authorized():
                    mod.send_json(self,403,{"ok":False,"error":"Private Android workspace"});return False
                if not self._request_is_local(True):return False
                path=urllib.parse.urlsplit(self.path).path
                if path in allowed or (allowed is GET_ROUTES and path.startswith("/wallpapers/")):return True
                mod.send_json(self,403,{"ok":False,"error":"Not available in the Android workspace; use the original DedSec OS on Termux or Linux."})
                return False
            def do_GET(self):
                if self._guard(GET_ROUTES):super().do_GET()
            def do_POST(self):
                if not self._guard(POST_ROUTES):return
                if urllib.parse.urlsplit(self.path).path=="/api/config":
                    try:
                        incoming=mod.parse_json_body(self)
                        config=mod.load_config()
                        for key in COSMETIC:
                            value=incoming.get(key)
                            if isinstance(value,(str,int,float,bool)) and len(str(value))<=256:
                                config[key]=value
                        mod.send_json(self,200,{"ok":True,"config":mod.public_config(mod.save_config(config))})
                    except Exception as exc:mod.send_json(self,400,{"ok":False,"error":str(exc)})
                    return
                super().do_POST()
        server=ThreadingHTTPServer(("127.0.0.1",0),PrivateHandler)
        server.daemon_threads=True
        mod.PORT=server.server_port
        thread=threading.Thread(target=server.serve_forever,kwargs={"poll_interval":.15},daemon=True)
        thread.start()
        _SERVER,_THREAD,_TOKEN,_MODULE=server,thread,token,mod
        return json.dumps({"url":"http://127.0.0.1:"+str(server.server_port)+"/","token":token})

def stop():
    global _SERVER,_THREAD,_TOKEN,_MODULE
    with _LOCK:
        if _SERVER is not None:
            _SERVER.shutdown();_SERVER.server_close()
            _SERVER=_THREAD=_TOKEN=_MODULE=None
