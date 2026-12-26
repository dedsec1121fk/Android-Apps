#!/usr/bin/env python3
"""DedSec desktop suite for Windows and Linux.

Runs the original Python engines unchanged except the generated Connections
frozen-process spawn adaptation. Android-only services are never impersonated.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import html
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import re
import importlib.util
import ipaddress
import json
import locale
import os
from pathlib import Path
import platform
import queue
import runpy
import signal
import shutil
import socket
import subprocess
import sys
import threading
import webbrowser

DESKTOP_VERSION = "0.2.6"

try:
    from . import dedsec_transfer, fk_assistant
except ImportError:
    import dedsec_transfer
    import fk_assistant

APP_LIST = [
    ("network", "DedSec's Network", "Δίκτυο DedSec", "native"),
    ("butsystem", "ButSystem", "ButSystem", "original"),
    ("connections", "Connections", "Connections", "original"),
    ("deadmansswitch", "Dead Man's Switch", "Διακόπτης έκτακτης ανάγκης", "local"),
    ("server", "DedSec's Server", "Διακομιστής DedSec", "original"),
    ("devices", "Devices Finder", "Εντοπισμός συσκευών", "native"),
    ("footprint", "Digital Footprint Finder", "Ψηφιακό αποτύπωμα", "original"),
    ("webcreator", "Simple Websites Creator", "Δημιουργία ιστοσελίδων", "native"),
    ("phonespecs", "PC Specs", "Στοιχεία υπολογιστή", "native"),
    ("fk", "FK — Personal Assistant", "FK — Προσωπικός βοηθός", "native"),
    ("transfer", "DedSec Transfer", "Μεταφορά DedSec", "native"),
    ("reader", "DedSec Scripts Reader", "Αναγνώστης σεναρίων DedSec", "offline"),
    ("savior", "Savior Backup", "Αντίγραφα Savior", "portable"),
    ("survival", "Offline Survival Project", "Offline Survival Project", "original-local-web"),
]
APP_NAMES = {key: (en, el, kind) for key, en, el, kind in APP_LIST}
ENGINE_FILES = {
    "butsystem": "butsystem.py",
    "connections": "connections_core.py",
    "server": "dedsec_server_core.py",
    "footprint": "digital_footprint_core.py",
    "deadmansswitch": "dead_switch_core.py",
}
SUPPORTED_PLATFORMS = ("Windows", "Linux")


def check_linux_payload(folder: Path) -> None:
    """Reject Android installation packages before creating either Linux archive."""
    for entry in folder.rglob("*"):
        if entry.suffix.lower() in {".apk", ".aab", ".apks", ".xapk", ".apkm", ".dex", ".aar"}:
            raise ValueError(f"Android payload in Linux bundle: {entry.relative_to(folder)}")
        if entry.name.lower() in {"com.termux", "f-droid", "fdroid", "termux family", "androidmanifest.xml"}:
            raise ValueError(f"Android component in Linux bundle: {entry.relative_to(folder)}")


def inspect_local_file(path: Path) -> tuple[str, int, str]:
    """Read the selected file once, with bounded memory. Never open it as a program."""
    import hashlib
    if not path.is_file():
        raise ValueError("Choose a regular file / Επίλεξε κανονικό αρχείο")
    digest = hashlib.sha256()
    size = 0
    with path.open("rb") as source:
        header = source.read(32)
        digest.update(header)
        size += len(header)
        for block in iter(lambda: source.read(256 * 1024), b""):
            digest.update(block)
            size += len(block)
    formats = ((b"%PDF-", "PDF"), (bytes.fromhex("89504e470d0a1a0a"), "PNG"),
               (bytes.fromhex("ffd8ff"), "JPEG"), (b"GIF87a","GIF"), (b"GIF89a","GIF"),
               (bytes.fromhex("504b0304"), "ZIP"), (bytes.fromhex("504b0506"), "ZIP"),
               (bytes.fromhex("1f8b"), "GZIP"), (bytes.fromhex("7f454c46"), "ELF"),
               (b"SQLite format 3", "SQLite"), (b"fLaC", "FLAC"))
    kind = next((name for prefix,name in formats if header.startswith(prefix)), "Unknown / Άγνωστο")
    return kind, size, digest.hexdigest()


def generated_dir() -> Path:
    if getattr(sys, "frozen", False):
        return Path(sys._MEIPASS) / ".generated"
    return Path(__file__).resolve().parent / ".generated"


def engine_path(name: str) -> Path:
    if name not in ENGINE_FILES:
        raise ValueError("No original Python engine for " + name)
    path = generated_dir() / ENGINE_FILES[name]
    if not path.is_file():
        raise FileNotFoundError(
            f"Missing {path.name}. Run: python Desktop/prepare_desktop.py"
        )
    return path


def run_engine(name: str, arguments: list[str]) -> None:
    script = engine_path(name)
    # Deliberately launch inside the current process. A bundled EXE can
    # re-enter itself with --core-app for Connections' server child.
    previous_argv = sys.argv
    sys.argv = [str(script), *arguments]
    sys.path.insert(0, str(script.parent))
    try:
        runpy.run_path(str(script), run_name="__main__")
    finally:
        sys.argv = previous_argv


def subprocess_command(name: str) -> list[str]:
    if name not in ENGINE_FILES:
        raise ValueError("Not an original engine")
    if getattr(sys, "frozen", False):
        return [sys.executable, "--core-app", name]
    return [sys.executable, str(Path(__file__).resolve()), "--core-app", name]


def desktop_app_command(name: str) -> list[str]:
    if name not in APP_NAMES:
        raise ValueError("Unknown desktop app")
    base = [sys.executable] if getattr(sys, "frozen", False) else [sys.executable, str(Path(__file__).resolve())]
    return [*base, "--app", name]


def survival_root() -> Path:
    root=generated_dir()/"survival"
    if not (root/"Offline Survival.py").is_file():
        raise FileNotFoundError("Original Offline Survival source missing; run Desktop/prepare_survival.py")
    return root

def run_survival_server(port: int) -> int:
    root=survival_root()
    script=root/"Offline Survival.py"
    module=runpy.run_path(str(script),run_name="dedsec_desktop_survival")
    source=module["_consolidated_web_source"](module["_EMBEDDED_WEB_SOURCE"])
    ns={"__name__":"dedsec_desktop_survival_server","__file__":str(script)}
    exec(compile(source,str(script),"exec"),ns)
    return ns["main"](["--host","127.0.0.1","--port",str(port),"--no-browser"])

def survival_server_command(port: int) -> list[str]:
    base=[sys.executable] if getattr(sys,"frozen",False) else [sys.executable,str(Path(__file__).resolve())]
    return [*base,"--survival-server",str(port)]

def _is_windows() -> bool:
    return os.name == "nt"


def engine_spawn_options() -> dict:
    """Isolate a service's child processes from the desktop GUI process."""
    if _is_windows():
        return {"creationflags": getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x00000200)}
    return {"start_new_session": True}


def stop_engine_tree(process) -> bool:
    """Stop the launched service and descendants, not only its top-level CLI.

    Connections starts a child HTTP process. Stopping its parent alone can
    leave that child listening after the user presses Stop.
    """
    if process is None or process.poll() is not None:
        return False
    try:
        if _is_windows():
            result = subprocess.run(
                ["taskkill", "/PID", str(process.pid), "/T", "/F"],
                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                timeout=10, check=False,
            )
            if result.returncode != 0 and process.poll() is None:
                process.terminate()
        else:
            # Popen(start_new_session=True) makes pid the private process group.
            os.killpg(process.pid, signal.SIGTERM)
    except (OSError, ValueError, subprocess.TimeoutExpired):
        try:
            process.terminate()
        except OSError:
            pass
    return True


def network_lookup(target: str) -> str:
    """Read-only name resolution and local host info, without port scanning."""
    target = target.strip()
    if not target or len(target) > 250:
        raise ValueError("Enter a valid hostname or IP")
    if any(c in target for c in "/:@ \\") or target.startswith("-"):
        raise ValueError("Enter only a hostname or IP address")
    from urllib.parse import urlsplit
    try:
        # IDNA normalization is provided by the system resolver.
        results = socket.getaddrinfo(target, None, proto=socket.IPPROTO_TCP)
    except OSError as exc:
        return f"DNS lookup failed: {exc}"
    addresses = sorted({item[4][0] for item in results})
    return "\n".join(
        ["Host: " + target, "Resolved addresses:"] +
        ["  " + address for address in addresses]
    )


def validate_local_cidr(text: str) -> ipaddress.IPv4Network:
    try:
        subnet = ipaddress.ip_network(text.strip(), strict=False)
    except ValueError as exc:
        raise ValueError("Enter an IPv4 CIDR, for example 192.168.1.0/24") from exc
    if not isinstance(subnet, ipaddress.IPv4Network):
        raise ValueError("Only IPv4 private networks are supported")
    if (not subnet.is_private or subnet.is_multicast
            or subnet.is_unspecified or subnet.num_addresses > 256):
        raise ValueError("Only private IPv4 ranges of at most 256 addresses are allowed")
    return subnet


def find_local_devices(cidr: str, *, timeout: float = .20,
                       consent: bool = False) -> list[str]:
    """A bounded, opt-in probe on a network the user owns or administers.

    A connection only indicates that TCP port 80 or 443 responds; it is not a
    complete host discovery result, and silent devices can be missed.
    """
    if not consent:
        raise PermissionError("Confirm that you own or administer this network")
    net = validate_local_cidr(cidr)
    hosts = list(net.hosts())
    def probe(host: ipaddress.IPv4Address):
        for port in (80, 443):
            try:
                with socket.create_connection((str(host), port), timeout=timeout):
                    return f"{host} · TCP {port} responds"
            except (OSError, TimeoutError):
                pass
        return None
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        found = list(pool.map(probe, hosts))
    return [item for item in found if item is not None]


def locale_file(app: str | None = None) -> Path:
    if os.name == "nt":
        base=Path(os.environ.get("APPDATA",str(Path.home())))
    else:
        base=Path(os.environ.get("XDG_CONFIG_HOME",str(Path.home()/".config")))
    name=app if app in APP_NAMES else "suite"
    return base/"dedsec-desktop"/(name+"-language.txt")

def load_language(app: str | None = None) -> str:
    try:
        value=locale_file(app).read_text(encoding="ascii").strip()
        if value in ("en","el"):return value
    except (OSError,UnicodeError):
        pass
    return "el" if (locale.getlocale()[0] or "").startswith("el") else "en"

def save_language(app: str | None, value: str) -> None:
    if value not in ("en","el"):raise ValueError("Invalid language")
    path=locale_file(app)
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(value+"\n",encoding="ascii")

def local_network_report() -> str:
    """Read local interface/route state; never scan or change network settings."""
    lines=["Local network diagnostics"]
    try:
        lines.append("Interfaces: "+", ".join(name for _,name in socket.if_nameindex()))
    except (OSError, AttributeError):
        lines.append("Interface names unavailable")
    try:
        addresses=sorted({entry[4][0] for entry in socket.getaddrinfo(socket.gethostname(),None)})
        lines.append("Host addresses: "+", ".join(addresses))
    except OSError:
        lines.append("Hostname addresses unavailable")
    if sys.platform.startswith("linux"):
        for filename in ("/proc/net/route","/proc/net/ipv6_route"):
            try:
                rows=Path(filename).read_text(encoding="ascii").splitlines()[:25]
                lines.extend([filename,*rows])
            except OSError:
                pass
        for device in sorted(Path("/sys/class/net").glob("*")):
            try:
                state=(device/"operstate").read_text().strip()
                mtu=(device/"mtu").read_text().strip()
                lines.append(f"{device.name}: {state}, MTU {mtu}")
            except OSError:
                pass
    return "\n".join(lines)

def pc_report() -> str:
    lines = [
        "DedSec Desktop / Hardware & OS",
        f"Operating system: {platform.system()} {platform.release()}",
        f"Architecture: {platform.machine()}",
        f"Processor: {platform.processor() or 'Not reported'}",
        f"Logical processors: {os.cpu_count() or 'Unknown'}",
        f"Python runtime: {platform.python_version()}",
        f"Hostname: {socket.gethostname()}",
    ]
    try:
        total, used, free = shutil.disk_usage(Path.home())
        lines.append(f"User disk: {total // (1024**3)} GiB total / {free // (1024**3)} GiB free")
    except OSError:
        pass
    if sys.platform.startswith("linux"):
        try:
            info = Path("/proc/meminfo").read_text(encoding="utf-8")
            item = next(x for x in info.splitlines() if x.startswith("MemTotal:"))
            lines.append("RAM: " + str(int(item.split()[1]) // 1024) + " MiB")
            available=next((x for x in info.splitlines() if x.startswith("MemAvailable:")),None)
            if available:lines.append("Available RAM: "+str(int(available.split()[1])//1024)+" MiB")
            distro=platform.freedesktop_os_release()
            lines.append("Distribution: "+distro.get("PRETTY_NAME","Linux"))
        except (OSError, StopIteration, ValueError, IndexError):
            pass
    elif sys.platform == "win32":
        try:
            import ctypes
            class MEMORYSTATUSEX(ctypes.Structure):
                _fields_ = [
                    ("dwLength", ctypes.c_ulong), ("dwMemoryLoad", ctypes.c_ulong),
                    ("ullTotalPhys", ctypes.c_ulonglong), ("ullAvailPhys", ctypes.c_ulonglong),
                    ("ullTotalPageFile", ctypes.c_ulonglong), ("ullAvailPageFile", ctypes.c_ulonglong),
                    ("ullTotalVirtual", ctypes.c_ulonglong), ("ullAvailVirtual", ctypes.c_ulonglong),
                    ("ullAvailExtendedVirtual", ctypes.c_ulonglong),
                ]
            memory = MEMORYSTATUSEX()
            memory.dwLength = ctypes.sizeof(MEMORYSTATUSEX)
            if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(memory)):
                lines.append(f"RAM: {memory.ullTotalPhys // (1024**2)} MiB")
        except (AttributeError, OSError):
            pass
    lines.append("Offline report. No device IDs or diagnostics are uploaded.")
    return "\n".join(lines)


class SharedWebsite:
    """Serve one HTML snapshot on loopback for the lifetime of a quick tunnel."""

    def __init__(self, html_page, log):
        executable = shutil.which("cloudflared")
        if not executable:
            raise OSError("Install cloudflared and make it available on PATH.")
        page = html_page.encode("utf-8")

        class Page(BaseHTTPRequestHandler):
            def do_GET(self):
                if self.path != "/":
                    self.send_error(404)
                    return
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(page)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(page)

            def log_message(self, *args):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Page)
        origin = f"http://127.0.0.1:{self.server.server_port}"
        try:
            self.tunnel = subprocess.Popen(
                [executable, "tunnel", "--no-autoupdate", "--url", origin],
                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                encoding="utf-8", errors="replace")
        except OSError:
            self.server.server_close()
            raise
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

        def read_link():
            with self.tunnel.stdout as stream:
                for line in stream:
                    match = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com\b", line)
                    if match:
                        log(match.group())
            self.tunnel.wait()
            self.server.shutdown()
            self.server.server_close()
            log("Cloudflare sharing stopped / Η κοινοποίηση σταμάτησε")

        threading.Thread(target=read_link, daemon=True).start()

    def close(self):
        if self.tunnel.poll() is None:
            self.tunnel.terminate()


def render_website(title: str, description: str) -> str:
    title = html.escape(title.strip()[:150] or "My website")
    description = html.escape(description[:20000])
    return (
        "<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">\n"
        "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
        f"<title>{title}</title><style>body{{max-width:780px;margin:4rem auto;"
        "padding:1.5rem;background:#100b19;color:#e7def8;font:18px system-ui}}"
        "h1{color:#b997ff}p{white-space:pre-wrap;line-height:1.6}</style></head>\n"
        f"<body><h1>{title}</h1><p>{description}</p></body></html>\n"
    )


def _local_switch_status(workspace: Path) -> dict:
    """Original switch core: local files/site only, no sensor capture or push."""
    script = engine_path("deadmansswitch")
    spec = importlib.util.spec_from_file_location("dedsec_local_dead_core", script)
    if spec is None or spec.loader is None:
        raise RuntimeError("Dead Man's Switch core is unavailable")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return json.loads(module.status_json(str(workspace)))


def _local_switch_generate(workspace: Path) -> Path:
    """Creates a static local site, never arms emergency actions or uploads."""
    script = engine_path("deadmansswitch")
    spec = importlib.util.spec_from_file_location("dedsec_local_dead_core", script)
    if spec is None or spec.loader is None:
        raise RuntimeError("Dead Man's Switch core is unavailable")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.generate_site(str(workspace))
    return workspace / "index.html"


def launch_gui(initial: str | None = None, *, smoke: bool = False, interaction_smoke: bool = False) -> None:
    import tkinter as tk
    from tkinter import filedialog, messagebox, scrolledtext, ttk

    class Desktop(tk.Tk):
        def __init__(self):
            super().__init__(className="dedsec-" + (initial or "desktop"))
            self.title(APP_NAMES[initial][0] if initial else "DedSec Desktop — Linux")
            self.geometry("1020x710")
            self.minsize(720, 520)
            self.configure(bg="#151515")
            self.language = load_language(initial)
            self.current = initial or "suite"
            self.app_windows = {}
            self.monitor_signature = None
            self.follow_console = tk.BooleanVar(value=True)
            self.console_font_size = tk.IntVar(value=11)
            self.process = None
            self.shared_website = None
            self.messages = queue.Queue()
            self.workspace = tk.StringVar(value=str(Path.home() / "DedSec-Switch-Local"))
            self.network_target = tk.StringVar(value="localhost")
            self.network_cidr = tk.StringVar(value="192.168.1.0/24")
            self.approved = tk.BooleanVar(value=False)
            self.status = tk.StringVar(value="")
            shell = tk.Frame(self, bg="#151515")
            shell.pack(fill="both", expand=True, padx=14, pady=12)
            sidebar = tk.Frame(shell, bg="#242424")
            sidebar.pack(side="left",fill="y",padx=(0,12))
            scroll = ttk.Scrollbar(sidebar,orient="vertical")
            scroll.pack(side="right",fill="y")
            menu = tk.Canvas(sidebar, bg="#242424", width=220, highlightthickness=0,
                             yscrollcommand=scroll.set)
            scroll.configure(command=menu.yview)
            menu.pack(side="left",fill="y")
            self.side = tk.Frame(menu, bg="#242424")
            item = menu.create_window(0,0,anchor="nw",window=self.side)
            self.side.bind("<Configure>",lambda e:menu.configure(scrollregion=menu.bbox("all")))
            menu.bind("<Configure>",lambda e:menu.itemconfigure(item,width=e.width))
            self.body = tk.Frame(shell, bg="#151515")
            self.body.pack(side="left", fill="both", expand=True)
            self.content = tk.Frame(self.body, bg="#151515")
            self.content.pack(fill="both", expand=True)
            tk.Label(self.body, textvariable=self.status, bg="#151515",
                     fg="#cbb6fc", anchor="w").pack(fill="x")
            console_controls = tk.Frame(self.body, bg="#151515")
            console_controls.pack(fill="x", pady=(5, 0))
            for caption, delta in (("A−", -1), ("A+", 1)):
                tk.Button(console_controls, text=caption, command=lambda d=delta:self.zoom_console(d)).pack(side="left")
            tk.Checkbutton(console_controls, text=self.t("Follow output", "Αυτόματη κύλιση"), variable=self.follow_console, bg="#151515", fg="#eeeeee", selectcolor="#333333").pack(side="left", padx=8)
            self.console = scrolledtext.ScrolledText(
                self.body, height=11, bg="#000000", fg="#e6dbfd",
                insertbackground="#ffffff", wrap="none", font=("Courier", 11))
            self.console.pack(fill="both", expand=False, pady=(8, 0))
            horizontal = tk.Scrollbar(self.body, orient="horizontal", command=self.console.xview)
            self.console.configure(xscrollcommand=horizontal.set)
            horizontal.pack(fill="x")
            self.console.bind("<Control-MouseWheel>", lambda event:self.zoom_console(1 if event.delta>0 else -1))
            self.console.bind("<Control-Button-4>", lambda event:self.zoom_console(1))
            self.console.bind("<Control-Button-5>", lambda event:self.zoom_console(-1))
            self.protocol("WM_DELETE_WINDOW", self.close)
            self.menu()
            self.select(self.current)
            self.after(130, self.flush)

        def t(self, en: str, el: str) -> str:
            return el if self.language == "el" else en

        def log(self, value: str) -> None:
            self.messages.put(str(value))

        def zoom_console(self, delta):
            size = max(6, min(30, self.console_font_size.get() + delta))
            self.console_font_size.set(size)
            self.console.configure(font=("Courier", size))
            return "break"

        def flush(self):
            appended = False
            try:
                for _ in range(200):
                    item = self.messages.get_nowait()
                    self.console.insert("end", item.rstrip("\r\n") + "\n")
                    appended = True

            except queue.Empty:
                pass
            if appended:
                lines = int(self.console.index("end-1c").split(".")[0])
                if lines > 2000:
                    self.console.delete("1.0", f"{lines - 1999}.0")
                if self.follow_console.get():
                    self.console.see("end")
            if not initial:
                self.update_window_monitor()
            if self.process and self.process.poll() is not None:
                self.status.set(self.t("Process exited", "Η διεργασία τερματίστηκε") +
                                f" ({self.process.returncode})")
                self.process = None
            self.after(130, self.flush)

        def menu(self):
            for widget in self.side.winfo_children():
                widget.destroy()
            tk.Label(self.side, text="DedSec Desktop", font=("Arial", 17, "bold"),
                     bg="#242424", fg="#d3bfff").pack(padx=8, pady=12)
            tk.Button(self.side, text="EN / ΕΛ", command=self.change_language,
                      bg="#c99ef1", fg="#151515").pack(fill="x", padx=8, pady=(0, 8))
            if not initial:
                tk.Button(self.side, text=self.t("Home / App Monitor", "Αρχική / εφαρμογές"), command=lambda:self.select("suite")).pack(fill="x", padx=8, pady=3)
            for key, en, el, kind in APP_LIST:
                if initial and key != initial:
                    continue
                caption = el if self.language == "el" else en
                tk.Button(self.side, text=caption, anchor="w", bg="#303030",
                          fg="white", wraplength=190,
                          command=lambda selected=key:self.select(selected) if initial else self.open_app_window(selected)
                          ).pack(fill="x", padx=8, pady=3)

        def change_language(self):
            self.language = "en" if self.language == "el" else "el"
            try:
                save_language(initial,self.language)
            except OSError as error:
                self.log(str(error))
            self.menu()
            self.select(self.current, force=True)

        def clear(self):
            for widget in self.content.winfo_children():
                widget.destroy()

        def label(self, en: str, el: str, size: int = 12):
            return tk.Label(self.content, text=self.t(en, el), anchor="w",
                            justify="left", bg="#151515", fg="#f0e7fd",
                            wraplength=660, font=("Arial", size))

        def button(self, en: str, el: str, handler):
            b = tk.Button(self.content, text=self.t(en, el), command=handler,
                          bg="#c99ef1", fg="#151515", padx=14, pady=8)
            b.pack(anchor="w", pady=7)
            return b

        def select(self, key, force=False):
            if not force and self.current == key and self.content.winfo_children():
                return
            self.current = key
            self.clear()
            if key == "suite":
                self.suite_panel()
                return
            name = APP_NAMES[key]
            self.label(name[0], name[1], 19).pack(fill="x", pady=(0, 12))
            if name[2] == "original":
                self.original_panel(key)
            elif key == "network":
                self.network_panel()
            elif key == "devices":
                self.devices_panel()
            elif key == "webcreator":
                self.web_panel()
            elif key == "phonespecs":
                self.specs_panel()
            elif key == "deadmansswitch":
                self.switch_panel()
            elif key == "fk":
                self.fk_panel()
            elif key == "transfer":
                self.transfer_panel()
            elif key == "reader":
                index = generated_dir() / "reader" / "index.html"
                self.button("Open offline script catalog", "Άνοιγμα τοπικού καταλόγου σεναρίων",
                            lambda: webbrowser.open(index.as_uri()) if index.exists() else self.log("Run the desktop asset preparation first."))
            elif key == "savior":
                self.savior_panel()
            elif key == "survival":
                self.survival_panel()

        def open_app_window(self, key):
            if key not in APP_NAMES:
                return
            current = self.app_windows.get(key)
            if current is not None and current.poll() is None:
                self.status.set(self.t("Already open — use your desktop taskbar", "Ήδη ανοιχτή — χρησιμοποίησε τη γραμμή εργασιών"))
                return
            try:
                self.app_windows[key] = subprocess.Popen(desktop_app_command(key), **engine_spawn_options())
                self.status.set(self.t("Opened: ", "Άνοιξε: ") + APP_NAMES[key][0])
                self.update_window_monitor()
            except OSError as error:
                messagebox.showerror("DedSec", str(error))

        def suite_panel(self):
            self.label("DedSec Desktop • " + str(len(APP_LIST)) + " apps", "DedSec Desktop • " + str(len(APP_LIST)) + " εφαρμογές", 19).pack(fill="x", pady=(0, 8))
            self.label("Each app opens in its own window. Closing this launcher does not close its apps.", "Κάθε εφαρμογή ανοίγει σε δικό της παράθυρο. Το κλείσιμο του launcher δεν κλείνει τις εφαρμογές.").pack(fill="x")
            self.monitor = ttk.Treeview(self.content, columns=("state", "pid"), show="tree headings", height=11)
            self.monitor.heading("#0", text=self.t("Application", "Εφαρμογή"))
            self.monitor.heading("state", text=self.t("Status", "Κατάσταση"))
            self.monitor.heading("pid", text="PID")
            self.monitor.column("#0", width=250)
            self.monitor.column("state", width=100)
            self.monitor.column("pid", width=75)
            self.monitor.pack(fill="both", expand=True, pady=8)
            self.monitor.bind("<Double-1>", lambda event:self.open_selected())
            self.button("Open selected app", "Άνοιγμα εφαρμογής", self.open_selected)
            self.button("Installed software inventory", "Εγκατεστημένο λογισμικό", self.show_installed_inventory)
            self.monitor_signature = None
            self.update_window_monitor()

        def show_installed_inventory(self):
            self.status.set(self.t("Reading installed software locally…", "Ανάγνωση εγκατεστημένου λογισμικού…"))
            def worker():
                try:
                    result = dedsec_transfer.inventory()
                    for manager, entries in result.get("tools", {}).items():
                        self.log(manager + "\n" + entries)
                    self.log("Installed inventory complete / Ολοκληρώθηκε η καταγραφή")
                except (OSError, ValueError, RuntimeError) as error:
                    self.log(str(error))
            threading.Thread(target=worker, daemon=True).start()

        def open_selected(self):
            selected = self.monitor.selection()
            if selected:
                self.open_app_window(selected[0])

        def update_window_monitor(self):
            if self.current != "suite" or not hasattr(self, "monitor") or not self.monitor.winfo_exists():
                return
            live = tuple((key, proc.pid) for key, proc in self.app_windows.items() if proc.poll() is None)
            if live == self.monitor_signature:
                return
            self.monitor_signature = live
            running = dict(live)
            for key, en, el, _ in APP_LIST:
                values = (self.t("Open", "Ανοιχτή") if key in running else self.t("Not launched here", "Δεν άνοιξε εδώ"), running.get(key, "—"))
                if self.monitor.exists(key):
                    self.monitor.item(key, values=values)
                else:
                    self.monitor.insert("", "end", iid=key, text=self.t(en, el), values=values)

        def survival_panel(self):
            self.label("Original bilingual offline knowledge database and local Command Center. Opens in your installed browser; no external server or internet required.",
                       "Αρχική δίγλωσση βάση γνώσεων και τοπικό Command Center. Ανοίγει στον browser χωρίς εξωτερικό διακομιστή ή διαδίκτυο.").pack(fill="x",pady=8)
            self.survival_port=None
            self.button("Start Offline Survival", "Εκκίνηση Offline Survival", self.start_survival)
            self.button("Open Command Center", "Άνοιγμα Command Center", lambda:self.open_survival(""))
            self.button("Open Knowledge Reader", "Άνοιγμα αναγνώστη", lambda:self.open_survival("reader.html"))
            self.button("Stop local server", "Διακοπή τοπικού διακομιστή", self.stop_engine)

        def start_survival(self):
            if self.process and self.process.poll() is None:
                self.open_survival("")
                return
            try:
                survival_root()
                with socket.socket() as sock:
                    sock.bind(("127.0.0.1",0))
                    port=sock.getsockname()[1]
                self.process=subprocess.Popen(survival_server_command(port),stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding="utf-8",errors="replace",env={**os.environ,"PYTHONUNBUFFERED":"1"},**engine_spawn_options())
                self.survival_port=port
                self.status.set(self.t("Starting local server", "Εκκίνηση τοπικού διακομιστή"))
                process=self.process
                def reader():
                    for line in process.stdout:self.log(line)
                threading.Thread(target=reader,daemon=True).start()
                self.await_survival(process,port,0)
            except (OSError,ValueError) as error:
                messagebox.showerror("DedSec",str(error))

        def await_survival(self,process,port,attempt):
            if self.process is not process or process.poll() is not None:
                return
            try:
                with socket.create_connection(("127.0.0.1",port),timeout=.1):pass
            except OSError:
                if attempt<80:self.after(250,lambda:self.await_survival(process,port,attempt+1))
                else:self.log("Local server startup timed out")
                return
            self.status.set(self.t("Local server ready","Τοπικός διακομιστής έτοιμος"))
            self.open_survival("")

        def open_survival(self,suffix):
            if self.survival_port and self.process and self.process.poll() is None:
                webbrowser.open(f"http://127.0.0.1:{self.survival_port}/"+suffix)
            else:
                self.log(self.t("Start the local server first","Εκκίνησε πρώτα τον τοπικό διακομιστή"))

        def savior_panel(self):
            import tempfile
            script = generated_dir() / "Android Savior.py"
            if not script.is_file():
                script = Path(__file__).resolve().parents[1] / "Android Savior.py"
            api = runpy.run_path(str(script))
            def execute(operation):
                def work():
                    try:
                        result = operation()
                        self.log(str(result))
                    except Exception as error:
                        self.log(f"Android Savior: {error}")
                threading.Thread(target=work, daemon=False).start()
            def backup():
                source = filedialog.askdirectory(title=self.t("Choose source folder", "Επίλεξε φάκελο πηγής"))
                if not source:
                    return
                target = filedialog.askdirectory(title=self.t("Choose backup destination", "Επίλεξε προορισμό αντιγράφου"))
                if target:
                    execute(lambda: api["backup_set"](target, [source], False, False))
            def restore():
                archive = filedialog.askopenfilename(filetypes=[("Android Savior", "*.zip")])
                if not archive:
                    return
                parent = filedialog.askdirectory(title=self.t("Extract into a new subfolder", "Εξαγωγή σε νέο υποφάκελο"))
                if parent:
                    def extract():
                        with tempfile.NamedTemporaryFile(dir=parent, prefix="Savior-", delete=True) as temp:
                            target = Path(temp.name).with_suffix(".restored")
                        api["restore"](archive, target)
                        return target
                    execute(extract)
            def workflow():
                job = filedialog.askopenfilename(filetypes=[("Savior JSON", "*.json")])
                if job:
                    def run():
                        api["cloud_workflow"](job)
                        return self.t("Cloud backup verified", "Το αντίγραφο cloud επαληθεύτηκε")
                    execute(run)
            def bulk():
                files=filedialog.askopenfilenames(title=self.t("Select files", "Επιλέξτε αρχεία"))
                if not files:
                    return
                target=filedialog.askdirectory()
                if target:
                    execute(lambda: api["backup_set"](target,files,False,False))

            def combine():
                archives=filedialog.askopenfilenames(filetypes=[("Android Savior","*.zip")])
                if archives:
                    target=filedialog.asksaveasfilename(defaultextension=".zip")
                    if target:
                        execute(lambda: api["combine"](target,archives))

            def download():
                from tkinter import simpledialog
                remote=simpledialog.askstring("Savior",self.t("Encrypted remote ZIP path","Διαδρομή ZIP σε κρυπτογραφημένο χώρο"))
                if remote:
                    target=filedialog.asksaveasfilename(defaultextension=".zip")
                    if target:
                        execute(lambda: api["download"](remote,target))

            def connect(command):
                def login():
                    terminal=shutil.which("x-terminal-emulator") or shutil.which("xterm")
                    if not terminal or not shutil.which(command[0]):
                        raise RuntimeError(self.t("Install xterm and ","Εγκαταστήστε xterm και ")+command[0])
                    subprocess.run([terminal,"-e",*command],check=True)
                    return self.t("Setup window closed","Το παράθυρο ρυθμίσεων έκλεισε")
                execute(login)

            self.button("Back up multiple files","Αντίγραφο πολλών αρχείων",bulk)
            self.button("Combine backups","Συνδυασμός αντιγράφων",combine)
            self.button("Download verified ZIP","Λήψη επαληθευμένου ZIP",download)
            if sys.platform.startswith("linux"):
                self.button("Google Drive / R2 setup","Ρύθμιση Google Drive / R2",lambda:connect(["rclone","config"]))
                self.button("Connect GitHub","Σύνδεση GitHub",lambda:connect(["gh","auth","login","--web"]))
                self.button("Connect GitLab","Σύνδεση GitLab",lambda:connect(["glab","auth","login","--web"]))
            self.button("Back up a folder", "Αντίγραφο φακέλου", backup)
            self.button("Verify and restore a ZIP", "Έλεγχος και επαναφορά ZIP", restore)
            self.button("Run saved cloud workflow", "Εκτέλεση εργασίας cloud", workflow)

        def original_panel(self, key):
            self.label(
                "Runs the maintained original Python engine, not a visual imitation. "
                "This module may open a local server and may require optional dependencies.",
                "Εκτελεί τον αυθεντικό Python κώδικα, όχι απομίμηση. "
                "Μπορεί να ανοίξει τοπικό διακομιστή ή να χρειάζεται επιπλέον πακέτα."
            ).pack(fill="x", pady=5)
            self.button("Run original engine", "Εκτέλεση αρχικού εργαλείου",
                        lambda:self.start_engine(key))
            self.button("Stop process", "Διακοπή διεργασίας", self.stop_engine)
            address = {"butsystem":"http://127.0.0.1:6970",
                       "connections":"http://127.0.0.1:5000",
                       "server":"http://127.0.0.1:8080"}.get(key)
            if address:
                self.button("Open local page", "Άνοιγμα τοπικής σελίδας",
                            lambda:webbrowser.open(address))
            self.label("Command input (for CLI menus):",
                       "Εντολές για μενού τερματικού:").pack(anchor="w", pady=4)
            self.stdin = tk.Entry(self.content, bg="#e8ddf7")
            self.stdin.pack(fill="x", pady=4)
            self.stdin.bind("<Return>", lambda event:self.send_input())
            self.button("Send input", "Αποστολή", self.send_input)
            if key == "footprint":
                self.label("Use only public or authorized targets. Data collected by "
                           "the original engine may require network access.",
                           "Μόνο δημόσιοι ή εξουσιοδοτημένοι στόχοι. "
                           "Το αρχικό εργαλείο μπορεί να χρειάζεται σύνδεση δικτύου."
                           ).pack(fill="x", pady=5)

        def start_engine(self, key):
            if self.process and self.process.poll() is None:
                messagebox.showinfo("DedSec", self.t(
                    "Stop the current engine before starting another.",
                    "Σταμάτησε την ενεργή διεργασία πριν ξεκινήσεις άλλη."))
                return
            try:
                engine_path(key)
                self.process = subprocess.Popen(
                    subprocess_command(key), stdin=subprocess.PIPE,
                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                    text=True, encoding="utf-8", errors="replace",
                    bufsize=1, env={**os.environ, "PYTHONUNBUFFERED":"1"},
                    **engine_spawn_options())
            except (OSError, ValueError) as error:
                messagebox.showerror("DedSec", str(error))
                return
            self.status.set(self.t("Running", "Εκτελείται") + ": " + APP_NAMES[key][0])
            self.log("START " + APP_NAMES[key][0])
            def reader(proc):
                try:
                    for line in proc.stdout:
                        self.log(line)
                except (OSError, ValueError):
                    pass
            threading.Thread(target=reader,args=(self.process,),daemon=True).start()

        def stop_engine(self):
            if self.process and self.process.poll() is None:
                stop_engine_tree(self.process)
                self.log("Stop requested / Ζητήθηκε διακοπή")
            else:
                self.log("No active process / Δεν υπάρχει ενεργή διεργασία")

        def send_input(self):
            value = self.stdin.get()
            if self.process and self.process.poll() is None and self.process.stdin:
                try:
                    self.process.stdin.write(value + "\n")
                    self.process.stdin.flush()
                    self.stdin.delete(0, "end")
                except OSError as error:
                    self.log(str(error))
            else:
                self.log("No active console / Δεν υπάρχει ενεργή κονσόλα")

        def network_panel(self):
            self.label("DNS and local system diagnostics. No external port scan.",
                       "Έλεγχος DNS και τοπικού συστήματος, χωρίς εξωτερική σάρωση."
                       ).pack(fill="x")
            tk.Entry(self.content, textvariable=self.network_target,
                     bg="#e8ddf7").pack(fill="x", pady=9)
            def lookup():
                target=self.network_target.get()
                def resolve():
                    try:
                        self.log(network_lookup(target))
                    except ValueError as error:
                        self.log(str(error))
                threading.Thread(target=resolve,daemon=True).start()
            self.button("Resolve hostname / IP", "Επίλυση ονόματος / IP", lookup)
            self.button("Local interfaces and routes", "Τοπικές διεπαφές και διαδρομές", lambda:self.log(local_network_report()))
            self.button("Show PC details", "Στοιχεία υπολογιστή", lambda:self.log(pc_report()))

        def devices_panel(self):
            self.label("Private network only, up to 256 IP addresses. "
                       "Check ownership before testing. Devices without open "
                       "web ports may not appear.",
                       "Μόνο ιδιωτικό δίκτυο έως 256 IP. Βεβαιώσου ότι "
                       "είσαι ο διαχειριστής. Συσκευές χωρίς ανοιχτές θύρες "
                       "ιστού μπορεί να μην εμφανιστούν.").pack(fill="x")
            tk.Entry(self.content, textvariable=self.network_cidr,
                     bg="#e8ddf7").pack(fill="x", pady=9)
            tk.Checkbutton(self.content, variable=self.approved,
                           text=self.t("I own or administer this network",
                                       "Είμαι ιδιοκτήτης ή διαχειριστής του δικτύου"),
                           bg="#151515", fg="#eddbff",
                           selectcolor="#382653").pack(anchor="w")
            def scan():
                cidr = self.network_cidr.get()
                approved = self.approved.get()
                self.status.set(self.t("Scanning owned LAN...", "Έλεγχος ιδιωτικού LAN..."))
                def worker():
                    try:
                        found = find_local_devices(cidr,consent=approved)
                        self.log("\n".join(found) if found else self.t(
                            "No HTTP(S) listeners found; this does not prove there are no devices.",
                            "Δεν εντοπίστηκαν υπηρεσίες HTTP(S), χωρίς αυτό να αποδεικνύει ότι δεν υπάρχουν συσκευές."))
                    except (ValueError, PermissionError) as error:
                        self.log(str(error))
                    finally:
                        self.messages.put("LAN check complete / Ο έλεγχος ολοκληρώθηκε")
                threading.Thread(target=worker,daemon=True).start()
            self.button("Check owned LAN", "Έλεγχος δικού μου LAN", scan)

        def web_panel(self):
            self.label("Create a standalone HTML page.",
                       "Δημιούργησε αυτόνομη HTML σελίδα.").pack(fill="x")
            title_var = tk.StringVar(value="My DedSec page")
            tk.Entry(self.content, textvariable=title_var,bg="#e8ddf7").pack(fill="x",pady=7)
            editor = scrolledtext.ScrolledText(self.content,height=13,bg="#e8ddf7",
                                                fg="#17101f",wrap="word")
            editor.pack(fill="both",expand=True)
            def save():
                target = filedialog.asksaveasfilename(
                    title=self.t("Save HTML", "Αποθήκευση HTML"),
                    defaultextension=".html",filetypes=[("HTML","*.html")])
                if target:
                    try:
                        Path(target).write_text(
                            render_website(title_var.get(),editor.get("1.0","end-1c")),
                            encoding="utf-8")
                        self.log("Saved / Αποθηκεύτηκε: "+target)
                        if messagebox.askyesno("DedSec",self.t(
                                "Open the file in your browser?",
                                "Άνοιγμα αρχείου στον φυλλομετρητή;")):
                            webbrowser.open(Path(target).resolve().as_uri())
                    except OSError as error:
                        messagebox.showerror("DedSec",str(error))
            self.button("Save & preview", "Αποθήκευση και προεπισκόπηση", save)

            def share():
                if self.shared_website and self.shared_website.tunnel.poll() is None:
                    return
                if not messagebox.askyesno("Cloudflare", self.t(
                        "Share this page with anyone who has the link?",
                        "Κοινοποίηση της σελίδας σε όποιον έχει τον σύνδεσμο;")):
                    return
                try:
                    page = render_website(title_var.get(), editor.get("1.0", "end-1c"))
                    self.shared_website = SharedWebsite(page, self.log)
                except OSError as error:
                    messagebox.showerror("Cloudflare", str(error))

            self.button("Share via Cloudflare", "Κοινοποίηση μέσω Cloudflare", share)
            self.button("Stop sharing", "Διακοπή κοινοποίησης", self.stop_sharing)

        def stop_sharing(self):
            if self.shared_website:
                self.shared_website.close()
                self.shared_website = None

        def specs_panel(self):
            self.label("Offline, read-only report. No sensitive IDs.",
                       "Αναφορά χωρίς σύνδεση ή ευαίσθητα αναγνωριστικά.").pack(fill="x")
            self.button("Refresh hardware info", "Ανανέωση στοιχείων",
                        lambda:self.log(pc_report()))
            self.log(pc_report())
            def inspect():
                filename = filedialog.askopenfilename(title=self.t("Check a file", "Έλεγχος αρχείου"))
                if not filename:
                    return
                def work():
                    try:
                        kind, size, sha = inspect_local_file(Path(filename))
                        self.log(f"{Path(filename).name} · {kind} · {size:,} bytes\nSHA-256  {sha}")
                    except (OSError, ValueError) as error:
                        self.log(str(error))
                threading.Thread(target=work, daemon=True).start()
            self.button("File Type Checker and SHA-256", "Τύπος αρχείου και SHA-256", inspect)

        def switch_panel(self):
            self.label(
                "Desktop supports local archive status and offline site generation "
                "ONLY. It does not arm emergency alerts, record camera/microphone "
                "or pretend to replace Android foreground services.",
                "Σε PC/Linux υποστηρίζεται ΜΟΝΟ τοπικό αρχείο και δημιουργία "
                "offline ιστοσελίδας. Δεν ενεργοποιούνται ειδοποιήσεις ανάγκης "
                "ή καταγραφή κάμερας/μικροφώνου.").pack(fill="x")
            tk.Entry(self.content,textvariable=self.workspace,
                     bg="#e8ddf7").pack(fill="x",pady=8)
            self.button("Choose local folder", "Επιλογή τοπικού φακέλου",
                        lambda:self.workspace.set(
                            filedialog.askdirectory() or self.workspace.get()))
            def status():
                try:
                    self.log(json.dumps(_local_switch_status(
                        Path(self.workspace.get())),indent=2,ensure_ascii=False))
                except (OSError,ValueError,ImportError) as error:
                    self.log(str(error))
            self.button("Show archive status", "Κατάσταση αρχείου", status)
            def generate():
                try:
                    target = _local_switch_generate(Path(self.workspace.get()))
                    self.log("Created local archive: "+str(target))
                    if target.is_file():
                        webbrowser.open(target.resolve().as_uri())
                except (OSError,ValueError,ImportError) as error:
                    self.log(str(error))
            self.button("Build offline archive page", "Δημιουργία τοπικής σελίδας", generate)

        def plan_controls(self, command):
            model=tk.StringVar()
            mode=tk.StringVar(value="everyday")
            picker=ttk.Combobox(self.content,textvariable=model,state="readonly")
            picker.pack(fill="x")
            ttk.Combobox(self.content,textvariable=mode,state="readonly",
                         values=("everyday","work","script","image")).pack(fill="x")
            directory=Path.home()/".config"/"dedsec-fk"
            def client():
                if not hasattr(self,"plan_client"):
                    path=generated_dir()/"fk_chatgpt.py"
                    if not path.is_file():
                        path=Path(__file__).resolve().parents[1]/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/python/fk_chatgpt.py"
                    self.plan_client=runpy.run_path(str(path))
                return self.plan_client
            def thread(operation):
                def work():
                    try: operation()
                    except Exception as error: self.log("FK: "+str(error))
                threading.Thread(target=work,daemon=True).start()
            def connect():
                def work():
                    api=client()
                    account=api["sign_in"](directory,webbrowser.open)
                    options=api["models"]()
                    self.log("FK · "+account)
                    def populate():
                        if picker.winfo_exists():
                            picker.configure(values=options)
                            model.set(options[0] if options else "")
                    self.after(0,populate)
                thread(work)
            def submit():
                selected,request,task=model.get(),command.get().strip(),mode.get()
                if not selected or not request:
                    self.log(self.t("Connect, choose a model and enter your request.","Συνδέσου, επίλεξε μοντέλο και γράψε το αίτημά σου."))
                    return
                target=None
                if task=="image":
                    target=filedialog.asksaveasfilename(defaultextension=".png",filetypes=[("PNG","*.png")])
                    if not target:return
                thread(lambda:self.log(client()["ask"](selected,request,task,target)))
            def disconnect():
                def work():
                    client()["disconnect"](directory)
                    self.log(self.t("Disconnected","Αποσυνδέθηκε"))
                    self.after(0,lambda:model.set(""))
                thread(work)
            self.button("Continue with ChatGPT","Συνέχεια με ChatGPT",connect)
            self.button("Send to selected model","Αποστολή στο επιλεγμένο μοντέλο",submit)
            self.button("Disconnect account","Αποσύνδεση λογαριασμού",disconnect)

        def fk_panel(self):
            self.label(
                "FK runs local text commands. Voice replies use optional Linux espeak when installed. No microphone is activated.",
                "Το FK εκτελεί τοπικές εντολές κειμένου. Η φωνητική απάντηση "
                "χρησιμοποιεί προαιρετικά espeak στο Linux. "
                "Δεν ενεργοποιείται το μικρόφωνο.").pack(fill="x",pady=4)
            command=tk.StringVar(value="")
            field=tk.Entry(self.content,textvariable=command,bg="#E8DDF7",fg="#100A1D")
            field.pack(fill="x",pady=8)
            spoken=tk.BooleanVar(value=False)
            tk.Checkbutton(self.content,variable=spoken,
                text=self.t("Speak FK response when command is submitted",
                            "Εκφώνηση απάντησης μετά την εντολή"),
                bg="#151515",fg="white",selectcolor="#382653").pack(anchor="w")
            def execute():
                message,action=fk_assistant.respond(command.get(),
                    greek=self.language=="el")
                self.log("FK: "+message)
                if action:
                    operation,argument=action
                    if operation=="transfer":
                        self.select("transfer")
                    elif operation=="folder":
                        webbrowser.open(Path(argument).as_uri())
                    elif operation=="url":
                        webbrowser.open(argument)
                if spoken.get():
                    threading.Thread(target=lambda:self.log(
                        "FK TTS: "+("OK" if fk_assistant.speak(message)
                                    else "Speech unavailable (install espeak on Linux)")),
                        daemon=True).start()
            self.button("Open ChatGPT in browser","Άνοιγμα ChatGPT στον περιηγητή",
                        lambda:webbrowser.open("https://chatgpt.com/"))
            self.plan_controls(command)
            self.button("Run FK command","Εκτέλεση εντολής FK",execute)
            field.bind("<Return>",lambda event:execute())
            self.button("List supported commands","Υποστηριζόμενες εντολές",
                        lambda:self.log(fk_assistant.respond(
                            "help",greek=self.language=="el")[0]))

        def transfer_panel(self):
            self.label(
                "Choose files or folders from this PC, export an unencrypted ZIP, "
                "then import it into a directory you choose on the other Linux PC. "
                "Installed programs are inventoried, not copied or installed. Passwords, "
                "browser profiles and private account sessions are excluded. "
                "No network or administrator permission is required.",
                "Επέλεξε αρχεία/φακέλους και εξήγαγε ZIP χωρίς κρυπτογράφηση. "
                "Στον νέο υπολογιστή επίλεξε ZIP και φάκελο για επαναφορά. "
                "Οι εγκατεστημένες εφαρμογές καταγράφονται σε λίστα, δεν "
                "αντιγράφονται ή εγκαθίστανται αυτόματα. Εξαιρούνται κωδικοί, "
                "προφίλ browser και ιδιωτικές συνδέσεις.").pack(fill="x",pady=4)
            sources=[]
            shown=tk.Listbox(self.content,bg="#2B1E42",fg="white",height=5)
            shown.pack(fill="both",expand=True,pady=6)
            def add(selected):
                for item in selected:
                    entry=Path(item)
                    if entry not in sources:
                        sources.append(entry)
                        shown.insert("end",str(entry))
            self.button("Add files","Προσθήκη αρχείων",
                        lambda:add(filedialog.askopenfilenames()))
            def add_folder():
                picked=filedialog.askdirectory()
                if picked:add([picked])
            self.button("Add folder","Προσθήκη φακέλου",add_folder)
            def remove():
                indices=shown.curselection()
                for idx in reversed(indices):
                    shown.delete(idx)
                    sources.pop(idx)
            self.button("Remove selection","Αφαίρεση επιλογής",remove)
            def worker(operation):
                def run():
                    try:
                        result=operation()
                        self.log(json.dumps(result,ensure_ascii=False,indent=2)[:14000])
                    except (OSError,ValueError,RuntimeError) as error:
                        self.log("Transfer error / Σφάλμα: "+str(error))
                threading.Thread(target=run,daemon=True).start()
            def export():
                if not sources and not messagebox.askyesno("DedSec Transfer",
                    self.t("Export only an installed-app inventory?",
                        "Εξαγωγή μόνο λίστας εφαρμογών;")):
                    return
                if not messagebox.askyesno("DedSec Transfer",self.t(
                    "The ZIP is NOT encrypted. Export only your selected non-sensitive "
                    "files and share it only with trusted recipients. Continue?",
                    "Το ZIP ΔΕΝ είναι κρυπτογραφημένο. Μόνο επιλεγμένα μη ευαίσθητα "
                    "αρχεία και κοινοποίηση σε έμπιστα άτομα. Συνέχεια;")):
                    return
                target=filedialog.asksaveasfilename(
                    title="DedSec Transfer",
                    defaultextension=".zip",filetypes=[("ZIP archive","*.zip")])
                if target:
                    source_copy=list(sources)
                    worker(lambda:dedsec_transfer.export_archive(source_copy,Path(target)))
            self.button("Export ZIP (user approved)","Εξαγωγή ZIP με συναίνεση",export)
            def restore():
                archive=filedialog.askopenfilename(
                    title="Import DedSec ZIP",filetypes=[("ZIP archive","*.zip")])
                if not archive:return
                folder=filedialog.askdirectory(title="Choose destination folder")
                if not folder:return
                if not messagebox.askyesno("DedSec Transfer",self.t(
                    "Restore selected ZIP to the chosen directory? Existing files "
                    "will never be overwritten. No programs will be installed.",
                    "Επαναφορά ZIP στον επιλεγμένο φάκελο; Δεν θα αντικατασταθούν "
                    "υπάρχοντα αρχεία ή εγκατασταθούν προγράμματα.")):
                    return
                worker(lambda:dedsec_transfer.import_archive(
                    Path(archive),Path(folder)))
            self.button("Import ZIP into chosen folder",
                        "Επαναφορά ZIP σε επιλεγμένο φάκελο",restore)
            def inventory_only():
                worker(dedsec_transfer.inventory)
            self.button("View local installed-app inventory",
                        "Λίστα εγκατεστημένων εφαρμογών",inventory_only)

        def close(self):
            self.stop_sharing()
            if self.process and self.process.poll() is None:
                stop_engine_tree(self.process)
            self.destroy()

    root = Desktop()
    if interaction_smoke:
        try:
            root.update_idletasks()
            original = tuple(root.content.winfo_children())
            root.select(root.current)
            assert tuple(root.content.winfo_children()) == original, "Unchanged panel was rebuilt"
            root.follow_console.set(False)
            root.console.insert("end", "\n".join(str(i) for i in range(100)))
            root.console.yview_moveto(0)
            root.update_idletasks()
            root.flush()
            assert root.console.yview()[0] < .1, "Idle console moved"
            root.zoom_console(2)
            assert root.console_font_size.get() == 13
            if not initial:
                original_items = root.monitor.get_children()
                assert len(original_items) == len(APP_LIST)
                root.update_window_monitor()
                assert root.monitor.get_children() == original_items
                assert root.monitor_signature == ()
                root.open_app_window("phonespecs")
                child = root.app_windows["phonespecs"]
                try:
                    root.update_idletasks()
                    assert child.poll() is None, "Independent app exited"
                    assert root.monitor.item("phonespecs", "values")[1] == str(child.pid)
                    root.open_app_window("phonespecs")
                    assert root.app_windows["phonespecs"] is child, "Duplicate launch"
                    root.close()
                    assert child.poll() is None, "Closing launcher stopped the app"
                finally:
                    if child.poll() is None:
                        child.terminate()
                        child.wait(timeout=10)
            print("GUI INTERACTION OK:", initial or "suite")
        finally:
            try:
                if root.winfo_exists():root.close()
            except tk.TclError:
                pass
        return
    if smoke:
        root.update_idletasks()
        root.after(350, root.close)
    root.mainloop()
    if smoke:
        print("GUI SMOKE OK:",initial or "suite")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="DedSec Windows/Linux desktop app suite")
    parser.add_argument("--list",action="store_true",help="List integrated desktop tools")
    parser.add_argument("--app", choices=APP_NAMES, help="Open one desktop module")
    parser.add_argument("--gui-smoke",action="store_true",help=argparse.SUPPRESS)
    parser.add_argument("--gui-interaction-smoke",action="store_true",help=argparse.SUPPRESS)
    parser.add_argument("--core-app",choices=ENGINE_FILES,help=argparse.SUPPRESS)
    parser.add_argument("--survival-server",type=int,help=argparse.SUPPRESS)
    parser.add_argument("--import-smoke",choices=ENGINE_FILES,help=argparse.SUPPRESS)
    args, additional = parser.parse_known_args(argv)
    if args.list:
        for key,en,el,kind in APP_LIST:
            print(f"{key:18} {en:28} ({kind})")
        return 0
    if args.import_smoke:
        # Import the real staged Python engine without invoking its CLI,
        # starting servers, sending alerts or using external accounts.
        original=engine_path(args.import_smoke)
        sys.path.insert(0,str(original.parent))
        runpy.run_path(str(original),run_name="dedsec_import_smoke")
        print("ORIGINAL ENGINE IMPORT OK:",args.import_smoke)
        return 0
    if args.survival_server is not None:
        if not 1<=args.survival_server<=65535:parser.error("Invalid loopback port")
        return run_survival_server(args.survival_server)
    if args.core_app:
        run_engine(args.core_app,additional)
        return 0
    if additional:
        parser.error("unrecognized arguments: " + " ".join(additional))
    try:
        launch_gui(args.app,smoke=args.gui_smoke,interaction_smoke=args.gui_interaction_smoke)
    except ImportError as error:
        print("Tkinter is required for the graphical interface:",error,file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
