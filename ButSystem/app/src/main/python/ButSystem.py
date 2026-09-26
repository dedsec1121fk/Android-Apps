#!/usr/bin/env python3 

import os
import re
import sys
import time
import json
import urllib.request
import urllib.parse
import urllib.error
import zipfile
import glob
import base64
import queue
import shutil
import socket
import ipaddress
import sqlite3
import logging
import mimetypes
import pathlib
import threading
import subprocess
import secrets
from datetime import datetime, timedelta, timezone
from typing import Optional, List, Dict, Tuple, Any
from concurrent.futures import ThreadPoolExecutor, as_completed
import hashlib
import hmac
import ssl
import tempfile
import io
import traceback


# ---------------------------
# Minimal dependency bootstrap (Termux-aware)
# ---------------------------

def _run(cmd, *, check=False, capture=False, text=True, env=None):
    """_run.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    cmd: Parameter.
    check: Parameter.
    capture: Parameter.
    text: Parameter.
    env: Parameter.

Returns:
    Varies.
"""
    try:
        if capture:
            return subprocess.run(cmd, check=check, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=text, env=env)
        return subprocess.run(cmd, check=check, env=env)
    except FileNotFoundError:
        return None

def _bash(cmd: str, capture: bool=False):
    """_bash.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    cmd: Parameter.
    capture: Parameter.

Returns:
    Varies.
"""
    return _run(["bash", "-lc", cmd], check=False, capture=capture)

def _is_termux() -> bool:
    """_is_termux.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    prefix = os.environ.get("PREFIX", "")
    return ("com.termux" in prefix) or os.path.exists("/data/data/com.termux/files/usr/bin/pkg")

def _termux_pkg_install(pkgs):
    """_termux_pkg_install.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    pkgs: Parameter.

Returns:
    Varies.
"""
    if isinstance(pkgs, str):
        pkgs = [pkgs]
    _bash("pkg update -y", capture=False)
    _bash("pkg install -y " + " ".join(pkgs), capture=False)

def ensure_dependencies():
    # flask + werkzeug included with flask
    """ensure_dependencies.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    # flask + werkzeug included with flask
    try:
        import flask  # noqa
    except Exception:
        _run([sys.executable, "-m", "pip", "install", "--upgrade", "pip", "setuptools", "wheel"], check=False)
        _run([sys.executable, "-m", "pip", "install", "flask>=2.3"], check=False)

    # cryptography (prefer termux package)
    try:
        import cryptography  # noqa
    except Exception:
        if _is_termux():
            _termux_pkg_install(["python-cryptography", "openssl"])
        try:
            import cryptography  # noqa
        except Exception:
            env = os.environ.copy()
            if _is_termux() and "ANDROID_API_LEVEL" not in env:
                try:
                    sdk = subprocess.check_output(["getprop", "ro.build.version.sdk"], text=True).strip()
                    if sdk.isdigit():
                        env["ANDROID_API_LEVEL"] = sdk
                except Exception:
                    pass
            _run([sys.executable, "-m", "pip", "install", "cryptography>=41.0"], check=False, env=env)

    # QR generation for the public entry page. SVG output avoids a Pillow dependency.
    try:
        import qrcode  # noqa
        import qrcode.image.svg  # noqa
    except Exception:
        _run([sys.executable, "-m", "pip", "install", "qrcode>=7.4"], check=False)

ensure_dependencies()

from flask import (
    Flask, request, redirect, url_for, session, abort,
    Response, flash, render_template, render_template_string, jsonify, g, send_file, make_response
)
from werkzeug.security import generate_password_hash, check_password_hash
from werkzeug.utils import secure_filename
from werkzeug.middleware.proxy_fix import ProxyFix
from werkzeug.exceptions import HTTPException
from jinja2 import DictLoader
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, rsa, padding as asym_padding
from cryptography import x509
from cryptography.x509.oid import NameOID

try:
    import qrcode  # type: ignore
    import qrcode.image.svg  # type: ignore
except Exception:
    qrcode = None

# ---------------------------
# Paths / logging
# ---------------------------

WATERMARK = ""

# ---------------------------
# Appearance presets (saved per user)
# ---------------------------
ACCENT_PRESETS = {
    "purple": {"label": "Purple", "accent": "#cd93ff", "hover": "#e2c1ff"},
    "blue":   {"label": "Blue",   "accent": "#74c0fc", "hover": "#a5d8ff"},
    "green":  {"label": "Green",  "accent": "#69db7c", "hover": "#b2f2bb"},
    "red":    {"label": "Red",    "accent": "#ff6b6b", "hover": "#ffa8a8"},
    "orange": {"label": "Orange", "accent": "#ffa94d", "hover": "#ffd8a8"},
    "pink":   {"label": "Pink",   "accent": "#f783ac", "hover": "#ffb3c6"},
}

FONT_PRESETS = {
    "system": {"label": "System", "stack": 'system-ui, -apple-system, "Segoe UI", Roboto, "Noto Sans", "Helvetica Neue", Arial, "Apple Color Emoji","Segoe UI Emoji"'},
    "clean_sans": {"label": "Clean Sans", "stack": '"Noto Sans", "Segoe UI", Roboto, Arial, sans-serif'},
    "readable_sans": {"label": "Readable Sans", "stack": 'Verdana, "Noto Sans", "Segoe UI", Arial, sans-serif'},
    "compact_sans": {"label": "Compact Sans", "stack": 'Tahoma, "Noto Sans", "Segoe UI", Arial, sans-serif'},
    "humanist": {"label": "Humanist Sans", "stack": '"Trebuchet MS", "Noto Sans", "Segoe UI", Arial, sans-serif'},
    "modern_ui": {"label": "Modern UI", "stack": '"Inter", "Noto Sans", "Segoe UI", Roboto, Arial, sans-serif'},
    "rounded_ui": {"label": "Rounded UI", "stack": '"Nunito", "Noto Sans", "Segoe UI", Arial, sans-serif'},
    "wide_sans": {"label": "Wide Sans", "stack": '"Lucida Sans Unicode", "Lucida Grande", "Noto Sans", "Segoe UI", Arial, sans-serif'},
    "news": {"label": "News Serif", "stack": 'Georgia, "Noto Serif", "Times New Roman", Times, serif'},
    "classic_serif": {"label": "Classic Serif", "stack": 'Cambria, "Noto Serif", Georgia, serif'},
    "mono": {"label": "Monospace", "stack": 'ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, "Liberation Mono", "DejaVu Sans Mono", "Courier New", monospace'},
    "terminal": {"label": "Terminal Mono", "stack": '"DejaVu Sans Mono", "Noto Sans Mono", Consolas, "Liberation Mono", monospace'},
}

UI_THEME_PRESETS = {
    "default": {"label": "Default"},
    "matrix": {"label": "Matrix"},
    "ocean": {"label": "Ocean"},
    "amber": {"label": "Amber"},
    "crimson": {"label": "Crimson"},
    "silver": {"label": "Silver"},
    "rose": {"label": "Rose"},
    "forest": {"label": "Forest"},
    "midnight": {"label": "Midnight"},
    "neon": {"label": "Neon"},
    "lavender": {"label": "Lavender"},
    "cyber": {"label": "Cyber"},
    "emerald": {"label": "Emerald"},
    "sunset": {"label": "Sunset"},
    "ice": {"label": "Ice"},
    "coffee": {"label": "Coffee"},
    "obsidian": {"label": "Obsidian"},
    "royal": {"label": "Royal"},
    "peach": {"label": "Peach"},
    "terminal": {"label": "Terminal"},
    "storm": {"label": "Storm"},
    "mint": {"label": "Mint"},
    "plum": {"label": "Plum"},
    "gold": {"label": "Gold"},
    "volcano": {"label": "Volcano"},
    "glacier": {"label": "Glacier"},
    "nightshade": {"label": "Nightshade"},
    "sand": {"label": "Sand"},
    "aqua": {"label": "Aqua"},
    "orchid": {"label": "Orchid"},
}

ACCENT_CHOICES = [{"key": k, "label": v["label"]} for k, v in ACCENT_PRESETS.items()]
FONT_CHOICES = [{"key": k, "label": v["label"]} for k, v in FONT_PRESETS.items()]
UI_THEME_CHOICES = [{"key": k, "label": v["label"]} for k, v in UI_THEME_PRESETS.items()]

DEFAULT_PREFS = {"accent_key": "purple", "font_key": "system", "ui_theme_key": "default"}


LOGO_DARK_URL = "https://raw.githubusercontent.com/dedsec1121fk/dedsec1121fk.github.io/c0d1f698cc38dbd0535a94f8865ac9ba9fb45086/Assets/Images/Logos/Black%20Purple%20Butterfly%20Logo.jpeg"
LOGO_LIGHT_URL = "https://raw.githubusercontent.com/dedsec1121fk/dedsec1121fk.github.io/c0d1f698cc38dbd0535a94f8865ac9ba9fb45086/Assets/Images/Logos/White%20Purple%20Butterfly%20Logo.jpeg"

HOME = os.path.expanduser("~")
LEGACY_BASE_DIR = os.path.join(HOME, "ButSystem")  # old internal (non-persistent) location

def _termux_shared_root() -> Optional[str]:
    """Return Termux shared storage root if termux-setup-storage was run."""
    try:
        shared = os.path.join(HOME, "storage", "shared")
        if os.path.isdir(shared):
            ap = os.path.abspath(shared)
            # Usually resolves to /storage/emulated/0
            if ap.startswith("/storage/") or os.path.islink(shared):
                return ap
    except Exception:
        pass
    return None

def _choose_homework_root() -> str:
    """Prefer phone storage so data survives Termux uninstall."""
    candidates = []
    ext = os.environ.get("EXTERNAL_STORAGE")
    if ext:
        candidates.append(os.path.join(ext, "Homework"))
    shared = _termux_shared_root()
    if shared:
        candidates.append(os.path.join(shared, "Homework"))
    candidates.append("/storage/emulated/0/Homework")

    seen = set()
    for root in candidates:
        if not root or root in seen:
            continue
        seen.add(root)
        try:
            os.makedirs(root, exist_ok=True)
            if os.path.isdir(root) and os.access(root, os.W_OK):
                return root
        except Exception:
            continue

    # Fallback (non-persistent): still run, but data may be lost on uninstall
    fallback = os.path.join(HOME, "Homework")
    try:
        os.makedirs(fallback, exist_ok=True)
    except Exception:
        pass
    return fallback

def _choose_face_detector_output_dir() -> str:
    """Prefer phone Downloads for saved face detector captures."""
    candidates = []
    shared = _termux_shared_root()
    if shared:
        candidates.append(os.path.join(shared, "Download", "ButSystem", "Face Detector"))
        candidates.append(os.path.join(shared, "Downloads", "ButSystem", "Face Detector"))
    candidates.append(os.path.join(HOME, "storage", "downloads", "ButSystem", "Face Detector"))
    candidates.append(os.path.join(HOME, "Downloads", "ButSystem", "Face Detector"))
    candidates.append(os.path.join(HOME, "ButSystem", "Face Detector"))

    seen = set()
    for root in candidates:
        if not root or root in seen:
            continue
        seen.add(root)
        try:
            os.makedirs(root, exist_ok=True)
            if os.path.isdir(root) and os.access(root, os.W_OK):
                return root
        except Exception:
            continue
    fallback = os.path.join(HOME, "ButSystem", "Face Detector")
    try:
        os.makedirs(fallback, exist_ok=True)
    except Exception:
        pass
    return fallback

HOMEWORK_ROOT = _choose_homework_root()
BASE_DIR = os.path.join(HOMEWORK_ROOT, "ButSystem")

DATA_DIR = os.path.join(BASE_DIR, "data")
STORAGE_DIR = os.path.join(BASE_DIR, "storage")          # user vault files (plaintext)
KEYS_DIR = os.path.join(BASE_DIR, "keys")
LOG_DIR = os.path.join(BASE_DIR, "logs")
TOR_DIR = os.path.join(HOME, ".ButSystem_tor")  # internal (Tor requires strict perms)

ATT_DIR = os.path.join(DATA_DIR, "attachments_enc")      # chat voice + profiler attachments (plaintext)
TMP_UPLOAD_DIR = os.path.join(DATA_DIR, "tmp_uploads")    # temporary plain uploads before background encryption
PFP_DIR = os.path.join(DATA_DIR, "profile_pics_enc")     # user profile pictures (plaintext)
DM_FILES_DIR = os.path.join(DATA_DIR, "dm_files_enc")    # DM file exchange (plaintext)
DISC_FILES_DIR = os.path.join(DATA_DIR, "discussion_files_enc")  # Discussion attachments (plaintext)
FACE_DETECTOR_DIR = _choose_face_detector_output_dir()

DB_PATH = os.path.join(DATA_DIR, "butsystem.db")
MASTER_KEY_PATH = os.path.join(KEYS_DIR, "master.key")
SESSION_KEY_PATH = os.path.join(KEYS_DIR, "session.key")
LOG_PATH = os.path.join(LOG_DIR, "butsystem.log")

def _migrate_legacy_data():
    """Best-effort: move ~/ButSystem -> Homework/ButSystem on upgrade."""
    try:
        if not os.path.isdir(LEGACY_BASE_DIR):
            return
        legacy_db = os.path.join(LEGACY_BASE_DIR, "data", "butsystem.db")
        new_db = os.path.join(BASE_DIR, "data", "butsystem.db")
        if os.path.exists(new_db):
            return
        if not os.path.exists(legacy_db):
            return
        os.makedirs(BASE_DIR, exist_ok=True)
        # Copy only if destination doesn't already have the item
        for name in os.listdir(LEGACY_BASE_DIR):
            src = os.path.join(LEGACY_BASE_DIR, name)
            dst = os.path.join(BASE_DIR, name)
            if os.path.exists(dst):
                continue
            if os.path.isdir(src):
                shutil.copytree(src, dst, dirs_exist_ok=True)
            else:
                shutil.copy2(src, dst)
    except Exception as e:
        try:
            print(f"[ButSystem] Legacy migration skipped: {e}")
        except Exception:
            pass

_migrate_legacy_data()

for d in (BASE_DIR, DATA_DIR, STORAGE_DIR, KEYS_DIR, LOG_DIR, TOR_DIR, ATT_DIR, PFP_DIR, DM_FILES_DIR, DISC_FILES_DIR, FACE_DETECTOR_DIR):
    os.makedirs(d, exist_ok=True)

# ---------------------------
# Device binding (protect admin from remote/conflicts)
# ---------------------------

DEVICE_ID_PATH = os.path.join(KEYS_DIR, "device.id")

def load_or_create_device_id() -> str:
    """Stable per-device id stored in persistent Homework folder."""
    try:
        if os.path.exists(DEVICE_ID_PATH):
            raw = open(DEVICE_ID_PATH, "r", encoding="utf-8").read().strip()
            if raw:
                return raw
    except Exception:
        pass
    did = base64.urlsafe_b64encode(os.urandom(18)).decode("ascii").rstrip("=")
    try:
        with open(DEVICE_ID_PATH, "w", encoding="utf-8") as f:
            f.write(did)
        try:
            os.chmod(DEVICE_ID_PATH, 0o600)
        except Exception:
            pass
    except Exception:
        # fallback (non-persistent)
        return did
    return did

DEVICE_ID = load_or_create_device_id()


logging.basicConfig(
    filename=LOG_PATH,
    level=logging.INFO,
    format="%(asctime)s %(levelname)s %(message)s",
)
log = logging.getLogger("butsystem")

_TERMUX_ERROR_LOCK = threading.RLock()
_TERMUX_ERROR_BUFFER = []
_TERMUX_ERROR_MONITOR_ACTIVE = False


class _TermuxErrorBufferHandler(logging.Handler):
    """Buffer startup errors and print future errors beneath the link block."""

    def __init__(self):
        super().__init__(level=logging.ERROR)
        self.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s: %(message)s"))

    def emit(self, record):
        try:
            rendered = self.format(record)
            if record.exc_info:
                rendered += "\n" + "".join(traceback.format_exception(*record.exc_info)).rstrip()
            with _TERMUX_ERROR_LOCK:
                if _TERMUX_ERROR_MONITOR_ACTIVE:
                    sys.stderr.write("\n[ButSystem ERROR] " + rendered + "\n")
                    sys.stderr.flush()
                else:
                    _TERMUX_ERROR_BUFFER.append(rendered)
                    del _TERMUX_ERROR_BUFFER[:-50]
        except Exception:
            pass


_TERMUX_ERROR_HANDLER = _TermuxErrorBufferHandler()
logging.getLogger().addHandler(_TERMUX_ERROR_HANDLER)


def _activate_termux_error_monitor():
    """Print buffered errors and stream new errors below the generated links."""
    global _TERMUX_ERROR_MONITOR_ACTIVE
    with _TERMUX_ERROR_LOCK:
        _TERMUX_ERROR_MONITOR_ACTIVE = True
        buffered = list(_TERMUX_ERROR_BUFFER)
        _TERMUX_ERROR_BUFFER.clear()
    print("ERROR MONITOR: New application errors will appear below this line.")
    if buffered:
        print(f"STARTUP ERRORS FOUND: {len(buffered)}")
        for item in buffered:
            print("\n[ButSystem ERROR] " + item)
    else:
        print("ERROR MONITOR: No errors detected during startup.")
    sys.stdout.flush()

# ---------------------------
# Crypto helpers (TEXT encryption only; binary files stored plaintext)
# ---------------------------

MAGIC = b"BUTSYS1"
NONCE_LEN = 12
TAG_LEN = 16
HDR_LEN = len(MAGIC) + NONCE_LEN + TAG_LEN
CHUNK = 4 * 1024 * 1024  # 4 MiB chunks for fast encrypted streaming (low RAM + good throughput)

def load_or_create_master_key() -> bytes:
    """load_or_create_master_key.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    if os.path.exists(MASTER_KEY_PATH):
        raw = open(MASTER_KEY_PATH, "rb").read().strip()
        key = base64.urlsafe_b64decode(raw)
        if len(key) != 32:
            raise RuntimeError("Invalid master key length.")
        return key
    key = os.urandom(32)
    with open(MASTER_KEY_PATH, "wb") as f:
        f.write(base64.urlsafe_b64encode(key))
    try:
        os.chmod(MASTER_KEY_PATH, 0o600)
    except Exception:
        pass
    return key

MASTER_KEY = load_or_create_master_key()

def aesgcm_encrypt_stream(src_fp, dst_path: str):
    """File format: MAGIC || NONCE || TAG || CIPHERTEXT"""
    nonce = os.urandom(NONCE_LEN)
    cipher = Cipher(algorithms.AES(MASTER_KEY), modes.GCM(nonce))
    encryptor = cipher.encryptor()

    os.makedirs(os.path.dirname(dst_path), exist_ok=True)
    with open(dst_path, "wb") as out:
        out.write(MAGIC)
        out.write(nonce)
        out.write(b"\x00" * TAG_LEN)  # tag placeholder

        while True:
            chunk = src_fp.read(CHUNK)
            if not chunk:
                break
            out.write(encryptor.update(chunk))
        encryptor.finalize()
        tag = encryptor.tag

        out.seek(len(MAGIC) + NONCE_LEN)
        out.write(tag)

def _filestorage_size(file_storage) -> Optional[int]:
    """Return the size (bytes) of an uploaded FileStorage if possible.

    We prefer stream seeking because Content-Length is not always available for
    multipart parts on all clients.
    """
    if file_storage is None:
        return None
    try:
        cl = getattr(file_storage, "content_length", None)
        if cl is not None:
            cl = int(cl)
            if cl >= 0:
                return cl
    except Exception:
        pass
    try:
        s = getattr(file_storage, "stream", None)
        if s is None:
            return None
        pos = None
        try:
            pos = s.tell()
        except Exception:
            pos = None
        try:
            s.seek(0, os.SEEK_END)
            size = int(s.tell())
        finally:
            try:
                if pos is None:
                    s.seek(0)
                else:
                    s.seek(pos)
            except Exception:
                pass
        return size
    except Exception:
        return None

def _save_plain_upload(file_storage, tmp_path: str) -> int:
    """Save uploaded file to disk quickly (plain) and return size.

    Speed notes:
      - Prefer Werkzeug's built-in `save()` which streams efficiently to disk.
      - Fallback to a large-buffer copy for environments where `save()` misbehaves.
    """
    os.makedirs(os.path.dirname(tmp_path), exist_ok=True)

    # Fast path: Werkzeug's streaming save (usually the quickest).
    try:
        file_storage.save(tmp_path)
        return int(os.path.getsize(tmp_path))
    except Exception:
        pass

    # Fallback: manual copy with a large buffer (minimize Python overhead).
    size = 0
    try:
        try:
            file_storage.stream.seek(0)
        except Exception:
            pass
        with open(tmp_path, "wb") as out:
            shutil.copyfileobj(file_storage.stream, out, length=8 * 1024 * 1024)  # 8 MiB buffer
        size = int(os.path.getsize(tmp_path))
    except Exception:
        # Last resort: try save again (some backends reset stream after failure)
        file_storage.save(tmp_path)
        size = int(os.path.getsize(tmp_path))
    return int(size)

def _bg_encrypt_file(tmp_plain: str, out_enc: str, finalize_fn):
    """Encrypt tmp_plain -> out_enc in a background thread, then call finalize_fn(success:bool, err:str|None)."""
    def worker():
        """worker.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
        err = None
        ok = False
        try:
            with open(tmp_plain, "rb") as fp:
                aesgcm_encrypt_stream(fp, out_enc)
            ok = True
        except Exception as e:
            err = str(e)
        finally:
            try:
                if os.path.exists(tmp_plain):
                    os.remove(tmp_plain)
            except Exception:
                pass
            try:
                finalize_fn(ok, err)
            except Exception:
                pass
    threading.Thread(target=worker, daemon=True).start()



def aesgcm_decrypt_generator(src_path: str):
    """aesgcm_decrypt_generator.

Cryptography helper for encrypting/decrypting application data.

This docstring was expanded to make future maintenance easier.

Args:
    src_path: Parameter.

Returns:
    Varies.
"""
    with open(src_path, "rb") as f:
        hdr = f.read(HDR_LEN)
        if len(hdr) != HDR_LEN or hdr[:len(MAGIC)] != MAGIC:
            raise ValueError("Not an encrypted ButSystem blob.")
        nonce = hdr[len(MAGIC):len(MAGIC)+NONCE_LEN]
        tag = hdr[len(MAGIC)+NONCE_LEN:HDR_LEN]

        cipher = Cipher(algorithms.AES(MASTER_KEY), modes.GCM(nonce, tag))
        decryptor = cipher.decryptor()

        while True:
            chunk = f.read(CHUNK)
            if not chunk:
                break
            out = decryptor.update(chunk)
            if out:
                yield out
        out = decryptor.finalize()
        if out:
            yield out

def aesgcm_encrypt_text(plaintext: str) -> str:
    """aesgcm_encrypt_text.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    plaintext: Parameter.

Returns:
    Varies.
"""
    nonce = os.urandom(NONCE_LEN)
    cipher = Cipher(algorithms.AES(MASTER_KEY), modes.GCM(nonce))
    enc = cipher.encryptor()
    ct = enc.update(plaintext.encode("utf-8")) + enc.finalize()
    blob = nonce + enc.tag + ct
    return base64.urlsafe_b64encode(blob).decode("ascii")

def aesgcm_decrypt_text(blob_b64: str) -> str:
    """aesgcm_decrypt_text.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    blob_b64: Parameter.

Returns:
    Varies.
"""
    blob = base64.urlsafe_b64decode(blob_b64.encode("ascii"))
    nonce = blob[:NONCE_LEN]
    tag = blob[NONCE_LEN:NONCE_LEN+TAG_LEN]
    ct = blob[NONCE_LEN+TAG_LEN:]
    cipher = Cipher(algorithms.AES(MASTER_KEY), modes.GCM(nonce, tag))
    dec = cipher.decryptor()
    pt = dec.update(ct) + dec.finalize()
    return pt.decode("utf-8", errors="replace")

# ---------------------------
# Database
# ---------------------------

def db_connect():
    """db_connect.

Database helper for connecting to or initializing the SQLite database.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")
    return conn

def now_z() -> str:
    """now_z.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    return datetime.utcnow().isoformat(timespec="seconds") + "Z"

def db_init():
    """db_init.

Database helper for connecting to or initializing the SQLite database.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    conn = db_connect()
    cur = conn.cursor()

    cur.execute("""
    CREATE TABLE IF NOT EXISTS users (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT UNIQUE NOT NULL,
        pw_hash TEXT NOT NULL,
        is_admin INTEGER NOT NULL DEFAULT 0,
        created_at TEXT NOT NULL
    )
    """)

    # lightweight schema migration
    cols = [r[1] for r in cur.execute("PRAGMA table_info(users)").fetchall()]
    if "logout_at" not in cols:
        try:
            cur.execute("ALTER TABLE users ADD COLUMN logout_at TEXT")
        except Exception:
            pass

    if "admin_device_id" not in cols:
        try:
            cur.execute("ALTER TABLE users ADD COLUMN admin_device_id TEXT")
        except Exception:
            pass

    # Bind any existing admin(s) to this device so admin cannot be reused across devices.
    try:
        cur.execute(
            "UPDATE users SET admin_device_id=? WHERE is_admin=1 AND (admin_device_id IS NULL OR admin_device_id='')",
            (DEVICE_ID,)
        )
    except Exception:
        pass

    
    # Security questions / 2FA (best-effort; answers are hashed)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS user_security (
        username TEXT PRIMARY KEY,
        q1 TEXT,
        q2 TEXT,
        q3 TEXT,
        a1_hash TEXT,
        a2_hash TEXT,
        a3_hash TEXT,
        enabled INTEGER NOT NULL DEFAULT 0,
        updated_at TEXT
    )
    """)
    def _ensure_col(table: str, col: str, ddl: str):
        """_ensure_col.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    table: Parameter.
    col: Parameter.
    ddl: Parameter.

Returns:
    Varies.
"""
        try:
            cols = [r[1] for r in cur.execute(f"PRAGMA table_info({table})").fetchall()]
            if col not in cols:
                cur.execute(ddl)
        except Exception:
            pass

    # dm_messages new columns (backward compatible)
    _ensure_col("dm_messages", "has_file", "ALTER TABLE dm_messages ADD COLUMN has_file INTEGER NOT NULL DEFAULT 0")
    _ensure_col("dm_messages", "delivered_at", "ALTER TABLE dm_messages ADD COLUMN delivered_at TEXT")
    _ensure_col("dm_messages", "edited_at", "ALTER TABLE dm_messages ADD COLUMN edited_at TEXT")
    _ensure_col("dm_messages", "deleted_at", "ALTER TABLE dm_messages ADD COLUMN deleted_at TEXT")

    cur.execute("""
    CREATE TABLE IF NOT EXISTS pending_users (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT UNIQUE NOT NULL,
        pw_hash TEXT NOT NULL,
        requested_ip TEXT,
        requested_at TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'pending'
    )
    """)


    # Trusted devices (auto-login) + device access approval workflow
    cur.execute("""
    CREATE TABLE IF NOT EXISTS trusted_devices (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT NOT NULL,
        device_fp TEXT NOT NULL,
        token_hash TEXT NOT NULL,
        created_at TEXT NOT NULL,
        last_used TEXT,
        approved_by TEXT,
        status TEXT NOT NULL DEFAULT 'approved',
        UNIQUE(username, device_fp)
    )
    """)

    cur.execute("""
    CREATE TABLE IF NOT EXISTS device_access_requests (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT NOT NULL,
        device_fp TEXT NOT NULL,
        requested_ip TEXT,
        user_agent TEXT,
        requested_at TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'pending',  -- pending | approved | denied
        approved_by TEXT,
        approved_at TEXT
    )
    """)

    # User visible profile (NOT the Profiler feature): 
    cur.execute("""
    CREATE TABLE IF NOT EXISTS profiles (
        username TEXT PRIMARY KEY,
        nickname_enc TEXT,
        bio_enc TEXT,
        links_enc TEXT,
        email_enc TEXT,
        phone_enc TEXT,
        id_number_enc TEXT,
        tax_number_enc TEXT,
        license_plate_enc TEXT,
        car_model_enc TEXT,
        job_enc TEXT,
        town_enc TEXT,
        address_enc TEXT,
        family_members_enc TEXT,
        close_friends_enc TEXT,
        height_enc TEXT,
        weight_enc TEXT,
        hair_color_enc TEXT,
        eye_color_enc TEXT,
        city_enc TEXT,
        country_enc TEXT,
        state_enc TEXT,
        pic_path TEXT,
        pic_mime TEXT,
        updated_at TEXT
    )
    """)
    # profiles new columns (backward compatible)
    _ensure_col("profiles", "email_enc", "ALTER TABLE profiles ADD COLUMN email_enc TEXT")
    _ensure_col("profiles", "phone_enc", "ALTER TABLE profiles ADD COLUMN phone_enc TEXT")
    _ensure_col("profiles", "id_number_enc", "ALTER TABLE profiles ADD COLUMN id_number_enc TEXT")
    _ensure_col("profiles", "tax_number_enc", "ALTER TABLE profiles ADD COLUMN tax_number_enc TEXT")
    _ensure_col("profiles", "license_plate_enc", "ALTER TABLE profiles ADD COLUMN license_plate_enc TEXT")
    _ensure_col("profiles", "car_model_enc", "ALTER TABLE profiles ADD COLUMN car_model_enc TEXT")
    _ensure_col("profiles", "job_enc", "ALTER TABLE profiles ADD COLUMN job_enc TEXT")
    _ensure_col("profiles", "town_enc", "ALTER TABLE profiles ADD COLUMN town_enc TEXT")
    _ensure_col("profiles", "address_enc", "ALTER TABLE profiles ADD COLUMN address_enc TEXT")
    _ensure_col("profiles", "family_members_enc", "ALTER TABLE profiles ADD COLUMN family_members_enc TEXT")
    _ensure_col("profiles", "close_friends_enc", "ALTER TABLE profiles ADD COLUMN close_friends_enc TEXT")
    _ensure_col("profiles", "height_enc", "ALTER TABLE profiles ADD COLUMN height_enc TEXT")
    _ensure_col("profiles", "weight_enc", "ALTER TABLE profiles ADD COLUMN weight_enc TEXT")
    _ensure_col("profiles", "hair_color_enc", "ALTER TABLE profiles ADD COLUMN hair_color_enc TEXT")
    _ensure_col("profiles", "eye_color_enc", "ALTER TABLE profiles ADD COLUMN eye_color_enc TEXT")
    _ensure_col("profiles", "city_enc", "ALTER TABLE profiles ADD COLUMN city_enc TEXT")
    _ensure_col("profiles", "country_enc", "ALTER TABLE profiles ADD COLUMN country_enc TEXT")
    _ensure_col("profiles", "state_enc", "ALTER TABLE profiles ADD COLUMN state_enc TEXT")

    # Per-user appearance preferences (accent + font)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS user_prefs (
        username TEXT PRIMARY KEY,
        accent_key TEXT,
        font_key TEXT,
        updated_at TEXT
    )
    """)
    _ensure_col("user_prefs", "accent_key", "ALTER TABLE user_prefs ADD COLUMN accent_key TEXT")
    _ensure_col("user_prefs", "font_key", "ALTER TABLE user_prefs ADD COLUMN font_key TEXT")
    _ensure_col("user_prefs", "ui_theme_key", "ALTER TABLE user_prefs ADD COLUMN ui_theme_key TEXT")
    _ensure_col("user_prefs", "updated_at", "ALTER TABLE user_prefs ADD COLUMN updated_at TEXT")

    cur.execute("""
    CREATE TABLE IF NOT EXISTS chat_pin_locks (
        owner TEXT NOT NULL,
        scope TEXT NOT NULL,      -- 'dm' | 'group'
        target TEXT NOT NULL,     -- username for dm, group id string for group
        pin_hash TEXT NOT NULL,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL,
        PRIMARY KEY(owner, scope, target)
    )
    """)

    # Direct chat messages (encrypted text)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS dm_messages (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        sender TEXT NOT NULL,
        recipient TEXT NOT NULL,
        body_enc TEXT NOT NULL,
        created_at TEXT NOT NULL,
        delivered_at TEXT,
        read_at TEXT,
        has_voice INTEGER NOT NULL DEFAULT 0,
        has_file INTEGER NOT NULL DEFAULT 0,
        edited_at TEXT,
        deleted_at TEXT
    )
    """)

    # Direct chat files (NOT encrypted)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS dm_files (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        dm_id INTEGER NOT NULL,
        filename TEXT,
        mime TEXT,
        stored_path TEXT,
        size INTEGER,
        created_at TEXT
    )
    """)

    # Direct chat voice attachments (encrypted)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS dm_voice (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        dm_id INTEGER NOT NULL,
        mime TEXT,
        stored_path TEXT NOT NULL,
        created_at TEXT NOT NULL,
        FOREIGN KEY(dm_id) REFERENCES dm_messages(id) ON DELETE CASCADE
    )
    """)

    # WebRTC call signaling (simple polling; requires HTTPS for camera/mic in browsers)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS dm_calls (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        a TEXT NOT NULL,
        b TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'active',
        created_at TEXT NOT NULL,
        ended_at TEXT
    )
    """)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS dm_call_signals (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        call_id INTEGER NOT NULL,
        sender TEXT NOT NULL,
        kind TEXT NOT NULL,   -- 'ring' | 'offer' | 'answer' | 'ice' | 'hangup'
        payload TEXT,         -- JSON string
        created_at TEXT NOT NULL
    )
    """)
    # Groups + memberships
    cur.execute("""
    CREATE TABLE IF NOT EXISTS groups (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        name TEXT NOT NULL,
        owner TEXT NOT NULL,
        created_at TEXT NOT NULL
    )
    """)
    # role: owner/admin/member
    cur.execute("""
    CREATE TABLE IF NOT EXISTS group_members (
        group_id INTEGER NOT NULL,
        username TEXT NOT NULL,
        role TEXT NOT NULL DEFAULT 'member',
        added_at TEXT NOT NULL,
        PRIMARY KEY(group_id, username),
        FOREIGN KEY(group_id) REFERENCES groups(id) ON DELETE CASCADE
    )
    """)

    # Group chat messages (encrypted text)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS group_messages (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        group_id INTEGER NOT NULL,
        sender TEXT NOT NULL,
        body_enc TEXT NOT NULL,
        created_at TEXT NOT NULL,
        FOREIGN KEY(group_id) REFERENCES groups(id) ON DELETE CASCADE
    )
    """)
    # Group voice attachments (encrypted)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS group_voice (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        gm_id INTEGER NOT NULL,
        mime TEXT,
        stored_path TEXT NOT NULL,
        created_at TEXT NOT NULL,
        FOREIGN KEY(gm_id) REFERENCES group_messages(id) ON DELETE CASCADE
    )
    """)

    
    # Live location sharing (opt-in)
    cur.execute("""
    CREATE TABLE IF NOT EXISTS user_locations (
        username TEXT PRIMARY KEY,
        lat REAL,
        lon REAL,
        accuracy REAL,
        sharing INTEGER NOT NULL DEFAULT 0,
        updated_at TEXT
    )
    """)


    # ---------------- Profiler feature (FULLY encrypted) ----------------
    cur.execute("""
    CREATE TABLE IF NOT EXISTS profiler_entries (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        owner TEXT NOT NULL,
        first_enc TEXT NOT NULL,
        last_enc TEXT NOT NULL,
        info_enc TEXT NOT NULL,
        optional_enc TEXT,
        created_at TEXT NOT NULL,
        updated_at TEXT NOT NULL
    )
    """)
    # profiler_entries schema migration (optional fields stored encrypted as JSON)
    pcols = [r[1] for r in cur.execute("PRAGMA table_info(profiler_entries)").fetchall()]
    if "optional_enc" not in pcols:
        try:
            cur.execute("ALTER TABLE profiler_entries ADD COLUMN optional_enc TEXT")
        except Exception:
            pass
    if "bounty_price" not in pcols:
        try:
            cur.execute("ALTER TABLE profiler_entries ADD COLUMN bounty_price REAL")
        except Exception:
            pass
    if "bounty_set_by" not in pcols:
        try:
            cur.execute("ALTER TABLE profiler_entries ADD COLUMN bounty_set_by TEXT")
        except Exception:
            pass
    if "bounty_updated_at" not in pcols:
        try:
            cur.execute("ALTER TABLE profiler_entries ADD COLUMN bounty_updated_at TEXT")
        except Exception:
            pass
    if "bounty_reason" not in pcols:
        try:
            cur.execute("ALTER TABLE profiler_entries ADD COLUMN bounty_reason TEXT")
        except Exception:
            pass
    cur.execute("""
    CREATE TABLE IF NOT EXISTS profiler_attachments (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        entry_id INTEGER NOT NULL,
        filename_enc TEXT NOT NULL,
        mime_enc TEXT NOT NULL,
        stored_path TEXT NOT NULL,
        created_at TEXT NOT NULL,
        FOREIGN KEY(entry_id) REFERENCES profiler_entries(id) ON DELETE CASCADE
    )
    """)

    # Advanced per-user file manager metadata.
    cur.execute("""
    CREATE TABLE IF NOT EXISTS file_comments (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        owner TEXT NOT NULL,
        relpath TEXT NOT NULL,
        author TEXT NOT NULL,
        body TEXT NOT NULL,
        created_at TEXT NOT NULL
    )
    """)
    cur.execute("CREATE INDEX IF NOT EXISTS idx_file_comments_owner_path ON file_comments(owner, relpath)")

    cur.execute("""
    CREATE TABLE IF NOT EXISTS file_shares (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        token TEXT UNIQUE NOT NULL,
        owner TEXT NOT NULL,
        relpath TEXT NOT NULL,
        pw_hash TEXT,
        expires_at TEXT,
        created_at TEXT NOT NULL,
        revoked INTEGER NOT NULL DEFAULT 0
    )
    """)
    cur.execute("CREATE INDEX IF NOT EXISTS idx_file_shares_owner_path ON file_shares(owner, relpath)")

    cur.execute("""
    CREATE TABLE IF NOT EXISTS file_activity (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        owner TEXT NOT NULL,
        actor TEXT NOT NULL,
        action TEXT NOT NULL,
        relpath TEXT NOT NULL,
        detail TEXT,
        created_at TEXT NOT NULL
    )
    """)
    cur.execute("CREATE INDEX IF NOT EXISTS idx_file_activity_owner_id ON file_activity(owner, id DESC)")
    conn.commit()
    conn.close()

db_init()


# ---------------------------
# Appearance preference helpers
# ---------------------------

def get_user_prefs(username: Optional[str]) -> Dict[str, str]:
    """Return saved UI preferences for a user (accent + font).

    Falls back to DEFAULT_PREFS if nothing is saved yet.
    """
    prefs = dict(DEFAULT_PREFS)
    if not username:
        return prefs
    try:
        conn = db_connect()
        row = conn.execute(
            "SELECT accent_key, font_key, ui_theme_key FROM user_prefs WHERE username=?",
            (username,),
        ).fetchone()
        conn.close()
        if row:
            ak = (row["accent_key"] or "").strip()
            fk = (row["font_key"] or "").strip()
            tk = (row["ui_theme_key"] or "").strip() if "ui_theme_key" in row.keys() else ""
            if ak in ACCENT_PRESETS:
                prefs["accent_key"] = ak
            if fk in FONT_PRESETS:
                prefs["font_key"] = fk
            if tk in UI_THEME_PRESETS:
                prefs["ui_theme_key"] = tk
    except Exception:
        pass
    return prefs


def set_user_prefs(username: str, accent_key: str, font_key: str, ui_theme_key: Optional[str]=None) -> None:
    """Persist UI preferences for a user."""
    if not username:
        return
    ak = accent_key if accent_key in ACCENT_PRESETS else DEFAULT_PREFS["accent_key"]
    fk = font_key if font_key in FONT_PRESETS else DEFAULT_PREFS["font_key"]
    tk = ui_theme_key if ui_theme_key in UI_THEME_PRESETS else DEFAULT_PREFS["ui_theme_key"]
    try:
        conn = db_connect()
        conn.execute(
            "INSERT OR REPLACE INTO user_prefs(username, accent_key, font_key, ui_theme_key, updated_at) VALUES (?,?,?,?,?)",
            (username, ak, fk, tk, now_z()),
        )
        conn.commit()
        conn.close()
    except Exception:
        pass


def prefs_css(prefs: Dict[str, str]) -> str:
    """Build a small CSS override block for the active user's preferences."""
    ak = (prefs or {}).get("accent_key") or DEFAULT_PREFS["accent_key"]
    fk = (prefs or {}).get("font_key") or DEFAULT_PREFS["font_key"]
    a = ACCENT_PRESETS.get(ak, ACCENT_PRESETS[DEFAULT_PREFS["accent_key"]])
    f = FONT_PRESETS.get(fk, FONT_PRESETS[DEFAULT_PREFS["font_key"]])
    # Later :root overrides earlier ones in BUT_CSS
    return f"\n:root{{--accent:{a['accent']};--accent-hover:{a['hover']};--app-font:{f['stack']};}}\n"


# ---------------------------
# Notifications helpers
# ---------------------------

def dm_unread_counts(me: str) -> Tuple[int, Dict[str, int]]:
    """Return (total_unread, {sender: count})."""
    if not me:
        return 0, {}
    conn = db_connect()
    rows = conn.execute("""
        SELECT sender, COUNT(*) AS c
        FROM dm_messages
        WHERE recipient=? AND read_at IS NULL AND (deleted_at IS NULL OR deleted_at='')
        GROUP BY sender
    """, (me,)).fetchall()
    conn.close()
    by = {r["sender"]: int(r["c"]) for r in rows} if rows else {}
    return sum(by.values()), by

# ---------------------------
# Session key
# ---------------------------

def load_or_create_session_key() -> str:
    """load_or_create_session_key.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    if os.path.exists(SESSION_KEY_PATH):
        raw = open(SESSION_KEY_PATH, "rb").read().strip().decode("utf-8", errors="ignore")
        return raw or base64.urlsafe_b64encode(os.urandom(32)).decode()
    key = base64.urlsafe_b64encode(os.urandom(32)).decode()
    with open(SESSION_KEY_PATH, "wb") as f:
        f.write(key.encode("utf-8"))
    try:
        os.chmod(SESSION_KEY_PATH, 0o600)
    except Exception:
        pass
    return key

# ---------------------------
# Presence (online/offline) — heartbeat
# ---------------------------

PRESENCE = {}  # scope -> {username: last_seen_ts}
PRESENCE_LOCK = threading.Lock()
ONLINE_WINDOW = 45  # seconds

def current_scope() -> str:
    """Return a presence scope based on the host used to reach the app.

    This keeps 'online' accurate per generated link (local vs cloudflared vs tor),
    so users are only shown online if they're actually active on the same link.
    """
    try:
        h = request.headers.get("X-Forwarded-Host") or request.host or "unknown"
    except Exception:
        h = "unknown"
    return (h or "unknown").lower()

def mark_online(username: str, scope: str):
    """mark_online.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    username: Parameter.
    scope: Parameter.

Returns:
    Varies.
"""
    now = time.time()
    with PRESENCE_LOCK:
        bucket = PRESENCE.setdefault(scope, {})
        bucket[username] = now

def is_online(username: str, scope: str) -> bool:
    """is_online.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    username: Parameter.
    scope: Parameter.

Returns:
    Varies.
"""
    now = time.time()
    with PRESENCE_LOCK:
        bucket = PRESENCE.get(scope, {})
        t = bucket.get(username)
    return bool(t and (now - t) <= ONLINE_WINDOW)


def online_usernames(scope: str) -> set:
    """Return a set of usernames considered online in the given scope."""
    now = time.time()
    out = set()
    with PRESENCE_LOCK:
        bucket = dict(PRESENCE.get(scope, {}))
    for u, t in bucket.items():
        try:
            if t and (now - float(t)) <= ONLINE_WINDOW:
                out.add(u)
        except Exception:
            continue
    return out

def scope_capacity_ok(username: str, is_admin_flag: bool, scope: str) -> bool:
    """Enforce a maximum of 20 users per scope (plus 1 admin = 21)."""
    if not scope:
        return True
    online = online_usernames(scope)
    # Refreshing the page / re-login shouldn't count as taking an extra slot.
    if username in online:
        return True
    limit = 21 if is_admin_flag else 20
    return len(online) < limit

def user_cards(scope: str, exclude: Optional[str]=None) -> Tuple[List[Dict[str, object]], int, int]:
    """Return users with profile info, sorted online-first, plus counts."""
    conn = db_connect()
    rows = conn.execute(
        """SELECT u.username, p.nickname_enc, p.pic_path, p.pic_mime
             FROM users u
             LEFT JOIN profiles p ON p.username=u.username
             ORDER BY u.username COLLATE NOCASE ASC"""
    ).fetchall()
    conn.close()

    cards: List[Dict[str, object]] = []
    for r in rows:
        u = r["username"]
        if exclude and u == exclude:
            continue
        nick = u
        try:
            if r["nickname_enc"]:
                nick = aesgcm_decrypt_text(r["nickname_enc"]) or u
        except Exception:
            nick = u
        pic_path = r["pic_path"]
        has_pic = bool(pic_path and os.path.exists(pic_path))
        on = is_online(u, scope)
        cards.append({"username": u, "nickname": nick, "has_pic": has_pic, "online": on})

    # Sort: online first, then nickname/username
    cards.sort(key=lambda c: (0 if c["online"] else 1, str(c["nickname"]).lower(), c["username"].lower()))

    online_count = sum(1 for c in cards if c["online"])
    offline_count = len(cards) - online_count
    return cards, online_count, offline_count

def online_sorted_users(exclude: Optional[str]=None, scope: Optional[str]=None) -> List[Tuple[str, bool]]:
    """online_sorted_users.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    exclude: Parameter.
    scope: Parameter.

Returns:
    Varies.
"""
    sc = scope or "unknown"
    cards, _, _ = user_cards(sc, exclude=exclude)
    return [(c["username"], bool(c["online"])) for c in cards]

# ---------------------------
# App / helpers
# ---------------------------

app = Flask(__name__)


@app.errorhandler(Exception)
def _handle_unexpected_web_error(error):
    """Log full web exceptions to the file and the Termux error monitor."""
    if isinstance(error, HTTPException):
        return error
    try:
        request_id = getattr(g, "request_id", "-")
        method = getattr(request, "method", "?")
        path = getattr(request, "path", "?")
        log.error(
            "Unhandled web exception request_id=%s method=%s path=%s error=%s",
            request_id, method, path, error,
            exc_info=(type(error), error, error.__traceback__),
        )
    except Exception:
        traceback.print_exc()
    return Response(
        "Internal Server Error\n\nThe complete error was printed in Termux below the generated links and saved to the ButSystem log.",
        status=500,
        mimetype="text/plain",
    )
# Respect X-Forwarded-* headers when running behind Cloudflared / reverse proxies.
# This helps correct URL generation (scheme/host) and client IP for security logs.
# Only trust X-Forwarded-* when the direct peer is loopback (cloudflared/tor connect locally).
class _LoopbackProxyFix:
    def __init__(self, wsgi_app):
        self.app = wsgi_app
        self._pf = ProxyFix(wsgi_app, x_for=1, x_proto=1, x_host=1)

    def __call__(self, environ, start_response):
        ra = (environ.get("REMOTE_ADDR") or "").strip()
        if ra in ("127.0.0.1", "::1"):
            return self._pf(environ, start_response)
        # Strip forwarded headers to prevent spoofing when accessed directly on LAN.
        for k in ("HTTP_X_FORWARDED_FOR", "HTTP_X_FORWARDED_PROTO", "HTTP_X_FORWARDED_HOST", "HTTP_X_FORWARDED_PORT"):
            environ.pop(k, None)
        return self.app(environ, start_response)

app.wsgi_app = _LoopbackProxyFix(app.wsgi_app)
app.secret_key = load_or_create_session_key()
app.config.update(
    SESSION_COOKIE_HTTPONLY=True,
    SESSION_COOKIE_SAMESITE="Lax",
    SESSION_REFRESH_EACH_REQUEST=False,
    PERMANENT_SESSION_LIFETIME=timedelta(hours=12),
    # Global hard cap (needed for Flask/Werkzeug to accept large multipart bodies).
    # We enforce tighter per-feature limits below.
    MAX_CONTENT_LENGTH=(333 * 1024 * 1024) + (8 * 1024 * 1024),  # Per-request cap; 10GB vault files use 16MB chunks.
)

# ---------------------------
# Upload size limits (requested)
# ---------------------------
# Chat attachments (DM + Groups): 33MB max per attached file/voice.
CHAT_MAX_BYTES = 33 * 1024 * 1024

# Calls (audio/video) are disabled (Discuss is text/voice/file only)
ENABLE_CALLS = True
# Profile pictures: keep small to reduce risk/CPU (10MB).
PFP_MAX_BYTES = 10 * 1024 * 1024
# Vault Files uploads: 10GB max (applies to both classic and chunked uploads).
FILES_MAX_BYTES = 10 * 1024 * 1024 * 1024

# ---------------------------
# Security helpers (CSRF + per-request nonce + security headers)
# ---------------------------
# Dependency-free CSRF protection:
#   - A random token stored in the signed session cookie
#   - Automatically injected into POST forms (client-side)
#   - Automatically attached to same-origin POST/PUT/PATCH/DELETE fetch() calls
#
# This keeps the app Termux-friendly (no extra dependencies) while stopping
# cross-site form posts and most CSRF attacks.

# ---------------------------
# Trusted device auto-login (cookie-based)
# ---------------------------

DEVICE_FP_COOKIE = "bs_device_fp"
DEVICE_TOKEN_COOKIE = "bs_device_token"

def _sha256_hex(s: str) -> str:
    try:
        import hashlib
        return hashlib.sha256(s.encode("utf-8")).hexdigest()
    except Exception:
        return ""

def _ensure_device_fp_cookie(resp=None) -> Optional[str]:
    """Ensure a stable per-device fingerprint id (random) stored in a cookie.
    This is *not* hardware fingerprinting; it's a per-browser random id.
    """
    fp = (request.cookies.get(DEVICE_FP_COOKIE) or "").strip()
    if not fp or len(fp) < 16:
        fp = secrets.token_urlsafe(24)
        if resp is not None:
            # 180 days
            resp.set_cookie(DEVICE_FP_COOKIE, fp, max_age=180*24*3600, httponly=True, samesite="Lax", secure=request.is_secure)
    return fp

def _set_device_token_cookie(resp, token: str):
    # 180 days
    resp.set_cookie(DEVICE_TOKEN_COOKIE, token, max_age=180*24*3600, httponly=True, samesite="Lax", secure=request.is_secure)

def _clear_device_token_cookie(resp):
    resp.delete_cookie(DEVICE_TOKEN_COOKIE)
    # Do not delete fp cookie so device approval flow can work.

def _trusted_device_lookup(fp: str, token: str) -> Optional[str]:
    """Return username if token matches a trusted device and is approved."""
    if not fp or not token:
        return None
    th = _sha256_hex(token)
    if not th:
        return None
    conn = db_connect()
    row = conn.execute(
        "SELECT username FROM trusted_devices WHERE device_fp=? AND token_hash=? AND status='approved' LIMIT 1",
        (fp, th)
    ).fetchone()
    conn.close()
    return (row["username"] if row else None)

def _trusted_device_touch(username: str, fp: str):
    try:
        conn = db_connect()
        conn.execute("UPDATE trusted_devices SET last_used=? WHERE username=? AND device_fp=?", (now_z(), username, fp))
        conn.commit()
        conn.close()
    except Exception:
        pass

def _issue_trusted_device(username: str, fp: str, approved_by: Optional[str]=None) -> str:
    """Create or rotate a trusted-device token for (username, fp). Returns raw token."""
    token = secrets.token_urlsafe(32)
    th = _sha256_hex(token)
    conn = db_connect()
    # Upsert (best-effort)
    row = conn.execute("SELECT id FROM trusted_devices WHERE username=? AND device_fp=?", (username, fp)).fetchone()
    if row:
        conn.execute(
            "UPDATE trusted_devices SET token_hash=?, status='approved', approved_by=COALESCE(?, approved_by), created_at=COALESCE(created_at, ?) WHERE id=?",
            (th, approved_by, now_z(), row["id"])
        )
    else:
        conn.execute(
            "INSERT INTO trusted_devices(username, device_fp, token_hash, created_at, last_used, approved_by, status) VALUES(?,?,?,?,?,?, 'approved')",
            (username, fp, th, now_z(), now_z(), approved_by)
        )
    conn.commit()
    conn.close()
    return token

def _admins_list() -> List[str]:
    try:
        conn = db_connect()
        rows = conn.execute("SELECT username FROM users WHERE is_admin=1 ORDER BY username ASC").fetchall()
        conn.close()
        return [r["username"] for r in rows]
    except Exception:
        return []

def csrf_token() -> str:
    """csrf_token.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    tok = session.get("_csrf")
    if not tok:
        tok = secrets.token_urlsafe(32)
        session["_csrf"] = tok
    return tok

def _same_origin_ok() -> bool:
    """Best-effort same-origin check using Origin / Referer headers.

    Notes:
    - We compare only the host:port (netloc) to avoid false failures behind TLS
      terminators (e.g., Cloudflared) where the app server may see HTTP.
    - If headers are missing, we allow the request.
    - If headers are present but malformed/unparseable, we fail closed.
    """
    from urllib.parse import urlparse

    expected = (request.host or "").lower().strip()
    if not expected:
        return False

    origin = (request.headers.get("Origin") or "").strip()
    ref = (request.headers.get("Referer") or "").strip()

    # If neither header is present, don't block legitimate requests.
    if not origin and not ref:
        return True

    def _netloc(h: str) -> Optional[str]:
        try:
            p = urlparse(h)
            return (p.netloc or "").lower()
        except Exception:
            return None

    if origin:
        n = _netloc(origin)
        if not n:
            return False
        if n != expected:
            return False

    if ref:
        n = _netloc(ref)
        if not n:
            return False
        if n != expected:
            return False

    return True
    return True

@app.before_request
def _set_security_context():
    # Nonce is useful if you later decide to tighten CSP (remove unsafe-inline).
    """_set_security_context.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    # Nonce is useful if you later decide to tighten CSP (remove unsafe-inline).
    g.csp_nonce = secrets.token_urlsafe(16)
    # Ensure token exists early so templates can reference it.
    g.csrf_token = csrf_token()

@app.before_request
def _validate_host_header():
    try:
        host = (request.host or "").split(":", 1)[0].strip().strip("[]")
    except Exception:
        host = ""
    if not _host_is_allowed(host):
        log_security_event("blocked_host_header", detail=f"host={host or '?'}", level="warning")
        abort(400)
    return None

@app.before_request
def _csrf_protect():
    """_csrf_protect.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    if request.method in ("GET", "HEAD", "OPTIONS"):
        return None
    sent = (
        request.headers.get("X-CSRF-Token")
        or request.headers.get("X-CSRFToken")
        or request.form.get("csrf_token")
    )
    tok = csrf_token()
    if (not sent) or (not secrets.compare_digest(str(sent), str(tok))) or (not _same_origin_ok()):
        wants_json = bool(
            request.path.startswith("/api/")
            or request.is_json
            or ("application/json" in (request.headers.get("Accept", "")))
        )
        if wants_json:
            return jsonify({"ok": False, "error": "csrf"}), 400
        flash("Security check failed (CSRF). Please refresh and try again.")
        return redirect(request.referrer or (url_for("profiler") if is_logged_in() else url_for("index")))
    return None



@app.before_request
def _auto_login_from_trusted_device():
    """If the user is not logged in, attempt auto-login using a trusted-device token cookie.
    Skips auto-login when 2FA is enabled for that account.
    """
    try:
        # Always ensure we have a stable device fp cookie on GET pages.
        if request.method in ("GET", "HEAD"):
            # cookie is set in after_request if needed
            pass
        if is_logged_in():
            return None
        fp = (request.cookies.get(DEVICE_FP_COOKIE) or "").strip()
        tok = (request.cookies.get(DEVICE_TOKEN_COOKIE) or "").strip()
        if not fp or not tok:
            return None
        u = _trusted_device_lookup(fp, tok)
        if not u:
            return None
        # Do not auto-login when 2FA is enabled.
        if user_2fa_enabled(u):
            return None
        # Scope capacity check (match normal login)
        try:
            is_admin_u = bool(is_admin(u))
            sc = current_scope()
            if not scope_capacity_ok(u, is_admin_u, sc):
                return None
        except Exception:
            pass

        session["u"] = u
        session.permanent = True
        session["login_at"] = now_z()
        ensure_profile_row(u)
        _trusted_device_touch(u, fp)
        return None
    except Exception:
        return None

@app.after_request
def _security_headers(resp):
    # Keep headers compatible with Termux-local HTTP, while improving safety on HTTPS.
    """_security_headers.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    resp: Parameter.

Returns:
    Varies.
"""
    # Keep headers compatible with Termux-local HTTP, while improving safety on HTTPS.
    try:
        _ensure_device_fp_cookie(resp)
    except Exception:
        pass
    resp.headers.setdefault("X-Frame-Options", "DENY")
    resp.headers.setdefault("X-Content-Type-Options", "nosniff")
    resp.headers.setdefault("Referrer-Policy", "same-origin")
    resp.headers.setdefault("Cross-Origin-Opener-Policy", "same-origin")
    resp.headers.setdefault("Cross-Origin-Resource-Policy", "same-origin")
    resp.headers.setdefault("X-Permitted-Cross-Domain-Policies", "none")
    resp.headers.setdefault("Origin-Agent-Cluster", "?1")

    # Permissions-Policy helps reduce unexpected browser permission prompts/leaks.
    resp.headers.setdefault(
        "Permissions-Policy",
        "geolocation=(self), microphone=(self), camera=(self), fullscreen=(self), payment=(), display-capture=()"
    )

    # CSP: tuned to keep everything working across iOS/Android/Desktop.
    # (We allow inline scripts for now because templates include a few inline handlers.)
    # If you later remove inline handlers, you can tighten script-src by removing 'unsafe-inline'.
    csp_value = (
        "default-src 'self'; "
        "base-uri 'self'; "
        "form-action 'self'; "
        "frame-ancestors 'none'; "
        "object-src 'none'; "
        "img-src 'self' data: blob: https:; "
        "media-src 'self' blob: data:; "
        "font-src 'self' data: https:; "
        "style-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net; "
        "script-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net; "
        "connect-src 'self' https: wss:; "
    )
    try:
        if request.endpoint == 'face_detector_page':
            csp_value = (
                "default-src 'self'; "
                "base-uri 'self'; "
                "form-action 'self'; "
                "frame-ancestors 'none'; "
                "object-src 'none'; "
                "img-src 'self' data: blob: https:; "
                "media-src 'self' blob: data: https:; "
                "font-src 'self' data: https:; "
                "style-src 'self' 'unsafe-inline' https://cdn.jsdelivr.net; "
                "script-src 'self' 'unsafe-inline' 'unsafe-eval' blob: https://cdn.jsdelivr.net; "
                "worker-src 'self' blob: https://cdn.jsdelivr.net; "
                "child-src 'self' blob: https://cdn.jsdelivr.net; "
                "connect-src 'self' https: blob: data: wss:; "
            )
    except Exception:
        pass
    resp.headers.setdefault("Content-Security-Policy", csp_value)

    # Only set HSTS when actually served over HTTPS (safe for Cloudflared/Tor HTTPS frontends).
    try:
        if request.is_secure:
            resp.headers.setdefault("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
    except Exception:
        pass

    # Avoid caching authenticated or sensitive pages in browsers / shared devices.
    try:
        sensitive_endpoints = {
            "chat_with", "group_chat", "discussion", "profile", "settings_security",
            "settings_appearance_page", "admin_panel", "admin_logs", "profiler", "news",
            "face_detector", "reports", "files", "locations_page"
        }
        if is_logged_in() or (request.endpoint in sensitive_endpoints):
            resp.headers["Cache-Control"] = "no-store, no-cache, must-revalidate, private, max-age=0"
            resp.headers["Pragma"] = "no-cache"
            resp.headers["Expires"] = "0"
    except Exception:
        pass

    # Mark cookies Secure when served over HTTPS (keeps local HTTP working).
    try:
        if request.is_secure:
            cookies = resp.headers.getlist("Set-Cookie")
            if cookies:
                resp.headers.pop("Set-Cookie", None)
                for c in cookies:
                    if "; Secure" not in c and "; secure" not in c:
                        c = c + "; Secure"
                    resp.headers.add("Set-Cookie", c)
    except Exception:
        pass

    return resp

def current_user() -> Optional[str]:
    """current_user.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    return session.get("u")

def is_logged_in() -> bool:
    """is_logged_in.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    return bool(current_user())


def _normalize_chat_pin(pin: str) -> str:
    pin = re.sub(r"\s+", "", str(pin or ""))
    if not re.fullmatch(r"\d{4,12}", pin):
        raise ValueError("invalid_pin")
    return pin


def _lock_target(scope: str, target) -> str:
    if scope == "dm":
        return str(target or "").strip()
    if scope == "group":
        return str(int(target))
    raise ValueError("invalid_scope")


def _lock_session_key(owner: str, scope: str, target) -> str:
    return f"{owner}|{scope}|{_lock_target(scope, target)}"


def _session_unlocks() -> set:
    raw = session.get("chat_pin_unlocks") or []
    if isinstance(raw, list):
        return set(str(x) for x in raw if x)
    return set()


def _save_session_unlocks(items: set):
    session["chat_pin_unlocks"] = sorted(set(str(x) for x in items if x))
    session.modified = True


def _chat_lock_exists(owner: str, scope: str, target) -> bool:
    if not owner:
        return False
    conn = db_connect()
    try:
        row = conn.execute(
            "SELECT 1 FROM chat_pin_locks WHERE owner=? AND scope=? AND target=? LIMIT 1",
            (owner, scope, _lock_target(scope, target)),
        ).fetchone()
        return bool(row)
    finally:
        conn.close()


def _chat_lock_is_unlocked(owner: str, scope: str, target) -> bool:
    if not _chat_lock_exists(owner, scope, target):
        return True
    return _lock_session_key(owner, scope, target) in _session_unlocks()


def _chat_lock_set(owner: str, scope: str, target, pin: str):
    pin = _normalize_chat_pin(pin)
    t = _lock_target(scope, target)
    conn = db_connect()
    try:
        conn.execute(
            """
            INSERT INTO chat_pin_locks(owner, scope, target, pin_hash, created_at, updated_at)
            VALUES(?,?,?,?,?,?)
            ON CONFLICT(owner, scope, target)
            DO UPDATE SET pin_hash=excluded.pin_hash, updated_at=excluded.updated_at
            """,
            (owner, scope, t, generate_password_hash(pin), now_z(), now_z()),
        )
        conn.commit()
    finally:
        conn.close()
    items = _session_unlocks()
    items.add(_lock_session_key(owner, scope, t))
    _save_session_unlocks(items)


def _chat_lock_verify_and_unlock(owner: str, scope: str, target, pin: str) -> bool:
    try:
        pin = _normalize_chat_pin(pin)
    except Exception:
        return False
    conn = db_connect()
    try:
        row = conn.execute(
            "SELECT pin_hash FROM chat_pin_locks WHERE owner=? AND scope=? AND target=?",
            (owner, scope, _lock_target(scope, target)),
        ).fetchone()
    finally:
        conn.close()
    if not row:
        return True
    try:
        ok = check_password_hash(row["pin_hash"], pin)
    except Exception:
        ok = False
    if ok:
        items = _session_unlocks()
        items.add(_lock_session_key(owner, scope, target))
        _save_session_unlocks(items)
    return ok


def _chat_lock_remove(owner: str, scope: str, target):
    conn = db_connect()
    try:
        conn.execute(
            "DELETE FROM chat_pin_locks WHERE owner=? AND scope=? AND target=?",
            (owner, scope, _lock_target(scope, target)),
        )
        conn.commit()
    finally:
        conn.close()
    _chat_lock_clear_session(owner, scope, target)


def _chat_lock_clear_session(owner: str, scope: str, target):
    items = _session_unlocks()
    items.discard(_lock_session_key(owner, scope, target))
    _save_session_unlocks(items)


def _locked_json_or_redirect(scope: str, target):
    wants_json = (
        request.path.startswith("/api/")
        or request.headers.get("X-Requested-With") == "XMLHttpRequest"
        or "application/json" in (request.headers.get("Accept", ""))
    )
    if wants_json:
        return jsonify(ok=False, locked=True, error="PIN required"), 423
    if scope == "dm":
        return redirect(url_for("chat_with", username=_lock_target(scope, target)))
    return redirect(url_for("group_chat", gid=int(_lock_target(scope, target))))


# -----------------------------
# Language toggle (EN / EL)
# -----------------------------
# Default language: English ("en"). Toggle route switches between English and Greek ("el").
from flask import g

TRANSLATIONS_EL = {
    # Loading / welcome
    "Welcome": "Καλώς ήρθες",
    "Loading": "Φόρτωση",

    # Navigation / common
    "Files": "Αρχεία",
    "Chats": "Συνομιλίες",
    "Groups": "Ομάδες",
    "News": "Νέα",
    "Weather": "Καιρός",

    "Live Locations": "Ζωντανές τοποθεσίες",
    "Live location": "Ζωντανή τοποθεσία",
    "Share live location": "Κοινή χρήση ζωντανής τοποθεσίας",
    "Stop sharing": "Διακοπή κοινής χρήσης",
    "Start sharing": "Έναρξη κοινής χρήσης",
    "Refreshing…": "Ανανέωση…",
    "Open in Google Maps": "Άνοιγμα στο Google Maps",
    "Updated": "Ενημερώθηκε",
    "No one is sharing location right now.": "Κανείς δεν μοιράζεται τοποθεσία αυτή τη στιγμή.",
    "Tip: Keep this page open while sharing. Your position updates automatically.": "Συμβουλή: Κράτα αυτή τη σελίδα ανοιχτή όσο μοιράζεσαι. Η θέση σου ενημερώνεται αυτόματα.",
    "Sharing": "Κοινή χρήση",
    "Not sharing": "Χωρίς κοινή χρήση",
    "Requesting permission…": "Ζητείται άδεια…",
    "Geolocation not supported.": "Η γεωτοποθέτηση δεν υποστηρίζεται.",
    "Location unavailable.": "Η τοποθεσία δεν είναι διαθέσιμη.",
    "Geolocation requires HTTPS to request permission.": "Η γεωτοποθέτηση απαιτεί HTTPS για να ζητηθεί άδεια.",
    "Geolocation not supported.": "Η γεωτοποθέτηση δεν υποστηρίζεται.",
    "GIF": "GIF",

    "Admin": "Διαχείριση",
    "? Help": "Βοήθεια",
    "My Profile": "Το προφίλ μου",
    "Logout": "Αποσύνδεση",
    "Login": "Σύνδεση",
    "Request Access": "Αίτηση πρόσβασης",
    "Toggle theme": "Εναλλαγή θέματος",
    "Search": "Αναζήτηση",
    "Save": "Αποθήκευση",
    "Cancel": "Ακύρωση",
    "Delete": "Διαγραφή",
    "Edit": "Επεξεργασία",
    "Upload": "Μεταφόρτωση",
    "Download": "Λήψη",
    "Send": "Αποστολή",
    "Back": "Πίσω",
    "Home": "Αρχική",
    "Settings": "Ρυθμίσεις",
    "Username": "Όνομα χρήστη",
    "Password": "Κωδικός",
    "Confirm password": "Επιβεβαίωση κωδικού",
    "Email": "Ηλ. ταχυδρομείο",
    "Submit": "Υποβολή",
    "Create": "Δημιουργία",
    "Update": "Ενημέρωση",
    "New": "Νέο",
    "Yes": "Ναι",
    "No": "Όχι",

    # Pages / headings (best-effort)
    "ButSystem Helper": "Βοηθός ButSystem",
    "Dashboard": "Πίνακας",
    "Profile": "Προφίλ",
    "Messages": "Μηνύματα",
    "Members": "Μέλη",
    "Online": "Σε σύνδεση",
    "Offline": "Εκτός σύνδεσης",
    "File Vault": "Θησαυροφυλάκιο αρχείων",
    "Title": "Τίτλος",
    "Message": "Μήνυμα",
    "Description": "Περιγραφή",
    "Status": "Κατάσταση",
    "Open": "Ανοιχτό",
    "Closed": "Κλειστό",
    "Resolved": "Επιλύθηκε",

    # Auth
    "Sign up": "Εγγραφή",
    "Create account": "Δημιουργία λογαριασμού",
    "Remember me": "Να με θυμάσαι",
    "Forgot password?": "Ξέχασες τον κωδικό;",
    "Open chat": "Άνοιγμα συνομιλίας",
    "Type a message": "Γράψε μήνυμα",
    "Record": "Εγγραφή",
    "Stop": "Σταμάτημα",
    "Play": "Αναπαραγωγή",
    "Pause": "Παύση",
    "Copy": "Αντιγραφή",
    "Copied": "Αντιγράφηκε",
    "View": "Προβολή",
    "Reply": "Απάντηση",
    "Close": "Κλείσιμο",
    "Friends": "Φίλοι",
    "Pending": "Σε αναμονή",
    "Approved": "Εγκρίθηκε",
    "Denied": "Απορρίφθηκε",
    "Priority": "Προτεραιότητα",
    "Low": "Χαμηλή",
    "Medium": "Μεσαία",
    "High": "Υψηλή",
    "All fields required.": "Απαιτούνται όλα τα πεδία.",
    "Invalid credentials.": "Λάθος στοιχεία σύνδεσης.",
    "Passwords do not match.": "Οι κωδικοί δεν ταιριάζουν.",
    "Logged out.": "Έγινε αποσύνδεση.",
    "Profile updated.": "Το προφίλ ενημερώθηκε.",
    "Password changed.": "Ο κωδικός άλλαξε.",
    "Wrong current password.": "Λάθος τρέχων κωδικός.",
    "No file selected.": "Δεν επιλέχθηκε αρχείο.",
    "Upload failed.": "Η μεταφόρτωση απέτυχε.",
    "Uploaded.": "Μεταφορτώθηκε.",
    "Folder created.": "Ο φάκελος δημιουργήθηκε.",
    "Folder deleted.": "Ο φάκελος διαγράφηκε.",
    "Folder already exists.": "Ο φάκελος υπάρχει ήδη.",
    "Could not create folder.": "Δεν ήταν δυνατή η δημιουργία φακέλου.",
    "File deleted.": "Το αρχείο διαγράφηκε.",
    "Download failed.": "Η λήψη απέτυχε.",
    "Delete failed.": "Η διαγραφή απέτυχε.",
    "Saved.": "Αποθηκεύτηκε.",
    "Updated.": "Ενημερώθηκε.",
    "Created.": "Δημιουργήθηκε.",
    "Ticket created.": "Το αίτημα δημιουργήθηκε.",
    "Ticket closed.": "Το αίτημα έκλεισε.",
    "Reply sent.": "Η απάντηση στάλθηκε.",
    "Member added.": "Το μέλος προστέθηκε.",
    "Member removed.": "Το μέλος αφαιρέθηκε.",
    "Group created.": "Η ομάδα δημιουργήθηκε.",
    "Group deleted.": "Η ομάδα διαγράφηκε.",
    "Group name required.": "Απαιτείται όνομα ομάδας.",
    "Left group.": "Αποχώρησες από την ομάδα.",
    "You were signed out by admin.": "Έγινες αποσυνδεδεμένος/η από τον διαχειριστή.",
    "Not found.": "Δεν βρέθηκε.",
    "Invalid path.": "Μη έγκυρη διαδρομή.",
    "Invalid action.": "Μη έγκυρη ενέργεια.",
    "Cannot delete the last admin.": "Δεν μπορείς να διαγράψεις τον τελευταίο διαχειριστή.",
    "Cannot remove owner.": "Δεν μπορείς να αφαιρέσεις τον ιδιοκτήτη.",
    "Admin removed.": "Ο διαχειριστής αφαιρέθηκε.",
    "User already exists.": "Το όνομα χρήστη υπάρχει ήδη.",
    "Request submitted. Waiting for admin approval.": "Η αίτηση υποβλήθηκε. Αναμονή για έγκριση διαχειριστή.",
    "User approved.": "Ο χρήστης εγκρίθηκε.",
    "User denied.": "Ο χρήστης απορρίφθηκε.",
    "Deleted.": "Διαγράφηκε.",

    # Settings / security
    "Profiler": "Profiler",
    "People": "Άτομα",
    "Online now": "Σε σύνδεση τώρα",
    "Offline now": "Εκτός σύνδεσης τώρα",
    "Account security": "Ασφάλεια λογαριασμού",
    "Change password": "Αλλαγή κωδικού",
    "Current password": "Τρέχων κωδικός",
    "New password": "Νέος κωδικός",
    "Confirm new password": "Επιβεβαίωση νέου κωδικού",
    "2-factor authentication (security questions)": "Έλεγχος ταυτότητας 2 παραγόντων (ερωτήσεις ασφαλείας)",
    "Not as strong as an authenticator app, but it adds an extra step after your password.": "Δεν είναι τόσο ισχυρό όσο μια εφαρμογή ελέγχου ταυτότητας, αλλά προσθέτει ένα επιπλέον βήμα μετά τον κωδικό σας.",
    "Question 1": "Ερώτηση 1",
    "Answer 1": "Απάντηση 1",
    "Question 2": "Ερώτηση 2",
    "Answer 2": "Απάντηση 2",
    "Question 3": "Ερώτηση 3",
    "Answer 3": "Απάντηση 3",
    "e.g. What was your first pet's name?": "π.χ. Πώς λεγόταν το πρώτο σας κατοικίδιο;",
    "e.g. City you were born in?": "π.χ. Σε ποια πόλη γεννηθήκατε;",
    "e.g. Favorite teacher's last name?": "π.χ. Το επίθετο του αγαπημένου σας δασκάλου;",
    "Leave blank to keep existing answer": "Άφησε κενό για να κρατήσεις την υπάρχουσα απάντηση",
    "Enable 2FA on login": "Ενεργοποίηση 2FA κατά τη σύνδεση",
    "Password recovery uses these same questions at": "Η ανάκτηση κωδικού χρησιμοποιεί τις ίδιες ερωτήσεις στο",

    # Calls
    "Ready": "Έτοιμο",
    "Collapse/Expand": "Σύμπτυξη/Επέκταση",
    "Join Call": "Σύνδεση στην κλήση",
    "Join": "Σύνδεση",
    "Mute": "Σίγαση",
    "Mute / Unmute": "Σίγαση / Άρση σίγασης",
    "Camera": "Κάμερα",
    "Camera On / Off": "Κάμερα ενεργή / ανενεργή",
    "Switch Camera": "Εναλλαγή κάμερας",
    "Overlay": "Επικάλυψη",
    "Overlay call": "Επικάλυψη κλήσης",
    "Cam": "Κάμερα",
    "Flip": "Αλλαγή",
    "All": "Όλα",
    "Hide": "Απόκρυψη",
    "Hide cameras": "Απόκρυψη καμερών",
    "Hide cameras (keep audio)": "Απόκρυψη καμερών (με ήχο)",
    "Leave Call": "Τερματισμός κλήσης",
    "Leave": "Έξοδος",

    # Profile / Profiler
    "Actions": "Ενέργειες",
    "Add attachment": "Προσθήκη συνημμένου",
    "Add attachment (optional)": "Προσθήκη συνημμένου (προαιρετικό)",
    "Address": "Διεύθυνση",
    "Address (optional)": "Διεύθυνση (προαιρετικό)",
    "Attachments": "Συνημμένα",
    "Attachments (optional)": "Συνημμένα (προαιρετικό)",
    "Attachments are stored (not encrypted).": "Τα συνημμένα αποθηκεύονται (όχι κρυπτογραφημένα).",
    "Attachments stored inside Profiler.": "Τα συνημμένα αποθηκεύονται μέσα στο Profiler.",
    "Bio": "Βιογραφικό",
    "Car Model": "Μοντέλο αυτοκινήτου",
    "Car Model (optional)": "Μοντέλο αυτοκινήτου (προαιρετικό)",
    "City": "Πόλη",
    "Close Friends (up to 10) (optional)": "Κοντινοί φίλοι (έως 10) (προαιρετικό)",
    "Close Friends (up to 10, one per line)": "Κοντινοί φίλοι (έως 10, ένας ανά γραμμή)",
    "Close Friends:": "Κοντινοί φίλοι:",
    "Combine Profiles": "Συγχώνευση προφίλ",
    "Country": "Χώρα",
    "Country (optional)": "Χώρα (προαιρετικό)",
    "Create profile": "Δημιουργία προφίλ",
    "Create/search encrypted profiles (first/last/info + encrypted attachments).": "Δημιουργία/αναζήτηση κρυπτογραφημένων προφίλ (όνομα/επώνυμο/πληροφορίες + κρυπτογραφημένα συνημμένα).",
    "Delete attachment?": "Να διαγραφεί το συνημμένο;",
    "Edit Profile": "Επεξεργασία προφίλ",
    "Email (optional)": "Ηλ. ταχυδρομείο (προαιρετικό)",
    "English": "Αγγλικά",
    "Greek": "Ελληνικά",
    "Export Profiles": "Εξαγωγή προφίλ",
    "Eye Color": "Χρώμα ματιών",
    "Eye Color (optional)": "Χρώμα ματιών (προαιρετικό)",
    "Family Members (up to 10) (optional)": "Μέλη οικογένειας (έως 10) (προαιρετικό)",
    "Family Members (up to 10, one per line)": "Μέλη οικογένειας (έως 10, ένας ανά γραμμή)",
    "Family Members:": "Μέλη οικογένειας:",
    "First Name": "Όνομα",
    "Go": "Μετάβαση",
    "Hair Color": "Χρώμα μαλλιών",
    "Hair Color (optional)": "Χρώμα μαλλιών (προαιρετικό)",
    "Height": "Ύψος",
    "Height (cm) (optional)": "Ύψος (εκ.) (προαιρετικό)",
    "ID": "Αναγνωριστικό",
    "ID Number": "Αριθμός ταυτότητας",
    "ID Number (optional)": "Αριθμός ταυτότητας (προαιρετικό)",
    "Information": "Πληροφορίες",
    "Job": "Επάγγελμα",
    "Job (optional)": "Επάγγελμα (προαιρετικό)",
    "Last Name": "Επώνυμο",
    "License Plate": "Πινακίδα",
    "License Plate (optional)": "Πινακίδα (προαιρετικό)",
    "Links": "Σύνδεσμοι",
    "Links (one per line, must start with http:// or https:// or mailto:)": "Σύνδεσμοι (ένας ανά γραμμή, πρέπει να ξεκινά με http:// ή https:// ή mailto:)",
    "Name": "Όνομα",
    "Nickname": "Ψευδώνυμο",
    "Nickname is what others will see. Username stays the same.": "Το ψευδώνυμο είναι αυτό που θα βλέπουν οι άλλοι. Το όνομα χρήστη παραμένει ίδιο.",
    "No attachments.": "Δεν υπάρχουν συνημμένα.",
    "No entries yet.": "Δεν υπάρχουν εγγραφές ακόμη.",
    "No pic": "Χωρίς φωτογραφία",
    "No picture set yet.": "Δεν έχει οριστεί φωτογραφία ακόμη.",
    "One per line": "Ένα ανά γραμμή",
    "Optional details": "Προαιρετικές λεπτομέρειες",
    "Phone Number": "Τηλέφωνο",
    "Phone Number (optional)": "Τηλέφωνο (προαιρετικό)",
    "Profile Picture": "Φωτογραφία προφίλ",
    "Profile picture": "Φωτογραφία προφίλ",
    "Profiler • View": "Profiler • Προβολή",
    "Remove picture": "Αφαίρεση εικόνας",
    "Remove profile picture?": "Να αφαιρεθεί η φωτογραφία προφίλ;",
    "Save (encrypted)": "Αποθήκευση (κρυπτογραφημένα)",
    "Save changes": "Αποθήκευση αλλαγών",
    "Save profile changes": "Αποθήκευση αλλαγών προφίλ",
    "Search (decrypts your entries to match)": "Αναζήτηση (αποκρυπτογραφεί τις εγγραφές για αντιστοίχιση)",
    "Search is done locally in the app by decrypting your entries (still stored encrypted).": "Η αναζήτηση γίνεται τοπικά στην εφαρμογή με αποκρυπτογράφηση των εγγραφών (παραμένουν αποθηκευμένες κρυπτογραφημένες).",
    "State": "Περιφέρεια",
    "State (optional)": "Περιφέρεια (προαιρετικό)",
    "Tax Number": "ΑΦΜ",
    "Tip: one name per line (only first 10 saved).": "Συμβουλή: ένα όνομα ανά γραμμή (αποθηκεύονται μόνο τα πρώτα 10).",
    "Town": "Κωμόπολη",
    "Town (optional)": "Κωμόπολη (προαιρετικό)",
    "Upload picture (jpg/png/webp)": "Μεταφόρτωση εικόνας (jpg/png/webp)",
    "Visible to logged-in users.": "Ορατό σε συνδεδεμένους χρήστες.",
    "Weight": "Βάρος",
    "Weight (kg) (optional)": "Βάρος (κιλά) (προαιρετικό)",
    "Your profile data is stored locally in ButSystem.": "Τα δεδομένα του προφίλ σου αποθηκεύονται τοπικά στο ButSystem.",
    "e.g. 180 cm": "π.χ. 180 εκ.",
    "e.g. 75 kg": "π.χ. 75 κιλά",
    "Ελληνικά": "Ελληνικά",
    "⬆️ Optional": "⬆️ Προαιρετικό",
    "⬇️ Optional": "⬇️ Προαιρετικό",

    # Helper / Privacy
    ": Create groups, add members, and chat with multiple people.": ": Δημιούργησε ομάδες, πρόσθεσε μέλη και συζήτησε με πολλούς χρήστες.",
    ": Send text, voice, GIFs, and files. The chat updates live without reloading.": ": Στείλε κείμενο, φωνή, GIF και αρχεία. Η συνομιλία ενημερώνεται ζωντανά χωρίς ανανέωση.",
    ": Set a nickname, bio, links, and a profile picture. Optional fields are hidden until you expand them.": ": Όρισε ψευδώνυμο, βιογραφικό, συνδέσμους και φωτογραφία προφίλ. Τα προαιρετικά πεδία κρύβονται μέχρι να τα ανοίξεις.",
    ": Share your live location (opt-in). You can stop sharing anytime.": ": Μοιράσου τη ζωντανή τοποθεσία σου (προαιρετικό). Μπορείς να σταματήσεις οποιαδήποτε στιγμή.",
    ": Tap a user to open a DM. Online users appear first; use search to find anyone fast.": ": Πάτησε έναν χρήστη για να ανοίξεις DM. Οι online χρήστες εμφανίζονται πρώτοι· χρησιμοποίησε αναζήτηση για να βρεις γρήγορα όποιον θέλεις.",
    ": The call button shows only when chatting with someone else (not with yourself).": ": Το κουμπί κλήσης εμφανίζεται μόνο όταν μιλάς με άλλον χρήστη (όχι με τον εαυτό σου).",
    ": Upload and organize your private files/folders.": ": Ανέβασε και οργάνωσε τα ιδιωτικά σου αρχεία/φακέλους.",
    ": Use": ": Χρησιμοποίησε",
    "Calls": "Κλήσεις",
    "Files/voice": "Αρχεία/φωνή",
    "How to use ButSystem": "Πώς να χρησιμοποιήσεις το ButSystem",
    "Logs:": "Καταγραφές:",
    "Privacy notes": "Σημειώσεις απορρήτου",
    "Search & Notifications": "Αναζήτηση & Ειδοποιήσεις",
    "Text messages": "Μηνύματα κειμένου",
    "are encrypted at rest.": "είναι κρυπτογραφημένα κατά την αποθήκευση.",
    "are stored on your device (not encrypted) for speed and compatibility.": "αποθηκεύονται στη συσκευή σου (χωρίς κρυπτογράφηση) για ταχύτητα και συμβατότητα.",
    "logo": "λογότυπο",
    "pfp": "φωτογραφία προφίλ",
    "to create an account, then an admin approves it.": "για να δημιουργήσεις λογαριασμό και μετά ένας διαχειριστής τον εγκρίνει.",

    # More helper/profile strings
    ": Change password, manage security questions (2FA), and customize accent color + font.": ": Άλλαξε κωδικό, διαχειρίσου ερωτήσεις ασφαλείας (2FA) και προσαρμόσε χρώμα έμφασης + γραμματοσειρά.",
    "ButSystem runs on your device. Everything you do stays in your local ButSystem folder (unless you share a link).": "Το ButSystem τρέχει στη συσκευή σου. Ό,τι κάνεις μένει στον τοπικό φάκελο ButSystem (εκτός αν μοιραστείς έναν σύνδεσμο).",
    "Delete this profile entry?": "Να διαγραφεί αυτή η εγγραφή προφίλ;",
    "Login / Request Access": "Σύνδεση / Αίτημα πρόσβασης",

    "Message...": "Μήνυμα...",
    "Send file": "Αποστολή αρχείου",
    "GIFs": "GIF",
    "Send voice message": "Αποστολή φωνητικού",
    "Search GIFs...": "Αναζήτηση GIF...",
    "No results.": "Κανένα αποτέλεσμα.",
    "GIF search failed.": "Αποτυχία αναζήτησης GIF.",
    "Voice upload failed.": "Αποτυχία αποστολής φωνής.",
    "Recorded ✓ uploading…": "Ηχογραφήθηκε ✓ αποστολή…",
    "Recording… tap again to stop": "Ηχογράφηση… πάτα ξανά για διακοπή",
    "Recording not supported here. Choose an audio file.": "Η ηχογράφηση δεν υποστηρίζεται εδώ. Διάλεξε αρχείο ήχου.",
    "Mic blocked / not available.": "Μικρόφωνο μπλοκαρισμένο / μη διαθέσιμο.",
}

# Build reverse (Greek -> English) map for best-effort translation back to English.
# If duplicates exist, we keep the first encountered English key.
TRANSLATIONS_EN = {}
for _en, _el in TRANSLATIONS_EL.items():
    TRANSLATIONS_EN.setdefault(_el, _en)


# Extra UI strings found in templates (best-effort) to improve coverage.
TRANSLATIONS_EL.update({
    ": create encrypted entries with optional encrypted attachments.": ": \u03b4\u03b7\u03bc\u03b9\u03bf\u03cd\u03c1\u03b3\u03b7\u03c3\u03b5 \u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03b5\u03c2 \u03ba\u03b1\u03c4\u03b1\u03c7\u03c9\u03c1\u03ae\u03c3\u03b5\u03b9\u03c2 \u03bc\u03b5 \u03c0\u03c1\u03bf\u03b1\u03b9\u03c1\u03b5\u03c4\u03b9\u03ba\u03ac \u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03b1 \u03c3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1.",
    ": online users appear first. Search usernames as you type.": ": \u03bf\u03b9 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b5\u03c2 \u03c3\u03b5 \u03c3\u03cd\u03bd\u03b4\u03b5\u03c3\u03b7 \u03b5\u03bc\u03c6\u03b1\u03bd\u03af\u03b6\u03bf\u03bd\u03c4\u03b1\u03b9 \u03c0\u03c1\u03ce\u03c4\u03bf\u03b9. \u0391\u03bd\u03b1\u03b6\u03ae\u03c4\u03b7\u03c3\u03b5 \u03bf\u03bd\u03cc\u03bc\u03b1\u03c4\u03b1 \u03c7\u03c1\u03b7\u03c3\u03c4\u03ce\u03bd \u03ba\u03b1\u03b8\u03ce\u03c2 \u03c0\u03bb\u03b7\u03ba\u03c4\u03c1\u03bf\u03bb\u03bf\u03b3\u03b5\u03af\u03c2.",
    ": opening a chat marks received messages as read.": ": \u03b1\u03bd\u03bf\u03af\u03b3\u03bf\u03bd\u03c4\u03b1\u03c2 \u03bc\u03b9\u03b1 \u03c3\u03c5\u03bd\u03bf\u03bc\u03b9\u03bb\u03af\u03b1 \u03c3\u03b7\u03bc\u03b5\u03b9\u03ce\u03bd\u03b5\u03b9\u03c2 \u03c4\u03b1 \u03bb\u03b7\u03c6\u03b8\u03ad\u03bd\u03c4\u03b1 \u03bc\u03b7\u03bd\u03cd\u03bc\u03b1\u03c4\u03b1 \u03c9\u03c2 \u03b1\u03bd\u03b1\u03b3\u03bd\u03c9\u03c3\u03bc\u03ad\u03bd\u03b1.",
    ": record inside the chat composer.": ": \u03ba\u03ac\u03bd\u03b5 \u03b5\u03b3\u03b3\u03c1\u03b1\u03c6\u03ae \u03bc\u03ad\u03c3\u03b1 \u03b1\u03c0\u03cc \u03c4\u03bf \u03c0\u03bb\u03b1\u03af\u03c3\u03b9\u03bf \u03c3\u03cd\u03bd\u03c4\u03b1\u03be\u03b7\u03c2 \u03c4\u03b7\u03c2 \u03c3\u03c5\u03bd\u03bf\u03bc\u03b9\u03bb\u03af\u03b1\u03c2.",
    "Actions": "\u0395\u03bd\u03ad\u03c1\u03b3\u03b5\u03b9\u03b5\u03c2",
    "Add": "\u03a0\u03c1\u03bf\u03c3\u03b8\u03ae\u03ba\u03b7",
    "Add attachment (optional)": "\u03a0\u03c1\u03bf\u03c3\u03b8\u03ae\u03ba\u03b7 \u03c3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03bf\u03c5 (\u03c0\u03c1\u03bf\u03b1\u03b9\u03c1\u03b5\u03c4\u03b9\u03ba\u03ac)",
    "Add member": "\u03a0\u03c1\u03bf\u03c3\u03b8\u03ae\u03ba\u03b7 \u03bc\u03ad\u03bb\u03bf\u03c5\u03c2",
    "Admin-only actions. Use carefully.": "\u0395\u03bd\u03ad\u03c1\u03b3\u03b5\u03b9\u03b5\u03c2 \u03bc\u03cc\u03bd\u03bf \u03b3\u03b9\u03b1 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ad\u03c2. \u03a7\u03c1\u03b7\u03c3\u03b9\u03bc\u03bf\u03c0\u03bf\u03af\u03b7\u03c3\u03b5 \u03bc\u03b5 \u03c0\u03c1\u03bf\u03c3\u03bf\u03c7\u03ae.",
    "Admins": "\u0394\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ad\u03c2",
    "Apply": "\u0395\u03c6\u03b1\u03c1\u03bc\u03bf\u03b3\u03ae",
    "Asc": "\u0391\u03cd\u03be.",
    "Attachments": "\u03a3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1",
    "Attachments (optional)": "\u03a3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1 (\u03c0\u03c1\u03bf\u03b1\u03b9\u03c1\u03b5\u03c4\u03b9\u03ba\u03ac)",
    "Attachments are stored (not encrypted).": "\u03a4\u03b1 \u03c3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1 \u03b5\u03af\u03bd\u03b1\u03b9 .",
    "Back to Admin": "\u03a0\u03af\u03c3\u03c9 \u03c3\u03c4\u03b7 \u03b4\u03b9\u03b1\u03c7\u03b5\u03af\u03c1\u03b9\u03c3\u03b7",
    "Bio": "\u0392\u03b9\u03bf\u03b3\u03c1\u03b1\u03c6\u03b9\u03ba\u03cc",
    "ButSystem": "ButSystem",
    "Chat groups with admins.": "\u039f\u03bc\u03b1\u03b4\u03b9\u03ba\u03ad\u03c2 \u03c3\u03c5\u03bd\u03bf\u03bc\u03b9\u03bb\u03af\u03b5\u03c2 \u03bc\u03b5 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ad\u03c2.",
    "Choose file": "\u0395\u03c0\u03b9\u03bb\u03bf\u03b3\u03ae \u03b1\u03c1\u03c7\u03b5\u03af\u03bf\u03c5",
    "Choose how you want to enter.": "\u0394\u03b9\u03ac\u03bb\u03b5\u03be\u03b5 \u03c0\u03ce\u03c2 \u03b8\u03ad\u03bb\u03b5\u03b9\u03c2 \u03bd\u03b1 \u03bc\u03c0\u03b5\u03b9\u03c2.",
    "City": "\u03a0\u03cc\u03bb\u03b7",
    "Combine Profiles": "\u03a3\u03c5\u03bd\u03b4\u03c5\u03b1\u03c3\u03bc\u03cc\u03c2 \u03c0\u03c1\u03bf\u03c6\u03af\u03bb",
    "Confirm username": "\u0395\u03c0\u03b9\u03b2\u03b5\u03b2\u03b1\u03af\u03c9\u03c3\u03b7 \u03bf\u03bd\u03cc\u03bc\u03b1\u03c4\u03bf\u03c2 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b7",
    "Confirm username and password twice.": "\u0395\u03c0\u03b9\u03b2\u03b5\u03b2\u03b1\u03af\u03c9\u03c3\u03b5 \u03cc\u03bd\u03bf\u03bc\u03b1 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b7 \u03ba\u03b1\u03b9 \u03ba\u03c9\u03b4\u03b9\u03ba\u03cc \u03b4\u03cd\u03bf \u03c6\u03bf\u03c1\u03ad\u03c2.",
    "Copy Link": "\u0391\u03bd\u03c4\u03b9\u03b3\u03c1\u03b1\u03c6\u03ae \u03c3\u03c5\u03bd\u03b4\u03ad\u03c3\u03bc\u03bf\u03c5",
    "Country": "\u03a7\u03ce\u03c1\u03b1",
    "Create group": "\u0394\u03b7\u03bc\u03b9\u03bf\u03c5\u03c1\u03b3\u03af\u03b1 \u03bf\u03bc\u03ac\u03b4\u03b1\u03c2",
    "Create profile": "\u0394\u03b7\u03bc\u03b9\u03bf\u03c5\u03c1\u03b3\u03af\u03b1 \u03c0\u03c1\u03bf\u03c6\u03af\u03bb",
    "Create/search encrypted profiles (first/last/info + encrypted attachments).": "\u0394\u03b7\u03bc\u03b9\u03bf\u03c5\u03c1\u03b3\u03af\u03b1/\u03b1\u03bd\u03b1\u03b6\u03ae\u03c4\u03b7\u03c3\u03b7 \u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03c9\u03bd \u03c0\u03c1\u03bf\u03c6\u03af\u03bb (\u03cc\u03bd\u03bf\u03bc\u03b1/\u03b5\u03c0\u03ce\u03bd\u03c5\u03bc\u03bf/\u03c0\u03bb\u03b7\u03c1\u03bf\u03c6\u03bf\u03c1\u03af\u03b5\u03c2 + \u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03b1 \u03c3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1).",
    "Created": "\u0394\u03b7\u03bc\u03b9\u03bf\u03c5\u03c1\u03b3\u03ae\u03b8\u03b7\u03ba\u03b5",
    "Danger zone": "\u0396\u03ce\u03bd\u03b7 \u03ba\u03b9\u03bd\u03b4\u03cd\u03bd\u03bf\u03c5",
    "Delete ButSystem (self\u2011destruct)": "\u0394\u03b9\u03b1\u03b3\u03c1\u03b1\u03c6\u03ae ButSystem (\u03b1\u03c5\u03c4\u03bf\u03ba\u03b1\u03c4\u03b1\u03c3\u03c4\u03c1\u03bf\u03c6\u03ae)",
    "Delete my account": "\u0394\u03b9\u03b1\u03b3\u03c1\u03b1\u03c6\u03ae \u03c4\u03bf\u03c5 \u03bb\u03bf\u03b3\u03b1\u03c1\u03b9\u03b1\u03c3\u03bc\u03bf\u03cd \u03bc\u03bf\u03c5",
    "Delete my admin account": "\u0394\u03b9\u03b1\u03b3\u03c1\u03b1\u03c6\u03ae \u03c4\u03bf\u03c5 \u03bb\u03bf\u03b3\u03b1\u03c1\u03b9\u03b1\u03c3\u03bc\u03bf\u03cd \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae \u03bc\u03bf\u03c5",
    "Demote": "\u03a5\u03c0\u03bf\u03b2\u03b9\u03b2\u03b1\u03c3\u03bc\u03cc\u03c2",
    "Desc": "\u03a6\u03b8\u03af\u03bd.",
    "Duration (seconds, for video/audio)": "\u0394\u03b9\u03ac\u03c1\u03ba\u03b5\u03b9\u03b1 (\u03b4\u03b5\u03c5\u03c4\u03b5\u03c1\u03cc\u03bb\u03b5\u03c0\u03c4\u03b1, \u03b3\u03b9\u03b1 \u03b2\u03af\u03bd\u03c4\u03b5\u03bf/\u03ae\u03c7\u03bf)",
    "Empty folder.": "\u039a\u03b5\u03bd\u03cc\u03c2 \u03c6\u03ac\u03ba\u03b5\u03bb\u03bf\u03c2.",
    "Encrypted": "\u039a\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03bf",
    "Enter": "\u0395\u03af\u03c3\u03bf\u03b4\u03bf\u03c2",
    "Existing users only.": "\u039c\u03cc\u03bd\u03bf \u03b3\u03b9\u03b1 \u03c5\u03c0\u03ac\u03c1\u03c7\u03bf\u03bd\u03c4\u03b5\u03c2 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b5\u03c2.",
    "Export Profiles": "\u0395\u03be\u03b1\u03b3\u03c9\u03b3\u03ae \u03c0\u03c1\u03bf\u03c6\u03af\u03bb",
    "Eye Color": "\u03a7\u03c1\u03ce\u03bc\u03b1 \u03bc\u03b1\u03c4\u03b9\u03ce\u03bd",
    "First Name": "\u038c\u03bd\u03bf\u03bc\u03b1",
    "Folder name": "\u038c\u03bd\u03bf\u03bc\u03b1 \u03c6\u03b1\u03ba\u03ad\u03bb\u03bf\u03c5",
    "For existing users.": "\u0393\u03b9\u03b1 \u03c5\u03c0\u03ac\u03c1\u03c7\u03bf\u03bd\u03c4\u03b5\u03c2 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b5\u03c2.",
    "Generate Link": "\u0394\u03b7\u03bc\u03b9\u03bf\u03c5\u03c1\u03b3\u03af\u03b1 \u03c3\u03c5\u03bd\u03b4\u03ad\u03c3\u03bc\u03bf\u03c5",
    "Go": "\u039c\u03b5\u03c4\u03ac\u03b2\u03b1\u03c3\u03b7",
    "Group name": "\u038c\u03bd\u03bf\u03bc\u03b1 \u03bf\u03bc\u03ac\u03b4\u03b1\u03c2",
    "Group text + voice are .": "\u03a4\u03bf \u03ba\u03b5\u03af\u03bc\u03b5\u03bd\u03bf \u03ba\u03b1\u03b9 \u03b7 \u03c6\u03c9\u03bd\u03ae \u03c4\u03b7\u03c2 \u03bf\u03bc\u03ac\u03b4\u03b1\u03c2 \u03b5\u03af\u03bd\u03b1\u03b9 .",
    "Hair Color": "\u03a7\u03c1\u03ce\u03bc\u03b1 \u03bc\u03b1\u03bb\u03bb\u03b9\u03ce\u03bd",
    "Height": "\u038e\u03c8\u03bf\u03c2",
    "ID": "\u03a4\u03b1\u03c5\u03c4\u03cc\u03c4\u03b7\u03c4\u03b1",
    "ID Number": "\u0391\u03c1\u03b9\u03b8\u03bc\u03cc\u03c2 \u03c4\u03b1\u03c5\u03c4\u03cc\u03c4\u03b7\u03c4\u03b1\u03c2",
    "Info": "\u03a0\u03bb\u03b7\u03c1\u03bf\u03c6\u03bf\u03c1\u03af\u03b5\u03c2",
    "Information": "\u03a0\u03bb\u03b7\u03c1\u03bf\u03c6\u03bf\u03c1\u03af\u03b5\u03c2",
    "Kick": "\u0391\u03c0\u03bf\u03b2\u03bf\u03bb\u03ae",
    "Last Name": "\u0395\u03c0\u03ce\u03bd\u03c5\u03bc\u03bf",
    "Leave": "\u0391\u03c0\u03bf\u03c7\u03ce\u03c1\u03b7\u03c3\u03b7",
    "License Plate": "\u03a0\u03b9\u03bd\u03b1\u03ba\u03af\u03b4\u03b1 \u03ba\u03c5\u03ba\u03bb\u03bf\u03c6\u03bf\u03c1\u03af\u03b1\u03c2",
    "Links (one per line, must start with http:// or https:// or mailto:)": "\u03a3\u03cd\u03bd\u03b4\u03b5\u03c3\u03bc\u03bf\u03b9 (\u03ad\u03bd\u03b1\u03c2 \u03b1\u03bd\u03ac \u03b3\u03c1\u03b1\u03bc\u03bc\u03ae, \u03c0\u03c1\u03ad\u03c0\u03b5\u03b9 \u03bd\u03b1 \u03be\u03b5\u03ba\u03b9\u03bd\u03ac \u03bc\u03b5 http:// \u03ae https:// \u03ae mailto:)",
    "Logs:": "\u039a\u03b1\u03c4\u03b1\u03b3\u03c1\u03b1\u03c6\u03ad\u03c2:",
    "Make admin": "\u039a\u03ac\u03bd\u03b5 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae",
    "Members (comma separated usernames)": "\u039c\u03ad\u03bb\u03b7 (\u03bf\u03bd\u03cc\u03bc\u03b1\u03c4\u03b1 \u03c7\u03c1\u03b7\u03c3\u03c4\u03ce\u03bd, \u03c7\u03c9\u03c1\u03b9\u03c3\u03bc\u03ad\u03bd\u03b1 \u03bc\u03b5 \u03ba\u03cc\u03bc\u03bc\u03b1)",
    "Members/Admins": "\u039c\u03ad\u03bb\u03b7/\u0394\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ad\u03c2",
    "Modified": "\u03a4\u03c1\u03bf\u03c0\u03bf\u03c0\u03bf\u03b9\u03ae\u03b8\u03b7\u03ba\u03b5",
    "Name": "\u038c\u03bd\u03bf\u03bc\u03b1",
    "Need access? Use": "\u03a7\u03c1\u03b5\u03b9\u03ac\u03b6\u03b5\u03c3\u03b1\u03b9 \u03c0\u03c1\u03cc\u03c3\u03b2\u03b1\u03c3\u03b7; \u03a7\u03c1\u03b7\u03c3\u03b9\u03bc\u03bf\u03c0\u03bf\u03af\u03b7\u03c3\u03b5",
    "New account requests require admin approval.": "\u03a4\u03b1 \u03b1\u03b9\u03c4\u03ae\u03bc\u03b1\u03c4\u03b1 \u03bd\u03ad\u03bf\u03c5 \u03bb\u03bf\u03b3\u03b1\u03c1\u03b9\u03b1\u03c3\u03bc\u03bf\u03cd \u03b1\u03c0\u03b1\u03b9\u03c4\u03bf\u03cd\u03bd \u03ad\u03b3\u03ba\u03c1\u03b9\u03c3\u03b7 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae.",
    "New folder": "\u039d\u03ad\u03bf\u03c2 \u03c6\u03ac\u03ba\u03b5\u03bb\u03bf\u03c2",
    "Nickname": "\u03a0\u03b1\u03c1\u03b1\u03c4\u03c3\u03bf\u03cd\u03ba\u03bb\u03b9",
    "Nickname is what others will see. Username stays the same.": "\u03a4\u03bf \u03c0\u03b1\u03c1\u03b1\u03c4\u03c3\u03bf\u03cd\u03ba\u03bb\u03b9 \u03b5\u03af\u03bd\u03b1\u03b9 \u03b1\u03c5\u03c4\u03cc \u03c0\u03bf\u03c5 \u03b8\u03b1 \u03b2\u03bb\u03ad\u03c0\u03bf\u03c5\u03bd \u03bf\u03b9 \u03ac\u03bb\u03bb\u03bf\u03b9. \u03a4\u03bf \u03cc\u03bd\u03bf\u03bc\u03b1 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b7 \u03bc\u03ad\u03bd\u03b5\u03b9 \u03af\u03b4\u03b9\u03bf.",
    "No attachments.": "\u0394\u03b5\u03bd \u03c5\u03c0\u03ac\u03c1\u03c7\u03bf\u03c5\u03bd \u03c3\u03c5\u03bd\u03b7\u03bc\u03bc\u03ad\u03bd\u03b1.",
    "No entries yet.": "\u0394\u03b5\u03bd \u03c5\u03c0\u03ac\u03c1\u03c7\u03bf\u03c5\u03bd \u03ba\u03b1\u03c4\u03b1\u03c7\u03c9\u03c1\u03ae\u03c3\u03b5\u03b9\u03c2 \u03b1\u03ba\u03cc\u03bc\u03b1.",
    "No picture set yet.": "\u0394\u03b5\u03bd \u03ad\u03c7\u03b5\u03b9 \u03bf\u03c1\u03b9\u03c3\u03c4\u03b5\u03af \u03b5\u03b9\u03ba\u03cc\u03bd\u03b1 \u03b1\u03ba\u03cc\u03bc\u03b1.",
    "One-time use \u2022 Expires in 30 minutes": "\u039c\u03af\u03b1\u03c2 \u03c7\u03c1\u03ae\u03c3\u03b7\u03c2 \u2022 \u039b\u03ae\u03b3\u03b5\u03b9 \u03c3\u03b5 30 \u03bb\u03b5\u03c0\u03c4\u03ac",
    "Only the owner can change admin roles.": "\u039c\u03cc\u03bd\u03bf \u03bf \u03b9\u03b4\u03b9\u03bf\u03ba\u03c4\u03ae\u03c4\u03b7\u03c2 \u03bc\u03c0\u03bf\u03c1\u03b5\u03af \u03bd\u03b1 \u03b1\u03bb\u03bb\u03ac\u03be\u03b5\u03b9 \u03c1\u03cc\u03bb\u03bf\u03c5\u03c2 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae.",
    "Optional details": "\u03a0\u03c1\u03bf\u03b1\u03b9\u03c1\u03b5\u03c4\u03b9\u03ba\u03ad\u03c2 \u03bb\u03b5\u03c0\u03c4\u03bf\u03bc\u03ad\u03c1\u03b5\u03b9\u03b5\u03c2",
    "Path: /": "\u0394\u03b9\u03b1\u03b4\u03c1\u03bf\u03bc\u03ae: /",
    "Phone Number": "\u03a4\u03b7\u03bb\u03ad\u03c6\u03c9\u03bd\u03bf",
    "Preview": "\u03a0\u03c1\u03bf\u03b5\u03c0\u03b9\u03c3\u03ba\u03cc\u03c0\u03b7\u03c3\u03b7",
    "Profile Picture": "\u0395\u03b9\u03ba\u03cc\u03bd\u03b1 \u03c0\u03c1\u03bf\u03c6\u03af\u03bb",
    "Profiler Entry #": "\u039a\u03b1\u03c4\u03b1\u03c7\u03ce\u03c1\u03b7\u03c3\u03b7 \u03a0\u03c1\u03bf\u03c6\u03af\u03bb #",
    "Promote": "\u03a0\u03c1\u03bf\u03b1\u03b3\u03c9\u03b3\u03ae",
    "Quick tips": "\u0393\u03c1\u03ae\u03b3\u03bf\u03c1\u03b5\u03c2 \u03c3\u03c5\u03bc\u03b2\u03bf\u03c5\u03bb\u03ad\u03c2",
    "Remove": "\u0391\u03c6\u03b1\u03af\u03c1\u03b5\u03c3\u03b7",
    "Remove admin": "\u0391\u03c6\u03b1\u03af\u03c1\u03b5\u03c3\u03b7 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae",
    "Remove member": "\u0391\u03c6\u03b1\u03af\u03c1\u03b5\u03c3\u03b7 \u03bc\u03ad\u03bb\u03bf\u03c5\u03c2",
    "Remove picture": "\u0391\u03c6\u03b1\u03af\u03c1\u03b5\u03c3\u03b7 \u03b5\u03b9\u03ba\u03cc\u03bd\u03b1\u03c2",
    "Request access": "\u0391\u03af\u03c4\u03b7\u03c3\u03b7 \u03c0\u03c1\u03cc\u03c3\u03b2\u03b1\u03c3\u03b7\u03c2",
    "Role": "\u03a1\u03cc\u03bb\u03bf\u03c2",
    "Role:": "\u03a1\u03cc\u03bb\u03bf\u03c2:",
    "Save (encrypted)": "\u0391\u03c0\u03bf\u03b8\u03ae\u03ba\u03b5\u03c5\u03c3\u03b7 (\u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03bf)",
    "Save changes": "\u0391\u03c0\u03bf\u03b8\u03ae\u03ba\u03b5\u03c5\u03c3\u03b7 \u03b1\u03bb\u03bb\u03b1\u03b3\u03ce\u03bd",
    "Save profile": "\u0391\u03c0\u03bf\u03b8\u03ae\u03ba\u03b5\u03c5\u03c3\u03b7 \u03c0\u03c1\u03bf\u03c6\u03af\u03bb",
    "Seen": "\u0395\u03b8\u03b5\u03ac\u03b8\u03b7",
    "Self\u2011destruct": "\u0391\u03c5\u03c4\u03bf\u03ba\u03b1\u03c4\u03b1\u03c3\u03c4\u03c1\u03bf\u03c6\u03ae",
    "Send Request": "\u0391\u03c0\u03bf\u03c3\u03c4\u03bf\u03bb\u03ae \u03b1\u03b9\u03c4\u03ae\u03bc\u03b1\u03c4\u03bf\u03c2",
    "Sign In": "\u03a3\u03cd\u03bd\u03b4\u03b5\u03c3\u03b7",
    "Sign in": "\u03a3\u03cd\u03bd\u03b4\u03b5\u03c3\u03b7",
    "Size": "\u039c\u03ad\u03b3\u03b5\u03b8\u03bf\u03c2",
    "Sort: modified": "\u03a4\u03b1\u03be\u03b9\u03bd\u03cc\u03bc\u03b7\u03c3\u03b7: \u03c4\u03c1\u03bf\u03c0\u03bf\u03c0\u03bf\u03af\u03b7\u03c3\u03b7",
    "Sort: name": "\u03a4\u03b1\u03be\u03b9\u03bd\u03cc\u03bc\u03b7\u03c3\u03b7: \u03cc\u03bd\u03bf\u03bc\u03b1",
    "Sort: size": "\u03a4\u03b1\u03be\u03b9\u03bd\u03cc\u03bc\u03b7\u03c3\u03b7: \u03bc\u03ad\u03b3\u03b5\u03b8\u03bf\u03c2",
    "Sort: type": "\u03a4\u03b1\u03be\u03b9\u03bd\u03cc\u03bc\u03b7\u03c3\u03b7: \u03c4\u03cd\u03c0\u03bf\u03c2",
    "State": "\u03a0\u03b5\u03c1\u03b9\u03c6\u03ad\u03c1\u03b5\u03b9\u03b1",
    "Target": "\u03a3\u03c4\u03cc\u03c7\u03bf\u03c2",
    "Tax Number": "\u0391\u03a6\u039c",
    "This removes your login + public profile but does": "\u0391\u03c5\u03c4\u03cc \u03b1\u03c6\u03b1\u03b9\u03c1\u03b5\u03af \u03c4\u03b7 \u03c3\u03cd\u03bd\u03b4\u03b5\u03c3\u03ae \u03c3\u03bf\u03c5 \u03ba\u03b1\u03b9 \u03c4\u03bf \u03b4\u03b7\u03bc\u03cc\u03c3\u03b9\u03bf \u03c0\u03c1\u03bf\u03c6\u03af\u03bb \u03c3\u03bf\u03c5 \u03b1\u03bb\u03bb\u03ac \u03b4\u03b5\u03bd",
    "Timestamp": "\u03a7\u03c1\u03bf\u03bd\u03b9\u03ba\u03ae \u03c3\u03ae\u03bc\u03b1\u03bd\u03c3\u03b7",
    "Type": "\u03a4\u03cd\u03c0\u03bf\u03c2",
    "Up": "\u03a0\u03ac\u03bd\u03c9",
    "Updated": "\u0395\u03bd\u03b7\u03bc\u03b5\u03c1\u03ce\u03b8\u03b7\u03ba\u03b5",
    "Upload": "\u039c\u03b5\u03c4\u03b1\u03c6\u03cc\u03c1\u03c4\u03c9\u03c3\u03b7 (\u03ba\u03c1\u03c5\u03c0\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03b7\u03bc\u03ad\u03bd\u03bf)",
    "Upload picture (jpg/png/webp)": "\u039c\u03b5\u03c4\u03b1\u03c6\u03cc\u03c1\u03c4\u03c9\u03c3\u03b7 \u03b5\u03b9\u03ba\u03cc\u03bd\u03b1\u03c2 (jpg/png/webp)",
    "User": "\u03a7\u03c1\u03ae\u03c3\u03c4\u03b7\u03c2",
    "User Files \u2013 @": "\u0391\u03c1\u03c7\u03b5\u03af\u03b1 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b7 \u2013 @",
    "Vault files are stored after upload.": "\u03a4\u03b1 \u03b1\u03c1\u03c7\u03b5\u03af\u03b1 \u03b8\u03b7\u03c3\u03b1\u03c5\u03c1\u03bf\u03c6\u03c5\u03bb\u03b1\u03ba\u03af\u03bf\u03c5 \u03b5\u03af\u03bd\u03b1\u03b9  \u03bc\u03b5\u03c4\u03ac \u03c4\u03b7 \u03bc\u03b5\u03c4\u03b1\u03c6\u03cc\u03c1\u03c4\u03c9\u03c3\u03b7.",
    "Visible to logged-in users.": "\u039f\u03c1\u03b1\u03c4\u03cc \u03c3\u03b5 \u03c3\u03c5\u03bd\u03b4\u03b5\u03b4\u03b5\u03bc\u03ad\u03bd\u03bf\u03c5\u03c2 \u03c7\u03c1\u03ae\u03c3\u03c4\u03b5\u03c2.",
    "Voice": "\u03a6\u03c9\u03bd\u03ae",
    "Voice (optional)": "\u03a6\u03c9\u03bd\u03ae (\u03c0\u03c1\u03bf\u03b1\u03b9\u03c1\u03b5\u03c4\u03b9\u03ba\u03ac)",
    "Weight": "\u0392\u03ac\u03c1\u03bf\u03c2",
    "You are not in any groups yet.": "\u0394\u03b5\u03bd \u03b5\u03af\u03c3\u03b1\u03b9 \u03c3\u03b5 \u03ba\u03b1\u03bc\u03af\u03b1 \u03bf\u03bc\u03ac\u03b4\u03b1 \u03b1\u03ba\u03cc\u03bc\u03b1.",
    "You become owner. You can promote admins in the group page.": "\u0393\u03af\u03bd\u03b5\u03c3\u03b1\u03b9 \u03b9\u03b4\u03b9\u03bf\u03ba\u03c4\u03ae\u03c4\u03b7\u03c2. \u039c\u03c0\u03bf\u03c1\u03b5\u03af\u03c2 \u03bd\u03b1 \u03c0\u03c1\u03bf\u03ac\u03b3\u03b5\u03b9\u03c2 \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ad\u03c2 \u03c3\u03c4\u03b7 \u03c3\u03b5\u03bb\u03af\u03b4\u03b1 \u03bf\u03bc\u03ac\u03b4\u03b1\u03c2.",
    "Your profile content is .": "\u03a4\u03bf \u03c0\u03b5\u03c1\u03b9\u03b5\u03c7\u03cc\u03bc\u03b5\u03bd\u03bf \u03c4\u03bf\u03c5 \u03c0\u03c1\u03bf\u03c6\u03af\u03bb \u03c3\u03bf\u03c5 \u03b5\u03af\u03bd\u03b1\u03b9 .",
    "Your request is held until the admin approves it in the terminal.": "\u03a4\u03bf \u03b1\u03af\u03c4\u03b7\u03bc\u03ac \u03c3\u03bf\u03c5 \u03c0\u03b1\u03c1\u03b1\u03bc\u03ad\u03bd\u03b5\u03b9 \u03c3\u03b5 \u03b1\u03bd\u03b1\u03bc\u03bf\u03bd\u03ae \u03bc\u03ad\u03c7\u03c1\u03b9 \u03bd\u03b1 \u03c4\u03bf \u03b5\u03b3\u03ba\u03c1\u03af\u03bd\u03b5\u03b9 \u03bf \u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae\u03c2 \u03c3\u03c4\u03bf \u03c4\u03b5\u03c1\u03bc\u03b1\u03c4\u03b9\u03ba\u03cc.",
    "Your role": "\u039f \u03c1\u03cc\u03bb\u03bf\u03c2 \u03c3\u03bf\u03c5",
    "admin": "\u03b4\u03b9\u03b1\u03c7\u03b5\u03b9\u03c1\u03b9\u03c3\u03c4\u03ae\u03c2",
    "and wait for approval.": "\u03ba\u03b1\u03b9 \u03c0\u03b5\u03c1\u03af\u03bc\u03b5\u03bd\u03b5 \u03ad\u03b3\u03ba\u03c1\u03b9\u03c3\u03b7.",
    "delete stored files.": "\u03b4\u03b9\u03b1\u03b3\u03c1\u03ac\u03c6\u03b5\u03b9 \u03c4\u03b1 \u03b1\u03c0\u03bf\u03b8\u03b7\u03ba\u03b5\u03c5\u03bc\u03ad\u03bd\u03b1 \u03b1\u03c1\u03c7\u03b5\u03af\u03b1.",
    "lat:  , lon:": "\u03b3\u03b5\u03c9\u03c0\u03bb.:  , \u03b3\u03b5\u03c9\u03bc\u03ba.:",
    "not": "\u03cc\u03c7\u03b9",
    "stored": "\u03b1\u03c0\u03bf\u03b8\u03b7\u03ba\u03b5\u03c5\u03bc\u03ad\u03bd\u03bf",
    "user": "\u03c7\u03c1\u03ae\u03c3\u03c4\u03b7\u03c2",
    "\u2022 Owner:": "\u2022 \u0399\u03b4\u03b9\u03bf\u03ba\u03c4\u03ae\u03c4\u03b7\u03c2:",
    "\u2022 Voice": "\u2022 \u03a6\u03c9\u03bd\u03ae",
    "\ud83c\udfa4 Audio (10s)": "\ud83c\udfa4 \u0389\u03c7\u03bf\u03c2 (10\u03b4)",
    "\ud83c\udfa5 Video (10s)": "\ud83c\udfa5 \u0392\u03af\u03bd\u03c4\u03b5\u03bf (10\u03b4)",
    "\ud83d\udccd Location": "\ud83d\udccd \u03a4\u03bf\u03c0\u03bf\u03b8\u03b5\u03c3\u03af\u03b1",
    "\ud83d\udcf8 Photo": "\ud83d\udcf8 \u03a6\u03c9\u03c4\u03bf\u03b3\u03c1\u03b1\u03c6\u03af\u03b1",
})

# Profiler optional-field phrases (ensure full, non-mixed Greek in UI)
TRANSLATIONS_EL.update({
    "Optional details": "Προαιρετικές λεπτομέρειες",
    "Optional Details": "Προαιρετικές λεπτομέρειες",
    "Fill anything you want — all optional.": "Συμπληρώστε ό,τι θέλετε — όλα είναι Προαιρετικό.",
    "Family Members (up to 10) (optional)": "Μέλη Οικογένειας (έως 10) (Προαιρετικό)",
    "Close Friends (up to 10) (optional)": "Κοντινοί φίλοι (έως 10) (Προαιρετικό)",
    "One per line": "Ένα ανά γραμμή",
    "Tip: one name per line (only first 10 saved).": "Συμβουλή: ένα όνομα ανά γραμμή (αποθηκεύονται μόνο τα πρώτα 10).",
    "Car Model (optional)": "Μοντέλο Αυτοκινήτου (Προαιρετικό)",
    "Car Model": "Μοντέλο Αυτοκινήτου",
    "(optional)": "(Προαιρετικό)",
    "optional": "Προαιρετικό",
    "Optional": "Προαιρετικό",
})


# Extra coverage for delivery ticks, chat controls, placeholders, and tooltips.
TRANSLATIONS_EL.update({
    "Call": "Κλήση",
    "Sent": "Εστάλη",
    "Delivered": "Παραδόθηκε",
    "Seen": "Διαβάστηκε",
    "Saved messages": "Αποθηκευμένα μηνύματα",
    "Message...": "Μήνυμα...",
    "Search user...": "Αναζήτηση χρήστη...",
    "Search GIFs…": "Αναζήτηση GIF…",
    "Search GIFs...": "Αναζήτηση GIF...",
    "Send file": "Αποστολή αρχείου",
    "Send voice message": "Αποστολή φωνητικού μηνύματος",
    "Message actions": "Ενέργειες μηνύματος",
    "Attach voice": "Επισύναψη φωνής",
    "Connecting…": "Σύνδεση…",
    "Connecting...": "Σύνδεση...",
    "Ended": "Τερματίστηκε",
})


# Extra coverage + fixes (no mixed EN/EL, avoid substring misspellings)
TRANSLATIONS_EL.update({
    # Navbar / core controls
    "Menu": "Μενού",
    "Theme": "Θέμα",
    "Language": "Γλώσσα",
    "Help": "Βοήθεια",

    # Appearance settings
    "Appearance": "Εμφάνιση",
    "Accent color": "Χρώμα έμφασης",
    "Font": "Γραμματοσειρά",
    "Customize accent color and font (saved per account).": "Προσαρμόστε το χρώμα έμφασης και τη γραμματοσειρά (αποθηκεύεται ανά λογαριασμό).",

    # Common screens
    "Entering…": "Είσοδος…",
    "Entering...": "Είσοδος...",

    # Help canvas (base.html)
    "How to use ButSystem": "Πώς να χρησιμοποιείς το ButSystem",
    "ButSystem is preparing your session.": "Το ButSystem προετοιμάζει τη συνεδρία σου.",
    "Please wait — this may take 20–40 seconds.": "Παρακαλώ περίμενε — αυτό μπορεί να πάρει 20–40 δευτερόλεπτα.",
    "Please wait — this may take 10–20 seconds.": "Παρακαλώ περίμενε — αυτό μπορεί να πάρει 10–20 δευτερόλεπτα.",
    "Important notice": "Σημαντική ειδοποίηση",
    "This system is NOT affiliated with police, military, or any government agency.": "Αυτό το σύστημα ΔΕΝ σχετίζεται με αστυνομία, στρατό ή οποιαδήποτε κρατική υπηρεσία.",
    "It is for personal use only.": "Προορίζεται μόνο για προσωπική χρήση.",
    "Only create profiles for people who have given you explicit consent.": "Δημιούργησε προφίλ μόνο για άτομα που σου έχουν δώσει ρητή συγκατάθεση.",
    "Do not use this system for harassment, stalking, or any illegal activity.": "Μην χρησιμοποιείς αυτό το σύστημα για παρενόχληση, παρακολούθηση ή οποιαδήποτε παράνομη δραστηριότητα.",
    "The creators and maintainers are not responsible for misuse.": "Οι δημιουργοί και οι συντηρητές δεν φέρουν ευθύνη για κακή χρήση.",
    "ButSystem runs on your device. Everything you do stays in your local ButSystem folder (unless you share a link).":
        "Το ButSystem τρέχει στη συσκευή σου. Ό,τι κάνεις μένει στον τοπικό φάκελο ButSystem (εκτός αν μοιραστείς έναν σύνδεσμο).",
    "Login / Request Access": "Σύνδεση / Αίτηση πρόσβασης",
    ": Use": ": Χρησιμοποίησε",
    "to create an account, then an admin approves it.": "για να δημιουργήσεις λογαριασμό, και μετά ένας διαχειριστής τον εγκρίνει.",
    ": Tap a user to open a DM. Online users appear first; use search to find anyone fast.":
        ": Πάτα έναν χρήστη για να ανοίξεις ιδιωτική συνομιλία. Οι online χρήστες εμφανίζονται πρώτοι· χρησιμοποίησε την αναζήτηση για να βρεις γρήγορα οποιονδήποτε.",
    ": Send text, voice, GIFs, and files. The chat updates live without reloading.":
        ": Στείλε κείμενο, φωνή, GIF και αρχεία. Η συνομιλία ενημερώνεται ζωντανά χωρίς ανανέωση.",
    ": The call button shows only when chatting with someone else (not with yourself).":
        ": Το κουμπί κλήσης εμφανίζεται μόνο όταν συνομιλείς με κάποιον άλλον (όχι με τον εαυτό σου).",
    ": Create groups, add members, and chat with multiple people.":
        ": Δημιούργησε ομάδες, πρόσθεσε μέλη και μίλα με πολλούς.",
    ": Upload and organize your private files/folders.":
        ": Μεταφόρτωσε και οργάνωσε τα ιδιωτικά σου αρχεία/φακέλους.",
    ": Share your live location (opt-in). You can stop sharing anytime.":
        ": Μοιράσου τη ζωντανή τοποθεσία σου (προαιρετικά). Μπορείς να σταματήσεις την κοινή χρήση οποιαδήποτε στιγμή.",
    ": Set a nickname, bio, links, and a profile picture. Optional fields are hidden until you expand them.":
        ": Όρισε ψευδώνυμο, βιογραφικό, συνδέσμους και φωτογραφία προφίλ. Τα προαιρετικά πεδία κρύβονται μέχρι να τα ανοίξεις.",
    ": Change password, manage security questions (2FA), and customize accent color + font.":
        ": Άλλαξε κωδικό, διαχειρίσου τις ερωτήσεις ασφαλείας (2FA) και προσαρμόσε το χρώμα έμφασης + γραμματοσειρά.",
    ": Use search boxes to jump to users quickly; unread badges show new messages.":
        ": Χρησιμοποίησε τα πεδία αναζήτησης για γρήγορη μετάβαση σε χρήστες· τα σήματα μη αναγνωσμένων δείχνουν νέα μηνύματα.",
    "Privacy notes": "Σημειώσεις απορρήτου",
    "Text messages": "Μηνύματα κειμένου",
    "Files/voice": "Αρχεία/φωνή",
    "are encrypted at rest.": "είναι κρυπτογραφημένα σε κατάσταση αποθήκευσης.",
    "are stored on your device (not encrypted) for speed and compatibility.":
        "αποθηκεύονται στη συσκευή σου (χωρίς κρυπτογράφηση) για ταχύτητα και συμβατότητα.",
    "entries are stored encrypted; optional data can be expanded/collapsed.":
        "οι καταχωρήσεις αποθηκεύονται κρυπτογραφημένες· τα προαιρετικά δεδομένα μπορούν να εμφανιστούν/κρυφτούν.",
    "Logs:": "Αρχεία καταγραφής:",

    # Security / auth
    "2FA check": "Έλεγχος 2 παραγόντων",
    "Password recovery": "Ανάκτηση κωδικού",
    "Reset password": "Επαναφορά κωδικού",
    "Recover your account using your security questions.": "Ανάκτησε τον λογαριασμό σου χρησιμοποιώντας τις ερωτήσεις ασφαλείας.",

    # File + upload UI messages
    "Upload failed. Please retry.": "Η μεταφόρτωση απέτυχε. Παρακαλώ δοκιμάστε ξανά.",
    "Done. Refreshing…": "Ολοκληρώθηκε. Ανανέωση…",
    "Upload failed. Please choose an audio file.": "Η μεταφόρτωση απέτυχε. Παρακαλώ επιλέξτε ένα αρχείο ήχου.",
    "Recording… tap again to stop": "Εγγραφή… πατήστε ξανά για διακοπή",
    "Recording not supported here. Choose an audio file.": "Η εγγραφή δεν υποστηρίζεται εδώ. Επιλέξτε ένα αρχείο ήχου.",
    "Uploading…": "Μεταφόρτωση…",
    "Verify": "Επαλήθευση",
    "Refresh failed.": "Η ανανέωση απέτυχε.",

    # Message action labels
    "✏️ Edit message": "✏️ Επεξεργασία μηνύματος",
    "🗑️ Delete": "🗑️ Διαγραφή",
    "⬇️ Optional": "⬇️ Προαιρετικό",
    "(edited)": "(επεξεργασμένο)",

    # Fixes for previously incomplete/mixed translations
    "Attachments are stored (not encrypted).": "Τα συνημμένα αποθηκεύονται (δεν είναι κρυπτογραφημένα).",
    "Vault files are stored after upload.": "Τα αρχεία του θησαυροφυλακίου αποθηκεύονται μετά τη μεταφόρτωση.",
    "Your profile content is .": "Το περιεχόμενο του προφίλ σου είναι κρυπτογραφημένο.",
    "Group text + voice are .": "Το κείμενο και η φωνή της ομάδας είναι κρυπτογραφημένα.",
    "Group text + voice are encrypted at rest.": "Το κείμενο και η φωνή της ομάδας είναι κρυπτογραφημένα σε κατάσταση αποθήκευσης.",

    # Avoid English-only labels in Greek UI
    "Email": "Ηλ. ταχυδρομείο",
    "Profiler": "Profiler",
        
    # Chats page
    "Type to search users (username or nickname)": "Πληκτρολόγησε για αναζήτηση χρηστών (όνομα χρήστη ή ψευδώνυμο)",

    # Landing / welcome tip
    "Tip: Camera/mic features (if used) may require HTTPS — use the Cloudflared link.": "Συμβουλή: Οι λειτουργίες κάμερας/μικροφώνου (αν χρησιμοποιηθούν) μπορεί να απαιτούν HTTPS — χρησιμοποίησε τον σύνδεσμο Cloudflared.",

    # Profiler (feature) - make sure everything is fully translated
    "Create/search encrypted profiles (first/last/info + encrypted attachments).": "Δημιούργησε/αναζήτησε κρυπτογραφημένα προφίλ (όνομα/επώνυμο/πληροφορίες + κρυπτογραφημένα συνημμένα).",
    "Search (decrypts your entries to match)": "Αναζήτηση (αποκρυπτογραφεί τις καταχωρήσεις σου για αντιστοίχιση)",
    "Search is done locally in the app by decrypting your entries (still stored encrypted).": "Η αναζήτηση γίνεται τοπικά στην εφαρμογή, αποκρυπτογραφώντας τις καταχωρήσεις σου (παραμένουν αποθηκευμένες κρυπτογραφημένες).",
    "Go": "Μετάβαση",
    "Profiler Entry #": "Καταχώρηση Profiler #",
    " • Owner: ": " • Ιδιοκτήτης: ",
    "Profiler • View": "Profiler • Προβολή",
    "Entry #": "Καταχώρηση #",
    "Updated ": "Ενημερώθηκε ",
    "Address (optional)": "Διεύθυνση (προαιρετικό)",
    "Phone Number (optional)": "Αριθμός τηλεφώνου (προαιρετικό)",
    "Email (optional)": "Ηλ. ταχυδρομείο (προαιρετικό)",
    "ID Number (optional)": "Αριθμός ταυτότητας (προαιρετικό)",
    "License Plate (optional)": "Πινακίδα κυκλοφορίας (προαιρετικό)",
    "Car Model (optional)": "Μοντέλο αυτοκινήτου (προαιρετικό)",
    "Job (optional)": "Επάγγελμα (προαιρετικό)",
    "Town (optional)": "Πόλη/Χωριό (προαιρετικό)",
    "State (optional)": "Πολιτεία/Νομός (προαιρετικό)",
    "Country (optional)": "Χώρα (προαιρετικό)",
    "Height (cm) (optional)": "Ύψος (εκ.) (προαιρετικό)",
    "Weight (kg) (optional)": "Βάρος (κιλά) (προαιρετικό)",
    "Hair Color (optional)": "Χρώμα μαλλιών (προαιρετικό)",
    "Eye Color (optional)": "Χρώμα ματιών (προαιρετικό)",
    "Family Members (up to 10) (optional)": "Μέλη οικογένειας (έως 10) (προαιρετικό)",
    "Close Friends (up to 10) (optional)": "Κοντινοί φίλοι (έως 10) (προαιρετικό)",
    "Tip: one name per line (only first 10 saved).": "Συμβουλή: ένα όνομα ανά γραμμή (αποθηκεύονται μόνο τα πρώτα 10).",
    "Attachments stored inside Profiler.": "Τα συνημμένα αποθηκεύονται μέσα στο Profiler.",
    "Family Members:": "Μέλη οικογένειας:",
    "Close Friends:": "Κοντινοί φίλοι:",
"Open in Google Maps": "Άνοιγμα στους Χάρτες Google",
})



# Expanded Helper content
TRANSLATIONS_EL.update({
    "Close": "Κλείσιμο",
    "This guide explains every button and icon you see in the app.": "Αυτός ο οδηγός εξηγεί κάθε κουμπί και εικονίδιο που βλέπεις στην εφαρμογή.",
    "Top bar": "Επάνω μπάρα",
    "Switch between dark and light.": "Εναλλαγή μεταξύ σκοτεινού και φωτεινού.",
    "Switch the interface language.": "Αλλαγή γλώσσας διεπαφής.",
    "Open the menu to navigate to all pages.": "Άνοιξε το μενού για να μεταβείς σε όλες τις σελίδες.",
    "Chats list": "Λίστα συνομιλιών",
    "Your private notes to yourself.": "Οι ιδιωτικές σημειώσεις σου προς τον εαυτό σου.",
    "User status.": "Κατάσταση χρήστη.",
    "Type a username or nickname to filter the list.": "Πληκτρολόγησε όνομα χρήστη ή ψευδώνυμο για φιλτράρισμα της λίστας.",
    "Tap a user to open a DM.": "Πάτησε έναν χρήστη για να ανοίξεις ιδιωτική συνομιλία.",
    "Chat screen": "Οθόνη συνομιλίας",
    "Start an audio call.": "Ξεκίνα κλήση ήχου.",
    "Start a video call.": "Ξεκίνα βιντεοκλήση.",
    "Send the message.": "Στείλε το μήνυμα.",
    "Attach file": "Επισύναψη αρχείου",
    "Send a file in chat.": "Στείλε ένα αρχείο στη συνομιλία.",
    "Send an animated GIF.": "Στείλε ένα κινούμενο GIF.",
    "Voice message": "Φωνητικό μήνυμα",
    "Record a voice message (tap again to stop).": "Κατέγραψε φωνητικό μήνυμα (πάτησε ξανά για να σταματήσει).",
    "Edit message": "Επεξεργασία μηνύματος",
    "Edit your own message when available.": "Επεξεργάσου το δικό σου μήνυμα όταν είναι διαθέσιμο.",
    "Delete your own message.": "Διέγραψε το δικό σου μήνυμα.",
    "Sent / Delivered / Seen": "Απεστάλη / Παραδόθηκε / Διαβάστηκε",
    "Delivery status.": "Κατάσταση παράδοσης.",
    "Call controls": "Χειριστήρια κλήσης",
    "Join the call.": "Συνδέσου στην κλήση.",
    "Mute/unmute your microphone.": "Σίγαση/ενεργοποίηση μικροφώνου.",
    "Turn camera on/off.": "Άνοιγμα/κλείσιμο κάμερας.",
    "Switch front/back camera.": "Εναλλαγή μπροστινής/πίσω κάμερας.",
    "Overlay call view.": "Επικάλυψη προβολής κλήσης.",
    "Hide/show cameras (keep audio).": "Απόκρυψη/εμφάνιση καμερών (ο ήχος συνεχίζει).",
    "Leave the call.": "Αποχώρηση από την κλήση.",
    "Create group chats and manage members.": "Δημιούργησε ομαδικές συνομιλίες και διαχειρίσου μέλη.",
    "Folder": "Φάκελος",
    "File": "Αρχείο",
    "Open a folder.": "Άνοιξε έναν φάκελο.",
    "Download or open a file.": "Κατέβασε ή άνοιξε ένα αρχείο.",
    "Share your location with others. You can stop anytime.": "Μοιράσου την τοποθεσία σου με άλλους. Μπορείς να σταματήσεις οποιαδήποτε στιγμή.",
    "Update the list of people who are sharing.": "Ενημέρωσε τη λίστα των ατόμων που μοιράζονται τοποθεσία.",
    "Optional fields": "Προαιρετικά πεδία",
    "Show or hide optional fields.": "Εμφάνισε ή κρύψε τα προαιρετικά πεδία.",
    "Update your nickname, bio, links, and picture.": "Ενημέρωσε ψευδώνυμο, βιογραφικό, συνδέσμους και φωτογραφία.",
    "Create an encrypted Profiler entry.": "Δημιούργησε μια κρυπτογραφημένη καταχώρηση Profiler.",
    "Download all Profiler entries as an export file.": "Κατέβασε όλες τις καταχωρήσεις Profiler ως αρχείο εξαγωγής.",
    "Merge imported Profiler data into your local Profiler.": "Συγχώνευσε τα εισαγόμενα δεδομένα Profiler στο τοπικό σου Profiler.",
    "Search is done locally by decrypting entries in memory (still stored encrypted).": "Η αναζήτηση γίνεται τοπικά, αποκρυπτογραφώντας τις καταχωρήσεις στη μνήμη (παραμένουν αποθηκευμένες κρυπτογραφημένες).",
    "Settings & Security": "Ρυθμίσεις & Ασφάλεια",
    "Change password, security questions (2FA), accent color, and font.": "Άλλαξε κωδικό, ερωτήσεις ασφαλείας (2FA), χρώμα έμφασης και γραμματοσειρά.",
    "Approve accounts and manage users.": "Έγκρινε λογαριασμούς και διαχειρίσου χρήστες.",
    "Admin options are visible only to admins.": "Οι επιλογές διαχείρισης είναι ορατές μόνο στους διαχειριστές.",
})

TRANSLATIONS_EL.update({
    "Reports": "Αναφορές",
    "Discussion": "Συζήτηση",
    "Public room (text).": "Δημόσια αίθουσα (κείμενο).",
    "Report title, subject and text are required.": "Απαιτούνται τίτλος αναφοράς, θέμα και κείμενο.",
    "All report fields are required.": "Όλα τα πεδία αναφοράς είναι υποχρεωτικά.",
    "Message required.": "Απαιτείται μήνυμα.",
    "Please wait 5 seconds before sending another discussion message.": "Περίμενε 5 δευτερόλεπτα πριν στείλεις άλλο μήνυμα συζήτησης.",
    "Report created.": "Η αναφορά δημιουργήθηκε.",
    "Report updated.": "Η αναφορά ενημερώθηκε.",
    "Report deleted.": "Η αναφορά διαγράφηκε.",
    "Not allowed.": "Δεν επιτρέπεται.",
    "Title, subject and text are required.": "Απαιτούνται τίτλος, θέμα και κείμενο.",
    "Create report": "Δημιουργία αναφοράς",
    "Search reports...": "Αναζήτηση αναφορών...",
    "Search discussion...": "Αναζήτηση συζήτησης...",
    "Write to everyone...": "Γράψε σε όλους...",
    "Cooldown: 5 seconds per user (text only, no call features).": "Χρονικό όριο: 5 δευτερόλεπτα ανά χρήστη (μόνο κείμενο, χωρίς κλήσεις).",
    "No messages yet.": "Δεν υπάρχουν μηνύματα ακόμη.",
    "Attachment": "Συνημμένο",
    "Edit report": "Επεξεργασία αναφοράς",
    "Save edit": "Αποθήκευση αλλαγών",
    "Delete report": "Διαγραφή αναφοράς",
    "Delete report?": "Διαγραφή αναφοράς;",
    "No reports found.": "Δεν βρέθηκαν αναφορές.",
    "By": "Από",
    "Text": "Κείμενο",
    "Search groups...": "Αναζήτηση ομάδων..."
})

# Keep reverse map in sync for EL -> EN toggling
for _en, _el in TRANSLATIONS_EL.items():
    TRANSLATIONS_EN.setdefault(_el, _en)

# --- Fallback word-level translation (best-effort) ----------------------------
# This helps cover stray UI strings that weren't explicitly listed in TRANSLATIONS_EL.
# We keep it conservative and only apply it to plain text nodes (between > and <),
# not inside scripts/styles/attributes.

_WORD_MAP_EL = {
    "Theme": "Θέμα",
    "Language": "Γλώσσα",
    "Back": "Πίσω",
    "Home": "Αρχική",
    "Settings": "Ρυθμίσεις",
    "Search": "Αναζήτηση",
    "Save": "Αποθήκευση",
    "Cancel": "Ακύρωση",
    "Delete": "Διαγραφή",
    "Edit": "Επεξεργασία",
    "Upload": "Μεταφόρτωση",
    "Download": "Λήψη",
    "Send": "Αποστολή",
    "Open": "Άνοιγμα",
    "Close": "Κλείσιμο",
    "Friends": "Φίλοι",
    "Yes": "Ναι",
    "No": "Όχι",
    "Name": "Όνομα",
    "Type": "Τύπος",
    "Created": "Δημιουργήθηκε",
    "Status": "Κατάσταση",
    "Message": "Μήνυμα",
    "Subject": "Θέμα",
    "People": "Άτομα",
    "Online": "Σε σύνδεση",
    "Offline": "Εκτός σύνδεσης",
    "Now": "Τώρα",
    "Confirm": "Επιβεβαίωση",
    "Username": "Όνομα χρήστη",
    "Password": "Κωδικός",
    "Sign": "Σύνδεση",
    "In": "Είσοδος",
    "Request": "Αίτηση",
    "Access": "Πρόσβαση",
    "Profile": "Προφίλ",
    "Picture": "Εικόνα",
    "Remove": "Αφαίρεση",
    "Optional": "Προαιρετικό",
    "optional": "Προαιρετικό",
    "Details": "Λεπτομέρειες",
    "First": "Όνομα",
    "Last": "Επώνυμο",
    "Phone": "Τηλέφωνο",
    "Number": "Αριθμός",
    "City": "Πόλη",
    "State": "Νομός",
    "Country": "Χώρα",
    "Bio": "Βιογραφικό",
    "Nickname": "Ψευδώνυμο",
    "Open chats": "Ανοιχτές συνομιλίες",
    "Saved messages": "Αποθηκευμένα μηνύματα",
    "Pinned": "Καρφιτσωμένο",
    "Quick tips": "Γρήγορες συμβουλές",
    "Choose how you want to enter.": "Επιλέξτε πώς θέλετε να μπείτε.",
    "For existing users.": "Για υπάρχοντες χρήστες.",
    "Existing users only.": "Μόνο για υπάρχοντες χρήστες.",
    "New account requests require admin approval.": "Οι νέες αιτήσεις λογαριασμού απαιτούν έγκριση διαχειριστή.",
    "Confirm username": "Επιβεβαίωση ονόματος χρήστη",
    "Confirm username and password twice.": "Επιβεβαιώστε όνομα χρήστη και κωδικό δύο φορές.",
    "Send Request": "Αποστολή αίτησης",
    "Save profile": "Αποθήκευση προφίλ",
    "Profile Picture": "Φωτογραφία προφίλ",
    "Visible to logged-in users.": "Ορατό σε συνδεδεμένους χρήστες.",
    "Thank you. You may close this page.": "Ευχαριστούμε. Μπορείτε να κλείσετε αυτή τη σελίδα.",
    # --- Profiler / optional fields (full Greek translations) ---
    "Fill anything you want — all optional.": "Συμπληρώστε ό,τι θέλετε — όλα είναι προαιρετικά.",
    "Phone Number (optional)": "Τηλέφωνο (Προαιρετικό)",
    "Email (optional)": "Ηλ. ταχυδρομείο (Προαιρετικό)",
    "Car Model (optional)": "Μοντέλο Αυτοκινήτου (Προαιρετικό)",
    "License Plate (optional)": "Πινακίδα κυκλοφορίας (Προαιρετικό)",
    "ID Number (optional)": "Αριθμός ταυτότητας (Προαιρετικό)",
    "Height (cm) (optional)": "Ύψος (cm) (Προαιρετικό)",
    "Weight (kg) (optional)": "Βάρος (kg) (Προαιρετικό)",
    "Eye Color (optional)": "Χρώμα ματιών (Προαιρετικό)",
    "Hair Color (optional)": "Χρώμα μαλλιών (Προαιρετικό)",
    "Job (optional)": "Επάγγελμα (Προαιρετικό)",
    "Country (optional)": "Χώρα (Προαιρετικό)",
    "State (optional)": "Περιφέρεια (Προαιρετικό)",
    "Town (optional)": "Κωμόπολη/Πόλη (Προαιρετικό)",
    "Address (optional)": "Διεύθυνση (Προαιρετικό)",
    "Address": "Διεύθυνση",
    "Family Members (up to 10) (optional)": "Μέλη Οικογένειας (έως 10) (Προαιρετικό)",
    "Family Members": "Μέλη Οικογένειας",
    "Close Friends (up to 10) (optional)": "Κοντινοί φίλοι (έως 10) (Προαιρετικό)",
    "Close Friends": "Κοντινοί φίλοι",
    "Tip: one name per line (only first 10 saved).": "Συμβουλή: ένα όνομα ανά γραμμή (αποθηκεύονται μόνο τα πρώτα 10).",
    "One per line": "Ένα ανά γραμμή",
    "Delete this entry?": "Διαγραφή αυτής της καταχώρησης;",
    "Delete attachment?": "Διαγραφή συνημμένου;",
    "Car Model": "Μοντέλο Αυτοκινήτου",
    "Job": "Επάγγελμα",
    "Town": "Κωμόπολη/Πόλη",
    "Family Members (up to 10, one per line)": "Μέλη Οικογένειας (έως 10, ένα ανά γραμμή)",
    "Close Friends (up to 10, one per line)": "Κοντινοί φίλοι (έως 10, ένα ανά γραμμή)",

}

# Reverse map for the fallback translator (Greek -> English)
_WORD_MAP_EN = {v: k for k, v in _WORD_MAP_EL.items()}

_WORD_RE = re.compile(r"\b([A-Za-z][A-Za-z0-9']*)\b")

def _word_translate(s: str, mapping: dict) -> str:
    """_word_translate.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    s: Parameter.
    mapping: Parameter.

Returns:
    Varies.
"""
    def repl(m):
        """repl.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    m: Parameter.

Returns:
    Varies.
"""
        w = m.group(1)
        return mapping.get(w, w)
    return _WORD_RE.sub(repl, s)


_SIMPLE_WORD_EN_RE = re.compile(r"^[A-Za-z0-9]+$")
_SIMPLE_WORD_UNI_RE = re.compile(r"^[\w]+$", re.UNICODE)

_EL_PHRASE_KEYS: List[str] = []
_EN_PHRASE_KEYS: List[str] = []
_EL_WORD_RE = None
_EN_WORD_RE = None

def _compile_safe_phrase_maps():
    """Compile safe replacement helpers to avoid substring misspellings (e.g., Add -> Address)."""
    global _EL_PHRASE_KEYS, _EN_PHRASE_KEYS, _EL_WORD_RE, _EN_WORD_RE

    # English -> Greek
    el_word_keys = [k for k in TRANSLATIONS_EL.keys() if _SIMPLE_WORD_EN_RE.fullmatch(k or "")]
    el_phrase_keys = [k for k in TRANSLATIONS_EL.keys() if k not in el_word_keys]
    _EL_PHRASE_KEYS = sorted(el_phrase_keys, key=len, reverse=True)
    if el_word_keys:
        _EL_WORD_RE = re.compile(r"\b(" + "|".join(sorted(map(re.escape, el_word_keys), key=len, reverse=True)) + r")\b")
    else:
        _EL_WORD_RE = None

    # Greek -> English (reverse)
    en_word_keys = [k for k in TRANSLATIONS_EN.keys() if _SIMPLE_WORD_UNI_RE.fullmatch(k or "")]
    en_phrase_keys = [k for k in TRANSLATIONS_EN.keys() if k not in en_word_keys]
    _EN_PHRASE_KEYS = sorted(en_phrase_keys, key=len, reverse=True)
    if en_word_keys:
        _EN_WORD_RE = re.compile(r"\b(" + "|".join(sorted(map(re.escape, en_word_keys), key=len, reverse=True)) + r")\b", re.UNICODE)
    else:
        _EN_WORD_RE = None

def _apply_phrase_map(out: str, lang: str) -> str:
    """Apply phrase + word-key replacements safely, then the fallback word-map."""
    if lang == "el":
        for k in _EL_PHRASE_KEYS:
            out = out.replace(k, TRANSLATIONS_EL[k])
        if _EL_WORD_RE:
            out = _EL_WORD_RE.sub(lambda m: TRANSLATIONS_EL.get(m.group(1), m.group(1)), out)
        out = _word_translate(out, _WORD_MAP_EL)
        return out

    for k in _EN_PHRASE_KEYS:
        out = out.replace(k, TRANSLATIONS_EN[k])
    if _EN_WORD_RE:
        out = _EN_WORD_RE.sub(lambda m: TRANSLATIONS_EN.get(m.group(1), m.group(1)), out)
    out = _word_translate(out, _WORD_MAP_EN)
    return out

TRANSLATIONS_EL.update({
    "Subject": "Θέμα",
    "Report title, subject and text are required.": "Απαιτούνται τίτλος αναφοράς, θέμα και κείμενο.",
    "All report fields are required.": "Όλα τα πεδία αναφοράς είναι υποχρεωτικά."
})
TRANSLATIONS_EN.setdefault("Θέμα", "Subject")

# Compile once after all TRANSLATIONS_EL updates are done.
_compile_safe_phrase_maps()

_TEXT_NODE_RE = re.compile(r">([^<>]+)<")

def _translate_text_nodes(body: str, lang: str) -> str:
    """Translate only visible text nodes between > and < (best-effort).

    Strategy per text node:
      1) Apply explicit phrase replacements (TRANSLATIONS_EL / TRANSLATIONS_EN) sorted by length.
      2) Apply fallback word-level mapping (_WORD_MAP_EL / _WORD_MAP_EN).
    """
    def repl(m):
        """repl.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    m: Parameter.

Returns:
    Varies.
"""
        txt = m.group(1)

        # Skip Jinja placeholders / code-like segments
        if "{{" in txt or "{%" in txt:
            return ">" + txt + "<"
        if any(x in txt for x in ["document.", "function", "=>", "var ", "const "]):
            return ">" + txt + "<"

        out = txt

        if lang == "el":
            # Only bother if it looks like English text
            if any("a" <= ch.lower() <= "z" for ch in out):
                out = _apply_phrase_map(out, "el")
        else:
            # lang == "en"
            if any("\u0370" <= ch <= "\u03FF" for ch in out):
                out = _apply_phrase_map(out, "en")

        return ">" + out + "<"

    return _TEXT_NODE_RE.sub(repl, body)

# --- Attribute translation (title/placeholder/aria-label) ---------------------
# The HTML text-node translator does not touch attributes. That caused mixed EN/EL
# tooltips/placeholders (e.g., delivery ticks) in Greek mode.
_ATTR_RE = re.compile(r'\b(title|aria-label|placeholder|data-bs-original-title|data-bs-title|data-open|data-closed|alt)="([^"]*)"')

def _translate_common_attributes(body: str, lang: str) -> str:
    """Translate common UI attributes in rendered HTML (best-effort).

    We only touch a small, safe set of attributes:
      - title
      - aria-label
      - placeholder

    We intentionally skip values that contain 'ButSystem' to keep
    the brand label unchanged.
    """
    def _attr_repl(m):
        attr = m.group(1)
        val = m.group(2)

        # Skip empty / template-like
        if not val or "{{" in val or "{%" in val:
            return m.group(0)

        # Keep brand label
        if "ButSystem" in val:
            return m.group(0)

        out = val
        if lang == "el":
            if any("a" <= ch.lower() <= "z" for ch in out):
                out = _apply_phrase_map(out, "el")
        else:
            if any("\u0370" <= ch <= "\u03FF" for ch in out):
                out = _apply_phrase_map(out, "en")

        return f'{attr}="{out}"'

    return _ATTR_RE.sub(_attr_repl, body)

# -----------------------------------------------------------------------------

def get_lang() -> str:
    """get_lang.

Internal helper function.

This docstring was added automatically to improve maintainability.

Returns:
    Varies.
"""
    lang = session.get("lang", "en")
    return "el" if lang == "el" else "en"

@app.before_request
def _set_lang_on_g():
    """_set_lang_on_g.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    g.lang = get_lang()

@app.context_processor
def _inject_lang():
    """_inject_lang.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    return {
        "lang": getattr(g, "lang", "en"),
        "logo_light": LOGO_LIGHT_URL,
        "logo_dark": LOGO_DARK_URL,
        "csrf_token": getattr(g, "csrf_token", csrf_token()),
        "csp_nonce": getattr(g, "csp_nonce", ""),
        "credit_line": CREDIT_LINE if "CREDIT_LINE" in globals() else WATERMARK,
        "ENABLE_CALLS": ENABLE_CALLS,
    }

@app.route("/lang/toggle")
def toggle_language():
    """toggle_language.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    session["lang"] = "el" if get_lang() == "en" else "en"
    return redirect(request.referrer or (url_for("profiler") if is_logged_in() else url_for("index")))

def _(s: str) -> str:
    """Translate a short UI string based on session language."""
    if get_lang() == "el":
        return TRANSLATIONS_EL.get(s, s)
    return s

# Make _() available in all templates (optional direct use).
try:
    app.jinja_env.globals["_"] = _
except Exception:
    pass

@app.after_request
def _translate_html_response(resp):
    """Best-effort UI translation (EN ⇄ EL) applied only to visible text nodes.

    Goals:
      - Avoid breaking attributes/URLs (e.g., logo src) by never doing whole-document replaces.
      - Keep specific labels as requested:
          * Theme button text must stay exactly: 'Theme'
          * Language toggle button shows the target language:
              - English UI -> 'Ελληνικά'
              - Greek UI -> 'English'
    """
    try:
        lang = get_lang()
        if not resp.mimetype or "text/html" not in resp.mimetype:
            return resp

        body = resp.get_data(as_text=True)

        # Protect user-generated message bodies (DM + Group) from translation.
        _msg_store = []
        def _msg_hold(m):
            """_msg_hold.

Internal helper function.

This docstring was expanded to make future maintenance easier.

Args:
    m: Parameter.

Returns:
    Varies.
"""
            _msg_store.append(m.group(2))
            return m.group(1) + f"__MSG_{len(_msg_store)-1}__" + m.group(3)
        body = re.sub(r'(<span\s+class="msg-text"[^>]*>)([\s\S]*?)(</span>)', _msg_hold, body)


        # Protect brand/title/logo + special buttons from translation.
        # We protect by placeholdering the exact rendered text nodes.
        body = body.replace(">Theme<", ">__THEME_BTN__<")
        # Language toggle shows the *target* language:
        #   English UI -> 'Ελληνικά'
        #   Greek UI   -> 'English'
        body = body.replace(">English<", ">__LANG_TARGET_EN__<")
        body = body.replace(">Ελληνικά<", ">__LANG_TARGET_EL__<")
        body = body.replace(">ButSystem<", ">__BRAND__<")

        # Translate only visible text nodes.
        body = _translate_text_nodes(body, lang)
        body = _translate_common_attributes(body, lang)

        # Ensure html lang attribute matches.
        body = re.sub(r'<html\s+lang="[^"]*"', f'<html lang="{lang}"', body, flags=re.I)

        # Restore protected elements.
        body = body.replace(">__THEME_BTN__<", ">Theme<")
        body = body.replace(">__LANG_TARGET_EN__<", ">English<")
        body = body.replace(">__LANG_TARGET_EL__<", ">Ελληνικά<")
        body = body.replace(">__BRAND__<", ">ButSystem<")

        # Restore protected user message bodies (DM + Group) so placeholders never leak to UI.
        try:
            for i, _txt in enumerate(_msg_store):
                body = body.replace(f"__MSG_{i}__", _txt)
        except Exception:
            pass


        resp.set_data(body)
        return resp
    except Exception:
        return resp

def login_required(fn):
    """login_required.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    fn: Parameter.

Returns:
    Varies.
"""
    def wrapper(*args, **kwargs):
        """wrapper.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    *args: Parameter.
    **kwargs: Parameter.

Returns:
    Varies.
"""
        if not is_logged_in():
            return redirect(url_for("login", next=request.path))

        # Kick support: admin can invalidate sessions by setting users.logout_at
        try:
            u = current_user()
            login_at = session.get("login_at")
            if u and login_at:
                conn = db_connect()
                row = conn.execute("SELECT logout_at FROM users WHERE username=?", (u,)).fetchone()
                conn.close()
                if row and row["logout_at"] and row["logout_at"] > login_at:
                    session.pop("u", None)
                    session.pop("login_at", None)
                    flash("You were signed out by admin.")
                    return redirect(url_for("login"))
        except Exception:
            pass

        return fn(*args, **kwargs)
    wrapper.__name__ = fn.__name__
    return wrapper



def privacy_panic_active() -> bool:
    try:
        return float(session.get("privacy_panic_until") or 0) > time.time()
    except Exception:
        return False


@app.route("/privacy/panic", methods=["POST"])
@login_required
def privacy_panic():
    session.pop("privacy_panic_until", None)
    session.modified = True
    try:
        log_user_action("privacy_panic", detail="blur_sensitive_content", username=current_user())
    except Exception:
        pass
    if request.headers.get("X-Requested-With") == "XMLHttpRequest" or request.is_json:
        return jsonify({"ok": True, "reload": True})
    return redirect(request.referrer or url_for("chats"))


@app.route("/privacy/resume", methods=["POST"])
@login_required
def privacy_resume():
    session.pop("privacy_panic_until", None)
    session.modified = True
    try:
        log_user_action("privacy_resume", detail="show_sensitive_content", username=current_user())
    except Exception:
        pass
    if request.headers.get("X-Requested-With") == "XMLHttpRequest" or request.is_json:
        return jsonify({"ok": True, "reload": True})
    return redirect(request.referrer or url_for("chats"))

def guess_mime(filename: str) -> str:
    """guess_mime.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    filename: Parameter.

Returns:
    Varies.
"""
    mt, _ = mimetypes.guess_type(filename)
    return mt or "application/octet-stream"

# MIME / inline-preview safety helpers
_DANGEROUS_INLINE_MIMES = {
    "text/html",
    "application/xhtml+xml",
    "text/xml",
    "application/xml",
    "image/svg+xml",
}

_DANGEROUS_INLINE_EXTS = {".html", ".htm", ".xhtml", ".xml", ".svg"}

def is_inline_safe(mime: str, filename: str = "") -> bool:
    """Return True if we should allow inline rendering for this file.

    Rationale: inline-rendering active content (HTML/SVG/XML) on the main app
    origin enables stored XSS via user uploads. We therefore force download for
    risky types while preserving inline previews for common media.
    """
    mime = (mime or "application/octet-stream").lower().strip()
    ext = pathlib.Path(filename or "").suffix.lower()

    if mime in _DANGEROUS_INLINE_MIMES or ext in _DANGEROUS_INLINE_EXTS:
        return False

    if mime.startswith("image/"):
        # SVG handled above
        return True
    if mime.startswith("audio/") or mime.startswith("video/"):
        return True
    if mime in ("application/pdf", "text/plain"):
        return True

    return False

def ensure_profile_row(username: str):
    """ensure_profile_row.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    username: Parameter.

Returns:
    Varies.
"""
    conn = db_connect()
    row = conn.execute("SELECT username FROM profiles WHERE username=?", (username,)).fetchone()
    if not row:
        conn.execute("INSERT INTO profiles(username, updated_at) VALUES(?,?)", (username, now_z()))
        conn.commit()
    conn.close()


PROFILE_EXTRA_MAP = {
    "email": "email_enc",
    "phone": "phone_enc",
    "id_number": "id_number_enc",
    "tax_number": "tax_number_enc",
    "license_plate": "license_plate_enc",
    "car_model": "car_model_enc",
    "job": "job_enc",
    "town": "town_enc",
    "address": "address_enc",
    "family_members": "family_members_enc",
    "close_friends": "close_friends_enc",
    "height": "height_enc",
    "weight": "weight_enc",
    "hair_color": "hair_color_enc",
    "eye_color": "eye_color_enc",
    "city": "city_enc",
    "country": "country_enc",
    "state": "state_enc",
}


def get_profile(username: str) -> Dict[str, object]:
    """get_profile.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    username: Parameter.

Returns:
    Varies.
"""
    ensure_profile_row(username)
    conn = db_connect()
    row = conn.execute("SELECT * FROM profiles WHERE username=?", (username,)).fetchone()
    conn.close()

    prof = {
        "username": username,
        "nickname": username,
        "bio": "",
        "links": [],
        "has_pic": False,
        "pic_mime": None,
        # Optional (encrypted) fields
        "email": "",
        "phone": "",
        "id_number": "",
        "tax_number": "",
        "license_plate": "",
        "car_model": "",
        "job": "",
        "town": "",
        "address": "",
        "family_members": "",
        "close_friends": "",
        "height": "",
        "weight": "",
        "hair_color": "",
        "eye_color": "",
        "city": "",
        "country": "",
        "state": "",
    }
    if not row:
        return prof

    try:
        if row["nickname_enc"]:
            prof["nickname"] = aesgcm_decrypt_text(row["nickname_enc"])
    except Exception:
        pass
    try:
        if row["bio_enc"]:
            prof["bio"] = aesgcm_decrypt_text(row["bio_enc"])
    except Exception:
        pass
    try:
        if row["links_enc"]:
            prof["links"] = json.loads(aesgcm_decrypt_text(row["links_enc"]) or "[]")
    except Exception:
        pass

    # Optional fields (only if columns exist)
    try:
        keys = set(row.keys())
        for k, col in PROFILE_EXTRA_MAP.items():
            if col in keys and row[col]:
                try:
                    prof[k] = aesgcm_decrypt_text(row[col])
                except Exception:
                    pass
    except Exception:
        pass

    try:
        prof["has_pic"] = bool(row["pic_path"] and os.path.exists(row["pic_path"]))
    except Exception:
        prof["has_pic"] = False
    try:
        prof["pic_mime"] = row["pic_mime"]
    except Exception:
        prof["pic_mime"] = None
    return prof


def set_profile(username: str, nickname: str, bio: str, links: List[str], extras: Optional[Dict[str, str]] = None):
    """set_profile.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    username: Parameter.
    nickname: Parameter.
    bio: Parameter.
    links: Parameter.
    extras: Parameter.

Returns:
    Varies.
"""
    ensure_profile_row(username)
    conn = db_connect()

    # Build a safe UPDATE that only touches columns that exist (older DBs)
    try:
        cols = [r[1] for r in conn.execute("PRAGMA table_info(profiles)").fetchall()]
    except Exception:
        cols = []

    set_parts = ["nickname_enc=?", "bio_enc=?", "links_enc=?"]
    params: List[object] = [
        aesgcm_encrypt_text(nickname),
        aesgcm_encrypt_text(bio),
        aesgcm_encrypt_text(json.dumps(links, ensure_ascii=False)),
    ]

    if extras:
        for k, v in extras.items():
            if v is None:
                v = ""
            col = PROFILE_EXTRA_MAP.get(k)
            if col and col in cols:
                set_parts.append(f"{col}=?")
                params.append(aesgcm_encrypt_text(str(v)))

    set_parts.append("updated_at=?")
    params.append(now_z())
    params.append(username)

    sql = f"UPDATE profiles SET {', '.join(set_parts)} WHERE username=?"
    conn.execute(sql, tuple(params))
    conn.commit()
    
    # Keep a Profiler entry automatically mirrored from "My Profile".
    try:
        profiler_sync_from_user_profile(username)
    except Exception:
        pass

    conn.close()

def set_profile_pic(username: str, file_stream, mime: str):
    """Store a user's profile picture on disk (plaintext).

    We keep profile pictures capped (PFP_MAX_BYTES) to avoid slow uploads and
    reduce risk/abuse.
    """
    ensure_profile_row(username)
    dst = os.path.join(PFP_DIR, f"{username}.bin")
    os.makedirs(os.path.dirname(dst), exist_ok=True)

    total = 0
    try:
        try:
            file_stream.seek(0)
        except Exception:
            pass
        with open(dst, "wb") as out:
            while True:
                chunk = file_stream.read(1024 * 1024)
                if not chunk:
                    break
                total += len(chunk)
                if total > PFP_MAX_BYTES:
                    raise ValueError("pfp_too_large")
                out.write(chunk)
    except Exception:
        # Cleanup partial file on failure.
        try:
            os.remove(dst)
        except Exception:
            pass
        raise

    conn = db_connect()
    conn.execute(
        "UPDATE profiles SET pic_path=?, pic_mime=?, updated_at=? WHERE username=?",
        (dst, mime, now_z(), username),
    )
    conn.commit()
    conn.close()


def remove_profile_pic(username: str):
    """remove_profile_pic.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    username: Parameter.

Returns:
    Varies.
"""
    ensure_profile_row(username)
    conn = db_connect()
    row = conn.execute("SELECT pic_path FROM profiles WHERE username=?", (username,)).fetchone()
    if row and row["pic_path"] and os.path.exists(row["pic_path"]):
        try:
            os.remove(row["pic_path"])
        except Exception:
            pass
    conn.execute("UPDATE profiles SET pic_path=NULL, pic_mime=NULL, updated_at=? WHERE username=?",
                 (now_z(), username))
    conn.commit()
    conn.close()

def user_root(username: str) -> str:
    """user_root.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    username: Parameter.

Returns:
    Varies.
"""
    p = os.path.join(STORAGE_DIR, username)
    os.makedirs(p, exist_ok=True)
    return p

def safe_relpath(p: str) -> str:
    """safe_relpath.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    p: Parameter.

Returns:
    Varies.
"""
    p = (p or "").replace("\\", "/").strip()
    if p in ("", ".", "/"):
        return ""
    p = p.lstrip("/")
    parts = []
    for part in p.split("/"):
        if part in ("", "."):
            continue
        if part == "..":
            raise ValueError("Path traversal")
        parts.append(part)
    return "/".join(parts)

def abs_user_path(username: str, rel: str) -> str:
    """Resolve a vault path and prevent traversal through ``..`` or symlinks."""
    rel = safe_relpath(rel)
    root = user_root(username)
    root_real = os.path.realpath(root)
    ap = os.path.realpath(os.path.join(root_real, rel))
    if not (ap == root_real or ap.startswith(root_real + os.sep)):
        raise ValueError("Bad path")
    return ap



def fast_save(file_storage, dest_path: str, bufsize: int = 64 * 1024 * 1024):
    # Fast chunked saving for large uploads.
    # Bigger buffer + buffered writer improves throughput on many devices.
    """fast_save.

Route handler or application helper.

This docstring was expanded to make future maintenance easier.

Args:
    file_storage: Parameter.
    dest_path: Parameter.
    bufsize: Parameter.

Returns:
    Varies.
"""
    # Fast chunked saving for large uploads.
    # Bigger buffer + buffered writer improves throughput on many devices.
    try:
        file_storage.stream.seek(0)
    except Exception:
        pass
    os.makedirs(os.path.dirname(dest_path), exist_ok=True)
    with open(dest_path, "wb", buffering=bufsize) as out:
        shutil.copyfileobj(file_storage.stream, out, length=bufsize)

def human_size(n: int) -> str:
    """human_size.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    n: Parameter.

Returns:
    Varies.
"""
    units = ["B", "KB", "MB", "GB", "TB"]
    x = float(n)
    for u in units:
        if x < 1024.0 or u == units[-1]:
            return f"{x:.1f} {u}" if u != "B" else f"{int(x)} {u}"
        x /= 1024.0
    return f"{n} B"



# ---------------------------
# Admin helpers / kick support
# ---------------------------


def _client_ip() -> str:
    """Real client IP with anti-spoofing.

    We only trust forwarded headers when the request comes from loopback
    (i.e., a local reverse-proxy like cloudflared/tor on the SAME device).
    """
    ra = (request.remote_addr or "?").strip()
    try:
        if not _is_loopback(ra):
            return ra

        # If loopback, allow reverse-proxy headers (cloudflared commonly sets one of these)
        for h in ("CF-Connecting-IP", "X-Real-IP"):
            v = (request.headers.get(h) or "").strip()
            if v:
                return v.split(",")[0].strip()
        xff = (request.headers.get("X-Forwarded-For") or "").strip()
        if xff:
            return xff.split(",")[0].strip()
    except Exception:
        pass
    return ra

def _is_loopback(ip: str) -> bool:
    """_is_loopback.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    ip: Parameter.

Returns:
    Varies.
"""
    ip = (ip or "").strip()
    return ip == "::1" or ip == "0:0:0:0:0:0:0:1" or ip.startswith("127.")

def _is_local_admin_request() -> bool:
    """Allow admin ONLY from the host device.

    Rules:
    - Host header must be local (localhost / loopback / this device LAN IP)
    - Client IP must also be local (loopback / this device LAN IP)

    This blocks remote admin usage through LAN peers, cloudflared, Tor, etc.
    """
    try:
        host = (request.host or "").strip()
        host_only = host.split(",")[0].strip()
        host_only = host_only.split(":")[0].strip().strip("[]").lower()

        # Collect IPs that belong to THIS device (best-effort).
        server_ips = {"127.0.0.1", "::1", "0:0:0:0:0:0:0:1"}
        try:
            lip = local_ip()
            if lip:
                server_ips.add(lip.strip())
        except Exception:
            pass

        client = _client_ip()
        # Host must be local-ish, and client must be one of our own IPs.
        host_ok = (host_only in {"localhost"} or host_only in {ip.strip("[]").lower() for ip in server_ips})
        return host_ok and (client in server_ips or _is_loopback(client))
    except Exception:
        return False

def user_is_admin(username: Optional[str]) -> bool:
    """user_is_admin.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    username: Parameter.

Returns:
    Varies.
"""
    if not username:
        return False
    try:
        conn = db_connect()
        row = conn.execute("SELECT is_admin, admin_device_id FROM users WHERE username=?", (username,)).fetchone()
        conn.close()
        if not row or int(row["is_admin"]) != 1:
            return False
        # Admin is bound to device id. If DB is copied elsewhere, admin won't work.
        bound = (row["admin_device_id"] or "").strip()
        if bound and bound != DEVICE_ID:
            return False
        return True
    except Exception:
        return False

def require_admin():
    # Admin only (device-bound via admin_device_id). Admin can use Local/LAN/Cloudflared/Tor links.
    """require_admin.

Admin-only route handler.

This docstring was expanded to make future maintenance easier.

Returns:
    Varies.
"""
    # Admin only (device-bound via admin_device_id). Admin can use Local/LAN/Cloudflared/Tor links.
    if not user_is_admin(current_user()):
        abort(403)


def downloads_dir() -> str:
    '''
    Best-effort Android/Termux downloads directory.
    - Termux: ~/storage/downloads (requires termux-setup-storage)
    - Android common: /storage/emulated/0/Download
    - Fallback: Homework/ButSystem/ (or internal if storage permission missing)
    '''
    cand = os.path.join(HOME, "storage", "downloads")
    if os.path.isdir(cand):
        return cand
    cand = "/storage/emulated/0/Download"
    if os.path.isdir(cand):
        return cand
    return BASE_DIR

def is_encrypted_file(path: str) -> bool:
    """is_encrypted_file.

Internal helper function.

This docstring was added automatically to improve maintainability.

Args:
    path: Parameter.

Returns:
    Varies.
"""
    try:
        with open(path, "rb") as f:
            return f.read(len(MAGIC)) == MAGIC
    except Exception:
        return False

# ---------------------------
# UI (lavender/purple/blue/black + light theme)
# ---------------------------

BUT_CSS = r"""
:root{
  /* Palette synced (approx) from style.css */
  --bg:#000000;                               /* --nm-abyss-blue */
  --panel:#0e0d18;                            /* --nm-menu-solid */
  --panel2:rgba(18, 18, 30, 0.52);            /* --nm-container */
  --nav: #0b0a12;                             /* --nm-nav-solid */
  --border:rgba(205, 147, 255, 0.50);         /* --nm-border */
  --text:rgba(255, 255, 255, 0.92);           /* --nm-text */
  --muted:rgba(255, 255, 255, 0.74);          /* --nm-text-muted */
  --accent:#cd93ff;                           /* --nm-accent */
  --accent-hover:#e2c1ff;                     /* --nm-accent-hover */
  --danger:#ff6b6b;                           /* --nm-danger */
  --success:#51cf66;                          /* --nm-success */
  --warning:#ffd43b;                          /* --nm-warning */
  --text-on-accent:#0b0a12;                   /* --nm-text-on-accent */
  --shadow: 0 18px 50px rgba(0,0,0,0.42);     /* --shadow-elev-2 */
  --radius: 22px;                             /* --radius-lg */

  /* App font */
  --app-font: system-ui, -apple-system, "Segoe UI", Roboto, "Noto Sans", "Helvetica Neue", Arial, "Apple Color Emoji","Segoe UI Emoji";

  /* Chat bubbles */
  --bubble-me: var(--accent);
  --bubble-them: rgba(14, 14, 24, 0.58);      /* --nm-dark */
  --bubble-me-text: var(--text-on-accent);
  --bubble-them-text: var(--text);

  /* Burger icon */
  --burger:#ffffff;
  --burger-bg:#000000;
  --toggler-icon: url("data:image/svg+xml,%3csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 30 30'%3e%3cpath stroke='%23ffffff' stroke-linecap='round' stroke-miterlimit='10' stroke-width='2' d='M4 7h22M4 15h22M4 23h22'/%3e%3c/svg%3e");
}

.light-theme{
  /* Light theme values from style.css */
  --bg:#ffffff;                               /* --nm-abyss-blue */
  --panel:#ffffff;                            /* --nm-menu-solid */
  --panel2:rgba(255, 255, 255, 0.62);         /* --nm-container */
  --nav:#ffffff;                              /* --nm-nav-solid */
  --border:rgba(123, 31, 162, 0.35);          /* --nm-border */
  --text:rgba(10, 10, 18, 0.92);              /* --nm-text */
  --muted:rgba(10, 10, 18, 0.70);             /* --nm-text-muted */
  --accent:#7b1fa2;                           /* --nm-accent */
  --accent-hover:#9c27b0;                     /* --nm-accent-hover */
  --danger:#d6336c;                           /* --nm-danger */
  --success:#2f9e44;                          /* --nm-success */
  --warning:#f59f00;                          /* --nm-warning */
  --text-on-accent:rgba(255, 255, 255, 0.96); /* --nm-text-on-accent */
  --shadow: 0 18px 50px rgba(0,0,0,0.16);     /* --shadow-elev-2 */
  --radius: 22px;

  --bubble-me: var(--accent);
  --bubble-them: rgba(255, 255, 255, 0.70);   /* --nm-dark */
  --bubble-me-text: var(--text-on-accent);
  --bubble-them-text: var(--text);

  --burger:#111111;
  --burger-bg:#ffffff;
  --toggler-icon: url("data:image/svg+xml,%3csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 30 30'%3e%3cpath stroke='%23111111' stroke-linecap='round' stroke-miterlimit='10' stroke-width='2' d='M4 7h22M4 15h22M4 23h22'/%3e%3c/svg%3e");
}

html,body{height:100%;min-height:100%;overflow-x:hidden;}
html{-webkit-text-size-adjust:100%; text-size-adjust:100%;}
body{
  margin:0;
  min-height: var(--app-height, 100vh);
  background: var(--bg);
  color: var(--text);
  font-family: var(--app-font);
  padding-bottom: env(safe-area-inset-bottom);
  caret-color: var(--accent);
}
@supports (-webkit-touch-callout: none){
  html, body{ min-height: -webkit-fill-available; }
  body{ min-height: var(--app-height, -webkit-fill-available); }
}

/* Chat mode: prevent whole page scrolling; only messages scroll */
body.chat-mode{ height: var(--app-height, 100dvh); min-height: var(--app-height, 100dvh); overflow:hidden; display:flex; flex-direction:column; }
main.chat-main{ flex:1 1 auto; overflow:hidden; padding:0; }
.chat-page{ height:100%; display:flex; flex-direction:column; }
.chat-top{ flex:0 0 auto; padding: 12px 12px 0 12px; }
.chat-messages{ flex:1 1 auto; overflow:auto; padding: 12px; }
.chat-composer{ flex:0 0 auto; padding: 10px; border-top:1px solid var(--border); background: var(--bg); padding-bottom: calc(10px + env(safe-area-inset-bottom)); }
.composer-actions{
  display:flex;
  align-items:center;
  gap: .45rem;
  flex-wrap: nowrap;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  padding-bottom: 2px;
}
.composer-actions::-webkit-scrollbar{ display:none; }
.composer-status{ min-height: 1em; }

.composer-row{
  display:flex;
  align-items:flex-end;
  gap:.45rem;
  flex-wrap:nowrap;
}
.composer-row .msg-input{
  flex:1 1 auto;
  min-width:0;
}
.gif-text-btn{
  padding: .25rem .55rem;
  font-weight:800;
  letter-spacing:.02em;
}
.dm-ticks{
  margin-left:.35rem;
  font-size:.85em;
  opacity:.85;
  user-select:none;
}
.dm-ticks.delivered{ opacity:.9; }
.dm-ticks.seen{ color: var(--accent); opacity:1; }

/* Composer controls */
.file-hidden{
  position:absolute !important;
  width:1px !important;
  height:1px !important;
  padding:0 !important;
  margin:-1px !important;
  overflow:hidden !important;
  clip:rect(0,0,0,0) !important;
  white-space:nowrap !important;
  border:0 !important;
  opacity:0 !important;
}
.icon-only{
  padding: .29rem .48rem !important;
  line-height: 1 !important;
  display:inline-flex !important;
  align-items:center !important;
  justify-content:center !important;
  gap:0 !important;
}
.msg-input{
  resize:none !important;
  overflow:hidden !important;
  min-height: 34px;
  max-height: 160px;
}
.btn-send{
  padding: .36rem .59rem !important;
  line-height: 1 !important;
  display:inline-flex !important;
  align-items:center !important;
  justify-content:center !important;
  border-radius: 16px !important;
}
.btn-chat-top{
  padding: .3rem .6rem !important;
  font-size: .8rem !important;
  line-height: 1.1 !important;
}
a{color:var(--accent); text-decoration:none;}
a:visited{color:var(--accent);}
a:hover{color:var(--accent-hover);}
::selection{ background: rgba(205,147,255,0.35); color: var(--text); }

.navbar{
  background: var(--nav) !important;
  border-bottom:1px solid var(--border);
  /* 10% smaller top nav everywhere */
  --bs-navbar-padding-y: .45rem;
  --bs-navbar-padding-x: 1rem;
  font-size: 0.9rem;
  padding-left: env(safe-area-inset-left);
  padding-right: env(safe-area-inset-right);
}
.navbar .navbar-brand, .navbar .nav-link{ color: var(--text) !important; }
.navbar .nav-link:hover{ color: var(--accent-hover) !important; }
/* Fix: burger menu dropdown should never be transparent */
.navbar .navbar-collapse{
  background: var(--nav) !important;
}
@media (max-width: 991.98px){
  .navbar .navbar-collapse{
    margin-top: .6rem;
    padding: .75rem;
    border: 1px solid var(--border);
    border-radius: 18px;
    box-shadow: var(--shadow);
  }
}
.brand{letter-spacing:.12em; font-weight:900; text-transform:uppercase;}

.brand-logo{height:25px;width:25px;border-radius:10px;object-fit:cover;box-shadow:0 8px 22px rgba(0,0,0,.25);}

/* --- Top bar: keep Theme + Language outside burger menu and fit on one line --- */
.navbar .container-fluid{
  padding-left: .55rem !important;
  padding-right: .55rem !important;
}
.nav-top-controls .btn{
  padding: .28rem .55rem !important;
  border-radius: 14px;
  line-height: 1.05;
}
.nav-top-controls{
  flex: 0 0 auto;
}

/* Keep brand + controls on one line; prevent wrap/overflow on small screens */
.navbar .navbar-brand{ min-width: 0; }
.navbar .navbar-brand span{ white-space: nowrap; }
.nav-top-controls{ white-space: nowrap; }
.lang-toggle{ white-space: nowrap; }
.lang-toggle.lang-long{ font-size: .82rem; padding: .24rem .45rem !important; }
@media (max-width: 420px){
  .lang-toggle.lang-long{ font-size: .78rem; padding: .22rem .38rem !important; }
}

@media (max-width: 520px){
  .navbar .navbar-brand span{
    max-width: 46vw;
    overflow: hidden;
    text-overflow: ellipsis;
    display: inline-block;
    vertical-align: bottom;
  }
}
@media (max-width: 380px){
  .nav-top-controls .btn{
    padding: .22rem .42rem !important;
    font-size: .85rem;
  }
  .navbar-toggler{
    padding: .26rem .44rem !important;
  }
}



@media (max-width: 480px){
  .navbar{
    --bs-navbar-padding-y: .26rem;
    font-size: .86rem;
  }
  .brand-logo{height:22px;width:22px;border-radius:8px;}
  .navbar .navbar-brand{ padding-top:.1rem; padding-bottom:.1rem; }
  .nav-top-controls .btn{
    padding: .20rem .42rem !important;
    font-size: .84rem;
  }
  .navbar-toggler{ padding: .22rem .40rem !important; }
}
@media (max-width: 360px){
  .navbar .navbar-brand span{ display:none; }
}
.card-soft{
  background: var(--panel);
  border:1px solid var(--border);
  box-shadow: var(--shadow);
  border-radius: var(--radius);
}



/* Palette-friendly notice (replaces Bootstrap's bright yellow warning in our app UI) */
.alert-notice{
  background: rgba(205, 147, 255, 0.12) !important;
  border: 1px solid rgba(205, 147, 255, 0.38) !important;
  color: var(--text) !important;
  border-radius: 16px !important;
  box-shadow: none !important;
}
.light-theme .alert-notice{
  background: rgba(123, 31, 162, 0.10) !important;
  border-color: rgba(123, 31, 162, 0.28) !important;
  color: var(--text) !important;
}
.alert-notice a{ color: var(--accent) !important; }
.alert-notice ul{ margin-bottom:0; }
.small-muted{color:var(--muted);}
.badge-soft{
  background: var(--panel2);
  border:1px solid var(--border);
  color: var(--accent);
  font-weight:800;
}

.btn{border-radius: 14px;}
.btn-ghost{
  background: var(--panel2);
  border: 2px solid var(--border);
  color: var(--text);
  font-weight:800;
}
.btn-ghost:hover{background: var(--panel); border-color: var(--accent-hover); color: var(--accent-hover);}
.btn-ghost.active{background: var(--accent); border-color: var(--accent); color: var(--text-on-accent);}

.btn-accent{
  background: var(--accent);
  border: 2px solid var(--accent);
  color: var(--text-on-accent);
  font-weight:900;
}
.btn-accent:hover{
  background: var(--accent-hover);
  border-color: var(--accent-hover);
  color: var(--text-on-accent);
}
.btn-accent:active{filter: brightness(0.95);}

.form-control, .form-select{
  background: var(--panel2);
  border:1px solid var(--border);
  color: var(--text);
  border-radius: 14px;
}
.form-control:focus, .form-select:focus{ border-color: var(--accent); box-shadow: none; }
.form-label{color: var(--muted);}
hr{border-color: var(--border);}

/* Mobile: prevent iOS zoom-on-focus by keeping inputs >=16px */
@media (max-width: 991.98px){
  input.form-control, textarea.form-control, select.form-select{ font-size: 16px; }
}
/* Better tap behavior across Android/iOS/desktop */
.btn, .nav-link, summary, .pfp-clickable{ touch-action: manipulation; -webkit-tap-highlight-color: transparent; }

/* Flash messages */
.flash{
  background: var(--panel2);
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: 10px 12px;
}

/* Bootstrap close button (theme-aware) */
.btn-close{ filter: invert(1); opacity: .9; }
.light-theme .btn-close{ filter: invert(0); }

/* iOS/Safari autofill can override dark colors */
input:-webkit-autofill,
textarea:-webkit-autofill,
select:-webkit-autofill{
  -webkit-text-fill-color: var(--text) !important;
  box-shadow: 0 0 0px 1000px var(--panel2) inset !important;
  transition: background-color 9999s ease-in-out 0s;
}


.avatar{ width:32px;height:32px;border-radius:10px;border:1px solid var(--border); object-fit:cover; }
.kbd{
  border:1px solid var(--border);
  background: var(--panel2);
  padding:2px 6px;
  border-radius:8px;
  font-size:.78rem;
  color:var(--muted);
}

/* --- Chat layout --- */
.chat-shell{display:flex; gap: 16px; align-items:stretch;}
.chat-list{width: 320px; max-width: 100%;}
@media (max-width: 991px){
  .chat-shell{flex-direction:column;}
  .chat-list{width:100%;}
}
.chat-thread{flex:1; min-height: 56vh;}

.msg-row{display:flex; flex-direction:column; gap: 2px; margin-bottom: 10px;}
.msg-row.me{align-items:flex-end;}
.msg-row.them{align-items:flex-start;}

.bubble{
  display:inline-block;
  width:auto;
  max-width: 86%;
  padding: .28rem .62rem;
  border-radius: 18px;
  white-space: normal;
  word-break: break-word;
  line-height: 1.35;
}
.bubble.me{
  background: var(--bubble-me);
  color: var(--bubble-me-text);
  border: 1px solid var(--border);
  border-bottom-right-radius: 6px;
}
.bubble.them{
  background: var(--bubble-them);
  color: var(--bubble-them-text);
  border: 1px solid var(--border);
  border-bottom-left-radius: 6px;
}
.msg-meta{font-size:.78rem; color: var(--muted);}

.msg-text{ white-space: pre-wrap; }

/* --- Typeahead suggestions --- */
.suggest-wrap{position:relative;}
.suggest-list{
  position:absolute;
  top: calc(100% + 6px);
  left:0; right:0;
  background: var(--panel);
  border:1px solid var(--border);
  border-radius: 14px;
  box-shadow: var(--shadow);
  z-index: 2000;
  overflow:hidden;
  display:none;
}
.suggest-item{
  display:flex;
  align-items:center;
  justify-content:space-between;
  gap: 10px;
  padding: 10px 12px;
  color: var(--text);
  border-bottom:1px solid var(--border);
}
.suggest-item:last-child{border-bottom:none;}
.suggest-item:hover{ background: var(--panel2); color: var(--accent-hover); }
.suggest-left{display:flex; align-items:center; gap:8px; min-width:0;}
.suggest-name{font-weight:900; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;}

/* --- Tables --- */
.table{
  color: var(--text);
  --bs-table-bg: var(--panel);
  --bs-table-striped-bg: var(--panel2);
  --bs-table-border-color: var(--border);
}
.table thead th{color: var(--muted); border-color: var(--border);}
.table td, .table th{border-color: var(--border);}

/* Offcanvas */
.offcanvas{
  background: var(--panel);
  color: var(--text);
  border-left: 1px solid var(--border);
}

.user-item{
  display:flex;
  align-items:center;
  gap:12px;
  padding:10px 12px;
  border:1px solid var(--border);
  border-radius: 16px;
  background: var(--panel);
}
.user-item + .user-item{ margin-top: 10px; }

.avatar-wrap{ width:42px; height:42px; flex:0 0 42px; }
.avatar-img{
  width:42px; height:42px; border-radius: 14px;
  object-fit: cover;
  border: 1px solid var(--border);
  background: var(--panel2);
}
.avatar-fallback{
  width:42px; height:42px; border-radius: 14px;
  display:flex; align-items:center; justify-content:center;
  background: var(--panel2);
  border: 1px solid var(--border);
  color: var(--text);
  font-size: 18px;
}

.pill{
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: var(--panel2);
  font-size: 12px;
  color: var(--text);
  white-space: nowrap;
}
.pill.online{ border-color: var(--success); }
.pill.offline{ border-color: var(--border); color: var(--muted); }

.read-box{
  background: var(--panel2);
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: .75rem .85rem;
  color: var(--text);
  white-space: pre-wrap;
}

.user-item.active{border-color: var(--accent); background: var(--panel2);}

/* Burger icon */
.navbar-toggler{
  border:1px solid var(--border);
  background: var(--burger-bg) !important;
  border-radius: 14px;
}
.navbar-toggler:focus{ box-shadow: 0 0 0 .2rem rgba(120,120,255,0.18); }

.navbar-toggler-icon{
  background-image: var(--toggler-icon) !important;
  background-size: 1.45em 1.45em;
}


/* Chat bubble media sizing */
.bubble audio{ width: 220px; max-width: 100%; height: 34px; }
.bubble video, .bubble img{ max-width: 100%; border-radius: 14px; display:block; }
/* Keep media bubbles from becoming huge on mobile */
.bubble img{ max-width: 260px; max-height: 340px; object-fit: cover; }
.bubble video{ max-width: 260px; max-height: 420px; }

/* GIF picker */
.gif-grid{ display:grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
@media (min-width: 768px){ .gif-grid{ grid-template-columns: repeat(4, 1fr); } }
.gif-item{ border:0; padding:0; background:transparent; border-radius: 14px; overflow:hidden; }
.gif-item img{ width:100%; height: 120px; object-fit: cover; display:block; }
.bubble .file-chip{
  display:inline-flex; align-items:center; gap:8px;
  padding:6px 10px; border-radius:999px;
  border:1px solid var(--border); background: rgba(255,255,255,0.08);
  text-decoration:none; color: inherit; font-weight: 600;
}
.light-theme .bubble .file-chip{ background: rgba(0,0,0,0.06); }

/* Long-press actions */
#actionSheet{
  position:fixed; inset:0; display:none;
  background: rgba(0,0,0,0.55);
  z-index: 5000;
  align-items:flex-end; justify-content:center;
  padding: 14px;
  padding-bottom: calc(14px + env(safe-area-inset-bottom));
}
.light-theme #actionSheet{ background: rgba(255,255,255,0.60); }
#actionSheet .sheet{
  width: min(520px, 100%);
  background: var(--panel);
  border: 1px solid var(--border);
  border-radius: 18px;
  padding: 10px;
  box-shadow: var(--shadow);
}
#actionSheet .sheet button{
  width:100%;
  padding: 12px 14px;
  border-radius: 14px;
  border: 1px solid var(--border);
  background: var(--panel2);
  color: var(--text);
  font-weight: 700;
}
#actionSheet .sheet button + button{ margin-top: 8px; }
#actionSheet .sheet .danger{ border-color: rgba(255,107,107,0.6); }
#actionSheet .sheet .closex{ background: transparent; border:none; color: var(--muted); font-weight: 600; padding: 8px; }

/* Bootstrap component visibility fixes */
.navbar-toggler{ border-color: var(--border) !important; }
.navbar-toggler:focus{ box-shadow:none !important; }
.form-control::placeholder{ color: var(--muted); opacity: .85; }
.form-control:disabled, .form-select:disabled{ opacity:.85; }

.dropdown-menu{
  background: var(--panel) !important;
  border: 1px solid var(--border) !important;
  box-shadow: var(--shadow);
}
.dropdown-item{ color: var(--text) !important; }
.dropdown-item:hover, .dropdown-item:focus{ background: var(--panel2) !important; color: var(--text) !important; }

.modal-content{
  background: var(--panel) !important;
  color: var(--text) !important;
  border: 1px solid var(--border) !important;
}
.modal-header, .modal-footer{ border-color: var(--border) !important; }

.list-group-item{
  background: var(--panel2) !important;
  border-color: var(--border) !important;
  color: var(--text) !important;
}
.card{
  background: var(--panel) !important;
  border: 1px solid var(--border) !important;
  color: var(--text) !important;
}
.card-header{ border-color: var(--border) !important; }

.btn-outline-secondary{
  border-color: var(--border) !important;
  color: var(--text) !important;
}
.btn-outline-secondary:hover{ background: var(--panel2) !important; color: var(--text) !important; }

/* --- Fix: burger/toggler visibility across themes --- */
.navbar{
  --bs-navbar-toggler-icon-bg: var(--toggler-icon);
}
.navbar-toggler{
  background: var(--burger-bg) !important;
  border-color: var(--border) !important;
  color: var(--text) !important;
}
.navbar-toggler:hover{
  background: var(--burger-bg) !important;
  border-color: var(--accent-hover) !important;
}
.navbar-toggler-icon{
  background-image: var(--toggler-icon) !important;
  filter: none !important;
}

/* --- Fix: ensure Bootstrap table-dark respects theme vars --- */
.table-dark{
  --bs-table-bg: var(--panel) !important;
  --bs-table-striped-bg: var(--panel2) !important;
  --bs-table-border-color: var(--border) !important;
  --bs-table-color: var(--text) !important;
  color: var(--text) !important;
}
.table-dark th, .table-dark td{
  color: var(--text) !important;
  border-color: var(--border) !important;
}

/* --- Fix: text utility classes --- */
.text-muted{ color: var(--muted) !important; }
.text-dark{ color: var(--text) !important; }
.text-secondary{ color: var(--muted) !important; }

/* --- Back button --- */
.btn-back{
  width: 42px;
  height: 38px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 14px;
  font-weight: 900;
  line-height: 1;
}

/* --- Theme toggle button visibility (top-right square) --- */
#themeToggle, .theme-toggle, [data-theme-toggle]{
  background: var(--panel2) !important;
  border: 1px solid var(--border) !important;
  color: var(--text) !important;
}
#themeToggle:hover, .theme-toggle:hover, [data-theme-toggle]:hover{
  border-color: var(--accent-hover) !important;
}

/* --- Global text enforcement (dark=white, light=black via --text) --- */
body, h1,h2,h3,h4,h5,h6, p, span, div, small, strong, em, li, label, td, th, input, textarea, select, button{
  color: var(--text);
}
.light-theme body, .light-theme h1,.light-theme h2,.light-theme h3,.light-theme h4,.light-theme h5,.light-theme h6,
.light-theme p, .light-theme span, .light-theme div, .light-theme small, .light-theme strong, .light-theme em,
.light-theme li, .light-theme label, .light-theme td, .light-theme th,
.light-theme input, .light-theme textarea, .light-theme select, .light-theme button{
  color: var(--text);
}

/* --- Burger icon: force 3-line icon visibility and sizing --- */
.navbar-toggler{
  padding: .315rem .495rem !important;
}
.navbar-toggler-icon{
  width: 1.44em !important;
  height: 1.44em !important;
  background-image: var(--toggler-icon) !important;
  background-size: 100% 100% !important;
  background-repeat: no-repeat !important;
  background-position: center !important;
  opacity: 1 !important;
}


/* --- Fix: burger button colors + icon visibility (mobile navbar) --- */
.navbar-toggler{
  background: var(--panel2) !important;
  border: 2px solid var(--border) !important;
  border-radius: 14px;
}
.navbar-toggler:hover{
  background: var(--panel) !important;
  border-color: var(--accent-hover) !important;
}
.navbar-toggler:focus{ box-shadow:none !important; }

/* --- Fix: Bootstrap .table text colors in dark theme (Admin table etc.) --- */
.table{
  --bs-table-color: var(--text) !important;
  --bs-table-striped-color: var(--text) !important;
  --bs-table-hover-color: var(--text) !important;
  --bs-table-active-color: var(--text) !important;
}
.table>:not(caption)>*>*{
  color: var(--bs-table-color) !important;
}
.table thead th{
  color: var(--muted) !important;
}
.table .small-muted, .table td.small-muted, .table th.small-muted{
  color: var(--muted) !important;
}


.notif-badge{display:inline-flex;align-items:center;justify-content:center;min-width:1.4rem;height:1.4rem;padding:0 .35rem;border-radius:999px;background:var(--accent);color:var(--accentText);font-size:.75rem;line-height:1;font-weight:800;}


/* Optional section toggle (bullet button) */
details.opt-details > summary{ list-style:none; cursor:pointer; user-select:none; display:inline-flex; align-items:center;
  padding:.4rem .8rem; border:1px solid var(--border); border-radius:16px; background:rgba(255,255,255,0.03);
}
details.opt-details > summary::-webkit-details-marker{ display:none; }
details.opt-details[open] > summary{ background:rgba(255,255,255,0.06); }

/* Click-to-expand images */
.pfp-clickable{ cursor:pointer; }
.img-modal{ position:fixed; inset:0; display:none; align-items:center; justify-content:center;
  background:rgba(0,0,0,0.78); z-index: 2500; padding:18px;
}
.img-modal.open{ display:flex; }
.img-modal img{ max-width:92vw; max-height:90vh; border-radius:18px; border:1px solid var(--border); background:var(--panel); box-shadow: var(--shadow); }

/* Burger menu: 3 items per row on mobile */
@media (max-width: 991.98px){
  .navbar-nav.nav-grid{
    display:grid !important;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap:10px;
    margin-top:12px;
  }
  .navbar-nav.nav-grid .nav-item{ margin:0 !important; }
  .navbar-nav.nav-grid .nav-link{
    padding:.55rem .6rem;
    border:1px solid var(--border);
    border-radius:16px;
    text-align:center;
    background:rgba(255,255,255,0.03);
  }
}

/* --- Global responsive auto-resize (small screens) --- */
:root{ --navH: 72px; }
.navbar{ min-height: var(--navH); }
.nav-top-controls .btn{ min-width:44px; }
.lang-toggle{ width: 92px; text-align:center; white-space:nowrap; overflow:hidden; text-overflow:ellipsis;
  font-size: clamp(.72rem, 2.8vw, .92rem);
}
.navbar-nav .nav-link{
  font-size: clamp(.72rem, 2.6vw, .95rem);
  white-space:nowrap; overflow:hidden; text-overflow:ellipsis;
}
@media (max-width: 420px){
  :root{ --navH: 60px; }
  .navbar{ padding-top: 6px; padding-bottom: 6px; }
  .navbar .brand span{ font-size: 1.05rem; letter-spacing:.02em; }
  .brand-logo{ width:32px !important; height:32px !important; border-radius:12px !important; }
  .nav-top-controls{ gap:.4rem !important; }
}
@media (max-width: 576px){
  main.container{ padding-left: 12px !important; padding-right: 12px !important; }
  .card-soft{ border-radius: 22px; }
}
/* Panic privacy mode: hide sensitive details but keep navigation usable */
body.privacy-panic .panic-blurable{
  filter: blur(18px) saturate(.7) brightness(.28);
  transition: filter .2s ease, opacity .2s ease;
}
body.privacy-panic .panic-banner{ display:flex !important; }
.panic-banner{
  display:none;
  position:fixed;
  right:12px;
  bottom:calc(12px + env(safe-area-inset-bottom));
  z-index:2500;
  gap:.55rem;
  align-items:center;
  padding:.75rem .9rem;
  border:1px solid var(--border);
  border-radius:16px;
  background:rgba(8,11,16,.92);
  box-shadow:var(--shadow);
  max-width:min(92vw, 420px);
}
body.light-theme .panic-banner{ background:rgba(255,255,255,.94); }
.panic-banner .panic-text{ font-size:.92rem; color:var(--text); }


"""

TEMPLATES = {}

TEMPLATES["base.html"] = r"""
<!doctype html>
<html lang="{{ lang }}">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover"/>
  <meta name="format-detection" content="telephone=no,date=no,address=no,email=no"/>
  <meta name="apple-mobile-web-app-capable" content="yes"/>
  <meta name="mobile-web-app-capable" content="yes"/>
  <meta name="apple-mobile-web-app-status-bar-style" content="black-translucent"/>
  <meta name="theme-color" content="#0b0f14"/>
  <meta name="csrf-token" content="{{ csrf_token }}"/>
  <title>{{ title or "ButSystem" }}</title>
  <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
  <style>{{ but_css|safe }}</style>
</head>
<body data-ui-theme="{{ (user_prefs.ui_theme_key if user_prefs and user_prefs.ui_theme_key else 'default') }}" class="{% if request.endpoint in ['chat_with','group_chat','discussion'] %}chat-mode{% endif %}">
<nav class="navbar navbar-expand-lg sticky-top">
  <div class="container-fluid">
    <a class="navbar-brand brand d-flex align-items-center gap-2" href="https://ded-sec.space">
      <img id="brandLogo" data-logo class="brand-logo" src="{{ logo_dark }}" alt="logo"/>
      <span>ButSystem</span>
    </a>

    {% set hide_burger = request.endpoint in ['index','loading','login','signup'] %}

    <!-- Always-visible controls (outside the burger menu): Language + Burger -->
    <div class="d-flex align-items-center gap-2 ms-auto nav-top-controls">
      <a class="btn btn-ghost btn-sm lang-toggle {% if lang=='en' %}lang-long{% endif %}" href="{{ url_for('toggle_language') }}" title="{{ _('Language') }}" aria-label="{{ _('Language') }}">
        {{- "Ελληνικά" if lang=="en" else "English" -}}
      </a>
      {% if not hide_burger %}
      <button class="navbar-toggler" type="button" data-bs-toggle="collapse" data-bs-target="#navBut" aria-controls="navBut" aria-expanded="false" aria-label="{{ _('Menu') }}">
        <span class="navbar-toggler-icon"></span>
      </button>
      {% endif %}
    </div>

    {% if not hide_burger %}
    <div class="collapse navbar-collapse" id="navBut">
      <ul class="navbar-nav nav-grid me-auto mb-2 mb-lg-0">
        {% if user %}
          <li class="nav-item"><a class="nav-link" href="{{ url_for('profiler') }}">{{ _('Profiler') }}</a></li>
          {% if is_admin %}<li class="nav-item"><a class="nav-link" href="{{ url_for('bounty') }}">{{ _('Bounty') }}</a></li>{% endif %}
          <li class="nav-item"><a class="nav-link" href="{{ url_for('reports') }}">{{ _('Reports') }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('news') }}">{{ _("News") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('weather_page') }}">{{ _("Weather") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('groups') }}">{{ _("Groups") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('discussion') }}">{{ _('Discussion') }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('chats') }}">{{ _("Chats") }} {% if notifications and notifications.dm_total>0 %}<span class="notif-badge">{{ notifications.dm_total }}</span>{% endif %}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('stories') }}">{{ _('Stories') }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('live_locations') }}"><span>{{ _("Live Locations") }}</span></a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('face_detector_page') }}">{{ _("Face Detector") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('profile') }}">{{ _("My Profile") }}</a></li>
          {% if is_admin %}<li class="nav-item"><a class="nav-link" href="{{ url_for('admin_panel') }}">{{ _("Admin") }}</a></li>{% endif %}
          <li class="nav-item"><a class="nav-link" href="{{ url_for('settings_security') }}">{{ _("Settings") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="#" data-bs-toggle="offcanvas" data-bs-target="#helpCanvas">{{ _("Help") }}</a></li>
          <li class="nav-item"><a class="nav-link" href="{{ url_for('logout') }}">{{ _("Logout") }}</a></li>
        {% endif %}
      </ul>

      <div class="d-flex align-items-center gap-2 flex-wrap justify-content-end">
        {% if not user %}
          <a class="btn btn-ghost" href="{{ url_for('login') }}">{{ _("Login") }}</a>
          <a class="btn btn-accent" href="{{ url_for('signup') }}">{{ _("Request Access") }}</a>
        {% endif %}
      </div>
    </div>
    {% endif %}
  </div>
</nav>

{% if request.endpoint in ['chat_with','group_chat','discussion'] %}
<main class="chat-main">
{% else %}
<main class="container py-4">
{% endif %}
  {% with messages = get_flashed_messages() %}
    {% if messages %}
      <div class="flash mb-3">
        {% for m in messages %}<div>• {{ m }}</div>{% endfor %}
      </div>
    {% endif %}
  {% endwith %}

  {% block content %}{% endblock %}
  {% if request.endpoint not in ['chat_with','group_chat','discussion'] %}
  <hr class="mt-5"/>
  {% endif %}
</main>

<div class="panic-banner">
  <div class="panic-text">{{ _("Panic mode is active. Sensitive content is blurred until you resume.") }}</div>
  {% if user %}<button class="btn btn-sm btn-accent" type="button" id="resumePrivacyBtnInline">{{ _("Resume") }}</button>{% endif %}
</div>

<div class="offcanvas offcanvas-end" tabindex="-1" id="helpCanvas">
  <div class="offcanvas-header">
    <h5 class="offcanvas-title">{{ _("ButSystem Helper") }}</h5>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="{{ _('Close') }}"></button>
  </div>
  <div class="offcanvas-body">
    <div class="card-soft p-3">
      <div class="small-muted mb-2">{{ _("How to use ButSystem") }}</div>
      <div class="small-muted mb-3">{{ _("This guide explains every button and icon you see in the app.") }}</div>

      <div class="alert alert-notice small-muted" style="font-size:.92rem;">
        <div class="fw-bold mb-2">{{ _("Important notice") }}</div>
        <ul class="mb-0 ps-3">
          <li>{{ _("This system is NOT affiliated with police, military, or any government agency.") }}</li>
          <li>{{ _("It is for personal use only.") }}</li>
          <li>{{ _("Only create profiles for people who have given you explicit consent.") }}</li>
          <li>{{ _("Do not use this system for harassment, stalking, or any illegal activity.") }}</li>
          <li>{{ _("The creators and maintainers are not responsible for misuse.") }}</li>
        </ul>
      </div>

      <div class="fw-bold mb-2">{{ _("Top bar") }}</div>
      <ul class="small-muted">
        <li><span class="kbd">Settings → Appearance</span> <b>{{ _("Theme") }}</b> — {{ _("Choose dark/light mode and color style.") }}</li>
        <li><span class="kbd">English / Ελληνικά</span> <b>{{ _("Language") }}</b> — {{ _("Switch the interface language.") }}</li>
        <li><span class="kbd">☰</span> <b>{{ _("Menu") }}</b> — {{ _("Open the menu to navigate to all pages.") }}</li>
      </ul>

      <hr class="my-3"/>

      <div class="fw-bold mb-2">{{ _("Chats list") }}</div>
      <ul class="small-muted">
        <li><span class="kbd">📌</span> <b>{{ _("Saved messages") }}</b> — {{ _("Your private notes to yourself.") }}</li>
        <li><span class="kbd">🟢</span> {{ _("Online") }} / <span class="kbd">⚫</span> {{ _("Offline") }} — {{ _("User status.") }}</li>
        <li><b>{{ _("Search") }}</b> — {{ _("Type a username or nickname to filter the list.") }}</li>
        <li><b>{{ _("Open chat") }}</b> — {{ _("Tap a user to open a DM.") }}</li>
      </ul>

      <hr class="my-3"/>

      <div class="fw-bold mb-2">{{ _("Chat screen") }}</div>
      <ul class="small-muted">
<li><span class="kbd">➡️</span> <b>{{ _("Send") }}</b> — {{ _("Send the message.") }}</li>
        <li><span class="kbd">📎</span> <b>{{ _("Attach file") }}</b> — {{ _("Send a file in chat.") }}</li>
        <li><span class="kbd">🖼️ / GIF</span> <b>{{ _("GIFs") }}</b> — {{ _("Send an animated GIF.") }}</li>
        <li><span class="kbd">🎙️ → ⏹️</span> <b>{{ _("Voice message") }}</b> — {{ _("Record a voice message (tap again to stop).") }}</li>
        <li><span class="kbd">✏️</span> <b>{{ _("Edit message") }}</b> — {{ _("Edit your own message when available.") }}</li>
        <li><span class="kbd">🗑️</span> <b>{{ _("Delete") }}</b> — {{ _("Delete your own message.") }}</li>
        <li><span class="kbd">✔ / ✔✔</span> <b>{{ _("Sent / Delivered / Seen") }}</b> — {{ _("Delivery status.") }}</li>
      </ul>

      <hr class="my-3"/>
      <hr class="my-3"/>

<div class="fw-bold mb-2">{{ _("Groups") }}</div>
      <ul class="small-muted">
        <li><span class="kbd">👥</span> {{ _("Create group chats and manage members.") }}</li>
      </ul>

      <div class="fw-bold mb-2">{{ _("File Vault") }}</div>
      <ul class="small-muted">
        <li><span class="kbd">📁</span> <b>{{ _("Folder") }}</b> — {{ _("Open a folder.") }}</li>
        <li><span class="kbd">📄</span> <b>{{ _("File") }}</b> — {{ _("Download or open a file.") }}</li>
      </ul>

      <div class="fw-bold mb-2">{{ _("Live Locations") }}</div>
      <ul class="small-muted">
        <li><b>{{ _("Start sharing") }}</b> / <b>{{ _("Stop sharing") }}</b> — {{ _("Share your location with others. You can stop anytime.") }}</li>
        <li><b>{{ _("Refresh") }}</b> — {{ _("Update the list of people who are sharing.") }}</li>
      </ul>

      <div class="fw-bold mb-2">{{ _("My Profile") }}</div>
      <ul class="small-muted">
        <li><b>{{ _("Edit") }}</b> — {{ _("Update your nickname, bio, links, and picture.") }}</li>
        <li><span class="kbd">⬇️ / ⬆️</span> <b>{{ _("Optional fields") }}</b> — {{ _("Show or hide optional fields.") }}</li>
      </ul>

      <div class="fw-bold mb-2">Profiler</div>
      <ul class="small-muted">
        <li><b>{{ _("Create profile") }}</b> — {{ _("Create an encrypted Profiler entry.") }}</li>
        <li><b>{{ _("Export Profiles") }}</b> — {{ _("Download all Profiler entries as an export file.") }}</li>
        <li><b>{{ _("Combine Profiles") }}</b> — {{ _("Merge imported Profiler data into your local Profiler.") }}</li>
        <li><b>{{ _("Search") }}</b> + <b>{{ _("Go") }}</b> — {{ _("Search is done locally by decrypting entries in memory (still stored encrypted).") }}</li>
      </ul>

      <div class="fw-bold mb-2">{{ _("Settings & Security") }}</div>
      <ul class="small-muted">
        <li>{{ _("Change password, security questions (2FA), accent color, and font.") }}</li>
      </ul>

      {% if is_admin %}
      <div class="fw-bold mb-2">{{ _("Admin") }}</div>
      <ul class="small-muted mb-0">
        <li>{{ _("Approve accounts and manage users.") }} {{ _("Admins can also manage Profiler bounties from the Bounty page.") }}</li>
      </ul>
      {% else %}
      <div class="small-muted mb-0">{{ _("Admin options are visible only to admins.") }}</div>
      {% endif %}


<div class="fw-bold mb-2">{{ _("Stories") }}</div>
<ul class="small-muted">
  <li>{{ _("Upload up to 5 stories per day. Stories are visible for 24 hours.") }}</li>
  <li>{{ _("Users with stories show a purple ring on their profile picture.") }}</li>
  <li>{{ _("You can react with emoji/text — the reaction is sent in chat together with the story.") }}</li>
</ul>

<div class="fw-bold mb-2">{{ _("Device auto‑login") }}</div>
<ul class="small-muted">
  <li>{{ _("After you login once, the app can remember this device so you don’t need credentials next time.") }}</li>
  <li>{{ _("On a new server/device, you can request approval from an admin (admins are shown by name).") }}</li>
  <li>{{ _("If 2FA is enabled on your account, auto‑login is disabled and you must sign in normally.") }}</li>
</ul>


      <hr class="my-3"/>

      <div class="fw-bold mb-2">{{ _("Face Detector") }}</div>
      <ul class="small-muted">
        <li><b>{{ _("Face Detector") }}</b> — {{ _("Open the built-in camera or upload a photo/video to detect faces.") }}</li>
        <li>{{ _("Use the save button to store a captured result in your Downloads/ButSystem/Face Detector folder when available.") }}</li>
        <li>{{ _("The top bar theme button still switches only between dark and light. Extra style presets are available in Settings.") }}</li>
      </ul>

      <hr class="my-3"/>

      <div class="small-muted mb-2">{{ _("Privacy notes") }}</div>
      <ul class="small-muted mb-0">
        <li><b>{{ _("Text messages") }}</b> {{ _("are encrypted at rest.") }}</li>
        <li><b>{{ _("Profiler") }}</b> {{ _("entries are stored encrypted; optional data can be expanded/collapsed.") }}</li>
        <li><b>{{ _("Files/voice") }}</b> {{ _("are stored on your device (not encrypted) for speed and compatibility.") }}</li>
      </ul>
    </div>
  </div>
</div>

<div id="imgModal" class="img-modal" aria-hidden="true"><img id="imgModalImg" src="" alt=""/></div>
<script nonce="{{ csp_nonce }}"  src="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/js/bootstrap.bundle.min.js"></script>
<script nonce="{{ csp_nonce }}">
(function(){
  window.__butLogoDark = {{ logo_dark|tojson }};
  window.__butLogoLight = {{ logo_light|tojson }};
  const key = "but_theme_mode";
  function getSavedMode(){
    const raw = (localStorage.getItem(key) || "dark").toLowerCase();
    return (raw === "light" || raw === "dark" || raw === "system") ? raw : "dark";
  }
  function effectiveMode(mode){
    if(mode === "system"){
      try{
        return (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) ? "light" : "dark";
      }catch(e){ return "dark"; }
    }
    return mode === "light" ? "light" : "dark";
  }
  function apply(mode){
    const eff = effectiveMode(mode || getSavedMode());
    document.body.classList.toggle("light-theme", eff === "light");
    document.querySelectorAll('img[data-logo]').forEach(el => { el.src = (eff === 'light') ? window.__butLogoLight : window.__butLogoDark; });
  }
  function setMode(mode){
    const next = (mode === "light" || mode === "dark" || mode === "system") ? mode : "dark";
    localStorage.setItem(key, next);
    apply(next);
  }
  apply(getSavedMode());
  try{
    const mq = window.matchMedia ? window.matchMedia('(prefers-color-scheme: light)') : null;
    if(mq){
      const onChange = ()=>{ if(getSavedMode() === 'system') apply('system'); };
      if(mq.addEventListener) mq.addEventListener('change', onChange);
      else if(mq.addListener) mq.addListener(onChange);
    }
  }catch(e){}
  window.butSetThemeMode = setMode;
  window.butGetThemeMode = getSavedMode;
  window.butApplyTheme = apply;
})();
</script>

<script nonce="{{ csp_nonce }}">
(function(){
  // Convert UTC timestamps (data-utc) into the viewer's local time.
  // Works for server-rendered messages and newly appended AJAX messages.
  function fmt(utc){
    if(!utc) return "";
    try{
      const d = new Date(utc);
      if(isNaN(d.getTime())) return "";
      const now = new Date();
      const sameDay = (d.getFullYear()===now.getFullYear() && d.getMonth()===now.getMonth() && d.getDate()===now.getDate());
      return sameDay ? d.toLocaleTimeString([], {hour:"2-digit", minute:"2-digit"}) : d.toLocaleString([], {year:"numeric", month:"2-digit", day:"2-digit", hour:"2-digit", minute:"2-digit"});
    }catch(e){ return ""; }
  }
  window.butFormatTimes = function(root){
    const scope = root || document;
    scope.querySelectorAll('[data-utc]').forEach(el=>{
      const utc = el.getAttribute('data-utc');
      const out = fmt(utc);
      if(out) el.textContent = out;
    });
  };
  document.addEventListener("DOMContentLoaded", ()=>{ try{ window.butFormatTimes(document); }catch(e){} });
})();
</script>

<script nonce="{{ csp_nonce }}">
(function(){
  // Optional section toggle label: ⬇️ when closed, ⬆️ when opened.
  function sync(d){
    const s = d.querySelector("summary.opt-summary");
    if(!s) return;
    const closed = s.getAttribute("data-closed") || "⬇️ Optional";
    const opened = s.getAttribute("data-open") || "⬆️ Optional";
    s.textContent = d.open ? opened : closed;
  }
  document.addEventListener("DOMContentLoaded", ()=>{
    document.querySelectorAll("details.opt-details").forEach(d=>{
      sync(d);
      d.addEventListener("toggle", ()=>sync(d));
    });
  });
})();
</script>

<script nonce="{{ csp_nonce }}">
(function(){
  // Click-to-expand images: tap to open full view, tap again / background / ESC to close.
  const modal = document.getElementById("imgModal");
  const img = document.getElementById("imgModalImg");
  function close(){
    try{
      if(!modal) return;
      modal.classList.remove("open");
      modal.setAttribute("aria-hidden","true");
      if(img) img.src = "";
    }catch(e){}
  }
  window.toggleImageModal = function(src){
    try{
      if(!modal || !img) return;
      if(modal.classList.contains("open")){ close(); return; }
      img.src = src || "";
      modal.classList.add("open");
      modal.setAttribute("aria-hidden","false");
    }catch(e){}
  };
  if(modal){
    modal.addEventListener("click", (e)=>{ if(e.target === modal) close(); });
  }
  document.addEventListener("keydown", (e)=>{ if(e.key === "Escape") close(); });
})();
</script>

<script nonce="{{ csp_nonce }}">
// Profiler delete safety: require typing the profile's first + last name.
window.butConfirmProfilerDelete = function(form){
  try{
    const first = (form && form.dataset && form.dataset.first) ? String(form.dataset.first) : "";
    const last  = (form && form.dataset && form.dataset.last)  ? String(form.dataset.last)  : "";
    const expected = (first + " " + last).trim().replace(/\s+/g, " ");
    if(!expected){
      return confirm({{ _('Delete this profile entry?')|tojson }});
    }
    const typed = prompt(`Type the profile first and last name to delete:\n${expected}`);
    if(!typed) return false;
    const norm = s => String(s||"").trim().replace(/\s+/g, " ").toLowerCase();
    if(norm(typed) !== norm(expected)){
      alert("Name doesn't match.");
      return false;
    }
    const inp = form.querySelector('input[name="confirm_full"]');
    if(inp) inp.value = typed.trim();
    return confirm({{ _('Delete this profile entry?')|tojson }});
  }catch(e){
    return false;
  }
};
</script>

<script nonce="{{ csp_nonce }}">
(function(){
  // Cross-browser viewport fix:
  // iOS Safari and some Android browsers report unstable 100vh values when the toolbar/keyboard changes.
  // We keep a CSS variable synced to the visual viewport for all pages, and use it more aggressively on chat screens.
  function setAppHeight(){
    try{
      const vv = window.visualViewport;
      const h = vv && vv.height ? vv.height : window.innerHeight;
      document.documentElement.style.setProperty("--app-height", Math.round(h) + "px");
    }catch(e){}
  }

  setAppHeight();
  window.addEventListener("resize", setAppHeight);
  window.addEventListener("orientationchange", ()=>{ setTimeout(setAppHeight, 120); });
  window.addEventListener("pageshow", ()=>{ setTimeout(setAppHeight, 0); setTimeout(setAppHeight, 160); });
  if(window.visualViewport){
    window.visualViewport.addEventListener("resize", setAppHeight);
    window.visualViewport.addEventListener("scroll", setAppHeight);
  }

  if(!document.body.classList.contains("chat-mode")) return;

  // When focusing the textarea, make sure the latest message is visible.
  const msgBox = document.getElementById("msgBox") || document.getElementById("gMsgBox");
  const bottom = document.getElementById("bottomSentinel");
  const ta = document.querySelector(".chat-composer textarea, #gSendForm textarea");
  function scrollBottom(){
    try{
      if(bottom && bottom.scrollIntoView) bottom.scrollIntoView({block:"end"});
      else if(msgBox) msgBox.scrollTop = msgBox.scrollHeight;
    }catch(e){}
  }
  if(ta) ta.addEventListener("focus", ()=>{ scrollBottom(); setTimeout(scrollBottom, 50); setTimeout(setAppHeight, 120); });
})();
</script>

{% block scripts %}{% endblock %}

<script nonce="{{ csp_nonce }}">

// CSRF: auto-inject hidden token into POST forms + attach token to same-origin fetch() mutations.
(function(){
  const meta = document.querySelector('meta[name="csrf-token"]');
  const token = meta ? (meta.content || "") : "";
  if(token){
    // Forms (classic submit)
    document.querySelectorAll('form[method="post"]').forEach((f)=>{
      if(!f.querySelector('input[name="csrf_token"]')){
        const i=document.createElement("input");
        i.type="hidden"; i.name="csrf_token"; i.value=token;
        f.appendChild(i);
      }
    });

    // Fetch (AJAX)
    const _fetch = window.fetch.bind(window);
    window.fetch = function(input, init){
      try{
        init = init || {};
        const method = String(init.method || "GET").toUpperCase();
        if(method !== "GET" && method !== "HEAD" && method !== "OPTIONS"){
          // same-origin only
          const url = (typeof input === "string") ? input : (input && input.url) ? input.url : "";
          const sameOrigin = (!url.startsWith("http")) || url.startsWith(window.location.origin);
          if(sameOrigin){
            const h = new Headers(init.headers || {});
            if(!h.get("X-CSRF-Token")) h.set("X-CSRF-Token", token);
            init.headers = h;
          }
        }
      }catch(e){}
      return _fetch(input, init);
    };
  }
})();
</script>
</body>

</html>
"""

TEMPLATES["landing.html"] = r"""
{% extends "base.html" %}
{% block content %}
<style>
  main.container{padding-top:0!important;}
  body{overflow-y:auto;}
  .welcome-card{overflow:visible;}
  .welcome-card .alert{font-size:clamp(.72rem,2.6vw,.9rem); line-height:1.25;}
</style>
<div class="row justify-content-center">
  <div class="col-12 col-lg-7">
    <div class="card-soft p-4 p-md-5">
      <div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-3">
        <div>
          <h1 class="mb-1">ButSystem</h1>
          <div class="small-muted">Choose how you want to enter.</div>

          </div>
</div>
      <hr/>
      <div class="row g-3">
        <div class="col-12 col-md-6">
          <div class="card-soft p-3 h-100">
            <h4>Sign in</h4>
            <div class="small-muted mb-3">For existing users.</div>
            <a class="btn btn-accent w-100" href="{{ url_for('login') }}">Sign In</a>
          </div>
        </div>
        <div class="col-12 col-md-6">
          <div class="card-soft p-3 h-100">
            <h4>Request access</h4>
            <div class="small-muted mb-3">New account requests require admin approval.</div>
            <a class="btn btn-ghost w-100" href="{{ url_for('signup') }}">Request Access</a>
          </div>
        </div>
      </div>
      <div class="small-muted mt-3">
        Tip: Camera/mic features (if used) may require HTTPS — use the Cloudflared link.
      </div>

      {% if login_link_cards %}
      <div class="mt-4 pt-3 border-top">
        <h4 class="mb-1">{{ 'Current links' if lang=='en' else 'Τρέχοντες σύνδεσμοι' }}</h4>
        <div class="small-muted mb-3">{{ 'Scan a freshly generated QR code to open ButSystem.' if lang=='en' else 'Σάρωσε έναν νέο κωδικό QR για να ανοίξεις το ButSystem.' }}</div>
        <div class="row g-3">
          {% for item in login_link_cards %}
          <div class="col-12 col-sm-6">
            <div class="card-soft p-3 h-100 text-center">
              <a href="{{ item.barcode_data_uri }}" download="ButSystem-{{ item.label|replace(' ', '-')|lower }}-qr.svg" class="text-decoration-none">
                <img src="{{ item.barcode_data_uri }}" alt="{{ item.label }} QR code" class="img-fluid bg-white rounded p-2" style="max-width:210px;width:100%;">
              </a>
              <div class="fw-semibold mt-2">{{ item.label }}</div>
              <div class="small-muted mt-1" style="word-break:break-all;">{{ item.url }}</div>
              <div class="mt-3">
                <a class="btn btn-ghost btn-sm" href="{{ item.barcode_data_uri }}" download="ButSystem-{{ item.label|replace(' ', '-')|lower }}-qr.svg">{{ 'Download QR' if lang=='en' else 'Λήψη QR' }}</a>
              </div>
            </div>
          </div>
          {% endfor %}
        </div>
      </div>
      {% endif %}
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["loading.html"] = r"""{% extends "base.html" %}
{% block content %}
<style nonce="{{ csp_nonce }}">html,body{height:100%;overflow:hidden;} :root{--welcome-top-pad:clamp(8px,3.6vh,26px);} .page-wrap{height:calc(var(--app-height, 100vh) - var(--nav-h,64px));padding-top:var(--welcome-top-pad);box-sizing:border-box;} .welcome-card{max-height:calc(var(--app-height, 100vh) - var(--nav-h,64px) - 24px - var(--welcome-top-pad));overflow:hidden;} .welcome-card .alert-notice{font-size:clamp(0.72rem,1.25vh,0.92rem);line-height:1.25;} .welcome-card .h4{font-size:clamp(1.05rem,3.2vw,1.35rem);} .welcome-card .small-muted{font-size:clamp(0.78rem,2.4vw,0.95rem);} @media (max-height:720px){ .welcome-card{padding:1rem !important;} .welcome-card img[data-logo]{height:72px !important;width:72px !important;border-radius:20px !important;} .welcome-card .my-3{margin-top:.6rem !important;margin-bottom:.6rem !important;} .welcome-card .mt-3{margin-top:.7rem !important;} }</style>
<div class="d-flex align-items-start justify-content-center page-wrap">
  <div class="card-soft p-3 p-md-4 text-center welcome-card" style="max-width:560px;width:100%;">
    <div class="h4 mb-2">{{ _("Welcome") }} {{ display_name }}!</div>
    <div class="small-muted mb-2">{{ _("Entering…") }}</div>
    <div class="small-muted mb-2">{{ _("Please wait — this may take 10–20 seconds.") }}</div>
    <div class="d-flex justify-content-center my-3">
      <img data-logo src="{{ logo_dark }}" alt="logo" style="height:88px;width:88px;border-radius:24px;object-fit:cover;"/>
    </div>
    <div class="small-muted">{{ _("ButSystem is preparing your session.") }}</div>
    <div class="alert alert-notice text-start mt-3 mb-0" style="font-size:.92rem;">
      <div class="fw-bold mb-2">{{ _("Important notice") }}</div>
      <ul class="mb-0 ps-3">
        <li>{{ _("This system is NOT affiliated with police, military, or any government agency.") }}</li>
        <li>{{ _("It is for personal use only. Only create profiles for people who have given you explicit consent.") }}</li>
        <li>{{ _("Do not use this system for harassment, stalking, or any illegal activity. The creators and maintainers are not responsible for misuse.") }}</li>
</ul>
    </div>
  </div>
</div>

<script nonce="{{ csp_nonce }}">
(async ()=>{
  const t0 = Date.now();
  // Warm up session + online state while we show a friendly loading screen.
  try{ await fetch("{{ url_for('api_ping') }}", {method:"POST"}); }catch(e){}
  try{ await fetch("{{ url_for('api_bootstrap') }}"); }catch(e){}

  // Start the larger News refresh in the background without extending login time.
  try{
    const qs = new URLSearchParams();
    qs.set("lang", "{{ lang }}");
    fetch("{{ url_for('api_news') }}?" + qs.toString(), {cache:"no-store"}).catch(()=>{});
  }catch(e){}

  // Keep the loading screen visible for a random 10–20 seconds (each login).
  const targetMs = 10000 + Math.floor(Math.random() * 10001); // 10,000–20,000
  const elapsed = Date.now() - t0;
  const remain = Math.max(0, targetMs - elapsed);
  setTimeout(()=>{ window.location.replace("{{ url_for('profiler') }}"); }, remain);
})();
</script>
{% endblock %}"""






TEMPLATES["weather.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-lg-row justify-content-between align-items-start gap-3 mb-3">
  <div>
    <h3 class="mb-1">{{ 'Weather' if lang=='en' else 'Καιρός' }}</h3>
    <div class="small-muted">
      {{ 'Current conditions and a forecast of up to 14 days.' if lang=='en' else 'Τρέχουσες συνθήκες και πρόγνωση έως 14 ημερών.' }}
    </div>
  </div>
  <div class="d-flex flex-wrap gap-2">
    <button class="btn btn-accent" id="weatherCurrent" type="button">📍 {{ 'Use current location' if lang=='en' else 'Χρήση τρέχουσας τοποθεσίας' }}</button>
    <button class="btn btn-ghost" id="weatherRefresh" type="button" disabled>↻ {{ 'Refresh' if lang=='en' else 'Ανανέωση' }}</button>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <label class="form-label fw-semibold" for="weatherSearch">{{ 'Search another location' if lang=='en' else 'Αναζήτηση άλλης τοποθεσίας' }}</label>
  <div class="input-group">
    <input class="form-control" id="weatherSearch" placeholder="{{ 'City, village or postal code…' if lang=='en' else 'Πόλη, χωριό ή ταχυδρομικός κώδικας…' }}" autocomplete="off" maxlength="100">
    <button class="btn btn-ghost" id="weatherSearchBtn" type="button">{{ 'Search' if lang=='en' else 'Αναζήτηση' }}</button>
  </div>
  <div class="small-muted mt-2">
    {{ 'Your precise coordinates are used only to request the forecast and are not saved by ButSystem.' if lang=='en' else 'Οι ακριβείς συντεταγμένες χρησιμοποιούνται μόνο για την πρόγνωση και δεν αποθηκεύονται από το ButSystem.' }}
  </div>
  <div id="weatherSearchResults" class="d-grid gap-2 mt-3"></div>
</div>

<div id="weatherStatus" class="card-soft p-3 small-muted mb-3">
  {{ 'Requesting your current location…' if lang=='en' else 'Ζητείται η τρέχουσα τοποθεσία σου…' }}
</div>

<div id="weatherCurrentCard" class="card-soft p-3 p-md-4 mb-3" style="display:none;">
  <div class="d-flex flex-column flex-md-row justify-content-between gap-3 align-items-start">
    <div>
      <div class="small-muted" id="weatherLocationLabel"></div>
      <div class="d-flex align-items-center gap-3 mt-1">
        <div id="weatherIcon" style="font-size:3.4rem;line-height:1;"></div>
        <div>
          <div class="display-5 fw-bold" id="weatherTemperature"></div>
          <div class="fw-semibold" id="weatherDescription"></div>
          <div class="small-muted" id="weatherUpdated"></div>
        </div>
      </div>
    </div>
    <div class="row g-2 flex-grow-1" style="max-width:650px;" id="weatherMetrics"></div>
  </div>
</div>

<div class="d-flex justify-content-between align-items-end gap-2 mb-2" id="weatherForecastHeader" style="display:none;">
  <div>
    <h4 class="mb-0">{{ '14-day forecast' if lang=='en' else 'Πρόγνωση 14 ημερών' }}</h4>
    <div class="small-muted">{{ 'Long-range forecasts are less certain toward the final days.' if lang=='en' else 'Οι μακροπρόθεσμες προγνώσεις έχουν μικρότερη βεβαιότητα στις τελευταίες ημέρες.' }}</div>
  </div>
</div>
<div id="weatherForecast" class="row g-3"></div>
<div class="small-muted text-center mt-3 mb-2" id="weatherSource" style="display:none;">{{ 'Weather data: Open-Meteo' if lang=='en' else 'Δεδομένα καιρού: Open-Meteo' }}</div>
{% endblock %}

{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const lang={{ lang|tojson }};
  const csrf=(document.querySelector('meta[name="csrf-token"]')||{}).content||'';
  const currentBtn=document.getElementById('weatherCurrent');
  const refreshBtn=document.getElementById('weatherRefresh');
  const searchInput=document.getElementById('weatherSearch');
  const searchBtn=document.getElementById('weatherSearchBtn');
  const results=document.getElementById('weatherSearchResults');
  const status=document.getElementById('weatherStatus');
  const currentCard=document.getElementById('weatherCurrentCard');
  const forecast=document.getElementById('weatherForecast');
  const forecastHeader=document.getElementById('weatherForecastHeader');
  const source=document.getElementById('weatherSource');
  let selected=null;

  function esc(v){return String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
  function n(v,d=0){const x=Number(v);return Number.isFinite(x)?x.toFixed(d):'—';}
  function setStatus(message,isError=false){status.style.display='block';status.classList.toggle('text-danger',!!isError);status.textContent=message;}
  function dateLabel(raw){try{return new Intl.DateTimeFormat(lang==='el'?'el-GR':'en-GB',{weekday:'short',day:'2-digit',month:'short'}).format(new Date(raw+'T12:00:00'));}catch(e){return raw;}}
  function timeLabel(raw){try{return new Intl.DateTimeFormat(lang==='el'?'el-GR':'en-GB',{hour:'2-digit',minute:'2-digit'}).format(new Date(raw));}catch(e){return raw||'—';}}

  function metric(label,value){return `<div class="col-6 col-lg-4"><div class="card-soft p-2 h-100"><div class="small-muted">${esc(label)}</div><div class="fw-semibold">${esc(value)}</div></div></div>`;}

  function renderWeather(data){
    const c=data.current||{};
    const place=data.location||{};
    status.style.display='none';
    currentCard.style.display='block';
    forecastHeader.style.display='flex';
    source.style.display='block';
    document.getElementById('weatherLocationLabel').textContent=place.label||`${n(place.latitude,4)}, ${n(place.longitude,4)}`;
    document.getElementById('weatherIcon').textContent=c.icon||'🌤️';
    document.getElementById('weatherTemperature').textContent=`${n(c.temperature,1)}°C`;
    document.getElementById('weatherDescription').textContent=c.description||'';
    document.getElementById('weatherUpdated').textContent=(lang==='el'?'Ενημέρωση: ':'Updated: ')+(c.time?timeLabel(c.time):'—');
    const labels=lang==='el'?{
      feels:'Αίσθηση',humidity:'Υγρασία',wind:'Άνεμος',gusts:'Ριπές',rain:'Υετός',cloud:'Νεφοκάλυψη',pressure:'Πίεση'
    }:{feels:'Feels like',humidity:'Humidity',wind:'Wind',gusts:'Gusts',rain:'Precipitation',cloud:'Cloud cover',pressure:'Pressure'};
    document.getElementById('weatherMetrics').innerHTML=[
      metric(labels.feels,`${n(c.apparent_temperature,1)}°C`),
      metric(labels.humidity,`${n(c.humidity)}%`),
      metric(labels.wind,`${n(c.wind_speed,1)} km/h`),
      metric(labels.gusts,`${n(c.wind_gusts,1)} km/h`),
      metric(labels.rain,`${n(c.precipitation,1)} mm`),
      metric(labels.cloud,`${n(c.cloud_cover)}%`),
      metric(labels.pressure,`${n(c.pressure)} hPa`)
    ].join('');

    const days=Array.isArray(data.daily)?data.daily:[];
    forecast.innerHTML=days.map((d,i)=>{
      const precip=lang==='el'?'Πιθανότητα':'Chance';
      const amount=lang==='el'?'Υετός':'Precip.';
      const wind=lang==='el'?'Άνεμος':'Wind';
      const sun=lang==='el'?'Ανατολή / Δύση':'Sunrise / sunset';
      const today=i===0?(lang==='el'?'Σήμερα':'Today'):dateLabel(d.date);
      return `<div class="col-12 col-sm-6 col-xl-4"><div class="card-soft p-3 h-100">
        <div class="d-flex justify-content-between align-items-start gap-2"><div><div class="fw-bold">${esc(today)}</div><div class="small-muted">${esc(d.description||'')}</div></div><div style="font-size:2rem">${esc(d.icon||'🌤️')}</div></div>
        <div class="d-flex align-items-baseline gap-2 my-2"><span class="h4 mb-0">${n(d.max_temperature,0)}°</span><span class="small-muted">/ ${n(d.min_temperature,0)}°C</span></div>
        <div class="small-muted">${precip}: <strong>${n(d.precipitation_probability)}%</strong> · ${amount}: <strong>${n(d.precipitation_sum,1)} mm</strong></div>
        <div class="small-muted">${wind}: <strong>${n(d.wind_speed_max,0)} km/h</strong> · UV: <strong>${n(d.uv_index_max,1)}</strong></div>
        <div class="small-muted">${sun}: <strong>${esc(timeLabel(d.sunrise))} / ${esc(timeLabel(d.sunset))}</strong></div>
      </div></div>`;
    }).join('');
    refreshBtn.disabled=false;
  }

  async function loadForecast(lat,lon,label,save=true){
    selected={lat:Number(lat),lon:Number(lon),label:String(label||'')};
    setStatus(lang==='el'?'Φόρτωση πρόγνωσης…':'Loading forecast…');
    currentCard.style.display='none';forecastHeader.style.display='none';forecast.innerHTML='';source.style.display='none';
    try{
      const r=await fetch({{ url_for('api_weather_forecast')|tojson }},{method:'POST',headers:{'Content-Type':'application/json','X-CSRF-Token':csrf},body:JSON.stringify({latitude:selected.lat,longitude:selected.lon,label:selected.label,lang})});
      const j=await r.json().catch(()=>({}));
      if(!r.ok||!j.ok) throw new Error(j.error||`HTTP ${r.status}`);
      renderWeather(j);
      if(save){try{localStorage.setItem('butsystem_weather_location',JSON.stringify(selected));}catch(e){}}
    }catch(e){setStatus((lang==='el'?'Δεν ήταν δυνατή η φόρτωση του καιρού: ':'Could not load weather: ')+String(e.message||e),true);}
  }

  function useCurrentLocation(){
    results.innerHTML='';
    if(!navigator.geolocation){setStatus(lang==='el'?'Η συσκευή δεν υποστηρίζει γεωεντοπισμό. Αναζήτησε μια πόλη.':'This device does not support location. Search for a city.',true);return;}
    currentBtn.disabled=true;
    setStatus(lang==='el'?'Ζητείται άδεια τοποθεσίας…':'Requesting location permission…');
    navigator.geolocation.getCurrentPosition(
      pos=>{currentBtn.disabled=false;loadForecast(pos.coords.latitude,pos.coords.longitude,lang==='el'?'Τρέχουσα τοποθεσία':'Current location',true);},
      err=>{currentBtn.disabled=false;let msg=lang==='el'?'Δεν δόθηκε πρόσβαση τοποθεσίας. Αναζήτησε μια πόλη.':'Location access was unavailable. Search for a city.';if(err&&err.message)msg+=' '+err.message;setStatus(msg,true);try{const saved=JSON.parse(localStorage.getItem('butsystem_weather_location')||'null');if(saved&&Number.isFinite(Number(saved.lat))&&Number.isFinite(Number(saved.lon)))loadForecast(saved.lat,saved.lon,saved.label||'',false);}catch(e){}},
      {enableHighAccuracy:false,timeout:12000,maximumAge:600000}
    );
  }

  async function searchPlaces(){
    const q=searchInput.value.trim();
    if(q.length<2){results.innerHTML=`<div class="small-muted">${lang==='el'?'Γράψε τουλάχιστον 2 χαρακτήρες.':'Enter at least 2 characters.'}</div>`;return;}
    searchBtn.disabled=true;results.innerHTML=`<div class="small-muted">${lang==='el'?'Αναζήτηση…':'Searching…'}</div>`;
    try{
      const url=new URL({{ url_for('api_weather_search')|tojson }},window.location.origin);url.searchParams.set('q',q);url.searchParams.set('lang',lang);
      const r=await fetch(url,{cache:'no-store'});const j=await r.json().catch(()=>({}));if(!r.ok||!j.ok)throw new Error(j.error||`HTTP ${r.status}`);
      const places=Array.isArray(j.results)?j.results:[];
      results.innerHTML=places.length?places.map((p,i)=>`<button type="button" class="btn btn-ghost text-start weather-place" data-index="${i}"><strong>${esc(p.name)}</strong><br><span class="small-muted">${esc(p.detail||'')}</span></button>`).join(''):`<div class="small-muted">${lang==='el'?'Δεν βρέθηκαν τοποθεσίες.':'No locations found.'}</div>`;
      results.querySelectorAll('.weather-place').forEach(btn=>btn.addEventListener('click',()=>{const p=places[Number(btn.dataset.index)];results.innerHTML='';searchInput.value=p.name;loadForecast(p.latitude,p.longitude,p.label,true);}));
    }catch(e){results.innerHTML=`<div class="text-danger">${esc((lang==='el'?'Η αναζήτηση απέτυχε: ':'Search failed: ')+String(e.message||e))}</div>`;}
    finally{searchBtn.disabled=false;}
  }

  currentBtn.addEventListener('click',useCurrentLocation);
  refreshBtn.addEventListener('click',()=>{if(selected)loadForecast(selected.lat,selected.lon,selected.label,false);});
  searchBtn.addEventListener('click',searchPlaces);
  searchInput.addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();searchPlaces();}});
  useCurrentLocation();
})();
</script>
{% endblock %}
"""

TEMPLATES["news.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">{{ _("News") }}</h3>
    <div class="small-muted">
      {% if lang=="el" %}
        Παγκόσμια νέα για κυβερνοασφάλεια, τεχνολογία, AI, επιστήμη, Ελλάδα, οικονομία, υγεία, αθλητισμό, gaming και πολλά άλλα ενδιαφέροντα.
      {% else %}
        Worldwide news across cybersecurity, technology, AI, science, Greece, business, health, sports, gaming, entertainment, and many more interests.
      {% endif %}
    </div>
  </div>

  <div class="d-flex gap-2 flex-wrap align-items-center justify-content-end">
    <div class="input-group input-group-sm" style="max-width:420px;min-width:260px;">
      <input class="form-control" id="newsSearchInput"
             placeholder="{{ 'Search keywords…' if lang=='en' else 'Αναζήτηση λέξεων…' }}"
             autocomplete="off">
      <button class="btn btn-ghost" id="newsSearchBtn" type="button">{{ "Search" if lang=="en" else "Αναζήτηση" }}</button>
      <button class="btn btn-ghost" id="newsClearBtn" type="button" title="{{ 'Clear' if lang=='en' else 'Καθαρισμός' }}">✕</button>
    </div>

    <button class="btn btn-ghost btn-sm" id="newsCatsToggle" type="button">
      {{ "Categories ⬇️" if lang=="en" else "Κατηγορίες ⬇️" }}
    </button>

    <button class="btn btn-ghost" id="newsRefresh" type="button">{{ "Refresh" if lang=="en" else "Ανανέωση" }}</button>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <div id="newsCatsPanel" style="display:none;">
    <div class="d-flex flex-wrap gap-2" id="newsTopics">
      {% for t in topics %}
        <button class="btn {% if loop.first %}btn-accent{% else %}btn-ghost{% endif %} btn-sm"
                type="button" data-topic="{{ t.key }}">{{ t.label }}</button>
      {% endfor %}
    </div>
    <hr class="my-3"/>
  </div>

  <div class="small-muted" id="newsMeta"></div>
</div>

<div id="newsList" class="d-grid gap-2"></div>
<button class="btn btn-ghost w-100 mt-3" id="newsMore" type="button" style="display:none;">
  {{ "Load more" if lang=="en" else "Φόρτωσε περισσότερα" }}
</button>
{% endblock %}

{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const list = document.getElementById("newsList");
  const more = document.getElementById("newsMore");
  const meta = document.getElementById("newsMeta");
  const refreshBtn = document.getElementById("newsRefresh");
  const topicWrap = document.getElementById("newsTopics");

  const catsToggle = document.getElementById("newsCatsToggle");
  const catsPanel = document.getElementById("newsCatsPanel");

  const searchInput = document.getElementById("newsSearchInput");
  const searchBtn = document.getElementById("newsSearchBtn");
  const clearBtn = document.getElementById("newsClearBtn");

  let all = [];
  let topic = "all";
  let limit = 20;
  let searchTerm = "";

  function esc(s){
    return String(s||"").replace(/[&<>"']/g, c=>({ "&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;" }[c]));
  }

  function getTopicLabel(key){
    try{
      const b = topicWrap ? topicWrap.querySelector(`button[data-topic="${CSS.escape(key)}"]`) : null;
      return b ? (b.textContent || key) : key;
    }catch(e){
      return key;
    }
  }

  function setCats(open){
    if(!catsToggle || !catsPanel) return;
    const isOpen = !!open;
    catsPanel.style.display = isOpen ? "block" : "none";
    catsToggle.textContent = isOpen
      ? {{ ('"Categories ⬆️"' if lang=="en" else '"Κατηγορίες ⬆️"')|safe }}
      : {{ ('"Categories ⬇️"' if lang=="en" else '"Κατηγορίες ⬇️"')|safe }};
  }

  function pickBtn(key){
    if(!topicWrap) return;
    topicWrap.querySelectorAll("button[data-topic]").forEach(b=>{
      const on = (b.dataset.topic === key);
      b.classList.toggle("btn-accent", on);
      b.classList.toggle("btn-ghost", !on);
    });
  }

  function matchesSearch(it){
    const t = (searchTerm||"").trim().toLowerCase();
    if(!t) return true;
    const hay = `${it.title||""} ${it.source||""} ${it.topic||""} ${it.url||""}`.toLowerCase();
    return hay.includes(t);
  }

  function filtered(){
    let items = all;
    if(topic !== "all"){
      items = items.filter(it => String(it.topic_key||"") === topic);
    }
    items = items.filter(matchesSearch);
    return items;
  }

  function render(){
    const items = filtered();
    const show = items.slice(0, limit);
    const tLabel = getTopicLabel(topic);

    const prefix = {{ ('"items"' if lang=="en" else '"άρθρα"')|safe }};
    const noNews = {{ ('"No news yet."' if lang=="en" else '"Δεν υπάρχουν νέα ακόμα."')|safe }};
    const topicTxt = {{ ('"Topic"' if lang=="en" else '"Κατηγορία"')|safe }};
    const searchTxt = {{ ('"Search"' if lang=="en" else '"Αναζήτηση"')|safe }};

    let metaStr = items.length ? `${items.length} ${prefix}` : noNews;
    metaStr += ` • ${topicTxt}: ${tLabel}`;
    if((searchTerm||"").trim()){
      metaStr += ` • ${searchTxt}: "${searchTerm.trim()}"`;
    }
    meta.textContent = metaStr;

    if(!show.length){
      list.innerHTML = `<div class="card-soft p-3 small-muted">{{ "No news found." if lang=="en" else "Δεν βρέθηκαν νέα." }}</div>`;
      more.style.display = "none";
      return;
    }

    list.innerHTML = show.map(it=>{
      const t = esc(it.title);
      const u = esc(it.url);
      const src = esc(it.source || "");
      const top = esc(it.topic || "");
      const pub = esc(it.published || "");
      return `
        <div class="card-soft p-3">
          <div class="fw-bold mb-1"><a href="${u}" target="_blank" rel="noreferrer" class="text-decoration-none">${t}</a></div>
          <div class="d-flex flex-wrap gap-2 align-items-center">
            <span class="pill online">${top || "News"}</span>
            ${src ? `<span class="small-muted">${src}</span>` : ""}
            ${pub ? `<span class="small-muted">• ${pub}</span>` : ""}
          </div>
        </div>
      `;
    }).join("");

    more.style.display = (items.length > limit) ? "block" : "none";
  }

  async function load(force){
    list.innerHTML = `<div class="card-soft p-3 small-muted">{{ "Loading…" if lang=="en" else "Φόρτωση…" }}</div>`;
    try{
      const qs = new URLSearchParams();
      qs.set("lang", "{{ lang }}");
      if(force) qs.set("force", "1");
      const r = await fetch("{{ url_for('api_news') }}?" + qs.toString(), {cache:"no-store"});
      const j = await r.json();
      all = (j && j.items) ? j.items : [];
    }catch(e){
      all = [];
    }
    limit = 20;
    render();
  }

  // Categories panel toggle
  if(catsToggle){
    catsToggle.addEventListener("click", ()=>{
      const openNow = (catsPanel && catsPanel.style.display !== "none");
      setCats(!openNow);
    });
  }

  // Topic buttons
  if(topicWrap){
    topicWrap.addEventListener("click", (e)=>{
      const b = e.target.closest("button[data-topic]");
      if(!b) return;
      topic = b.dataset.topic || "all";
      limit = 20;
      pickBtn(topic);
      render();
    });
  }

  // Search
  function applySearch(){
    searchTerm = (searchInput && searchInput.value) ? String(searchInput.value) : "";
    limit = 20;
    render();
  }
  if(searchBtn) searchBtn.addEventListener("click", applySearch);
  if(searchInput){
    searchInput.addEventListener("keydown", (e)=>{
      if(e.key === "Enter"){
        e.preventDefault();
        applySearch();
      }
    });
  }
  if(clearBtn){
    clearBtn.addEventListener("click", ()=>{
      if(searchInput) searchInput.value = "";
      searchTerm = "";
      limit = 20;
      render();
    });
  }

  // Load more
  if(more){
    more.addEventListener("click", ()=>{
      limit += 20;
      render();
    });
  }

  // Refresh
  if(refreshBtn){
    refreshBtn.addEventListener("click", ()=>load(true));
  }

  // Init
  pickBtn(topic);
  setCats(false);
  load(false);
})();
</script>
{% endblock %}

"""

TEMPLATES["profile_view.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row g-3 justify-content-center">
  <div class="col-12 col-lg-7">
    <div class="card-soft p-4">
      <div class="d-flex justify-content-between align-items-start gap-3">
        <div class="d-flex gap-3 align-items-start">
          <div style="width:72px;height:72px;border-radius:16px;overflow:hidden;background:rgba(255,255,255,0.06);display:flex;align-items:center;justify-content:center;">
            <img src="{{ url_for('profile_pic', username=public.username) }}" alt="Profile picture"
                 class="pfp-clickable" style="width:72px;height:72px;object-fit:cover;display:block;border-radius:14px;" onclick="toggleImageModal(this.src)"
                 onerror='this.style.display="none";this.parentElement.innerHTML="<span class=&quot;small-muted&quot;>"+{{ _("No pic")|tojson }}+"</span>";'>
          </div>
          <div>
            <h3 class="mb-1">{{ public.nickname }}</h3>
            <div class="small-muted">@{{ public.username }}</div>
            
          </div>
        </div>
        <div class="d-flex gap-2">
          <a class="btn btn-accent" href="{{ url_for('profile_edit') }}">{{ _('Edit') }}</a>
        </div>
      </div>

      {% if public.bio %}
        <hr class="my-3"/>
        <div style="white-space:pre-wrap;">{{ public.bio }}</div>
      {% endif %}

      {% if public.links and public.links|length>0 %}
        <hr class="my-3"/>
        <div class="small-muted mb-2">{{ _('Links') }}</div>
        <div class="d-flex flex-column gap-2">
          {% for l in public.links %}
            <a class="link-plain" href="{{ l }}" target="_blank" rel="noopener">{{ l }}</a>
          {% endfor %}
        </div>
      {% endif %}
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["login.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center">
  <div class="col-12 col-lg-5">
    <div class="card-soft p-4">
      <h3 class="mb-1">{{ _('Sign in') }}</h3>
      <div class="small-muted mb-3">{{ _('Existing users only.') }}</div>
      <form method="post">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="mb-3">
          <label class="form-label">{{ _('Username') }}</label>
          <input class="form-control" name="username" autocomplete="username" required>
        </div>
        <div class="mb-3">
          <label class="form-label">{{ _('Password') }}</label>
          <input class="form-control" name="password" type="password" autocomplete="current-password" required>
        </div>
        <button class="btn btn-accent w-100" type="submit">{{ _('Enter') }}</button>
      <div class="text-center mt-2"><a class="link-light" href="{{ url_for('recover') }}">{{ _('Forgot password?') }}</a></div>
      </form>

      <div class="small-muted mt-3">{{ _('Need access? Use') }} <a class="link-light" href="{{ url_for('signup') }}">{{ _('Request Access') }}</a> {{ _('and wait for approval.') }}</div>
      <div class="small-muted mt-1">{{ _('Already have an account but this is a new device/server?') }} <a class="link-light" href="{{ url_for('device_access') }}">{{ _('Request device auto‑login') }}</a>.</div>
    </div>
  </div>
</div>

{% endblock %}
"""

TEMPLATES["signup.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center">
  <div class="col-12 col-lg-6">
    <div class="card-soft p-4">
      <h3 class="mb-1">Request Access</h3>
      <div class="small-muted mb-3">Confirm username and password twice.</div>
      <form method="post">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="row g-3">
          <div class="col-12 col-md-6">
            <label class="form-label">Username</label>
            <input class="form-control" name="u1" required>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">Confirm username</label>
            <input class="form-control" name="u2" required>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">Password</label>
            <input class="form-control" name="p1" type="password" required>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">Confirm password</label>
            <input class="form-control" name="p2" type="password" required>
          </div>
        </div>
        <button class="btn btn-accent w-100 mt-3" type="submit">Send Request</button>
      </form>
      <div class="small-muted mt-3">Your request is held until the admin approves it in the terminal.</div>
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["device_access.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center">
  <div class="col-12 col-lg-6">
    <div class="card-soft p-4">
      <h3 class="mb-1">{{ _("Device auto‑login") }}</h3>
      <div class="small-muted mb-3">
        {{ _("Request approval from admin to allow this device to auto‑login without entering credentials.") }}
        <div class="mt-1">{{ _("Note: If 2FA is enabled on your account, auto‑login is disabled and you must sign in normally.") }}</div>
      </div>

      <div class="card-soft p-3 mb-3">
        <div class="fw-semibold mb-2">{{ _("Admins") }}</div>
        <div class="d-flex flex-wrap gap-2">
          {% for a in admins %}
            <span class="pill online">@{{ a }}</span>
          {% endfor %}
          {% if not admins %}
            <span class="small-muted">—</span>
          {% endif %}
        </div>
      </div>

      <form method="post" action="{{ url_for('device_access') }}" class="mb-2">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="mb-3">
          <label class="form-label">{{ _("Username") }}</label>
          <input class="form-control" name="username" autocomplete="username" required>
        </div>
        <button class="btn btn-accent w-100" type="submit">{{ _("Request approval") }}</button>
      </form>

      {% if status %}
        <div class="small-muted mt-2">
          {{ _("Status") }}: <span class="pill {% if status=='approved' %}online{% elif status=='pending' %}offline{% else %}offline{% endif %}">{{ status }}</span>
        </div>
      {% endif %}

      <div class="small-muted mt-3">
        {{ _("When approved, this page will log you in automatically.") }}
      </div>
    </div>
  </div>
</div>

<script>
(async function(){
  // poll for approval while user is on this page
  async function poll(){
    try{
      const r = await fetch("{{ url_for('device_access_poll') }}", {headers: {"Accept":"application/json"}});
      const j = await r.json();
      if(j && j.ok && j.status === "approved" && j.logged_in){
        window.location.href = "{{ url_for('loading') }}";
        return;
      }
    }catch(e){}
    setTimeout(poll, 4000);
  }
  setTimeout(poll, 1200);
})();
</script>
<script nonce="{{ csp_nonce }}">
(function(){
  async function postSimple(url){
    try{
      const r = await fetch(url, {method:"POST", headers:{"X-Requested-With":"XMLHttpRequest","X-CSRF-Token": {{ csrf_token|tojson }}}});
      const data = await r.json().catch(()=>({}));
      if(data && data.reload){ window.location.reload(); }
    }catch(e){}
  }
  const panicBtn = document.getElementById("panicBtn");
  const resumeBtn = document.getElementById("resumePrivacyBtn");
  const resumeInline = document.getElementById("resumePrivacyBtnInline");
  if(panicBtn){ panicBtn.addEventListener("click", function(ev){ ev.preventDefault(); postSimple("{{ url_for('privacy_panic') }}"); }); }
  if(resumeBtn){ resumeBtn.addEventListener("click", function(ev){ ev.preventDefault(); postSimple("{{ url_for('privacy_resume') }}"); }); }
  if(resumeInline){ resumeInline.addEventListener("click", function(ev){ ev.preventDefault(); postSimple("{{ url_for('privacy_resume') }}"); }); }
})();
</script>
{% endblock %}
"""



TEMPLATES["profile.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="row g-3">
  <div class="col-12 col-lg-5">
    <div class="card-soft p-4">
      <h3 class="mb-1">{{ _('My Profile') }}</h3>
      <div class="small-muted mb-3">Nickname is what others will see. Username stays the same.</div>

      <form method="post" action="{{ url_for('profile_save') }}">
        <div class="mb-3">
          <label class="form-label">{{ _('Nickname') }}</label>
          <input class="form-control" name="nickname" maxlength="48" value="{{ my_profile.nickname }}" required>
        </div>
        <div class="mb-3">
          <label class="form-label">{{ _('Bio') }}</label>
          <textarea class="form-control" name="bio" rows="4" maxlength="800">{{ my_profile.bio }}</textarea>
        </div>
        <div class="mb-3">
          <label class="form-label">Links (one per line, must start with http:// or https:// or mailto:)</label>
          <textarea class="form-control" name="links" rows="4" maxlength="2000">{% for l in my_profile.links %}{{ l }}{% if not loop.last %}\n{% endif %}{% endfor %}</textarea>
        </div>

        <hr class="my-3"/>

        <details class="opt-details">
          <summary class="opt-summary" data-closed="⬇️ Optional" data-open="⬆️ Optional">⬇️ Optional</summary>
          <div class="row g-2 mt-3">
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Email') }}</label>
    <input class="form-control" name="email" maxlength="120" value="{{ my_profile.email }}">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">Phone Number</label>
    <input class="form-control" name="phone" maxlength="40" value="{{ my_profile.phone }}" inputmode="tel">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Car Model') }}</label>
    <input class="form-control" name="car_model" maxlength="80" value="{{ my_profile.car_model }}">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Job') }}</label>
    <input class="form-control" name="job" maxlength="120" value="{{ my_profile.job }}">
  </div>
<div class="col-12 col-md-6">
    <label class="form-label">{{ _('ID Number') }}</label>
    <input class="form-control" name="id_number" maxlength="80" value="{{ my_profile.id_number }}">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Tax Number') }}</label>
    <input class="form-control" name="tax_number" maxlength="80" value="{{ my_profile.tax_number }}">
  </div>

  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('License Plate') }}</label>
    <input class="form-control" name="license_plate" maxlength="40" value="{{ my_profile.license_plate }}">
  </div>
  <div class="col-6 col-md-3">
    <label class="form-label">{{ _('Height') }}</label>
    <input class="form-control" name="height" maxlength="24" value="{{ my_profile.height }}" placeholder="e.g. 180 cm">
  </div>
  <div class="col-6 col-md-3">
    <label class="form-label">{{ _('Weight') }}</label>
    <input class="form-control" name="weight" maxlength="24" value="{{ my_profile.weight }}" placeholder="e.g. 75 kg">
  </div>

  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Hair Color') }}</label>
    <input class="form-control" name="hair_color" maxlength="40" value="{{ my_profile.hair_color }}">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Eye Color') }}</label>
    <input class="form-control" name="eye_color" maxlength="40" value="{{ my_profile.eye_color }}">
  </div>

  
  <div class="col-12 col-md-4">
    <label class="form-label">{{ _('Country') }}</label>
    <input class="form-control" name="country" maxlength="80" value="{{ my_profile.country }}">
  </div>
  <div class="col-12 col-md-4">
    <label class="form-label">{{ _('State') }}</label>
    <input class="form-control" name="state" maxlength="80" value="{{ my_profile.state }}">
  </div>
  <div class="col-12 col-md-4">
    <label class="form-label">{{ _('Town') }}</label>
    <input class="form-control" name="town" maxlength="80" value="{{ my_profile.town }}">
  </div>

  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('City') }}</label>
    <input class="form-control" name="city" maxlength="80" value="{{ my_profile.city }}">
  </div>
  <div class="col-12 col-md-6">
    <label class="form-label">{{ _('Address') }}</label>
    <input class="form-control" name="address" maxlength="200" value="{{ my_profile.address }}">
  </div>

  <div class="col-12 col-lg-6">
    <label class="form-label">Family Members (up to 10, one per line)</label>
    <textarea class="form-control" name="family_members" rows="4" maxlength="2000">{{ my_profile.family_members }}</textarea>
  </div>
  <div class="col-12 col-lg-6">
    <label class="form-label">Close Friends (up to 10, one per line)</label>
    <textarea class="form-control" name="close_friends" rows="4" maxlength="2000">{{ my_profile.close_friends }}</textarea>
  </div>
</div>
        </details>

        <button class="btn btn-accent w-100 mt-3" type="submit">{{ _('Save profile changes') }}</button>
      </form>
    </div>
  </div>

  <div class="col-12 col-lg-7">
    <div class="card-soft p-4">
      <h3 class="mb-3">{{ _('Profile Picture') }}</h3>
      {% if my_profile.has_pic %}
        <div class="d-flex align-items-center gap-3 mb-3">
          <img class="avatar pfp-clickable" style="width:64px;height:64px;" src="{{ url_for('profile_pic', username=user) }}" alt="pfp" onclick="toggleImageModal(this.src)"/>
          <div class="small-muted">{{ _('Visible to logged-in users.') }}</div>
        </div>
        <form method="post" action="{{ url_for('profile_pic_remove') }}">
          <button class="btn btn-ghost" type="submit" onclick='return confirm({{ _("Remove profile picture?")|tojson }})'>{{ _('Remove picture') }}</button>
        </form>
        <hr/>
      {% else %}
        <div class="small-muted mb-3">{{ _('No picture set yet.') }}</div>
      {% endif %}

      <form method="post" action="{{ url_for('profile_pic_upload') }}" enctype="multipart/form-data">
        <div class="mb-3">
          <label class="form-label">Upload picture (jpg/png/webp)</label>
          <input class="form-control" type="file" name="pic" accept="image/*" required>
        </div>
        <button class="btn btn-accent" type="submit">{{ _('Upload') }}</button>
      </form>

      <hr/>
      <div class="small-muted">{{ _('Your profile data is stored locally in ButSystem.') }}</div>
    </div>
  </div>
</div>
{% endblock %}"""




TEMPLATES["admin.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">Admin</h3>
    <div class="small-muted">Kick users (force logout), delete accounts, manage admins, </div>
  </div>
  <div class="d-flex gap-2 flex-wrap">
    <a class="btn btn-ghost" href="{{ url_for('admin_logs') }}">{{ _('Logs') }}</a>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <form onsubmit="return false;" class="d-flex gap-2">
    <input id="groupsSearchInput" class="form-control" placeholder="{{ _('Search groups...') }}">
    <button class="btn btn-ghost" type="button" id="groupsSearchBtn">{{ _('Search') }}</button>
  </form>
</div>

<div class="card-soft p-3">
  <div class="table-responsive">
    <table class="table table-sm align-middle mb-0">
      <thead>
        <tr>
          <th>User</th>
          <th>Role</th>
          <th>Created</th>
          <th class="text-end">{{ _('Actions') }}</th>
        </tr>
      </thead>
      <tbody>
        {% for u in users %}
        <tr>
          <td><span class="mono">@{{ u.username }}</span></td>
          <td>{% if u.is_admin %}<span class="pill online">admin</span>{% else %}<span class="pill offline">user</span>{% endif %}</td>
          <td class="small-muted">{{ u.created_at }}</td>
          <td class="text-end">
            {% if u.username != me %}
            {% if u.is_admin %}
            <form class="d-inline" method="post" action="{{ url_for('admin_demote') }}" onsubmit="return confirm('Remove admin from @{{ u.username }}?');">
              <input type="hidden" name="username" value="{{ u.username }}"/>
              <button class="btn btn-sm btn-ghost" type="submit">Demote</button>
            </form>
            {% else %}
            <form class="d-inline" method="post" action="{{ url_for('admin_promote') }}" onsubmit="return confirm('Make @{{ u.username }} an admin on this device?');">
              <input type="hidden" name="username" value="{{ u.username }}"/>
              <button class="btn btn-sm btn-ghost" type="submit">Promote</button>
            </form>
            {% endif %}
            <form class="d-inline" method="post" action="{{ url_for('admin_kick_user') }}">
              <input type="hidden" name="username" value="{{ u.username }}"/>
              <button class="btn btn-sm btn-ghost" type="submit">Kick</button>
            </form>
            <form class="d-inline" method="post" action="{{ url_for('admin_delete_user') }}" onsubmit="return confirm('Delete account @{{ u.username }}? This removes their login + public profile.');">
              <input type="hidden" name="username" value="{{ u.username }}"/>
              <button class="btn btn-sm btn-danger" type="submit">{{ _('Delete') }}</button>
            </form>
            <a class="btn btn-sm btn-ghost" href="{{ url_for('admin_user_files', username=u.username) }}">Files</a>
            {% else %}
            <span class="small-muted">—</span>
            {% endif %}
          </td>
        </tr>
        {% endfor %}
      </tbody>
    </table>
  </div>
</div>


<div class="card-soft p-3 mt-3">
  <h5 class="mb-2">{{ _("Device access requests") }}</h5>
  <div class="small-muted mb-3">{{ _("Approve devices that request auto‑login without credentials. (2FA accounts must sign in normally.)") }}</div>

  <div class="card-soft p-3 mb-3">
    <form onsubmit="return false;" class="d-flex gap-2">
      <input id="devReqSearchInput" class="form-control" placeholder="{{ _('Search device requests...') }}">
      <button class="btn btn-ghost" type="button" id="devReqSearchBtn">{{ _('Search') }}</button>
    </form>
  </div>

  <div class="table-responsive">
    <table class="table table-sm align-middle mb-0" id="devReqTable">
      <thead>
        <tr>
          <th>{{ _("User") }}</th>
          <th>{{ _("Requested at") }}</th>
          <th>{{ _("IP") }}</th>
          <th class="text-end">{{ _("Actions") }}</th>
        </tr>
      </thead>
      <tbody>
        {% for r in devreq %}
        <tr>
          <td><span class="mono">@{{ r.username }}</span><div class="small-muted">fp: {{ r.device_fp[:12] }}…</div></td>
          <td class="small-muted">{{ r.requested_at }}</td>
          <td class="small-muted">{{ r.requested_ip }}</td>
          <td class="text-end">
            <form class="d-inline" method="post" action="{{ url_for('admin_device_approve') }}" onsubmit="return confirm('Approve this device for @{{ r.username }}?');">
              <input type="hidden" name="req_id" value="{{ r.id }}"/>
              <button class="btn btn-sm btn-ghost" type="submit">{{ _("Approve") }}</button>
            </form>
            <form class="d-inline" method="post" action="{{ url_for('admin_device_deny') }}" onsubmit="return confirm('Deny this device request for @{{ r.username }}?');">
              <input type="hidden" name="req_id" value="{{ r.id }}"/>
              <button class="btn btn-sm btn-danger" type="submit">{{ _("Deny") }}</button>
            </form>
          </td>
        </tr>
        {% else %}
        <tr><td colspan="4" class="small-muted">—</td></tr>
        {% endfor %}
      </tbody>
    </table>
  </div>
</div>


<div class="card-soft p-3 mt-3">
  <h5 class="mb-2 text-danger">Danger zone</h5>
  <div class="small-muted mb-3">Admin-only actions. Use carefully.</div>

  <div class="row g-3">
    <div class="col-12 col-lg-6">
      <div class="p-3 rounded-3 border border-danger border-opacity-25">
        <div class="fw-semibold mb-1">Delete my admin account</div>
        <div class="small-muted mb-2">This removes your login + public profile but does <b>not</b> delete stored files.</div>
        <form method="post" action="{{ url_for('admin_delete_me') }}" onsubmit="return confirm('Delete your admin account? You will be logged out.');">
          <div class="mb-2">
            <input class="form-control form-control-sm" type="password" name="password" placeholder="Confirm password" required>
          </div>
          <button class="btn btn-sm btn-outline-danger" type="submit">Delete my account</button>
        </form>
      </div>
    </div>

    <div class="col-12 col-lg-6">
      <div class="p-3 rounded-3 border border-danger border-opacity-25">
        <div class="fw-semibold mb-1">Delete ButSystem (self‑destruct)</div>
        <div class="small-muted mb-2">Deletes the entire app data folder from phone storage. Requires username + password.</div>
        <form method="post" action="{{ url_for('admin_self_destruct') }}" onsubmit="return confirm('This will delete ALL ButSystem data from storage. Continue?');">
          <div class="row g-2 mb-2">
            <div class="col-6"><input class="form-control form-control-sm" name="username" placeholder="Username" required></div>
            <div class="col-6"><input class="form-control form-control-sm" type="password" name="password" placeholder="Password" required></div>
          </div>
          <button class="btn btn-sm btn-danger" type="submit">Self‑destruct</button>
        </form>
      </div>
    </div>
  </div>
</div>

{% endblock %}
"""
TEMPLATES["admin_logs.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex justify-content-between align-items-start gap-2 mb-3 flex-wrap">
  <div>
    <h3 class="mb-1">{{ _("Admin logs") }}</h3>
    <div class="small-muted">{{ _("View log files stored by ButSystem.") }}</div>
  </div>
  <a class="btn btn-ghost" href="{{ url_for('admin_panel') }}">{{ _("Back") }}</a>
</div>
<div class="row g-3">
  <div class="col-12 col-lg-4">
    <div class="card-soft p-3">
      <div class="fw-semibold mb-2">{{ _("Log files") }}</div>
      {% if files %}
      <div class="d-grid gap-2">
        {% for f in files %}
        <a class="btn btn-ghost text-start" href="{{ url_for('admin_logs', name=f.name) }}">{{ f.name }} <span class="small-muted">({{ f.size }} B)</span></a>
        {% endfor %}
      </div>
      {% else %}
      <div class="small-muted">{{ _("No log files found.") }}</div>
      {% endif %}
    </div>
  </div>
  <div class="col-12 col-lg-8">
    <div class="card-soft p-3">
      <div class="fw-semibold mb-2">{{ selected_name or _("Select a log") }}</div>
      <pre style="white-space:pre-wrap;word-break:break-word;max-height:70dvh;overflow:auto;margin:0">{{ selected_content or _("Choose a log file from the left.") }}</pre>
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["files.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-xl-row justify-content-between align-items-start gap-3 mb-3">
  <div>
    <h3 class="mb-1">{{ _("Files") }}</h3>
    <div class="small-muted">{{ _("Path") }}: /{{ relpath }} <span class="badge badge-soft ms-2">{{ _("Private user vault") }}</span></div>
    <div class="small-muted mt-1">{{ storage.used_h }} {{ _("used") }} · {{ storage.free_h }} {{ _("free") }} · {{ storage.percent }}%</div>
  </div>
  <div class="d-flex flex-wrap gap-2">
    {% if relpath %}<a class="btn btn-ghost" href="{{ url_for('files', p=parent_relpath) }}">{{ _("Up") }}</a>{% endif %}
    <button class="btn btn-ghost" data-bs-toggle="collapse" data-bs-target="#mkdirBox">{{ _("New folder") }}</button>
    <button class="btn btn-accent" data-bs-toggle="collapse" data-bs-target="#uploadBox">{{ _("Upload") }}</button>
    <a class="btn btn-ghost" href="{{ url_for('file_activity') }}">{{ _("Activity") }}</a>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <form class="row g-2 align-items-end" method="get" action="{{ url_for('files') }}">
    <input type="hidden" name="p" value="{{ relpath }}">
    <div class="col-12 col-lg-4">
      <label class="form-label">{{ _("Search") }}</label>
      <input class="form-control" name="q" value="{{ query }}" placeholder="{{ _('Search this folder and subfolders…') }}">
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Category") }}</label>
      <select class="form-select" name="category">
        {% for key,label in categories %}<option value="{{ key }}" {% if category==key %}selected{% endif %}>{{ _(label) }}</option>{% endfor %}
      </select>
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Sort") }}</label>
      <select class="form-select" name="sort">
        <option value="name" {% if sort=='name' %}selected{% endif %}>{{ _("Name") }}</option>
        <option value="mtime" {% if sort=='mtime' %}selected{% endif %}>{{ _("Modified") }}</option>
        <option value="size" {% if sort=='size' %}selected{% endif %}>{{ _("Size") }}</option>
        <option value="type" {% if sort=='type' %}selected{% endif %}>{{ _("Type") }}</option>
      </select>
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Order") }}</label>
      <select class="form-select" name="order">
        <option value="asc" {% if order=='asc' %}selected{% endif %}>{{ _("Ascending") }}</option>
        <option value="desc" {% if order=='desc' %}selected{% endif %}>{{ _("Descending") }}</option>
      </select>
    </div>
    <div class="col-6 col-lg-2 d-grid"><button class="btn btn-ghost" type="submit">{{ _("Apply") }}</button></div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Minimum size (MB)") }}</label>
      <input class="form-control" type="number" min="0" name="size_min" value="{{ size_min }}">
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Maximum size (MB)") }}</label>
      <input class="form-control" type="number" min="0" name="size_max" value="{{ size_max }}">
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Modified from") }}</label>
      <input class="form-control" type="date" name="date_from" value="{{ date_from }}">
    </div>
    <div class="col-6 col-lg-2">
      <label class="form-label">{{ _("Modified to") }}</label>
      <input class="form-control" type="date" name="date_to" value="{{ date_to }}">
    </div>
    <div class="col-12 col-lg-4 d-grid"><a class="btn btn-ghost" href="{{ url_for('files', p=relpath) }}">{{ _("Reset filters") }}</a></div>
  </form>
</div>

<div id="mkdirBox" class="collapse mb-3">
  <div class="card-soft p-3">
    <form method="post" action="{{ url_for('mkdir') }}" data-confirm="{{ _('Create this folder?') }}">
      <input type="hidden" name="p" value="{{ relpath }}">
      <div class="row g-2 align-items-end">
        <div class="col-12 col-md-8"><label class="form-label">{{ _("Folder name") }}</label><input class="form-control" name="name" required maxlength="255"></div>
        <div class="col-12 col-md-4"><button class="btn btn-ghost w-100" type="submit">{{ _("Create") }}</button></div>
      </div>
    </form>
  </div>
</div>

<div id="uploadBox" class="collapse mb-3">
  <div class="card-soft p-3">
    <form id="vaultUploadForm" method="post" action="{{ url_for('upload') }}" enctype="multipart/form-data">
      <input type="hidden" name="p" value="{{ relpath }}">
      <div class="row g-2 align-items-end">
        <div class="col-12 col-lg-6"><label class="form-label">{{ _("Choose files") }}</label><input id="vaultFileInput" class="form-control" type="file" name="files" multiple required></div>
        <div class="col-12 col-lg-3">
          <label class="form-label">{{ _("When a name already exists") }}</label>
          <select id="vaultConflict" class="form-select" name="conflict">
            <option value="keep">{{ _("Keep both") }}</option>
            <option value="replace">{{ _("Replace after confirmation") }}</option>
            <option value="cancel">{{ _("Cancel that file") }}</option>
          </select>
        </div>
        <div class="col-8 col-lg-2"><button id="vaultUploadButton" class="btn btn-accent w-100" type="submit">{{ _("Upload") }}</button></div>
        <div class="col-4 col-lg-1"><button id="vaultCancelButton" class="btn btn-ghost w-100" type="button" disabled>{{ _("Cancel") }}</button></div>
      </div>
      <div class="small-muted mt-2">{{ _("Maximum size per file: 10 GB. Uploads use 16 MB resumable chunks and stop before storage reaches 85% usage.") }}</div>
      <div id="vaultUploadProg" class="mt-3" style="display:none;">
        <div class="progress"><div id="vaultUploadBar" class="progress-bar" role="progressbar" style="width:0%"></div></div>
        <div id="vaultUploadText" class="small-muted mt-2"></div>
        <div id="vaultUploadList" class="small-muted mt-2 d-grid gap-1"></div>
      </div>
    </form>
  </div>
</div>

<form id="bulkForm" method="post" action="{{ url_for('file_bulk_action') }}" class="card-soft p-3">
  <input type="hidden" name="return_p" value="{{ relpath }}">
  <div class="d-flex flex-column flex-lg-row gap-2 align-items-lg-end mb-3">
    <div><label class="form-label">{{ _("Bulk action") }}</label><select class="form-select" name="action" id="bulkAction"><option value="download">{{ _("Download selected as ZIP") }}</option><option value="move">{{ _("Move selected") }}</option><option value="delete">{{ _("Delete selected") }}</option></select></div>
    <div class="flex-grow-1"><label class="form-label">{{ _("Destination folder") }}</label><select class="form-select" name="destination"><option value="">/</option>{% for f in folder_choices %}<option value="{{ f }}">/{{ f }}</option>{% endfor %}</select></div>
    <button class="btn btn-ghost" type="submit">{{ _("Apply to selected") }}</button>
    <button class="btn btn-ghost" type="button" id="selectAllButton">{{ _("Select all") }}</button>
  </div>
  <div class="table-responsive">
    <table class="table table-dark table-striped align-middle mb-0">
      <thead><tr><th style="width:3%"></th><th style="width:31%">{{ _("Name") }}</th><th style="width:15%">{{ _("Category") }}</th><th style="width:12%">{{ _("Size") }}</th><th style="width:18%">{{ _("Modified") }}</th><th style="width:21%">{{ _("Actions") }}</th></tr></thead>
      <tbody>
      {% for e in entries %}
        <tr>
          <td><input class="form-check-input bulk-check" type="checkbox" name="entry" value="{{ e.relpath }}"></td>
          <td>{% if e.is_dir %}📁 <a href="{{ url_for('files', p=e.relpath) }}">{{ e.name }}</a>{% else %}📄 {{ e.name }}{% endif %}{% if e.display_parent %}<div class="small-muted">/{{ e.display_parent }}</div>{% endif %}</td>
          <td><span class="small-muted">{{ e.category_label }}</span></td>
          <td>{{ e.size_h }}</td>
          <td class="small-muted">{{ e.mtime_h }}</td>
          <td><div class="d-flex flex-wrap gap-1">
            {% if not e.is_dir %}<a class="btn btn-sm btn-ghost" href="{{ url_for('view_file', p=e.relpath) }}" target="_blank">{{ _("Open") }}</a>{% endif %}
            <a class="btn btn-sm btn-ghost" href="{{ url_for('download', p=e.relpath) }}">{{ _("Download") }}</a>
            <a class="btn btn-sm btn-ghost" href="{{ url_for('file_details', p=e.relpath) }}">{{ _("Details") }}</a>
            <a class="btn btn-sm btn-ghost" href="{{ url_for('file_move', p=e.relpath) }}">{{ _("Move") }}</a>
            <a class="btn btn-sm btn-ghost" href="{{ url_for('file_rename', p=e.relpath) }}">{{ _("Rename") }}</a>
            <button class="btn btn-sm btn-ghost" type="submit" name="p" value="{{ e.relpath }}" formaction="{{ url_for('delete') }}" formmethod="post" onclick="return confirm({{ _('Permanently delete this entry?')|tojson }})">{{ _("Delete") }}</button>
          </div></td>
        </tr>
      {% endfor %}
      {% if not entries %}<tr><td colspan="6" class="small-muted">{{ _("No matching entries were found.") }}</td></tr>{% endif %}
      </tbody>
    </table>
  </div>
</form>

<script nonce="{{ csp_nonce }}">
(function(){
  const form=document.getElementById('vaultUploadForm'), input=document.getElementById('vaultFileInput');
  const conflict=document.getElementById('vaultConflict'), prog=document.getElementById('vaultUploadProg');
  const bar=document.getElementById('vaultUploadBar'), txt=document.getElementById('vaultUploadText');
  const list=document.getElementById('vaultUploadList'), cancel=document.getElementById('vaultCancelButton');
  const submit=document.getElementById('vaultUploadButton');
  const csrf=(document.querySelector('meta[name="csrf-token"]')||{}).content||'';
  const MAX=10*1024*1024*1024, CHUNK=16*1024*1024;
  let controller=null, cancelled=false, currentUploadId='';
  async function jsonPost(url,obj){const r=await fetch(url,{method:'POST',headers:{'Content-Type':'application/json','X-CSRF-Token':csrf},body:JSON.stringify(obj),signal:controller.signal});return {r,j:await r.json().catch(()=>({}))};}
  async function chunkPost(fd){let last;for(let attempt=1;attempt<=3;attempt++){try{const r=await fetch('{{ url_for("api_upload_chunk") }}',{method:'POST',headers:{'X-CSRF-Token':csrf},body:fd,signal:controller.signal});const j=await r.json().catch(()=>({}));if(r.ok&&j.ok)return j;last=j.error||r.status;}catch(e){last=e;}await new Promise(res=>setTimeout(res,600*attempt));}throw new Error(String(last||'upload_failed'));}
  if(form&&input&&window.fetch){
    cancel.addEventListener('click',()=>{cancelled=true;const id=currentUploadId;currentUploadId='';if(controller)controller.abort();if(id){fetch('{{ url_for("api_upload_cancel") }}',{method:'POST',headers:{'Content-Type':'application/json','X-CSRF-Token':csrf},body:JSON.stringify({upload_id:id})}).catch(()=>{});}txt.textContent={{ _('Upload cancelled.')|tojson }};});
    form.addEventListener('submit',async e=>{
      const files=Array.from(input.files||[]);if(!files.length)return;
      if(files.some(f=>f.size>MAX)){e.preventDefault();alert({{ _('One or more files exceed the 10 GB limit.')|tojson }});return;}
      if(conflict.value==='replace'&&!confirm({{ _('Existing files with the same name will be replaced. Continue?')|tojson }})){e.preventDefault();return;}
      e.preventDefault();cancelled=false;controller=new AbortController();submit.disabled=true;cancel.disabled=false;prog.style.display='';list.innerHTML='';bar.style.width='0%';
      const totalBytes=files.reduce((a,f)=>a+f.size,0)||1;let completedBytes=0;
      try{
        for(let fi=0;fi<files.length;fi++){
          if(cancelled)throw new Error('cancelled');const file=files[fi];const row=document.createElement('div');row.textContent=file.name+' — 0%';list.appendChild(row);
          const totalChunks=Math.max(1,Math.ceil(file.size/CHUNK));
          const init=await jsonPost('{{ url_for("api_upload_init") }}',{p:(form.querySelector('[name="p"]')||{}).value||'',filename:file.name,total_chunks:totalChunks,total_size:file.size,conflict:conflict.value});
          if(!init.r.ok||!init.j.ok){row.textContent=file.name+' — '+(init.j.error||'failed');if(conflict.value==='cancel'&&init.j.error==='exists')continue;throw new Error(init.j.error||'init_failed');}
          const uploadId=init.j.upload_id;currentUploadId=uploadId;
          for(let i=0;i<totalChunks;i++){
            const start=i*CHUNK,end=Math.min(file.size,start+CHUNK),blob=file.slice(start,end),fd=new FormData();
            fd.append('upload_id',uploadId);fd.append('index',String(i));fd.append('total',String(totalChunks));fd.append('chunk',blob,file.name+'.part');
            await chunkPost(fd);const fileDone=Math.min(file.size,end);const overall=completedBytes+fileDone;const pct=Math.round((overall/totalBytes)*100);bar.style.width=pct+'%';row.textContent=file.name+' — '+Math.round((fileDone/Math.max(file.size,1))*100)+'%';txt.textContent={{ _('Uploading')|tojson }}+' '+(fi+1)+'/'+files.length+' · '+pct+'%';
          }
          currentUploadId='';completedBytes+=file.size;row.textContent=file.name+' — 100%';
        }
        txt.textContent={{ _('Upload completed. Refreshing…')|tojson }};window.location.reload();
      }catch(err){if(String(err).includes('AbortError')||cancelled){txt.textContent={{ _('Upload cancelled.')|tojson }};}else{txt.textContent={{ _('Upload failed: ')|tojson }}+String(err);}submit.disabled=false;cancel.disabled=true;}
    });
  }
  const selectAll=document.getElementById('selectAllButton');if(selectAll)selectAll.addEventListener('click',()=>{const boxes=Array.from(document.querySelectorAll('.bulk-check'));const next=boxes.some(x=>!x.checked);boxes.forEach(x=>x.checked=next);});
  const bulk=document.getElementById('bulkForm');if(bulk)bulk.addEventListener('submit',e=>{if(!bulk.querySelector('.bulk-check:checked')){e.preventDefault();alert({{ _('Select at least one entry.')|tojson }});return;}const action=document.getElementById('bulkAction').value;if(action==='delete'&&!confirm({{ _('Permanently delete every selected entry?')|tojson }}))e.preventDefault();});
})();
</script>
{% endblock %}
"""

TEMPLATES["file_details.html"] = r"""
{% extends "base.html" %}{% block content %}
<div class="d-flex justify-content-between align-items-start gap-2 mb-3"><div><h3 class="mb-1">{{ _("File details") }}</h3><div class="small-muted">/{{ relpath }}</div></div><a class="btn btn-ghost" href="{{ url_for('files', p=parent_relpath) }}">{{ _("Back") }}</a></div>
<div class="row g-3">
  <div class="col-12 col-lg-7"><div class="card-soft p-3"><dl class="row mb-0"><dt class="col-sm-4">{{ _("Name") }}</dt><dd class="col-sm-8">{{ info.name }}</dd><dt class="col-sm-4">{{ _("Type") }}</dt><dd class="col-sm-8">{{ info.kind }}</dd><dt class="col-sm-4">{{ _("Category") }}</dt><dd class="col-sm-8">{{ info.category }}</dd><dt class="col-sm-4">MIME</dt><dd class="col-sm-8">{{ info.mime }}</dd><dt class="col-sm-4">{{ _("Size") }}</dt><dd class="col-sm-8">{{ info.size_h }} ({{ info.size }} bytes)</dd><dt class="col-sm-4">{{ _("Created") }}</dt><dd class="col-sm-8">{{ info.created }}</dd><dt class="col-sm-4">{{ _("Modified") }}</dt><dd class="col-sm-8">{{ info.modified }}</dd>{% if checksum %}<dt class="col-sm-4">SHA-256</dt><dd class="col-sm-8" style="word-break:break-all">{{ checksum }}</dd>{% endif %}</dl><div class="d-flex flex-wrap gap-2 mt-3"><a class="btn btn-ghost" href="{{ url_for('download', p=relpath) }}">{{ _("Download") }}</a>{% if not info.is_dir %}<a class="btn btn-ghost" target="_blank" href="{{ url_for('view_file', p=relpath) }}">{{ _("Open") }}</a><a class="btn btn-ghost" href="{{ url_for('file_details', p=relpath, checksum=1) }}">{{ _("Calculate SHA-256") }}</a>{% endif %}<a class="btn btn-ghost" href="{{ url_for('file_move', p=relpath) }}">{{ _("Move") }}</a><a class="btn btn-ghost" href="{{ url_for('file_rename', p=relpath) }}">{{ _("Rename") }}</a></div></div></div>
  <div class="col-12 col-lg-5"><div class="card-soft p-3 mb-3"><h5>{{ _("Create controlled share link") }}</h5><form method="post" action="{{ url_for('file_share_create') }}" data-confirm="{{ _('Create this share link?') }}"><input type="hidden" name="p" value="{{ relpath }}"><label class="form-label">{{ _("Expires after hours") }}</label><input class="form-control mb-2" type="number" min="1" max="720" name="hours" value="24"><label class="form-label">{{ _("Optional password") }}</label><input class="form-control mb-2" type="password" name="password" maxlength="128"><button class="btn btn-accent w-100" type="submit">{{ _("Create link") }}</button></form></div>
  <div class="card-soft p-3"><h5>{{ _("Active share links") }}</h5>{% for s in shares %}<div class="border rounded p-2 mb-2"><a style="word-break:break-all" href="{{ s.url }}" target="_blank">{{ s.url }}</a><div class="small-muted">{{ _("Expires") }}: {{ s.expires_at or _('Never') }} · {% if s.protected %}{{ _("Password protected") }}{% else %}{{ _("No password") }}{% endif %}</div><form method="post" action="{{ url_for('file_share_revoke', sid=s.id) }}" class="mt-2" data-confirm="{{ _('Revoke this share link?') }}"><button class="btn btn-sm btn-ghost" type="submit">{{ _("Revoke") }}</button></form></div>{% else %}<div class="small-muted">{{ _("No active share links.") }}</div>{% endfor %}</div></div>
</div>
<div class="card-soft p-3 mt-3"><h5>{{ _("Comments") }}</h5><form method="post" action="{{ url_for('file_comment_add') }}" class="mb-3"><input type="hidden" name="p" value="{{ relpath }}"><textarea class="form-control mb-2" name="body" maxlength="2000" required placeholder="{{ _('Write a comment about this entry…') }}"></textarea><button class="btn btn-accent" type="submit">{{ _("Add comment") }}</button></form>{% for c in comments %}<div class="border rounded p-2 mb-2"><div class="d-flex justify-content-between gap-2"><strong>{{ c.author }}</strong><span class="small-muted">{{ c.created_at }}</span></div><div style="white-space:pre-wrap">{{ c.body }}</div><form method="post" action="{{ url_for('file_comment_delete', cid=c.id) }}" class="mt-2" data-confirm="{{ _('Delete this comment?') }}"><input type="hidden" name="p" value="{{ relpath }}"><button class="btn btn-sm btn-ghost" type="submit">{{ _("Delete") }}</button></form></div>{% else %}<div class="small-muted">{{ _("No comments have been added.") }}</div>{% endfor %}</div>
{% endblock %}
"""

TEMPLATES["file_move.html"] = r"""
{% extends "base.html" %}{% block content %}<div class="card-soft p-3"><h3>{{ _("Move entry") }}</h3><div class="small-muted mb-3">/{{ relpath }}</div><form method="post" data-confirm="{{ _('Move this entry?') }}"><input type="hidden" name="p" value="{{ relpath }}"><label class="form-label">{{ _("Destination folder") }}</label><select class="form-select mb-3" name="destination"><option value="">/</option>{% for f in folder_choices %}<option value="{{ f }}">/{{ f }}</option>{% endfor %}</select><div class="d-flex gap-2"><button class="btn btn-accent" type="submit">{{ _("Move") }}</button><a class="btn btn-ghost" href="{{ url_for('files', p=parent_relpath) }}">{{ _("Cancel") }}</a></div></form></div>{% endblock %}
"""

TEMPLATES["file_rename.html"] = r"""
{% extends "base.html" %}{% block content %}<div class="card-soft p-3"><h3>{{ _("Rename entry") }}</h3><div class="small-muted mb-3">/{{ relpath }}</div><form method="post" data-confirm="{{ _('Rename this entry?') }}"><input type="hidden" name="p" value="{{ relpath }}"><label class="form-label">{{ _("New name") }}</label><input class="form-control mb-3" name="new_name" value="{{ name }}" required maxlength="255"><div class="d-flex gap-2"><button class="btn btn-accent" type="submit">{{ _("Rename") }}</button><a class="btn btn-ghost" href="{{ url_for('files', p=parent_relpath) }}">{{ _("Cancel") }}</a></div></form></div>{% endblock %}
"""

TEMPLATES["file_activity.html"] = r"""
{% extends "base.html" %}{% block content %}<div class="d-flex justify-content-between align-items-start mb-3"><div><h3>{{ _("File activity") }}</h3><div class="small-muted">{{ _("Recent changes and downloads in your vault") }}</div></div><a class="btn btn-ghost" href="{{ url_for('files') }}">{{ _("Back") }}</a></div><div class="card-soft p-3"><div class="table-responsive"><table class="table table-dark table-striped"><thead><tr><th>{{ _("Time") }}</th><th>{{ _("Action") }}</th><th>{{ _("Path") }}</th><th>{{ _("Details") }}</th></tr></thead><tbody>{% for a in activity %}<tr><td class="small-muted">{{ a.created_at }}</td><td>{{ a.action }}</td><td style="word-break:break-all">/{{ a.relpath }}</td><td class="small-muted">{{ a.detail or '' }}</td></tr>{% else %}<tr><td colspan="4" class="small-muted">{{ _("No file activity yet.") }}</td></tr>{% endfor %}</tbody></table></div></div>{% endblock %}
"""

TEMPLATES["public_share.html"] = r"""
{% extends "base.html" %}{% block content %}<div class="card-soft p-3 mx-auto" style="max-width:760px"><h3>{{ _("Shared file") }}</h3>{% if locked %}<div class="small-muted mb-3">{{ _("This share link is password protected.") }}</div><form method="post"><label class="form-label">{{ _("Password") }}</label><input class="form-control mb-3" type="password" name="password" required><button class="btn btn-accent" type="submit">{{ _("Open share") }}</button></form>{% else %}<div class="mb-2"><strong>{{ name }}</strong></div><div class="small-muted mb-3">{{ kind }} · {{ size_h }} · {{ _("Expires") }}: {{ expires_at or _('Never') }}</div><a class="btn btn-accent" href="{{ url_for('public_share_download', token=token) }}">{{ _("Download") }}</a>{% endif %}</div>{% endblock %}
"""

TEMPLATES["chats.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="chat-shell">
  <div class="chat-list">
    <div class="card-soft p-3 mb-3">
      <h4 class="mb-1">Chats</h4>
      <div class="small-muted">Online Now {{ online_count }} / Offline Now {{ offline_count }}</div>
      <div class="small-muted">Type to search users (username or nickname)</div>

      <div class="suggest-wrap mt-2">
        <input id="userSearch" class="form-control" placeholder="Search user..." autocomplete="off">
        <div id="suggestBox" class="suggest-list"></div>
      </div>
      <div class="d-flex gap-2 mt-2 flex-wrap">
        <a class="btn btn-ghost btn-sm" href="{{ url_for('profiler') }}">{{ _('Back') }}</a>
        <a class="btn btn-ghost btn-sm" href="{{ url_for('groups') }}">Groups</a>
      </div>
    </div>

    <div class="card-soft p-3">
      <div class="small-muted mb-2">{{ _("Pinned") }}</div>
      <a class="user-item text-decoration-none" href="{{ url_for('chat_with', username=me) }}">
        <div class="avatar-wrap {% if has_active_story(me) %}story-ring{% endif %}">
          {% if self_has_pic %}
            <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=me) }}" alt="" onclick="toggleImageModal(this.src)">
          {% else %}
            <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
          {% endif %}
        </div>
        <div class="flex-grow-1">
          <div class="fw-bold">{{ _("Saved messages") }}</div>
          <div class="small-muted">@{{ me }}</div>
        </div>
        <span class="pill online">📌</span>
      </a>

      <hr class="my-3"/>

      <div class="small-muted mb-2">Online</div>
      {% if users|selectattr("online")|list %}
        {% for u in users if u.online %}
          <a class="user-item text-decoration-none" href="{{ url_for('chat_with', username=u.username) }}">
            <div class="avatar-wrap {% if has_active_story(u.username) %}story-ring{% endif %}">
              {% if u.has_pic %}
                <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=u.username) }}" alt="" onclick="toggleImageModal(this.src)">
              {% else %}
                <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
              {% endif %}
            </div>
            <div class="flex-grow-1">
              <div class="fw-bold">{{ u.nickname }}</div>
              <div class="small-muted">@{{ u.username }}</div>
            </div>
            {% set uc = unread_map.get(u.username, 0) %}
            <span class="pill online">Online</span>
            {% if uc and uc>0 %}<span class="notif-badge ms-2">{{ uc }}</span>{% endif %}
          </a>
        {% endfor %}
      {% else %}
        <div class="small-muted">Online Now 0</div>
      {% endif %}

      <hr class="my-3"/>

      <div class="small-muted mb-2">Offline</div>
      {% if users|rejectattr("online")|list %}
        {% for u in users if not u.online %}
          <a class="user-item text-decoration-none" href="{{ url_for('chat_with', username=u.username) }}">
            <div class="avatar-wrap {% if has_active_story(u.username) %}story-ring{% endif %}">
              {% if u.has_pic %}
                <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=u.username) }}" alt="" onclick="toggleImageModal(this.src)">
              {% else %}
                <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
              {% endif %}
            </div>
            <div class="flex-grow-1">
              <div class="fw-bold">{{ u.nickname }}</div>
              <div class="small-muted">@{{ u.username }}</div>
            </div>
            {% set uc = unread_map.get(u.username, 0) %}
            <span class="pill offline">Offline</span>
            {% if uc and uc>0 %}<span class="notif-badge ms-2">{{ uc }}</span>{% endif %}
          </a>
        {% endfor %}
      {% else %}
        <div class="small-muted">Offline Now 0</div>
      {% endif %}
    </div>
  </div>

  <div class="chat-thread"></div>
</div>
{% endblock %}

{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const inp = document.getElementById("userSearch");
  const box = document.getElementById("suggestBox");
  let t=null;

  function esc(s){ return (s||"").replace(/[&<>"]/g, c=>({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;" }[c])); }

  function item(u){
    const pic = u.has_pic ? `<img class="avatar-img pfp-clickable" src="/profile/pic/${encodeURIComponent(u.username)}" alt="" onclick="toggleImageModal(this.src)">` : `<div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>`;
    const status = u.online ? `<span class="pill online">Online</span>` : `<span class="pill offline">Offline</span>`;
    const ringCls = u.has_story ? " story-ring" : "";
    return `<a class="suggest-item" href="/chat/${encodeURIComponent(u.username)}">
      <div class="d-flex align-items-center gap-2 flex-wrap justify-content-end">
        <div class="avatar-wrap${ringCls}">${pic}</div>
        <div class="text-start">
          <div class="suggest-name">${esc(u.nickname||u.username)}</div>
          <div class="small-muted">@${esc(u.username)}</div>
        </div>
      </div>
      ${status}
    </a>`;
  }

  async function query(q){
    const r = await fetch(`/api/users?q=${encodeURIComponent(q)}`);
    if(!r.ok) return;
    const data = await r.json();
    const users = data.users || [];
    if(!users.length){ box.style.display="none"; box.innerHTML=""; return; }
    box.innerHTML = users.map(item).join("");
    box.style.display="block";
  }

  if(inp){
    inp.addEventListener("input", ()=>{
      const q = inp.value.trim();
      if(t) clearTimeout(t);
      if(!q){ box.style.display="none"; box.innerHTML=""; return; }
      t=setTimeout(()=>query(q), 120);
    });
    inp.addEventListener("focus", ()=>{ const q=inp.value.trim(); if(q) query(q); });
    inp.addEventListener("blur", ()=>setTimeout(()=>{ box.style.display="none"; }, 180));
  }
})();
</script>
{% endblock %}"""

TEMPLATES["chat_thread.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="chat-shell">
  <div class="chat-list">
    <div class="card-soft p-3 mb-3">
      <h4 class="mb-1">Chats</h4>
      <div class="small-muted">Online Now {{ online_count }} / Offline Now {{ offline_count }}</div>
      <div class="small-muted">Type to search users (username or nickname)</div>
      <div class="suggest-wrap mt-2">
        <input id="userSearch" class="form-control" placeholder="Search user..." autocomplete="off">
        <div id="suggestBox" class="suggest-list"></div>
      </div>
      <div class="d-flex gap-2 mt-2 flex-wrap">
        <a class="btn btn-ghost btn-sm" href="{{ url_for('chats') }}">{{ _('Back') }}</a>
        <a class="btn btn-ghost btn-sm" href="{{ url_for('profiler') }}">Home</a>
      </div>
    </div>

    <div class="card-soft p-3">
      <div class="small-muted mb-2">{{ _("Pinned") }}</div>
      <a class="user-item text-decoration-none {% if peer==me %}active{% endif %}" href="{{ url_for('chat_with', username=me) }}">
        <div class="avatar-wrap {% if has_active_story(me) %}story-ring{% endif %}">
          {% if self_has_pic %}
            <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=me) }}" alt="" onclick="toggleImageModal(this.src)">
          {% else %}
            <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
          {% endif %}
        </div>
        <div class="flex-grow-1">
          <div class="fw-bold">{{ _("Saved messages") }}</div>
          <div class="small-muted">@{{ me }}</div>
        </div>
        <span class="pill online">📌</span>
      </a>

      <hr class="my-3"/>

      <div class="small-muted mb-2">Online</div>
      {% if users|selectattr("online")|list %}
        {% for u in users if u.online %}
          <a class="user-item text-decoration-none {% if u.username==peer %}active{% endif %}" href="{{ url_for('chat_with', username=u.username) }}">
            <div class="avatar-wrap {% if has_active_story(u.username) %}story-ring{% endif %}">
              {% if u.has_pic %}
                <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=u.username) }}" alt="" onclick="toggleImageModal(this.src)">
              {% else %}
                <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
              {% endif %}
            </div>
            <div class="flex-grow-1">
              <div class="fw-bold">{{ u.nickname }}</div>
              <div class="small-muted">@{{ u.username }}</div>
            </div>
            {% set uc = unread_map.get(u.username, 0) %}
            <span class="pill online">Online</span>
            {% if uc and uc>0 %}<span class="notif-badge ms-2">{{ uc }}</span>{% endif %}
          </a>
        {% endfor %}
      {% else %}
        <div class="small-muted">Online Now 0</div>
      {% endif %}

      <hr class="my-3"/>

      <div class="small-muted mb-2">Offline</div>
      {% if users|rejectattr("online")|list %}
        {% for u in users if not u.online %}
          <a class="user-item text-decoration-none {% if u.username==peer %}active{% endif %}" href="{{ url_for('chat_with', username=u.username) }}">
            <div class="avatar-wrap {% if has_active_story(u.username) %}story-ring{% endif %}">
              {% if u.has_pic %}
                <img class="avatar-img pfp-clickable" src="{{ url_for('profile_pic', username=u.username) }}" alt="" onclick="toggleImageModal(this.src)">
              {% else %}
                <div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>
              {% endif %}
            </div>
            <div class="flex-grow-1">
              <div class="fw-bold">{{ u.nickname }}</div>
              <div class="small-muted">@{{ u.username }}</div>
            </div>
            {% set uc = unread_map.get(u.username, 0) %}
            <span class="pill offline">Offline</span>
            {% if uc and uc>0 %}<span class="notif-badge ms-2">{{ uc }}</span>{% endif %}
          </a>
        {% endfor %}
      {% else %}
        <div class="small-muted">Offline Now 0</div>
      {% endif %}
    </div>
  </div>

  <div class="chat-thread">
    <div class="card-soft p-3">
      <div class="d-flex justify-content-between align-items-start gap-2">
        <div>
          <div class="d-flex align-items-center gap-2 flex-wrap">
            {% if peer_display|lower != "saved messages" %}<h4 class="mb-0">{{ peer_display }}</h4>{% endif %}
            {% if not is_self_chat %}<span class="small-muted" style="white-space:nowrap">{{ "🟢 online" if peer_online else "⚫ offline" }}</span>{% endif %}
            {% if not is_self_chat and has_active_story(peer) %}<a class="btn btn-ghost btn-sm" href="{{ url_for('story_view_user', username=peer) }}">🟣 {{ _('Story') }}</a>{% endif %}
          </div>
        </div>
</div>
    </div>

    <div class="card-soft p-3 mt-3" style="height:60vh; overflow:auto;" id="msgBox">
      {% for m in messages %}
        <div class="msg-row {{ 'me' if m.sender==me else 'them' }}">
          <div class="bubble {{ 'me' if m.sender==me else 'them' }}" data-mid="{{ m.id }}" data-kind="{{ m.kind }}" data-sender="{{ m.sender }}">
            {% if m.kind == "text" %}
              <span class="msg-text">{{ m.body }}</span>
              {% if m.edited_at_local %}<span class="small-muted"> (edited)</span>{% endif %}
            {% elif m.kind == "voice" %}
              <audio controls preload="metadata">
                <source src="{{ url_for('dm_voice_stream', vid=m.voice_id) }}" type="{{ m.voice_mime }}">
              </audio>
            {% elif m.kind == "file" %}
              {% if m.file_is_image %}
                <img src="{{ url_for('dm_file_stream', fid=m.file_id) }}" alt="{{ m.file_name }}"/>
              {% elif m.file_is_video %}
                <video controls playsinline preload="metadata">
                  <source src="{{ url_for('dm_file_stream', fid=m.file_id) }}" type="{{ m.file_mime }}">
                </video>
              {% elif m.file_is_audio %}
                <audio controls preload="metadata">
                  <source src="{{ url_for('dm_file_stream', fid=m.file_id) }}" type="{{ m.file_mime }}">
                </audio>
              {% else %}
                <a class="file-chip" href="{{ url_for('dm_file_download', fid=m.file_id) }}">📎 {{ m.file_name }}</a>
                <div class="small-muted mt-1">{{ m.file_size_h }}</div>
              {% endif %}
            {% else %}
              <span class="msg-text">{{ m.body }}</span>
            {% endif %}
          </div>
          <div class="msg-meta">
    <span class="ts" data-utc="{{ m.created_at_utc }}">{{ m.created_at_local }}</span>{% if m.deleted %} • deleted{% endif %}
    {% if m.sender==me %}
      <span class="dm-ticks {% if m.read_at_local %}seen{% elif m.delivered_at_local %}delivered{% else %}sent{% endif %}" data-mid="{{ m.id }}"
            title="{% if m.read_at_local %}Seen {{ m.read_at_local }}{% elif m.delivered_at_local %}Delivered{% else %}Sent{% endif %}">
        {% if m.read_at_local %}✔✔{% elif m.delivered_at_local %}✔✔{% else %}✔{% endif %}
      </span>
    {% endif %}
  </div>
        </div>
      {% endfor %}
    </div>

    <div class="card-soft p-3 mt-3">
      <form method="post" action="{{ url_for('dm_send', username=peer) }}" enctype="multipart/form-data" id="sendForm">
        <div class="d-flex gap-2 align-items-end">
          <textarea class="form-control msg-input" name="body" rows="1" placeholder="Message..." style="resize:none;"></textarea>
          <button class="btn btn-accent btn-send" type="submit" aria-label="Send" title="Send">➡️</button>
        </div>

      <div class="composer-actions mt-2" aria-label="Message actions">
        <input class="file-hidden" type="file" name="file" id="fileInput">
        <label class="btn btn-ghost btn-sm icon-only mb-0" for="fileInput" title="Send file" aria-label="Send file">📎</label>

        <input class="file-hidden" type="file" name="gif" id="gifInput" accept="image/gif">
        <button class="btn btn-ghost btn-sm icon-only" type="button" id="gifBtn" title="GIFs" aria-label="GIFs">🖼️</button>

        <input class="file-hidden" type="file" name="voice" id="voiceInput" accept="audio/*">
        <button class="btn btn-ghost btn-sm icon-only" type="button" id="recBtn" title="Send voice message" aria-label="Send voice message">🎙️</button>
      </div>
      <div class="small-muted mt-1 composer-status" id="recStatus" aria-live="polite"></div>
      </form>
    </div>
  </div>
</div>

  <div id="actionSheet">
    <div class="sheet">
      <button type="button" id="actEdit">✏️ Edit message</button>
      <button type="button" id="actDelete" class="danger">🗑️ Delete</button>
      <button type="button" id="actCancel" class="closex">Cancel</button>
    </div>
  </div>
{% endblock %}

{% block scripts %}
<script nonce="{{ csp_nonce }}">

const MSG_VOICE_UPLOAD_FAIL = {{ _("Upload failed. Please choose an audio file.")|tojson }};
(function(){
  try{ if("scrollRestoration" in history) history.scrollRestoration = "manual"; }catch(e){}
  // Keep presence alive (scoped by host)
  async function ping(){
    try{ await fetch("/api/ping", {method:"POST"}); }catch(e){}
  }
  setInterval(ping, 15000);
  ping();

  // Faster presence refresh in chats list/header (no page refresh)
  async function refreshPresence(){
    try{
      const r = await fetch("/api/presence", {headers:{"Accept":"application/json"}});
      if(!r.ok) return;
      const data = await r.json().catch(()=>null);
      const map = (data && data.items) ? data.items : {};
      document.querySelectorAll('.user-item').forEach(a=>{
        try{
          const h = a.getAttribute('href') || '';
          const m = h.match(/\/chat\/([^/?#]+)/);
          if(!m) return;
          const u = decodeURIComponent(m[1]);
          const pill = a.querySelector('.pill.online, .pill.offline');
          if(!pill) return;
          const on = !!map[u];
          pill.classList.remove('online','offline');
          pill.classList.add(on ? 'online' : 'offline');
          pill.textContent = on ? 'Online' : 'Offline';
        }catch(e){}
      });
      const head = document.querySelector('.chat-thread .small-muted[style*="white-space"]');
      const peer = {{ peer|tojson }};
      if(head && peer && peer !== {{ me|tojson }}) head.textContent = (map[peer] ? '🟢 online' : '⚫ offline');
    }catch(e){}
  }
  setInterval(refreshPresence, 1200);
  setTimeout(refreshPresence, 120);

  // Scroll to bottom on load
  const box = document.getElementById("msgBox");
  if(box){ box.scrollTop = box.scrollHeight; }

  // Search suggestions
  const inp = document.getElementById("userSearch");
  const sb = document.getElementById("suggestBox");
  let t=null;
  function esc(s){ return (s||"").replace(/[&<>"]/g, c=>({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;" }[c])); }
  function item(u){
    const pic = u.has_pic ? `<img class="avatar-img pfp-clickable" src="/profile/pic/${encodeURIComponent(u.username)}" alt="" onclick="toggleImageModal(this.src)">` : `<div class="avatar-fallback"><img data-logo class="avatar-img" src="{{ logo_dark }}" alt="logo"></div>`;
    const status = u.online ? `<span class="pill online">Online</span>` : `<span class="pill offline">Offline</span>`;
    const ringCls = u.has_story ? " story-ring" : "";
    return `<a class="suggest-item" href="/chat/${encodeURIComponent(u.username)}">
      <div class="d-flex align-items-center gap-2 flex-wrap justify-content-end">
        <div class="avatar-wrap${ringCls}">${pic}</div>
        <div class="text-start">
          <div class="suggest-name">${esc(u.nickname||u.username)}</div>
          <div class="small-muted">@${esc(u.username)}</div>
        </div>
      </div>
      ${status}
    </a>`;
  }
  async function query(q){
    const r = await fetch(`/api/users?q=${encodeURIComponent(q)}`);
    if(!r.ok) return;
    const data = await r.json();
    const users = data.users || [];
    if(!users.length){ sb.style.display="none"; sb.innerHTML=""; return; }
    sb.innerHTML = users.map(item).join("");
    sb.style.display="block";
  }
  if(inp){
    inp.addEventListener("input", ()=>{
      const q = inp.value.trim();
      if(t) clearTimeout(t);
      if(!q){ sb.style.display="none"; sb.innerHTML=""; return; }
      t=setTimeout(()=>query(q), 120);
    });
    inp.addEventListener("focus", ()=>{ const q=inp.value.trim(); if(q) query(q); });
    inp.addEventListener("blur", ()=>setTimeout(()=>{ sb.style.display="none"; }, 180));
  }

  // Voice recording (mobile friendly)
  const recBtn = document.getElementById("recBtn");
  const recStatus = document.getElementById("recStatus");
  const form = document.getElementById("sendForm");
  const fileInput = form ? form.querySelector('input[name="file"]') : null;
  const gifInput = form ? form.querySelector('input[name="gif"]') : null;
  const gifBtn = document.getElementById("gifBtn");
  const voiceInput = form ? form.querySelector('input[name="voice"]') : null;
  const bodyTa = form ? form.querySelector('textarea[name="body"]') : null;
  // 1-line composer that grows like Instagram (Shift+Enter for newline)
  function autoGrowTa(){
    if(!bodyTa) return;
    bodyTa.style.height = "auto";
    const h = Math.min(bodyTa.scrollHeight, 160);
    bodyTa.style.height = h + "px";
  }
  if(bodyTa && form){
    bodyTa.addEventListener("input", autoGrowTa);
    bodyTa.addEventListener("keydown", (e)=>{
      if(e.key === "Enter" && !e.shiftKey){
        e.preventDefault();
        try{ form.requestSubmit(); }
        catch(err){ try{ form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e2){} }
      }
    });
    autoGrowTa();
  }

  let mediaRec=null, chunks=[], stream=null;

  // --- Connections.py style send: no full page refresh ---
  async function sendFormData(fd){
    if(!form) return;
    try{
      const resp = await fetch(form.action, {
        method: "POST",
        body: fd,
        headers: {"X-Requested-With":"XMLHttpRequest", "Accept":"application/json"}
      });
      const data = await resp.json().catch(()=>null);
      if(!resp.ok || !data || !data.ok){ throw new Error((data && data.error) || "Send failed"); }
      if(data.html){
        const box = document.getElementById("msgBox");
        box.insertAdjacentHTML("beforeend", data.html);
        const added = box.lastElementChild;
        try{ if(window.butFormatTimes) window.butFormatTimes(added); }catch(e){}
        // attach long-press handlers to the new bubble
        const newBubble = box.querySelector(`.bubble[data-mid="${data.id}"]`);
        if(newBubble) attachLongPress(newBubble);
        // keep view at bottom like Connections.py
        box.scrollTop = box.scrollHeight;
      }
      // reset composer fields
      if(bodyTa) bodyTa.value = "";
      if(fileInput) fileInput.value = "";
      if(gifInput) gifInput.value = "";
      if(voiceInput) voiceInput.value = "";
    }catch(e){
      alert(e.message || "Send failed");
    }
  }

  if(form){
    form.addEventListener("submit", async (e)=>{
      e.preventDefault();
      const fd = new FormData(form);
      await sendFormData(fd);
    });
  }


  async function stopAll(){
    try{ if(mediaRec && mediaRec.state!=="inactive") mediaRec.stop(); }catch(e){}
    try{ if(stream){ stream.getTracks().forEach(t=>t.stop()); } }catch(e){}
    mediaRec=null; stream=null; chunks=[];
  }

  async function startRec(){
    await stopAll();
    try{
      if(fileInput) fileInput.value='';
      if(bodyTa) bodyTa.value='';
      stream = await navigator.mediaDevices.getUserMedia({audio:true});
      mediaRec = new MediaRecorder(stream);
      chunks=[];
      mediaRec.ondataavailable = e=>{ if(e.data && e.data.size) chunks.push(e.data); };
      mediaRec.onstop = async ()=>{
        // iOS Safari often blocks programmatic assignment to input.files (DataTransfer),
        // so we upload the recording directly via fetch(FormData) to keep it reliable.
        try{
          const mime = (mediaRec && mediaRec.mimeType) ? mediaRec.mimeType : "audio/webm";
          const blob = new Blob(chunks, {type: mime});
          recStatus.textContent = "Recorded ✓ uploading…";

          const fd = new FormData(form);
          // Replace any chosen voice file with the recorded blob.
          try{ fd.delete("voice"); }catch(e){}
          fd.append("voice", blob, "voice.webm");

          await sendFormData(fd);
        }catch(e){
          // Fallback: let user pick an audio file if recording upload fails.
          recStatus.textContent = MSG_VOICE_UPLOAD_FAIL;
          try{ if(voiceInput) voiceInput.click(); }catch(e2){}
        }
        stopAll();
      };
      mediaRec.start();
      recStatus.textContent = {{ _("Recording… tap again to stop")|tojson }};
      recBtn.textContent = "⏹️";
    }catch(e){
      recStatus.textContent = "Mic blocked / not available.";
      recBtn.textContent = "🎙️";
      stopAll();
    }
  }

  // Browser fallback: if MediaRecorder is missing (some iOS versions), open file picker.
  if(recBtn && (!window.MediaRecorder || !navigator.mediaDevices)){
    recBtn.addEventListener("click", ()=>{ try{ if(voiceInput) voiceInput.click(); }catch(e){} recStatus.textContent = {{ _("Recording not supported here. Choose an audio file.")|tojson }}; });
  }

  if(recBtn && window.MediaRecorder && navigator.mediaDevices){
    recBtn.addEventListener("click", async ()=>{
      if(mediaRec && mediaRec.state==="recording"){
        try{ mediaRec.stop(); }catch(e){}
        recBtn.textContent = "🎙️";
      }else{
        await startRec();
      }
    });
  }
  // Auto-send files immediately when chosen

  if(gifBtn && gifInput){
    gifBtn.addEventListener("click", ()=>{ try{ gifInput.click(); }catch(e){} });
  }
  if(gifInput){
    gifInput.addEventListener("change", ()=>{
      if(!gifInput.files || !gifInput.files.length) return;
      if(bodyTa) bodyTa.value = "";
      if(voiceInput) voiceInput.value = "";
      if(fileInput) fileInput.value = "";
      try{ if(form.requestSubmit) form.requestSubmit(); else form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e){ try{ form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e2){} }
    });
  }


  if(voiceInput){
    voiceInput.addEventListener("change", ()=>{
      if(!voiceInput.files || !voiceInput.files.length) return;
      if(bodyTa) bodyTa.value = "";
      if(fileInput) fileInput.value = "";
      if(gifInput) gifInput.value = "";
      try{ if(form.requestSubmit) form.requestSubmit(); else form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e){ try{ form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e2){} }
    });
  }
  if(fileInput){
    fileInput.addEventListener("change", ()=>{
      if(!fileInput.files || !fileInput.files.length) return;
      if(bodyTa) bodyTa.value = "";
      if(voiceInput) voiceInput.value = "";
      try{ if(form.requestSubmit) form.requestSubmit(); else form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e){ try{ form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e2){} }
    });
  }

  // Long-press actions (edit/delete)
  const sheet = document.getElementById("actionSheet");
  const actEdit = document.getElementById("actEdit");
  const actDelete = document.getElementById("actDelete");
  const actCancel = document.getElementById("actCancel");
  let holdTimer=null, activeMid=null, activeKind=null, activeEl=null;

  function closeSheet(){ if(sheet) sheet.style.display="none"; activeMid=null; activeKind=null; activeEl=null; }
  if(sheet){
    sheet.addEventListener("click", (e)=>{ if(e.target === sheet) closeSheet(); });
  }
  if(actCancel) actCancel.addEventListener("click", closeSheet);

  function openSheet(mid, kind, el){
    activeMid = mid; activeKind = kind; activeEl = el;
    if(!sheet) return;
    // Edit only for text
    if(actEdit) actEdit.style.display = (kind === "text") ? "block" : "none";
    if(actDelete) actDelete.textContent = (kind === "voice" || kind === "file") ? "🗑️ Delete attachment" : "🗑️ Delete";
    sheet.style.display="flex";
  }

  function attachLongPress(el){
    const mid = el.getAttribute("data-mid");
    const kind = el.getAttribute("data-kind");
    const sender = el.getAttribute("data-sender");
    if(!mid || !kind) return;
    // only allow actions for my own messages
    if(sender !== "{{ me }}") return;

    const start = ()=>{
      holdTimer = setTimeout(()=>openSheet(mid, kind, el), 420);
    };
    const cancel = ()=>{
      if(holdTimer){ clearTimeout(holdTimer); holdTimer=null; }
    };
    el.addEventListener("pointerdown", start);
    el.addEventListener("pointerup", cancel);
    el.addEventListener("pointercancel", cancel);
    el.addEventListener("pointerleave", cancel);
    el.addEventListener("touchmove", cancel, {passive:true});
    // Right-click fallback
    el.addEventListener("contextmenu", (e)=>{ e.preventDefault(); openSheet(mid, kind, el); });
  }

  document.querySelectorAll(".bubble[data-mid]").forEach(attachLongPress);

  async function apiPost(url, payload){
    const r = await fetch(url, {method:"POST", headers: {"Content-Type":"application/json"}, body: JSON.stringify(payload||{})});
    let data=null;
    try{ data = await r.json(); }catch(e){}
    if(!r.ok || !data || !data.ok) throw new Error((data && data.error) || "Request failed");
    return data;
  }

  if(actDelete){
    actDelete.addEventListener("click", async ()=>{
      if(!activeMid) return;
      try{
        await apiPost(`/api/dm/message/${activeMid}/delete`, {});
        if(activeEl){
          activeEl.innerHTML = `<span class="small-muted">Deleted</span>`;
          activeEl.setAttribute("data-kind","deleted");
        }
      }catch(e){
        alert(e.message || "Delete failed");
      }finally{ closeSheet(); }
    });
  }

  if(actEdit){
    actEdit.addEventListener("click", async ()=>{
      if(!activeMid || !activeEl) return;
      const cur = (activeEl.querySelector(".msg-text")||{}).textContent || "";
      const next = prompt("Edit message:", cur);
      if(next === null) return;
      const trimmed = next.trim();
      if(!trimmed){ alert("Message cannot be empty."); return; }
      try{
        await apiPost(`/api/dm/message/${activeMid}/edit`, {body: trimmed});
        let span = activeEl.querySelector(".msg-text");
        if(!span){
          span = document.createElement("span");
          span.className = "msg-text";
          activeEl.innerHTML = "";
          activeEl.appendChild(span);
        }
        span.textContent = trimmed;
      }catch(e){
        alert(e.message || "Edit failed");
      }finally{ closeSheet(); }
    });
  }

  
  // Calls disabled (audio/video removed).

})();
</script>
{% endblock %}"""


# Mobile/IG-like chat page (no left sidebar). This is what /chat/<username> renders.
TEMPLATES["chat_locked.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="card-soft p-3">
  <div class="d-flex justify-content-between align-items-start gap-2 flex-wrap">
    <div>
      <h4 class="mb-1">🔒 {{ peer_display }}</h4>
      <div class="small-muted">{{ _('This chat is locked with a PIN.') if lang=='en' else 'Αυτή η συνομιλία είναι κλειδωμένη με PIN.' }}</div>
    </div>
    <a class="btn btn-ghost" href="{{ url_for('chats') }}">{{ _('Back') }}</a>
  </div>
</div>
<div class="card-soft p-3 mt-3">
  <form method="post" action="{{ url_for('dm_lock_unlock', username=peer) }}" class="d-flex gap-2 flex-wrap align-items-end">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <div>
      <label class="form-label">{{ _('PIN') }}</label>
      <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
    </div>
    <button class="btn btn-accent" type="submit">{{ _('Unlock') if lang=='en' else 'Ξεκλείδωμα' }}</button>
  </form>
  <div class="small-muted mt-2">{{ _('Use 4 to 12 digits.') if lang=='en' else 'Χρησιμοποίησε 4 έως 12 ψηφία.' }}</div>
</div>
{% endblock %}
"""

TEMPLATES["group_locked.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="card-soft p-3">
  <div class="d-flex justify-content-between align-items-start gap-2 flex-wrap">
    <div>
      <h4 class="mb-1">🔒 {{ g.name }}</h4>
      <div class="small-muted">{{ _('This group is locked with a PIN.') if lang=='en' else 'Αυτή η ομάδα είναι κλειδωμένη με PIN.' }}</div>
    </div>
    <a class="btn btn-ghost" href="{{ url_for('groups') }}">{{ _('Back') }}</a>
  </div>
</div>
<div class="card-soft p-3 mt-3">
  <form method="post" action="{{ url_for('group_lock_unlock', gid=g.id) }}" class="d-flex gap-2 flex-wrap align-items-end">
    <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
    <div>
      <label class="form-label">{{ _('PIN') }}</label>
      <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
    </div>
    <button class="btn btn-accent" type="submit">{{ _('Unlock') if lang=='en' else 'Ξεκλείδωμα' }}</button>
  </form>
  <div class="small-muted mt-2">{{ _('Use 4 to 12 digits.') if lang=='en' else 'Χρησιμοποίησε 4 έως 12 ψηφία.' }}</div>
</div>
{% endblock %}
"""

TEMPLATES["chat_page.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="chat-page">
  <div class="chat-top">
    <div class="card-soft p-3">
      <div class="d-flex justify-content-between align-items-start gap-2">
        <div>
          <div class="d-flex align-items-center gap-2 flex-wrap">
            {% if peer_display|lower != "saved messages" %}<h4 class="mb-0">{{ peer_display }}</h4>{% endif %}
            {% if not is_self_chat %}<span class="small-muted" style="white-space:nowrap">{{ "🟢 online" if peer_online else "⚫ offline" }}</span>{% endif %}
          </div>
        </div>
        {% if (not is_self_chat) and ENABLE_CALLS %}<div class="d-flex gap-2 flex-wrap">
          <button class="btn btn-ghost btn-chat-top" type="button" id="callAudioBtn">📞 {{ _("Call") }}</button>
          <button class="btn btn-ghost btn-chat-top" type="button" id="callVideoBtn">📹 {{ _("Call") }}</button>
        </div>{% endif %}
      </div>
    </div>
  </div>

  <div class="card-soft p-3 mt-3">
    <div class="small-muted mb-2">🔐 {{ _('Chat PIN lock') if lang=='en' else 'Κλείδωμα συνομιλίας με PIN' }}</div>
    {% if has_chat_pin %}
      <div class="d-flex gap-2 flex-wrap align-items-end">
        <form method="post" action="{{ url_for('dm_lock_set', username=peer) }}" class="d-flex gap-2 flex-wrap align-items-end">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <div>
            <label class="form-label small-muted">{{ _('Change PIN') if lang=='en' else 'Αλλαγή PIN' }}</label>
            <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
          </div>
          <button class="btn btn-ghost" type="submit">{{ _('Save') if lang=='en' else 'Αποθήκευση' }}</button>
        </form>
        <form method="post" action="{{ url_for('dm_lock_close', username=peer) }}">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <button class="btn btn-ghost" type="submit">{{ _('Lock now') if lang=='en' else 'Κλείδωσε τώρα' }}</button>
        </form>
        <form method="post" action="{{ url_for('dm_lock_remove', username=peer) }}">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <button class="btn btn-danger" type="submit">{{ _('Remove PIN') if lang=='en' else 'Αφαίρεση PIN' }}</button>
        </form>
      </div>
    {% else %}
      <form method="post" action="{{ url_for('dm_lock_set', username=peer) }}" class="d-flex gap-2 flex-wrap align-items-end">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div>
          <label class="form-label small-muted">{{ _('Set PIN') if lang=='en' else 'Ορισμός PIN' }}</label>
          <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
        </div>
        <button class="btn btn-accent" type="submit">{{ _('Enable') if lang=='en' else 'Ενεργοποίηση' }}</button>
      </form>
    {% endif %}
  </div>

  <div class="chat-messages" id="msgBox">
    {% for m in messages %}
      <div class="msg-row {{ 'me' if m.sender==me else 'them' }}">
        <div class="bubble {{ 'me' if m.sender==me else 'them' }}" data-mid="{{ m.id }}" data-kind="{{ m.kind }}" data-sender="{{ m.sender }}">
            {% if m.kind == "text" %}
              <span class="msg-text">{{ m.body }}</span>
              {% if m.edited_at_local %}<span class="small-muted"> (edited)</span>{% endif %}
            {% elif m.kind == "voice" %}
              <audio controls preload="metadata">
                <source src="{{ url_for('dm_voice_stream', vid=m.voice_id) }}" type="{{ m.voice_mime }}">
              </audio>
            {% elif m.kind == "file" %}
              {% if m.file_is_image %}
                <img src="{{ url_for('dm_file_stream', fid=m.file_id) }}" alt="{{ m.file_name }}"/>
              {% elif m.file_is_video %}
                <video controls playsinline preload="metadata">
                  <source src="{{ url_for('dm_file_stream', fid=m.file_id) }}" type="{{ m.file_mime }}">
                </video>
              {% elif m.file_is_audio %}
                <audio controls preload="metadata">
                  <source src="{{ url_for('dm_file_stream', fid=m.file_id) }}" type="{{ m.file_mime }}">
                </audio>
              {% else %}
                <a class="file-chip" href="{{ url_for('dm_file_download', fid=m.file_id) }}">📎 {{ m.file_name }}</a>
                <div class="small-muted mt-1">{{ m.file_size_h }}</div>
              {% endif %}
            {% else %}
              <span class="msg-text">{{ m.body }}</span>
            {% endif %}
        </div>
        <div class="msg-meta">
    <span class="ts" data-utc="{{ m.created_at_utc }}">{{ m.created_at_local }}</span>{% if m.deleted %} • deleted{% endif %}
    {% if m.sender==me %}
      <span class="dm-ticks {% if m.read_at_local %}seen{% elif m.delivered_at_local %}delivered{% else %}sent{% endif %}" data-mid="{{ m.id }}"
            title="{% if m.read_at_local %}Seen {{ m.read_at_local }}{% elif m.delivered_at_local %}Delivered{% else %}Sent{% endif %}">
        {% if m.read_at_local %}✔✔{% elif m.delivered_at_local %}✔✔{% else %}✔{% endif %}
      </span>
    {% endif %}
  </div>
      </div>
    {% endfor %}
    <div id="bottomSentinel" style="height:1px"></div>
  </div>

  <div class="chat-composer">
    <form method="post" action="{{ url_for('dm_send', username=peer) }}" enctype="multipart/form-data" id="sendForm">
      <input type="hidden" name="gif_url" id="gifUrl" value="">
      <div class="composer-row">
        <textarea class="form-control msg-input" name="body" rows="1" placeholder="Message..." style="resize:none;"></textarea>

        <input class="file-hidden" type="file" name="file" id="fileInput">
        <label class="btn btn-ghost btn-sm icon-only mb-0" for="fileInput" title="Send file" aria-label="Send file">📎</label>

        <button class="btn btn-ghost btn-sm gif-text-btn" type="button" id="gifBtn" title="GIFs" aria-label="GIFs">GIF</button>

        <input class="file-hidden" type="file" name="voice" id="voiceInput" accept="audio/*">
        <button class="btn btn-ghost btn-sm icon-only" type="button" id="recBtn" title="Send voice message" aria-label="Send voice message">🎙️</button>

        <button class="btn btn-accent btn-send" type="submit" aria-label="Send" title="Send">➡️</button>
      </div>
      <div class="small-muted mt-1 composer-status" id="recStatus" aria-live="polite"></div>
    </form>
  </div>
</div>

<!-- GIF picker modal -->
<div class="modal fade" id="gifModal" tabindex="-1">
  <div class="modal-dialog modal-dialog-centered modal-lg">
    <div class="modal-content" style="background:var(--panel); border:1px solid var(--border);">
      <div class="modal-header" style="border-color:var(--border);">
        <h5 class="modal-title">GIFs</h5>
        <button type="button" class="btn-close" data-bs-dismiss="modal"></button>
      </div>
      <div class="modal-body">
        <div class="d-flex gap-2 mb-2">
          <input class="form-control" id="gifSearch" placeholder="Search GIFs…" autocomplete="off">
          <button class="btn btn-ghost" type="button" id="gifSearchBtn">{{ _('Search') }}</button>
        </div>
        <div class="small-muted mb-2" id="gifHint">Trending</div>
        <div class="gif-grid" id="gifGrid"></div>
      </div>
    </div>
  </div>
</div>

  <div id="actionSheet">
    <div class="sheet">
      <button type="button" id="actEdit">✏️ Edit message</button>
      <button type="button" id="actDelete" class="danger">🗑️ Delete</button>
      <button type="button" id="actCancel" class="closex">Cancel</button>
    </div>
  </div>
{% endblock %}

{% block scripts %}

  <div id="callPanel" class="card-soft p-2 mb-2" style="display:none;">
    <div class="d-flex align-items-center justify-content-between flex-wrap gap-2 mb-2">
      <div class="small-muted" id="callStatus">{{ _("Ready") }}</div>
      <button type="button" class="btn btn-ghost btn-sm" id="toggleVideosBtn" title="{{ _('Collapse/Expand') }}" aria-label="{{ _('Collapse/Expand') }}">▾</button>
    </div>
    <div class="d-flex flex-wrap gap-2 align-items-center mb-2">
      <button id="joinBtn" class="btn btn-accent btn-sm" type="button" aria-label="{{ _('Join Call') }}" title="{{ _('Join Call') }}">📞 <span class="d-none d-sm-inline">{{ _("Join") }}</span></button>
      <button id="muteBtn" class="btn btn-ghost btn-sm" type="button" disabled aria-label="{{ _('Mute') }}" title="{{ _('Mute / Unmute') }}"><span id="muteIcon">🎤</span> <span class="d-none d-sm-inline">{{ _("Mute") }}</span></button>
      <button id="videoBtn" class="btn btn-ghost btn-sm" type="button" disabled aria-label="{{ _('Camera') }}" title="{{ _('Camera On / Off') }}"><span id="videoIcon">🎥</span> <span class="d-none d-sm-inline">{{ _("Cam") }}</span></button>
      <button id="switchCamBtn" class="btn btn-ghost btn-sm" type="button" disabled aria-label="{{ _('Switch Camera') }}" title="{{ _('Switch Camera') }}">🔄 <span class="d-none d-sm-inline">{{ _("Flip") }}</span></button>
      <button id="allCamsBtn" class="btn btn-ghost btn-sm" type="button" disabled aria-label="{{ _('Overlay') }}" title="{{ _('Overlay call') }}"><span id="allCamsIcon">🎯</span> <span class="d-none d-sm-inline">{{ _("All") }}</span></button>
      <button id="hideCamBtn" class="btn btn-ghost btn-sm" type="button" disabled aria-label="{{ _('Hide cameras') }}" title="{{ _('Hide cameras (keep audio)') }}"><span id="hideCamIcon">🙈</span> <span class="d-none d-sm-inline">{{ _("Hide") }}</span></button>
      <button id="leaveBtn" class="btn btn-danger btn-sm" type="button" disabled aria-label="{{ _('Leave Call') }}" title="{{ _('Leave Call') }}">📴 <span class="d-none d-sm-inline">{{ _("Leave") }}</span></button>
    </div>
    <div id="videos" style="position:relative; width:100%; height:min(46vh,420px); background:rgba(0,0,0,0.28); border:1px solid var(--border); border-radius:14px; overflow:hidden;">
      <video id="remote" autoplay playsinline style="position:absolute; inset:0; width:100%; height:100%; object-fit:cover; background:#000;"></video>
      <video id="local" autoplay muted playsinline style="position:absolute; left:10px; bottom:10px; width:32%; max-width:180px; height:30%; max-height:180px; object-fit:cover; border-radius:12px; border:1px solid rgba(255,255,255,0.18); box-shadow:0 12px 30px rgba(0,0,0,0.35);"></video>
    </div>
    <div class="small-muted mt-2">Tip: camera/mic require HTTPS on most browsers.</div>
  </div>


<script nonce="{{ csp_nonce }}">

const MSG_VOICE_UPLOAD_FAIL = {{ _("Upload failed. Please choose an audio file.")|tojson }};
(function(){
  // Keep presence alive
  async function ping(){ try{ await fetch("/api/ping", {method:"POST"}); }catch(e){} }
  setInterval(ping, 15000); ping();

  // Scroll to bottom on load
  const box = document.getElementById("msgBox");
  const bottom = document.getElementById("bottomSentinel");
  function scrollToBottom(){
    if(!box) return;
    // Prefer sentinel (handles dynamic heights after images load)
    if(bottom && bottom.scrollIntoView){
      bottom.scrollIntoView({block:"end"});
    }else{
      box.scrollTop = box.scrollHeight;
    }
  }
  // Initial scroll + a couple of delayed passes for media/layout
  scrollToBottom();
  requestAnimationFrame(scrollToBottom);
  setTimeout(scrollToBottom, 60);
  setTimeout(scrollToBottom, 240);
  window.addEventListener("load", ()=>{ scrollToBottom(); setTimeout(scrollToBottom, 320); });
  window.addEventListener("pageshow", ()=>{ scrollToBottom(); setTimeout(scrollToBottom, 200); });
  // If any images/videos load later, keep view pinned to bottom
  if(box){
    box.querySelectorAll("img,video").forEach(el=>{
      el.addEventListener("load", scrollToBottom, {once:true});
      el.addEventListener("loadedmetadata", scrollToBottom, {once:true});
    });
  }

  const form = document.getElementById("sendForm");
  const fileInput = form ? form.querySelector('input[name="file"]') : null;
  const voiceInput = form ? form.querySelector('input[name="voice"]') : null;
  const bodyTa = form ? form.querySelector('textarea[name="body"]') : null;
  const gifUrl = document.getElementById("gifUrl");
  // 1-line composer that grows like Instagram (Shift+Enter for newline)
  function autoGrowTa(){
    if(!bodyTa) return;
    bodyTa.style.height = "auto";
    const h = Math.min(bodyTa.scrollHeight, 160);
    bodyTa.style.height = h + "px";
  }
  if(bodyTa && form){
    bodyTa.addEventListener("input", autoGrowTa);
    bodyTa.addEventListener("keydown", (e)=>{
      if(e.key === "Enter" && !e.shiftKey){
        e.preventDefault();
        requestSend();
      }
    });
  autoGrowTa();
}

// --- Connections.py style send: no full page refresh ---
function requestSend(){
  if(!form) return;
  try{
    if(form.requestSubmit) form.requestSubmit();
    else form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true}));
  }catch(e){
    try{ form.dispatchEvent(new Event("submit", {cancelable:true, bubbles:true})); }catch(e2){}
  }
}

function isNearBottom(){
  try{
    if(!box) return true;
    return (box.scrollHeight - box.scrollTop - box.clientHeight) < 160;
  }catch(e){ return true; }
}

function isElementNearViewport(el){
  try{
    if(!el || !box) return false;
    const top = el.offsetTop || 0;
    const bottomY = top + (el.offsetHeight || 0);
    const viewTop = box.scrollTop || 0;
    const viewBottom = viewTop + (box.clientHeight || 0);
    const pad = 220;
    return (bottomY >= (viewTop - pad)) && (top <= (viewBottom + pad));
  }catch(e){ return false; }
}

function upsertHtmlRow(html, opts){
  // Stable DOM updates:
  //  - Append truly new rows
  //  - If a row already exists, update ONLY its text/meta when needed
  //  - Avoid replacing existing media elements (img/video/audio) unless the attachment is actually upgrading
  if(!html || !box) return null;

  const sentinel = bottom || document.getElementById("bottomSentinel");
  const parent = sentinel ? sentinel.parentNode : box;
  const pinned = (opts && typeof opts.pinned === "boolean") ? opts.pinned : isNearBottom();

  const tmp = document.createElement("div");
  tmp.innerHTML = html;
  let lastEl = null;

  function sigFromRow(row){
    const b = row && row.querySelector ? row.querySelector(".bubble[data-mid]") : null;
    if(!b) return "";
    const kind = b.getAttribute("data-kind") || "";
    if(kind === "text"){
      const t = (b.querySelector(".msg-text")||{}).textContent || "";
      const edited = b.textContent.includes("(edited)") ? "1" : "0";
      const deleted = b.textContent.toLowerCase().includes("deleted") ? "1" : "0";
      return `text|${t}|${edited}|${deleted}`;
    }
    if(kind === "voice"){
      const s = b.querySelector("audio source")?.getAttribute("src") || "";
      return `voice|${s}`;
    }
    if(kind === "file"){
      let src = "";
      const img = b.querySelector("img"); if(img) src = img.getAttribute("src") || "";
      const vs = b.querySelector("video source"); if(vs) src = vs.getAttribute("src") || src;
      const as = b.querySelector("audio source"); if(as) src = as.getAttribute("src") || src;
      const link = b.querySelector("a.file-chip")?.getAttribute("href") || "";
      return `file|${src}|${link}`;
    }
    if(kind === "deleted") return "deleted";
    return kind;
  }

  function updateExisting(existingRow, newRow){
    try{
      const eBubble = existingRow.querySelector(".bubble[data-mid]");
      const nBubble = newRow.querySelector(".bubble[data-mid]");
      const eSig = sigFromRow(existingRow);
      const nSig = sigFromRow(newRow);

      // Update bubble only when content truly changed.
      if(eBubble && nBubble && eSig !== nSig){
        const eKind = eBubble.getAttribute("data-kind") || "";
        const nKind = nBubble.getAttribute("data-kind") || "";

        if(eKind !== nKind){
          // Kind changed (e.g., placeholder -> file/voice). Replace bubble node.
          eBubble.replaceWith(nBubble);
        }else if(nKind === "text"){
          // Text edits/deletes: update in-place
          const eTxt = eBubble.querySelector(".msg-text");
          const nTxt = nBubble.querySelector(".msg-text");
          if(eTxt && nTxt){
            eTxt.textContent = nTxt.textContent;
            // keep edited marker if present
            if(nBubble.innerHTML.includes("(edited)") && !eBubble.innerHTML.includes("(edited)")){
              eBubble.innerHTML = nBubble.innerHTML;
            }
          }else{
            eBubble.innerHTML = nBubble.innerHTML;
          }
        }else{
          // Attachments: only replace when upgrading (e.g., empty src -> real src)
          const eSrc = eBubble.querySelector("source")?.getAttribute("src") || eBubble.querySelector("img")?.getAttribute("src") || "";
          const nSrc = nBubble.querySelector("source")?.getAttribute("src") || nBubble.querySelector("img")?.getAttribute("src") || "";
          if((!eSrc && nSrc) || (eSig !== nSig)){
            eBubble.innerHTML = nBubble.innerHTML;
          }
        }
        // Ensure long-press actions still work after bubble replacement
        try{
          const nb = existingRow.querySelector(".bubble[data-mid]");
          if(nb) attachLongPress(nb);
        }catch(e){}
      }

      // Always update meta (timestamps / seen status) without touching media elements.
      const eMeta = existingRow.querySelector(".msg-meta");
      const nMeta = newRow.querySelector(".msg-meta");
      if(eMeta && nMeta){
        eMeta.innerHTML = nMeta.innerHTML;
      }

      // Re-format timestamps
      try{ if(window.butFormatTimes) window.butFormatTimes(existingRow); }catch(e){}
    }catch(e){}
  }

  while(tmp.firstElementChild){
    const el = tmp.firstElementChild;
    tmp.removeChild(el);

    const b = el.querySelector && el.querySelector(".bubble[data-mid]");
    const mid = b ? b.getAttribute("data-mid") : null;

    if(mid){
      const existingBubble = box.querySelector(`.bubble[data-mid="${mid}"]`);
      if(existingBubble){
        const existingRow = existingBubble.closest(".msg-row") || existingBubble.parentElement;
        if(existingRow){
          updateExisting(existingRow, el);
          lastEl = existingRow;
        }
        continue;
      }
    }

    if(sentinel && parent) parent.insertBefore(el, sentinel);
    else box.appendChild(el);
    lastEl = el;

    try{ if(window.butFormatTimes) window.butFormatTimes(lastEl); }catch(e){}
    try{
      const nb = lastEl.querySelector && lastEl.querySelector(".bubble[data-mid]");
      if(nb) attachLongPress(nb);
    }catch(e){}

    if(pinned && lastEl){
      try{
        lastEl.querySelectorAll("img").forEach(img=>{
          img.addEventListener("load", ()=>scrollToBottom(), {once:true});
        });
        lastEl.querySelectorAll("video,audio").forEach(m=>{
          m.addEventListener("loadedmetadata", ()=>scrollToBottom(), {once:true});
        });
      }catch(e){}
    }
  }

  if(pinned) scrollToBottom();
  return lastEl;
}


// Update delivery/seen ticks in-place without re-rendering message bubbles (keeps media stable).
function applyStatusUpdates(upds){
  if(!upds || !upds.length) return;
  for(const u of upds){
    try{
      const mid = u.id;
      const el = document.querySelector(`.dm-ticks[data-mid="${mid}"]`);
      if(!el) continue;

      const seen = !!u.read_at_local;
      const delivered = !!u.delivered_at_local;

      // Determine class + glyphs
      el.classList.remove("sent","delivered","seen");
      if(seen){
        el.classList.add("seen");
        el.textContent = "✔✔";
        el.title = "Seen " + u.read_at_local;
      }else if(delivered){
        el.classList.add("delivered");
        el.textContent = "✔✔";
        el.title = "Delivered";
      }else{
        el.classList.add("sent");
        el.textContent = "✔";
        el.title = "Sent";
      }
    }catch(e){}
  }
}




let lastId = {{ last_id|int if last_id is defined else 0 }};

async function sendFormData(fd){
  if(!form) return;
  const pinned = isNearBottom();

  const resp = await fetch(form.action, {
    method: "POST",
    body: fd,
    headers: {"X-Requested-With":"XMLHttpRequest", "Accept":"application/json"}
  });

  if(resp && resp.redirected){
    window.location.href = resp.url;
    return;
  }

  const data = await resp.json().catch(()=>null);
  if(!resp.ok || !data || !data.ok){
    throw new Error((data && data.error) || "Send failed");
  }

  if(typeof data.id === "number") lastId = Math.max(lastId, data.id);
  if(data.html) upsertHtmlRow(data.html, {pinned});
  try{ await pollNew(); }catch(e){}

  // reset composer fields
  try{ if(bodyTa) bodyTa.value = ""; }catch(e){}
  try{ if(fileInput) fileInput.value = ""; }catch(e){}
  try{ if(voiceInput) voiceInput.value = ""; }catch(e){}
  try{ if(gifUrl) gifUrl.value = ""; }catch(e){}
  autoGrowTa();

  if(pinned) scrollToBottom();
}

if(form){
  form.addEventListener("submit", async (e)=>{
    e.preventDefault();

    // If text is being sent, do not also send a previously-selected file/voice/GIF.
    const txt = (bodyTa && bodyTa.value) ? bodyTa.value.trim() : "";
    if(txt.length){
      try{ if(fileInput) fileInput.value = ""; }catch(e){}
      try{ if(voiceInput) voiceInput.value = ""; }catch(e){}
      try{ if(gifUrl) gifUrl.value = ""; }catch(e){}
    }

    const fd = new FormData(form);
    try{
      await sendFormData(fd);
    }catch(err){
      alert((err && err.message) ? err.message : "Send failed");
    }
  });
}

// Poll for new messages so receiving doesn't require refresh.
async function pollNew(){
  try{
    const sinceId = (lastId||0);
    let statusSince = window._dmStatusSince || "";
    const r = await fetch(`/api/dm/{{ peer }}/since?id=${encodeURIComponent(sinceId)}&html=1&status_since=${encodeURIComponent(statusSince)}`, {headers: {"Accept":"application/json"}});
    if(!r.ok) return;
    const data = await r.json().catch(()=>null);
    const msgs = data && data.messages ? data.messages : [];
    // Apply delivery/seen status updates even if there are no new message rows.
    try{ if(data && data.status_updates) applyStatusUpdates(data.status_updates); }catch(e){}
    if(!msgs.length){ emptyStreak = Math.min(20, emptyStreak+1); return; }
    emptyStreak = 0;
    const pinned = isNearBottom();
    for(const m of msgs){
      if(m && typeof m.id === "number") lastId = Math.max(lastId, m.id);
      if(m && m.html) upsertHtmlRow(m.html, {pinned});
    }
    if(pinned) scrollToBottom();
  }catch(e){}
}
// Smart polling (dynamic interval to save battery/data and keep the UI smooth)
let pollTimer=null;
let emptyStreak=0;
let lastActivity=Date.now();

function noteActivity(){ lastActivity = Date.now(); }
document.addEventListener("visibilitychange", ()=>{ noteActivity(); schedulePoll(80); });
if(box){ box.addEventListener("scroll", noteActivity, {passive:true}); }
if(bodyTa){ bodyTa.addEventListener("input", noteActivity, {passive:true}); }

function computeDelay(){
  // Faster when the tab is visible and user is active; slower when hidden/idle.
  if(document.hidden) return 8000;
  const idleMs = Date.now() - lastActivity;
  if(idleMs < 12000) return 500;
  if(idleMs < 30000) return 1200;
  // Back off more if nothing is happening
  if(emptyStreak >= 8) return 8000;
  if(emptyStreak >= 4) return 4500;
  return 3000;
}

function schedulePoll(delay){
  if(pollTimer) clearTimeout(pollTimer);
  pollTimer = setTimeout(pollLoop, delay);
}

async function pollLoop(){
  await pollNew();
  schedulePoll(computeDelay());
}

// Kick off
schedulePoll(50);
// Prevent accidental attachment carry-over: when user types, clear attachment inputs.
  if(bodyTa){
    bodyTa.addEventListener("input", ()=>{
      const v = bodyTa.value || "";
      if(v.trim().length){
        if(fileInput) fileInput.value = "";
        if(voiceInput) voiceInput.value = "";
        if(gifUrl) gifUrl.value = "";
      }
    });
  }

  // Auto-send normal attachments immediately
  if(fileInput){
    fileInput.addEventListener("change", ()=>{
      if(!fileInput.files || !fileInput.files.length) return;
      if(bodyTa) bodyTa.value = "";
      if(voiceInput) voiceInput.value = "";
      if(gifUrl) gifUrl.value = "";
      requestSend();
    });
  }
  // Auto-send voice attachment immediately when chosen
  if(voiceInput){
    voiceInput.addEventListener("change", ()=>{
      if(!voiceInput.files || !voiceInput.files.length) return;
      if(bodyTa) bodyTa.value = "";
      if(fileInput) fileInput.value = "";
      if(gifUrl) gifUrl.value = "";
      requestSend();
    });
  }


  // Voice recording (same logic as before)
  const recBtn = document.getElementById("recBtn");
  const recStatus = document.getElementById("recStatus");
  let mediaRec=null, chunks=[], stream=null;
  async function stopAll(){
    try{ if(mediaRec && mediaRec.state!=="inactive") mediaRec.stop(); }catch(e){}
    try{ if(stream){ stream.getTracks().forEach(t=>t.stop()); } }catch(e){}
    mediaRec=null; stream=null; chunks=[];
  }
  async function startRec(){
    await stopAll();
    try{
      if(fileInput) fileInput.value='';
      if(gifUrl) gifUrl.value='';
      if(bodyTa) bodyTa.value='';
      stream = await navigator.mediaDevices.getUserMedia({audio:true});
      mediaRec = new MediaRecorder(stream);
      chunks=[];
      mediaRec.ondataavailable = e=>{ if(e.data && e.data.size) chunks.push(e.data); };
      mediaRec.onstop = async ()=>{
    try{
      const mime = (mediaRec && mediaRec.mimeType) ? mediaRec.mimeType : "audio/webm";
      const blob = new Blob(chunks, {type: mime});
      recStatus.textContent = "Recorded ✓ uploading…";
      const fd = new FormData();
      // Build a clean payload so Flask reads the recorded blob (avoid duplicate empty "voice" fields on some browsers)
      fd.append("body", "");
      fd.append("voice", blob, "voice.webm");
      await sendFormData(fd);
      recStatus.textContent = "";
    }catch(e){
      recStatus.textContent = (e && e.message) ? e.message : MSG_VOICE_UPLOAD_FAIL;
      try{ if(voiceInput) voiceInput.click(); }catch(e2){}
    }
    stopAll();
  };
      mediaRec.start();
      recStatus.textContent = {{ _("Recording… tap again to stop")|tojson }};
      recBtn.textContent = "⏹️";
    }catch(e){
      recStatus.textContent = "Mic blocked / not available.";
      recBtn.textContent = "🎙️";
      stopAll();
    }
  }
  if(recBtn && (!window.MediaRecorder || !navigator.mediaDevices)){
    recBtn.addEventListener("click", ()=>{ try{ if(voiceInput) voiceInput.click(); }catch(e){} recStatus.textContent = {{ _("Recording not supported here. Choose an audio file.")|tojson }}; });
  }
  if(recBtn && window.MediaRecorder && navigator.mediaDevices){
    recBtn.addEventListener("click", async ()=>{
      if(mediaRec && mediaRec.state==="recording"){ try{ mediaRec.stop(); }catch(e){} recBtn.textContent = "🎙️"; }
      else{ await startRec(); }
    });
  }

  // GIF picker (Tenor demo key). Sends a URL, backend downloads and stores it.
  const gifBtn = document.getElementById("gifBtn");
  const gifModalEl = document.getElementById("gifModal");
  const gifGrid = document.getElementById("gifGrid");
  const gifSearch = document.getElementById("gifSearch");
  const gifSearchBtn = document.getElementById("gifSearchBtn");
  const gifHint = document.getElementById("gifHint");
  let gifModal=null;
  try{ if(gifModalEl) gifModal = new bootstrap.Modal(gifModalEl); }catch(e){}

  function renderGifs(items){
    if(!gifGrid) return;
    gifGrid.innerHTML = (items||[]).map(it=>{
      const url = it && it.url;
      const prev = it && (it.preview || it.url);
      if(!url) return "";
      return `<button type="button" class="gif-item" data-url="${url}"><img src="${prev}" alt="gif"></button>`;
    }).join("");
  }

  async function fetchTenor(endpoint){
    const r = await fetch(endpoint);
    if(!r.ok) return [];
    const data = await r.json().catch(()=>null);
    const out = [];
    const results = (data && data.results) || [];
    for(const g of results){
      const media = g.media || g.media_formats || {};
      // Tenor v1 uses media[0].gif.url; v2 uses media_formats.gif.url
      let gif = null, tiny = null;
      if(Array.isArray(g.media) && g.media[0]){
        gif = g.media[0].gif && g.media[0].gif.url;
        tiny = (g.media[0].tinygif && g.media[0].tinygif.url) || gif;
      }else{
        gif = media.gif && media.gif.url;
        tiny = (media.tinygif && media.tinygif.url) || (media.nanogif && media.nanogif.url) || gif;
      }
      if(gif){ const send = tiny || gif; out.push({url: send, preview: tiny || gif}); }
    }
    return out;
  }

  async function loadTrending(){
    if(gifHint) gifHint.textContent = "Trending";
    const key = "LIVDSRZULELA";
    const url = `https://g.tenor.com/v1/trending?key=${encodeURIComponent(key)}&limit=24&media_filter=minimal`;
    const items = await fetchTenor(url);
    renderGifs(items);
  }
  async function doSearch(q){
    const qq = (q||"").trim();
    if(!qq) return loadTrending();
    if(gifHint) gifHint.textContent = `Results for “${qq}”`;
    const key = "LIVDSRZULELA";
    const url = `https://g.tenor.com/v1/search?q=${encodeURIComponent(qq)}&key=${encodeURIComponent(key)}&limit=24&media_filter=minimal`;
    const items = await fetchTenor(url);
    renderGifs(items);
  }

  if(gifBtn && gifModal){
    gifBtn.addEventListener("click", async ()=>{
      gifModal.show();
      await loadTrending();
      try{ if(gifSearch) gifSearch.focus(); }catch(e){}
    });
  }
  if(gifSearchBtn){ gifSearchBtn.addEventListener("click", ()=>doSearch(gifSearch && gifSearch.value)); }
  if(gifSearch){
    gifSearch.addEventListener("keydown", (e)=>{ if(e.key==="Enter"){ e.preventDefault(); doSearch(gifSearch.value); } });
  }
  if(gifGrid){
    gifGrid.addEventListener("click", (e)=>{
      const btn = e.target && e.target.closest && e.target.closest(".gif-item");
      if(!btn) return;
      const url = btn.getAttribute("data-url");
      if(!url) return;
      if(bodyTa) bodyTa.value = "";
      if(fileInput) fileInput.value = "";
      if(voiceInput) voiceInput.value = "";
      if(gifUrl) gifUrl.value = url;
      try{ if(gifModal) gifModal.hide(); }catch(e){}
      requestSend();
    });
  }

  // Long-press actions (edit/delete)
  const sheet = document.getElementById("actionSheet");
  const actEdit = document.getElementById("actEdit");
  const actDelete = document.getElementById("actDelete");
  const actCancel = document.getElementById("actCancel");
  let holdTimer=null, activeMid=null, activeKind=null, activeEl=null;
  function closeSheet(){ if(sheet) sheet.style.display="none"; activeMid=null; activeKind=null; activeEl=null; }
  if(sheet){ sheet.addEventListener("click", (e)=>{ if(e.target === sheet) closeSheet(); }); }
  if(actCancel) actCancel.addEventListener("click", closeSheet);
  function openSheet(mid, kind, el){
    activeMid = mid; activeKind = kind; activeEl = el;
    if(!sheet) return;
    if(actEdit) actEdit.style.display = (kind === "text") ? "block" : "none";
    if(actDelete) actDelete.textContent = (kind === "voice" || kind === "file") ? "🗑️ Delete attachment" : "🗑️ Delete";
    sheet.style.display="flex";
  }
  function attachLongPress(el){
    const mid = el.getAttribute("data-mid");
    const kind = el.getAttribute("data-kind");
    const sender = el.getAttribute("data-sender");
    if(!mid || !kind) return;
    if(sender !== "{{ me }}") return;
    const start = ()=>{ holdTimer = setTimeout(()=>openSheet(mid, kind, el), 420); };
    const cancel = ()=>{ if(holdTimer){ clearTimeout(holdTimer); holdTimer=null; } };
    el.addEventListener("pointerdown", start);
    el.addEventListener("pointerup", cancel);
    el.addEventListener("pointercancel", cancel);
    el.addEventListener("pointerleave", cancel);
    el.addEventListener("touchmove", cancel, {passive:true});
    el.addEventListener("contextmenu", (e)=>{ e.preventDefault(); openSheet(mid, kind, el); });
  }
  document.querySelectorAll(".bubble[data-mid]").forEach(attachLongPress);

  async function apiPost(url, payload){
    const r = await fetch(url, {method:"POST", headers:{"Content-Type":"application/json"}, body: JSON.stringify(payload||{})});
    let data=null; try{ data = await r.json(); }catch(e){}
    if(!r.ok || !data || !data.ok) throw new Error((data && data.error) || "Request failed");
    return data;
  }

  // Video call (WebRTC) - simple signaling (polling)
  const callAudioBtn = document.getElementById("callAudioBtn");
  const callVideoBtn = document.getElementById("callVideoBtn");
  const callPanel = document.getElementById("callPanel");
  const callStatus = document.getElementById("callStatus");

  const joinBtn = document.getElementById("joinBtn");
  const leaveBtn = document.getElementById("leaveBtn");
  const muteBtn = document.getElementById("muteBtn");
  const videoBtn = document.getElementById("videoBtn");
  const switchCamBtn = document.getElementById("switchCamBtn");
  const allCamsBtn = document.getElementById("allCamsBtn");
  const hideCamBtn = document.getElementById("hideCamBtn");
  const toggleVideosBtn = document.getElementById("toggleVideosBtn");

  const muteIcon = document.getElementById("muteIcon");
  const videoIcon = document.getElementById("videoIcon");
  const allCamsIcon = document.getElementById("allCamsIcon");
  const hideCamIcon = document.getElementById("hideCamIcon");

  const localVideo = document.getElementById("local");
  const remoteVideo = document.getElementById("remote");
  const videos = document.getElementById("videos");

  let pc=null, callId=null, sigLast=0, sigTimer=null;
  let localStream=null;
  let pendingOffer=null;
  let pendingIce=[];
  let wantVideo=false;
  let isMuted=false, videoOff=false, hideCameras=false, overlayMode=false, videosCollapsed=false;

  function setStatus(s){ try{ if(callStatus) callStatus.textContent = s; }catch(e){} }
  function showPanel(on){
    if(!callPanel) return;
    callPanel.style.display = on ? "" : "none";
    document.body.classList.toggle("callpanel-open", !!on);
  }
  function updateButtons(inCall){
    try{
      if(joinBtn) joinBtn.disabled = !!inCall && !pendingOffer;
      if(leaveBtn) leaveBtn.disabled = !inCall;
      if(muteBtn) muteBtn.disabled = !inCall;
      if(videoBtn) videoBtn.disabled = !inCall;
      if(switchCamBtn) switchCamBtn.disabled = !inCall;
      if(allCamsBtn) allCamsBtn.disabled = !inCall;
      if(hideCamBtn) hideCamBtn.disabled = !inCall;
    }catch(e){}
  }

  async function sendSignal(kind, payload){
    if(!callId) return;
    await apiPost(`/api/call/${callId}/signal`, {kind, payload: payload||{}});
  }

  async function ensurePC(){
    if(pc) return;
    pc = new RTCPeerConnection({
      iceServers: [{urls:"stun:stun.l.google.com:19302"}]
    });
    pc.onicecandidate = (ev)=>{
      if(ev && ev.candidate){
        sendSignal("ice", ev.candidate).catch(()=>{});
      }
    };
    pc.ontrack = (ev)=>{
      try{
        if(remoteVideo && ev.streams && ev.streams[0]){
          remoteVideo.srcObject = ev.streams[0];
        }
      }catch(e){}
    };
    pc.onconnectionstatechange = ()=>{
      try{
        const s = pc.connectionState || "";
        if(s==="connected") setStatus("Connected");
        if(s==="failed" || s==="disconnected") setStatus("Disconnected");
      }catch(e){}
    };
  }

  async function startLocal(){
    if(localStream) return localStream;
    const constraints = {audio:true, video: !!wantVideo};
    localStream = await navigator.mediaDevices.getUserMedia(constraints);
    try{
      if(localVideo) localVideo.srcObject = localStream;
    }catch(e){}
    await ensurePC();
    localStream.getTracks().forEach(t=>pc.addTrack(t, localStream));
    return localStream;
  }

  async function beginOutgoing(){
    showPanel(true);
    setStatus("Starting…");
    const j = await apiPost(`/api/call/start/{{ peer }}`, {});
    callId = j.call_id;
    sigLast = 0;
    await ensurePC();
    await startLocal();
    const offer = await pc.createOffer();
    await pc.setLocalDescription(offer);
    await sendSignal("offer", offer);
    updateButtons(true);
    setStatus("Calling…");
    if(!sigTimer) sigTimer = setInterval(pollSignals, 700);
  }

  async function acceptOffer(offer){
    showPanel(true);
    await ensurePC();
    pendingOffer = null;
    await startLocal();
    await pc.setRemoteDescription(new RTCSessionDescription(offer));
    // add queued ICE
    try{
      for(const c of pendingIce){ await pc.addIceCandidate(new RTCIceCandidate(c)); }
      pendingIce = [];
    }catch(e){}
    const ans = await pc.createAnswer();
    await pc.setLocalDescription(ans);
    await sendSignal("answer", ans);
    updateButtons(true);
    setStatus("Connecting…");
    if(!sigTimer) sigTimer = setInterval(pollSignals, 700);
  }

  async function pollSignals(){
    if(!callId) return;
    try{
      const r = await fetch(`/api/call/${callId}/poll?since=${sigLast}`, {cache:"no-store"});
      const j = await r.json();
      if(!j || !j.ok) return;
      const items = j.items || [];
      for(const it of items){
        sigLast = Math.max(sigLast, Number(it.id||0));
        if(it.sender === "{{ me }}") continue;
        let payload = null;
        try{ payload = (typeof it.payload === "string") ? JSON.parse(it.payload) : it.payload; }catch(e){ payload = it.payload; }

        if(it.kind === "offer"){
          pendingOffer = payload;
          setStatus("Incoming… tap Join");
          updateButtons(false);
          showPanel(true);
        }else if(it.kind === "answer"){
          try{
            await ensurePC();
            await pc.setRemoteDescription(new RTCSessionDescription(payload));
            setStatus("Connected");
            updateButtons(true);
          }catch(e){}
        }else if(it.kind === "ice"){
          try{
            if(pc && pc.remoteDescription){
              await pc.addIceCandidate(new RTCIceCandidate(payload));
            }else{
              pendingIce.push(payload);
            }
          }catch(e){}
        }else if(it.kind === "hangup"){
          stopCall();
        }
      }
    }catch(e){}
  }

  async function peekForIncoming(){
    try{
      const r = await fetch(`/api/call/peek/{{ peer }}`, {cache:"no-store"});
      const j = await r.json();
      if(!j || !j.ok) return;
      if(j.call_id && !callId){
        callId = j.call_id;
        sigLast = 0;
        setStatus("Incoming… tap Join");
        showPanel(true);
        updateButtons(false);
        if(!sigTimer) sigTimer = setInterval(pollSignals, 700);
      }
    }catch(e){}
  }

  function stopCall(){
    try{
      if(sigTimer){ clearInterval(sigTimer); sigTimer=null; }
    }catch(e){}
    try{
      if(pc){ pc.onicecandidate=null; pc.ontrack=null; pc.close(); pc=null; }
    }catch(e){}
    try{
      if(localStream){
        localStream.getTracks().forEach(t=>{ try{ t.stop(); }catch(e){} });
        localStream = null;
      }
    }catch(e){}
    try{ if(remoteVideo) remoteVideo.srcObject = null; }catch(e){}
    try{ if(localVideo) localVideo.srcObject = null; }catch(e){}
    callId = null;
    sigLast = 0;
    pendingOffer = null;
    pendingIce = [];
    isMuted=false; videoOff=false; hideCameras=false;
    if(muteIcon) muteIcon.textContent="🎤";
    if(videoIcon) videoIcon.textContent="🎥";
    if(hideCamIcon) hideCamIcon.textContent="🙈";
    if(allCamsIcon) allCamsIcon.textContent="🎯";
    setStatus("Ready");
    updateButtons(false);
    showPanel(false);
  }

  if(joinBtn){
    joinBtn.addEventListener("click", async (ev)=>{
      try{ ev.preventDefault(); }catch(e){}
      try{
        if(pendingOffer){
          await acceptOffer(pendingOffer);
        }else if(!callId){
          await beginOutgoing();
        }else{
          // waiting for offer
          setStatus("Waiting for connection…");
        }
      }catch(e){
        setStatus((e && e.message) ? e.message : "Call failed (HTTPS required)");
        if(joinBtn) joinBtn.disabled = false;
      }
    });
  }
  if(leaveBtn){
    leaveBtn.addEventListener("click", async (ev)=>{
      try{ ev.preventDefault(); }catch(e){}
      try{ if(callId) await apiPost(`/api/call/${callId}/end`, {}); }catch(e){}
      stopCall();
    });
  }
  if(muteBtn){
    muteBtn.addEventListener("click", ()=>{
      isMuted = !isMuted;
      if(muteIcon) muteIcon.textContent = isMuted ? "🔇" : "🎤";
      try{
        if(localStream){
          const a = localStream.getAudioTracks();
          if(a && a[0]) a[0].enabled = !isMuted;
        }
      }catch(e){}
    });
  }
  if(videoBtn){
    videoBtn.addEventListener("click", ()=>{
      videoOff = !videoOff;
      if(videoIcon) videoIcon.textContent = videoOff ? "🚫" : "🎥";
      try{
        if(localStream){
          const v = localStream.getVideoTracks();
          if(v && v[0]) v[0].enabled = !videoOff && !hideCameras;
        }
      }catch(e){}
    });
  }
  if(hideCamBtn){
    hideCamBtn.addEventListener("click", ()=>{
      hideCameras = !hideCameras;
      if(hideCamIcon) hideCamIcon.textContent = hideCameras ? "👁️" : "🙈";
      try{
        if(videos) videos.style.display = hideCameras ? "none" : "";
        if(localStream){
          const v = localStream.getVideoTracks();
          if(v && v[0]) v[0].enabled = !videoOff && !hideCameras;
        }
      }catch(e){}
    });
  }
  if(toggleVideosBtn){
    toggleVideosBtn.addEventListener("click", ()=>{
      videosCollapsed = !videosCollapsed;
      try{
        if(videos){
          videos.style.display = videosCollapsed ? "none" : (hideCameras ? "none" : "");
        }
        toggleVideosBtn.textContent = videosCollapsed ? "▴" : "▾";
      }catch(e){}
    });
  }
  if(allCamsBtn){
    allCamsBtn.addEventListener("click", ()=>{
      overlayMode = !overlayMode;
      if(allCamsIcon) allCamsIcon.textContent = overlayMode ? "📌" : "🎯";
      try{
        if(!callPanel) return;
        if(overlayMode){
          callPanel.style.position="fixed";
          callPanel.style.left="12px";
          callPanel.style.right="12px";
          callPanel.style.top="70px";
          callPanel.style.zIndex="5500";
          callPanel.style.maxWidth="980px";
          callPanel.style.margin="0 auto";
        }else{
          callPanel.style.position="";
          callPanel.style.left="";
          callPanel.style.right="";
          callPanel.style.top="";
          callPanel.style.zIndex="";
          callPanel.style.maxWidth="";
          callPanel.style.margin="";
        }
      }catch(e){}
    });
  }

  // Call buttons: set desired mode then open panel
  function bindCallBtn(btn, video){
    if(!btn) return;
    btn.addEventListener("click", async (ev)=>{
      try{ ev.preventDefault(); }catch(e){}
      wantVideo = !!video;
      showPanel(true);
      // If an incoming call exists, just show panel; otherwise start outgoing
      try{
        if(!callId){
          await peekForIncoming();
        }
        if(!callId){
          setStatus("Ready");
          updateButtons(false);
          // start immediately with user gesture
          await beginOutgoing();
        }
      }catch(e){
        setStatus((e && e.message) ? e.message : "Call failed (HTTPS required)");
      }
    });
  }
  bindCallBtn(callAudioBtn, false);
  bindCallBtn(callVideoBtn, true);

  // Passive incoming detection
  setInterval(peekForIncoming, 1500);
  if(actDelete){
    actDelete.addEventListener("click", async ()=>{
      if(!activeMid) return;
      try{
        await apiPost(`/api/dm/message/${activeMid}/delete`, {});
        if(activeEl){ activeEl.innerHTML = `<span class="small-muted">Deleted</span>`; activeEl.setAttribute("data-kind","deleted"); }
      }catch(e){ alert(e.message || "Delete failed"); }
      finally{ closeSheet(); }
    });
  }
  if(actEdit){
    actEdit.addEventListener("click", async ()=>{
      if(!activeMid || !activeEl) return;
      const cur = (activeEl.querySelector(".msg-text")||{}).textContent || "";
      const next = prompt("Edit message:", cur);
      if(next === null) return;
      const trimmed = next.trim();
      if(!trimmed){ alert("Message cannot be empty."); return; }
      try{
        await apiPost(`/api/dm/message/${activeMid}/edit`, {body: trimmed});
        let span = activeEl.querySelector(".msg-text");
        if(!span){ span=document.createElement("span"); span.className="msg-text"; activeEl.innerHTML=""; activeEl.appendChild(span); }
        span.textContent = trimmed;
      }catch(e){ alert(e.message || "Edit failed"); }
      finally{ closeSheet(); }
    });
  }


  async function apiPost(url, payload){
    const r = await fetch(url, {
      method:"POST",
      headers: {"Content-Type":"application/json"},
      body: JSON.stringify(payload||{})
    });
    let data=null;
    try{ data = await r.json(); }catch(e){}
    if(!r.ok || !data || !data.ok) throw new Error((data && data.error) || "Request failed");
    return data;
  }

  async function pushLocation(coords){
    const now = Date.now();
    if(now - lastPush < 2500) return;
    lastPush = now;

    await apiPost("/api/location/update", {
      lat: coords.latitude,
      lon: coords.longitude,
      accuracy: coords.accuracy || null,
      sharing: true
    });
    lastSent.textContent = "Updated: " + new Date().toLocaleTimeString();
    shareState.textContent = "Sharing";
  }

  async function startWatch(){
    if(!navigator.geolocation){
      geoStatus.textContent = "Geolocation not supported.";
      return;
    }

    // Chrome/Android requires HTTPS (or localhost) for the permission prompt.
    if(!window.isSecureContext){
      const msg = "Geolocation requires HTTPS (or localhost) to request permission.";
      geoStatus.textContent = msg;
      if(secureNote){
        secureNote.style.display = "block";
        secureNote.textContent = msg + " Use the Cloudflared HTTPS link shown in the terminal.";
      }
      try{
        alert(
          "Location permission requires HTTPS (or localhost).\n\n" +
          "Tip: Use the Cloudflared HTTPS link shown on the terminal.\n" +
          "Then tap Start sharing again."
        );
      }catch(e){}
      // Continue anyway; some environments may still allow it.
    } else {
      if(secureNote) secureNote.style.display = "none";
    }

    watching = true;
    shareBtn.textContent = "Stop sharing";
    shareState.textContent = "Sharing";
    geoStatus.textContent = "Requesting permission…";

    // Trigger the permission prompt from a user gesture (button click).
    try{
      const pos = await new Promise((resolve, reject)=>{
        navigator.geolocation.getCurrentPosition(
          (p)=>resolve(p),
          (err)=>reject(err),
          { enableHighAccuracy:true, maximumAge:0, timeout:10000 }
        );
      });
      geoStatus.textContent = "";
      await pushLocation(pos.coords);
    }catch(err){
      watching = false;
      shareBtn.textContent = "Start sharing";
      shareState.textContent = "Not sharing";
      geoStatus.textContent = (err && err.message) ? err.message : "Location unavailable.";
      return;
    }

    watchId = navigator.geolocation.watchPosition(
      (pos)=>{
        geoStatus.textContent = "";
        pushLocation(pos.coords).catch(e=>{ geoStatus.textContent = e.message || "Update failed"; });
      },
      (err)=>{
        geoStatus.textContent = (err && err.message) ? err.message : "Location unavailable.";
      },
      { enableHighAccuracy:true, maximumAge:2000, timeout:10000 }
    );
  }

  async function stopWatch(){
    watching = false;
    shareBtn.textContent = "Start sharing";
    shareState.textContent = "Not sharing";
    lastSent.textContent = "";
    geoStatus.textContent = "";
    try{ if(watchId !== null) navigator.geolocation.clearWatch(watchId); }catch(e){}
    watchId = null;
    try{ await apiPost("/api/location/stop", {}); }catch(e){}
  }

  if(shareBtn){
    shareBtn.addEventListener("click", async ()=>{
      try{
        if(watching) await stopWatch();
        else await startWatch();
      }catch(e){
        geoStatus.textContent = (e && e.message) ? e.message : "Location unavailable.";
      }
    });
  }

  async function refresh(){
    try{
      const r = await fetch("/api/locations");
      const data = await r.json();
      const items = data.items || [];
      if(!items.length){
        locList.innerHTML = `<div class="card-soft p-3 small-muted">No one is sharing location right now.</div>`;
        return;
      }
      locList.innerHTML = items.map(it=>{
        const q = encodeURIComponent((it.lat||0)+","+(it.lon||0));
        const gmap = `https://www.google.com/maps?q=${q}`;
        return `
          <a class="card-soft p-3 d-flex align-items-center justify-content-between gap-2 text-decoration-none hover-lift"
             href="${gmap}" target="_blank" rel="noopener">
            <div class="min-w-0">
              <div class="fw-semibold">${it.user}</div>
              <div class="small-muted">Accuracy: ${Math.round(it.accuracy||0)}m • Updated ${fmtAge(it.updated_at)} ago</div>
            </div>
            <span class="btn btn-sm btn-ghost">Open in Google Maps</span>
          </a>
        `;
      }).join("");
    }catch(e){
      locList.innerHTML = `<div class="card-soft p-3 small-muted">Refresh failed.</div>`;
    }
  }

  refresh();
  setInterval(refresh, 5000);
})();
</script>
{% endblock %}
"""




TEMPLATES["live_locations.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">{{ _("Live Locations") }}</h3>
    <div class="small-muted">{{ _("Tip: Keep this page open while sharing. Your position updates automatically.") }}</div>
  </div>

  <div class="d-flex gap-2 flex-wrap align-items-center justify-content-end">
    <span class="badge rounded-pill text-bg-secondary" id="shareState">{{ _("Not sharing") }}</span>
    <button class="btn btn-accent btn-sm" id="btnStart" type="button">{{ _("Start sharing") }}</button>
    <button class="btn btn-ghost btn-sm" id="btnStop" type="button" disabled>{{ _("Stop sharing") }}</button>
    <button class="btn btn-ghost btn-sm" id="btnRefresh" type="button">{{ _("Refresh") if lang=="en" else "Ανανέωση" }}</button>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <div class="small-muted mb-2">{{ _("Live location") }}</div>
  <div id="myStatus" class="small-muted">{{ _("Requesting permission…") }}</div>
  <div id="myCoords" class="small-muted mt-2" style="display:none;"></div>
  <div id="geoHint" class="small-muted mt-2" style="display:none;"></div>
</div>

<div class="card-soft p-3">
  <div class="d-flex justify-content-between align-items-center mb-2">
    <div class="small-muted">{{ _("People") }}</div>
    <div class="small-muted" id="lastRefresh"></div>
  </div>
  <div id="locList" class="d-grid gap-2"></div>
  <div id="emptyState" class="small-muted" style="display:none;">{{ _("No one is sharing location right now.") }}</div>
</div>

<script nonce="{{ csp_nonce }}">
(function(){
  const elState = document.getElementById("shareState");
  const elMyStatus = document.getElementById("myStatus");
  const elMyCoords = document.getElementById("myCoords");
  const elGeoHint = document.getElementById("geoHint");
  const elList = document.getElementById("locList");
  const elEmpty = document.getElementById("emptyState");
  const elLast = document.getElementById("lastRefresh");
  const btnStart = document.getElementById("btnStart");
  const btnStop = document.getElementById("btnStop");
  const btnRefresh = document.getElementById("btnRefresh");

  const TXT_UPDATED = {{ _("Updated")|tojson }};


  let watchId = null;
  let sharing = false;

  function isSecureContextOk(){
    // Some browsers require HTTPS for geolocation permission prompts.
    if(location.protocol === "https:") return true;
    if(location.hostname === "localhost" || location.hostname === "127.0.0.1") return true;
    return false;
  }

  function setShareUI(on){
    sharing = !!on;
    if(elState){
      elState.textContent = on ? {{ _("Sharing")|tojson }} : {{ _("Not sharing")|tojson }};
      elState.className = on ? "badge rounded-pill text-bg-success" : "badge rounded-pill text-bg-secondary";
    }
    if(btnStart) btnStart.disabled = on;
    if(btnStop) btnStop.disabled = !on;
  }

  async function postJSON(url, body){
    const res = await fetch(url, {
      method: "POST",
      headers: {"Content-Type":"application/json"},
      body: JSON.stringify(body || {})
    });
    let j = null;
    try{ j = await res.json(); }catch(e){}
    if(!res.ok || !j || j.ok !== true){
      const msg = (j && j.error) ? j.error : "Request failed";
      throw new Error(msg);
    }
    return j;
  }

  async function updateLocation(pos){
    const c = pos && pos.coords ? pos.coords : null;
    if(!c) return;
    const payload = {
      lat: c.latitude,
      lon: c.longitude,
      accuracy: c.accuracy,
      sharing: true
    };
    await postJSON("{{ url_for('api_location_update') }}", payload);
    if(elMyCoords){
      elMyCoords.style.display = "";
      elMyCoords.textContent = `lat ${c.latitude.toFixed(6)}, lon ${c.longitude.toFixed(6)}${(c.accuracy?(" • ±"+Math.round(c.accuracy)+"m"):"")}`;
    }
    if(elMyStatus) elMyStatus.textContent = {{ _("Updated")|tojson }};
  }

  function onGeoError(err){
    try{
      if(elMyStatus){
        if(err && (err.code === 1) && !isSecureContextOk()){
          elMyStatus.textContent = {{ _("Geolocation requires HTTPS to request permission.")|tojson }};
        }else if(err && err.message){
          elMyStatus.textContent = err.message;
        }else{
          elMyStatus.textContent = {{ _("Location unavailable.")|tojson }};
        }
      }
    }catch(e){}
    setShareUI(false);
  }

  async function startSharing(){
    if(!navigator.geolocation){
      if(elMyStatus) elMyStatus.textContent = {{ _("Geolocation not supported.")|tojson }};
      return;
    }
    if(!isSecureContextOk()){
      if(elMyStatus) elMyStatus.textContent = {{ _("Geolocation requires HTTPS to request permission.")|tojson }};
      if(elGeoHint){
        elGeoHint.style.display = "";
        elGeoHint.textContent = {{ _("Geolocation requires HTTPS to request permission.")|tojson }};
      }
      return;
    }
    setShareUI(true);
    if(elMyStatus) elMyStatus.textContent = {{ _("Requesting permission…")|tojson }};

    try{
      watchId = navigator.geolocation.watchPosition(async (pos)=>{
        try{ await updateLocation(pos); }catch(e){}
      }, onGeoError, {
        enableHighAccuracy: true,
        maximumAge: 2000,
        timeout: 15000
      });
    }catch(e){
      onGeoError(e);
    }
  }

  async function stopSharing(){
    try{
      if(watchId !== null){
        navigator.geolocation.clearWatch(watchId);
        watchId = null;
      }
    }catch(e){}
    try{
      await fetch("{{ url_for('api_location_stop') }}", {method:"POST"});
    }catch(e){}
    setShareUI(false);
    if(elMyStatus) elMyStatus.textContent = {{ _("Not sharing")|tojson }};
  }

  function fmtLocal(utc){
    try{
      const d = new Date(utc);
      if(isNaN(d.getTime())) return "";
      return d.toLocaleString([], {year:"numeric", month:"2-digit", day:"2-digit", hour:"2-digit", minute:"2-digit"});
    }catch(e){ return ""; }
  }

  function renderList(items){
    if(!elList) return;
    elList.innerHTML = "";
    const arr = Array.isArray(items) ? items : [];
    if(arr.length === 0){
      if(elEmpty) elEmpty.style.display = "";
      return;
    }
    if(elEmpty) elEmpty.style.display = "none";

    arr.forEach(it=>{
      const card = document.createElement("div");
      card.className = "card-soft p-3 d-flex flex-column flex-md-row justify-content-between align-items-start align-items-md-center gap-2";

      const left = document.createElement("div");
      left.innerHTML = `<div style="font-weight:700">${(it.nickname||it.username||"")}</div>
                        <div class="small-muted">@${(it.username||"")}</div>
                        <div class="small-muted">${TXT_UPDATED}: ${fmtLocal(it.updated_at||"")}${(it.accuracy?(" • ±"+Math.round(it.accuracy)+"m"):"")}</div>`;

      const right = document.createElement("div");
      right.className = "d-flex gap-2 flex-wrap";
      const a = document.createElement("a");
      a.className = "btn btn-ghost btn-sm";
      a.target = "_blank";
      a.rel = "noopener";
      const lat = Number(it.lat), lon = Number(it.lon);
      a.href = `https://www.google.com/maps?q=${lat},${lon}`;
      a.textContent = {{ _("Open in Google Maps")|tojson }};
      right.appendChild(a);

      card.appendChild(left);
      card.appendChild(right);
      elList.appendChild(card);
    });
  }

  async function refreshLocations(){
    try{
      const res = await fetch("{{ url_for('api_locations') }}", {cache:"no-store"});
      const j = await res.json();
      if(j && j.ok){
        renderList(j.items || []);
        if(elLast) elLast.textContent = ({{ _("Updated")|tojson }} + ": " + (new Date()).toLocaleTimeString([], {hour:"2-digit", minute:"2-digit"}));
      }
    }catch(e){}
  }

  if(btnStart) btnStart.addEventListener("click", ()=>{ startSharing(); });
  if(btnStop) btnStop.addEventListener("click", ()=>{ stopSharing(); });
  if(btnRefresh) btnRefresh.addEventListener("click", ()=>{ refreshLocations(); });

  // Initial state
  setShareUI(false);
  if(!navigator.geolocation){
    if(elMyStatus) elMyStatus.textContent = {{ _("Geolocation not supported.")|tojson }};
  }else if(!isSecureContextOk()){
    if(elMyStatus) elMyStatus.textContent = {{ _("Geolocation requires HTTPS to request permission.")|tojson }};
  }else{
    if(elMyStatus) elMyStatus.textContent = {{ _("Not sharing")|tojson }};
  }

  refreshLocations();
  setInterval(refreshLocations, 5000);

  // Safety: stop sharing on page unload
  window.addEventListener("beforeunload", ()=>{ if(sharing) { try{ stopSharing(); }catch(e){} } });
})();
</script>
{% endblock %}
"""
TEMPLATES["groups.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">Groups</h3>
    <div class="small-muted">Chat groups with admins.</div>
  </div>
  <button class="btn btn-accent" data-bs-toggle="collapse" data-bs-target="#createBox">Create group</button>
</div>

<div id="createBox" class="collapse mb-3">
  <div class="card-soft p-3">
    <form method="post" action="{{ url_for('group_create') }}">
      <div class="row g-2">
        <div class="col-12 col-md-4">
          <label class="form-label">Group name</label>
          <input class="form-control" name="name" maxlength="64" required>
        </div>
        <div class="col-12 col-md-8">
          <label class="form-label">Members (comma separated usernames)</label>
          <input class="form-control" name="members" placeholder="alice,bob,charlie">
          <div class="small-muted mt-1">You become owner. You can promote admins in the group page.</div>
        </div>
        <div class="col-12">
          <button class="btn btn-ghost w-100" type="submit">Create</button>
        </div>
      </div>
    </form>
  </div>
</div>

<div class="card-soft p-3">
  <div class="table-responsive">
    <table class="table table-dark table-striped align-middle mb-0">
      <thead>
        <tr><th>{{ _('Name') }}</th><th>Your role</th><th>Created</th><th>{{ _('Actions') }}</th></tr>
      </thead>
      <tbody>
        {% for g in gs %}
          <tr>
            <td>👥 <a href="{{ url_for('group_chat', gid=g.id) }}">{{ g.name }}</a></td>
            <td class="small-muted">{{ g.my_role }}</td>
            <td class="small-muted">{{ g.created_at }}</td>
            <td class="d-flex gap-2 flex-wrap">
              <a class="btn btn-sm btn-accent" href="{{ url_for('group_chat', gid=g.id) }}">Open</a>
              {% if g.my_role == 'owner' %}
                <form method="post" action="{{ url_for('group_delete', gid=g.id) }}" style="display:inline;">
                  <button class="btn btn-sm btn-ghost" type="submit" onclick="return confirm('Delete group and all messages?')">{{ _('Delete') }}</button>
                </form>
              {% else %}
                <form method="post" action="{{ url_for('group_leave', gid=g.id) }}" style="display:inline;">
                  <button class="btn btn-sm btn-ghost" type="submit" onclick="return confirm('Leave group?')">Leave</button>
                </form>
              {% endif %}
            </td>
          </tr>
        {% endfor %}
        {% if not gs %}
          <tr><td colspan="4" class="small-muted">You are not in any groups yet.</td></tr>
        {% endif %}
      </tbody>
    </table>
  </div>
</div>
{% endblock %}
{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const inp=document.getElementById('groupsSearchInput');
  const btn=document.getElementById('groupsSearchBtn');
  function run(){
    const q=((inp&&inp.value)||'').toLowerCase().trim();
    document.querySelectorAll('table tbody tr').forEach(tr=>{
      const txt=(tr.innerText||'').toLowerCase();
      tr.style.display = (!q || txt.includes(q)) ? '' : 'none';
    });
  }
  if(inp) inp.addEventListener('input', run);
  if(btn) btn.addEventListener('click', run);
})();
</script>
{% endblock %}
"""

TEMPLATES["group_chat.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="chat-page">
  <div class="chat-top">
    <div class="card-soft p-3">
      <div class="d-flex justify-content-between align-items-start gap-2 flex-wrap">
        <div class="min-w-0">
          <div class="d-flex align-items-center gap-2 flex-wrap">
            <h4 class="mb-0">👥 {{ g.name }}</h4>
            <span class="small-muted" style="white-space:nowrap">{{ _("Role") }}: <b>{{ my_role }}</b></span>
            <span class="small-muted" style="white-space:nowrap">• {{ _("Owner") }}: {{ g.owner }}</span>
          </div>
          <div class="small-muted mt-1">
            {{ _("Group chat") }} • {{ members|length }} {{ _("members") if lang=="en" else "μέλη" }}
          </div>
        </div>

        <div class="d-flex gap-2 flex-wrap">
          <a class="btn btn-ghost btn-chat-top" href="{{ url_for('groups') }}">{{ _("Back") }}</a>
          {% if ENABLE_CALLS and (members|length > 1) %}
            <button class="btn btn-ghost btn-chat-top" type="button" data-bs-toggle="modal" data-bs-target="#callPickModal">📞/📹 {{ _("Call") }}</button>
          {% endif %}
          {% if my_role in ['owner','admin'] %}
            <button class="btn btn-ghost btn-chat-top" type="button" data-bs-toggle="collapse" data-bs-target="#memberBox">{{ _("Members") }}</button>
          {% endif %}
        </div>
      </div>
    </div>

    {% if my_role in ['owner','admin'] %}
    <div id="memberBox" class="collapse mt-3">
      <div class="card-soft p-3">
        <div class="row g-3">
          <div class="col-12 col-lg-6">
            <div class="small-muted mb-2">{{ _("Members") }}</div>
            <div class="d-flex flex-wrap gap-2 mb-3">
              {% for m in members %}
                <span class="badge badge-soft">
                  {{ "🟢" if m.online else "⚫" }} {{ m.username }} ({{ m.role }})
                </span>
              {% endfor %}
            </div>

            <form method="post" action="{{ url_for('group_add_member', gid=g.id) }}" class="mb-3">
              <label class="form-label">{{ _("Add member") if lang=="en" else "Προσθήκη μέλους" }}</label>
              <div class="d-flex gap-2">
                <input class="form-control" name="username" list="userList2" required>
                <button class="btn btn-ghost" type="submit">{{ _("Add") }}</button>
              </div>
              <datalist id="userList2">{% for u in all_users %}<option value="{{ u }}">{% endfor %}</datalist>
            </form>
          </div>

          <div class="col-12 col-lg-6">
            <div class="small-muted mb-2">{{ _("Admins") if lang=="en" else "Διαχειριστές" }}</div>
            <div class="d-flex flex-wrap gap-2 mb-3">
              {% for m in members if m.role in ['owner','admin'] %}
                <span class="badge badge-soft">{{ "🟢" if m.online else "⚫" }} {{ m.username }} ({{ m.role }})</span>
              {% endfor %}
            </div>

            <form method="post" action="{{ url_for('group_set_admin', gid=g.id) }}" class="mb-3">
              <label class="form-label">{{ _("Set admin") if lang=="en" else "Ορισμός διαχειριστή" }}</label>
              <div class="d-flex gap-2">
                <input class="form-control" name="username" list="memberList2" required>
                <select class="form-select" name="make">
                  <option value="1">{{ _("Make admin") if lang=="en" else "Κάνε διαχειριστή" }}</option>
                  <option value="0">{{ _("Remove admin") if lang=="en" else "Αφαίρεση διαχειριστή" }}</option>
                </select>
                <button class="btn btn-ghost" type="submit">{{ _("Apply") if lang=="en" else "Εφαρμογή" }}</button>
              </div>
              <datalist id="memberList2">{% for m in members %}<option value="{{ m.username }}">{% endfor %}</datalist>
            </form>

            <form method="post" action="{{ url_for('group_remove_member', gid=g.id) }}">
              <label class="form-label">{{ _("Remove member") if lang=="en" else "Αφαίρεση μέλους" }}</label>
              <div class="d-flex gap-2">
                <input class="form-control" name="username" list="memberList3" required>
                <button class="btn btn-ghost" type="submit">{{ _("Remove") }}</button>
              </div>
              <datalist id="memberList3">{% for m in members %}<option value="{{ m.username }}">{% endfor %}</datalist>
            </form>
          </div>
        </div>
      </div>
    </div>
    {% endif %}
  </div>

  <div class="card-soft p-3 mt-3">
    <div class="small-muted mb-2">🔐 {{ _('Group PIN lock') if lang=='en' else 'Κλείδωμα ομάδας με PIN' }}</div>
    {% if has_group_pin %}
      <div class="d-flex gap-2 flex-wrap align-items-end">
        <form method="post" action="{{ url_for('group_lock_set', gid=g.id) }}" class="d-flex gap-2 flex-wrap align-items-end">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <div>
            <label class="form-label small-muted">{{ _('Change PIN') if lang=='en' else 'Αλλαγή PIN' }}</label>
            <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
          </div>
          <button class="btn btn-ghost" type="submit">{{ _('Save') if lang=='en' else 'Αποθήκευση' }}</button>
        </form>
        <form method="post" action="{{ url_for('group_lock_close', gid=g.id) }}">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <button class="btn btn-ghost" type="submit">{{ _('Lock now') if lang=='en' else 'Κλείδωσε τώρα' }}</button>
        </form>
        <form method="post" action="{{ url_for('group_lock_remove', gid=g.id) }}">
          <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <button class="btn btn-danger" type="submit">{{ _('Remove PIN') if lang=='en' else 'Αφαίρεση PIN' }}</button>
        </form>
      </div>
    {% else %}
      <form method="post" action="{{ url_for('group_lock_set', gid=g.id) }}" class="d-flex gap-2 flex-wrap align-items-end">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div>
          <label class="form-label small-muted">{{ _('Set PIN') if lang=='en' else 'Ορισμός PIN' }}</label>
          <input class="form-control" type="password" name="pin" inputmode="numeric" pattern="[0-9]*" minlength="4" maxlength="12" required>
        </div>
        <button class="btn btn-accent" type="submit">{{ _('Enable') if lang=='en' else 'Ενεργοποίηση' }}</button>
      </form>
    {% endif %}
  </div>

  <div class="chat-messages" id="gMsgBox" aria-live="polite">
    {% for m in messages %}
      <div class="msg-row {{ 'me' if m.sender==me else 'them' }}">
        <div class="bubble {{ 'me' if m.sender==me else 'them' }}" data-mid="{{ m.id }}" data-kind="{{ m.kind }}" data-sender="{{ m.sender }}">
          {% if m.sender!=me %}<div class="discuss-sender">@{{ m.sender }}</div>{% endif %}
          {% if m.kind == "text" %}
            <span class="msg-text">{{ m.body }}</span>
          {% elif m.kind == "voice" %}
            <audio controls preload="metadata">
              <source src="{{ url_for('group_voice_stream', vid=m.voice_id) }}" type="{{ m.voice_mime }}">
            </audio>
          {% endif %}
          <div class="meta small-muted">{{ m.created_at_local }}</div>
        </div>
      </div>
    {% endfor %}
  </div>

  <div class="chat-input">
    <form id="gSendForm" class="card-soft p-2" autocomplete="off">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <div class="d-flex gap-2 align-items-end flex-wrap">
        <div class="flex-grow-1 min-w-0">
          <textarea class="form-control" name="body" id="gBody" rows="1" placeholder="{{ _('Message') }}" autocomplete="off"></textarea>
        </div>

        <div class="d-flex gap-2 align-items-center">
          <label class="btn btn-ghost btn-sm mb-0" title="{{ _('Voice') if lang=='en' else 'Φωνή' }}">
            🎙️ <input type="file" name="voice" id="gVoice" accept="audio/*" hidden>
          </label>
          <button class="btn btn-accent" type="submit" id="gSendBtn">{{ _("Send") }}</button>
        </div>
      </div>
      <div class="small-muted mt-1" id="gHint"></div>
    </form>
  </div>
</div>

{% if ENABLE_CALLS and (members|length > 1) %}
<div class="modal fade" id="callPickModal" tabindex="-1" aria-hidden="true">
  <div class="modal-dialog modal-dialog-scrollable">
    <div class="modal-content card-soft">
      <div class="modal-header">
        <h5 class="modal-title">{{ _("Call") }}</h5>
        <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
      </div>
      <div class="modal-body">
        <div class="small-muted mb-2">{{ _("Choose a member to call") if lang=="en" else "Επέλεξε μέλος για κλήση" }}</div>
        <div class="list-group">
          {% for m in members %}
            {% if m.username != me %}
              <div class="list-group-item d-flex justify-content-between align-items-center gap-2">
                <div class="min-w-0">
                  <div class="fw-semibold text-truncate">{{ m.username }}</div>
                  <div class="small-muted">{{ "🟢 online" if m.online else "⚫ offline" }}</div>
                </div>
                <div class="d-flex gap-2 flex-wrap">
                  <button class="btn btn-ghost btn-sm" type="button" onclick="startMemberCall('{{ m.username }}','audio')" title="Audio">📞</button>
                  <button class="btn btn-ghost btn-sm" type="button" onclick="startMemberCall('{{ m.username }}','video')" title="Video">📹</button>
                </div>
              </div>
            {% endif %}
          {% endfor %}
        </div>
      </div>
    </div>
  </div>
</div>
{% endif %}

<script>
(function(){
  // ----- Group chat AJAX send + poll (same behavior as before, UI aligned to DM chat) -----
  const box = document.getElementById("gMsgBox");
  const form = document.getElementById("gSendForm");
  const bodyEl = document.getElementById("gBody");
  const voiceEl = document.getElementById("gVoice");
  const hint = document.getElementById("gHint");
  let lastId = {{ messages[-1].id if messages else 0 }};

  function scrollToBottom(){
    try { box.scrollTop = box.scrollHeight; } catch(e){}
  }
  scrollToBottom();

  // auto-grow textarea (like chat)
  function autoGrow(el){
    el.style.height = "auto";
    el.style.height = Math.min(140, el.scrollHeight) + "px";
  }
  bodyEl.addEventListener("input", ()=>autoGrow(bodyEl));
  autoGrow(bodyEl);

  function escapeHtml(s){
    return (s||"").replaceAll("&","&amp;").replaceAll("<","&lt;").replaceAll(">","&gt;").replaceAll('"',"&quot;").replaceAll("'","&#39;");
  }

  function renderMsg(m){
    const me = "{{ me }}";
    const row = document.createElement("div");
    row.className = "msg-row " + (m.sender===me ? "me" : "them");
    const b = document.createElement("div");
    b.className = "bubble " + (m.sender===me ? "me" : "them");
    b.dataset.mid = m.id;
    b.dataset.kind = m.kind;
    b.dataset.sender = m.sender;

    let inner = "";
    if(m.sender!==me) inner += `<div class="discuss-sender">@${escapeHtml(m.sender)}</div>`;
    if(m.kind==="text"){
      inner += `<span class="msg-text">${escapeHtml(m.body||"")}</span>`;
    } else if(m.kind==="voice"){
      inner += `<audio controls preload="metadata"><source src="${m.voice_url}" type="${escapeHtml(m.voice_mime||"audio/webm")}"></audio>`;
    }
    inner += `<div class="meta small-muted">${escapeHtml(m.created_at_local||"")}</div>`;
    b.innerHTML = inner;
    row.appendChild(b);
    return row;
  }

  async function gSend(){
    const fd = new FormData(form);
    // Always include voice file if selected
    if(voiceEl && voiceEl.files && voiceEl.files[0]){
      fd.set("voice", voiceEl.files[0]);
    }
    const res = await fetch("{{ url_for('group_send', gid=g.id) }}", { method:"POST", body:fd, headers: {"X-Requested-With":"XMLHttpRequest"} });
    const j = await res.json().catch(()=>null);
    if(!j || !j.ok){
      hint.textContent = (j && j.error) ? j.error : "Error";
      return;
    }
    hint.textContent = "";
    bodyEl.value = "";
    voiceEl.value = "";
    autoGrow(bodyEl);
    // append message immediately
    if(j.message){
      lastId = Math.max(lastId||0, Number(j.message.id||0));
      box.appendChild(renderMsg(j.message));
      scrollToBottom();
    }
  }

  form.addEventListener("submit", function(ev){
    ev.preventDefault();
    gSend();
  });

  async function pollNew(){
    const url = `{{ url_for('group_poll', gid=g.id) }}?after=${encodeURIComponent(lastId||0)}`;
    const res = await fetch(url, { method:"GET" });
    const j = await res.json().catch(()=>null);
    if(!j || !j.ok) return;
    const items = j.items || [];
    for(const m of items){
      lastId = Math.max(lastId||0, Number(m.id||0));
      box.appendChild(renderMsg(m));
    }
    if(items.length) scrollToBottom();
  }

  // Adaptive polling like previous template
  let gPollTimer = null;
  let gEmptyStreak = 0;
  function gDelay(){ return Math.min(2200, 450 + gEmptyStreak*150); }
  function gSchedule(d){
    if(gPollTimer) clearTimeout(gPollTimer);
    gPollTimer = setTimeout(gLoop, d);
  }
  async function gLoop(){
    const before = lastId||0;
    await pollNew();
    if((lastId||0) === before) gEmptyStreak = Math.min(20, gEmptyStreak+1);
    else gEmptyStreak = 0;
    gSchedule(gDelay());
  }
  gSchedule(80);

  // Keep presence fresh
  setInterval(()=>fetch("/api/ping", {method:"POST"}), 15000);

  // ----- Calls: 1:1 calls from inside group (picker) -----
  window.startMemberCall = async function(peer, mode){
    try{
      // close modal
      const m = document.getElementById("callPickModal");
      if(m){
        const inst = bootstrap.Modal.getInstance(m);
        if(inst) inst.hide();
      }
    }catch(e){}
    // Reuse the DM call UI by navigating to the direct chat thread, then auto-start call.
    // This keeps backend unchanged and avoids reintroducing passkeys or new call rooms.
    try{
      const url = "{{ url_for('chat_with', username='__PEER__') }}".replace("__PEER__", encodeURIComponent(peer));
      const u = new URL(url, window.location.origin);
      u.searchParams.set("autocall", mode==="video" ? "video" : "audio");
      window.location.href = u.toString();
    }catch(e){
      // fallback: open chat without autocall
      window.location.href = "{{ url_for('chat_with', username='__PEER__') }}".replace("__PEER__", encodeURIComponent(peer));
    }
  };
})();
</script>
{% endblock %}

"""

TEMPLATES["profiler.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">Profiler</h3>
    <div class="small-muted">Create/search encrypted profiles (first/last/info + encrypted attachments).</div>
  </div>
  <div class="d-flex gap-2 flex-wrap">
    <button class="btn btn-accent" data-bs-toggle="collapse" data-bs-target="#createBox">{{ _('Create profile') }}</button>
    <form method="post" action="{{ url_for('profiler_export') }}">
      <button class="btn btn-ghost" type="submit">{{ _('Export Profiles') }}</button>
    </form>
    <form method="post" action="{{ url_for('profiler_combine') }}">
      <button class="btn btn-ghost" type="submit">{{ _('Combine Profiles') }}</button>
    </form>
  </div>
</div>

<div class="card-soft p-3 mb-3">
  <form method="get" action="{{ url_for('profiler') }}">
    <label class="form-label">{{ _('Search') }}</label>
    <div class="d-flex gap-2">
      <div class="suggest-wrap w-100">
      <input id="profSearch" class="form-control" name="q" value="{{ q }}" placeholder="Search (decrypts your entries to match)" autocomplete="off">
      <div id="profSuggest" class="suggest-list"></div>
    </div>
      <button class="btn btn-ghost" type="submit">Go</button>
    </div>
    <div class="small-muted mt-2">Search is done locally in the app by decrypting your entries (still stored encrypted).</div>
  </form>
</div>

<div id="createBox" class="collapse mb-3">
  <div class="card-soft p-3">
    <form method="post" action="{{ url_for('profiler_create') }}" enctype="multipart/form-data">
      <div class="row g-2">
        <div class="col-12 col-md-6">
          <label class="form-label">{{ _('First Name') }}</label>
          <input class="form-control" name="first" required maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">{{ _('Last Name') }}</label>
          <input class="form-control" name="last" required maxlength="120">
        </div>
        <div class="col-12">
          <label class="form-label">{{ _('Information') }}</label>
          <textarea class="form-control" name="info" rows="4" maxlength="10000" required></textarea>
        </div>
        <div class="col-12 mt-2">
  <details class="opt-details">
    <summary class="opt-summary" data-closed="⬇️ Optional" data-open="⬆️ Optional">⬇️ Optional</summary>
    <div class="row g-2 mt-2">

        <div class="col-12 col-md-6">
          <label class="form-label">Phone Number (optional)</label>
          <input class="form-control" name="opt_phone" value="" maxlength="60">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Email (optional)</label>
          <input class="form-control" type="email" name="opt_email" value="" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Car Model (optional)</label>
          <input class="form-control" name="opt_car_model" value="" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">License Plate (optional)</label>
          <input class="form-control" name="opt_license_plate" value="" maxlength="60">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">ID Number (optional)</label>
          <input class="form-control" name="opt_id_number" value="" maxlength="80">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Height (cm) (optional)</label>
          <input class="form-control" name="opt_height_cm" value="" maxlength="10" inputmode="numeric">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Weight (kg) (optional)</label>
          <input class="form-control" name="opt_weight_kg" value="" maxlength="10" inputmode="numeric">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Eye Color (optional)</label>
          <input class="form-control" name="opt_eye_color" value="" maxlength="40">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Hair Color (optional)</label>
          <input class="form-control" name="opt_hair_color" value="" maxlength="40">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Job (optional)</label>
          <input class="form-control" name="opt_job" value="" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Country (optional)</label>
          <input class="form-control" name="opt_country" value="" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">State (optional)</label>
          <input class="form-control" name="opt_state" value="" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Town (optional)</label>
          <input class="form-control" name="opt_town" value="" maxlength="120">
        </div>
        <div class="col-12">
          <label class="form-label">Address (optional)</label>
          <input class="form-control" name="opt_address" value="" maxlength="300">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Family Members (up to 10) (optional)</label>
          <textarea class="form-control" name="opt_family_members" rows="4" maxlength="2000" placeholder="One per line"></textarea>
          <div class="small-muted mt-1">Tip: one name per line (only first 10 saved).</div>
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Close Friends (up to 10) (optional)</label>
          <textarea class="form-control" name="opt_close_friends" rows="4" maxlength="2000" placeholder="One per line"></textarea>
          <div class="small-muted mt-1">Tip: one name per line (only first 10 saved).</div>
        </div>

        <div class="col-12">
          <label class="form-label">Attachments (optional)</label>
          <input class="form-control" type="file" name="att" multiple>
          <div class="small-muted mt-1">Attachments are stored (not encrypted).</div>
        </div>
    </div>
  </details>
</div>

        <div class="col-12">
          <button class="btn btn-ghost w-100" type="submit">{{ _('Save (encrypted)') }}</button>
        </div>
      </div>
    </form>
  </div>
</div>

<div class="card-soft p-3">
  <div class="table-responsive">
    <table class="table table-dark table-striped align-middle mb-0">
      <thead><tr><th>ID</th><th>{{ _('Name') }}</th><th>{{ _('Updated') }}</th><th>{{ _('Actions') }}</th></tr></thead>
      <tbody>
        {% for e in entries %}
          <tr>
            <td class="small-muted">#{{ e.id }}</td>
            <td><b>{{ e.first }}</b> {{ e.last }}</td>
            <td class="small-muted">{{ e.updated_at }}</td>
            <td class="d-flex gap-2 flex-wrap">
              <a class="btn btn-sm btn-ghost" href="{{ url_for('profiler_view_only', eid=e.id) }}">{{ _('View') }}</a>
              <a class="btn btn-sm btn-accent" href="{{ url_for('profiler_view', eid=e.id) }}">{{ _('Edit') }}</a>
              <form method="post" action="{{ url_for('profiler_delete', eid=e.id) }}" style="display:inline;" data-first="{{ e.first|e }}" data-last="{{ e.last|e }}" onsubmit="return window.butConfirmProfilerDelete(this);">
                <input type="hidden" name="confirm_full" value="">
                <button class="btn btn-sm btn-ghost" type="submit">{{ _('Delete') }}</button>
              </form>
            </td>
          </tr>
        {% endfor %}
        {% if not entries %}
          <tr><td colspan="4" class="small-muted">{{ _('No entries yet.') }}</td></tr>
        {% endif %}
      </tbody>
    </table>
  </div>
</div>
{% endblock %}
{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const inp = document.getElementById("profSearch");
  const box = document.getElementById("profSuggest");
  let t=null;
  function esc(s){ return (s||"").replace(/[&<>"']/g, c=>({ "&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;" }[c])); }
  function render(items){
    if(!items || !items.length){ box.style.display="none"; box.innerHTML=""; return; }
    box.style.display="block";
    box.innerHTML = items.slice(0,10).map(e =>
      `<a class="suggest-item" href="/profiler/${e.id}/view">
         <div class="suggest-left">
           <span class="suggest-name">${esc(e.name)}</span>
         </div>
         <span class="kbd">#${e.id}</span>
       </a>`
    ).join("");
  }
  async function query(q){
    const r = await fetch(`/api/profiler_suggest?q=${encodeURIComponent(q)}`);
    if(!r.ok) return;
    const data = await r.json();
    render(data.entries || []);
  }
  if(inp){
    inp.addEventListener("input", ()=>{
      const q = inp.value.trim();
      if(t) clearTimeout(t);
      if(!q){ box.style.display="none"; box.innerHTML=""; return; }
      t=setTimeout(()=>query(q), 120);
    });
    inp.addEventListener("focus", ()=>{ const q=inp.value.trim(); if(q) query(q); });
    inp.addEventListener("blur", ()=>setTimeout(()=>{ box.style.display="none"; }, 150));
  }
})();
</script>
{% endblock %}
"""


TEMPLATES["bounty.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">{{ _('Bounty') }}</h3>
    <div class="small-muted">{{ _('Admins can add, edit, or remove a bounty for an existing Profiler entry.') }}</div>
  </div>
  <a class="btn btn-ghost" href="{{ url_for('profiler') }}">{{ _('Profiler') }}</a>
</div>

<div class="card-soft p-3 mb-3">
  <form method="get" action="{{ url_for('bounty') }}">
    <label class="form-label">{{ _('Search profile to manage bounty') }}</label>
    <div class="d-flex gap-2">
      <input class="form-control" name="q" value="{{ q }}" placeholder="{{ _('Search by ID, name, or owner') }}">
      <button class="btn btn-ghost" type="submit">{{ _('Go') }}</button>
    </div>
    {% if selected_id %}<input type="hidden" name="eid" value="{{ selected_id }}">{% endif %}
    <div class="small-muted mt-2">{{ _('Profiles are hidden by default. Search first, then select one result.') }}</div>
  </form>
</div>

{% if q %}
<div class="card-soft p-3 mb-3">
  <div class="d-flex justify-content-between align-items-center mb-2">
    <div class="fw-bold">{{ _('Search results') }}</div>
    <div class="small-muted">{{ entries|length }} {{ _('shown') }}</div>
  </div>
  <div class="table-responsive">
    <table class="table table-dark table-striped align-middle mb-0">
      <thead>
        <tr>
          <th>ID</th><th>{{ _('Name') }}</th><th>{{ _('Owner') }}</th><th>{{ _('Bounty') }}</th><th>{{ _('Actions') }}</th>
        </tr>
      </thead>
      <tbody>
      {% for e in entries %}
        <tr>
          <td class="small-muted">#{{ e.id }}</td>
          <td><b>{{ e.first }}</b> {{ e.last }}</td>
          <td class="small-muted">{{ e.owner }}</td>
          <td>{% if e.bounty_price is not none %}<b>{{ e.bounty_price_display }}</b>{% else %}<span class="small-muted">—</span>{% endif %}</td>
          <td><a class="btn btn-sm btn-ghost" href="{{ url_for('bounty', q=q, eid=e.id) }}">{{ _('Select') }}</a></td>
        </tr>
      {% endfor %}
      {% if not entries %}<tr><td colspan="5" class="small-muted">{{ _('No profiles found.') }}</td></tr>{% endif %}
      </tbody>
    </table>
  </div>
</div>
{% endif %}

<div class="card-soft p-3 mb-3">
  {% if selected %}
    <div class="mb-3">
      <div><b>{{ _('Selected') }}:</b> #{{ selected.id }} • {{ selected.first }} {{ selected.last }}</div>
      <div class="small-muted">{{ _('Owner') }}: {{ selected.owner }}</div>
      {% if selected.bounty_price is not none %}
        <div class="small-muted">{{ _('Current bounty') }}: {{ selected.bounty_price_display }}{% if selected.bounty_updated_at %} • {{ _('Updated') }} {{ selected.bounty_updated_at }}{% endif %}{% if selected.bounty_set_by %} • {{ _('by') }} {{ selected.bounty_set_by }}{% endif %}</div>
        <div class="small-muted">{{ _('Reason') }}: {{ selected.bounty_reason or '—' }}</div>
      {% else %}
        <div class="small-muted">{{ _('No bounty set.') }}</div>
      {% endif %}
    </div>

    <form method="post" action="{{ url_for('bounty_set') }}">
      <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
      <input type="hidden" name="eid" value="{{ selected.id }}">
      <div class="row g-2 align-items-end">
        <div class="col-12 col-lg-3">
          <label class="form-label">{{ _('Bounty price') }}</label>
          <input class="form-control" type="number" step="0.01" min="0" name="price" value="{{ selected_bounty_value }}" placeholder="0.00" required>
          <div class="small-muted mt-1">{{ _('Currency changes by language ($ EN / € EL).') }}</div>
        </div>
        <div class="col-12 col-lg-7">
          <label class="form-label">{{ _('Reason') }}</label>
          <textarea class="form-control" name="reason" rows="2" maxlength="333" required placeholder="{{ _('Required (max 333 characters)') }}">{{ selected_reason_value }}</textarea>
          <div class="small-muted mt-1">{{ _('Reason is required and limited to 333 characters.') }}</div>
        </div>
        <div class="col-12 col-lg-2 d-grid">
          <button class="btn btn-accent" type="submit">{% if selected_has_bounty %}{{ _('Update Bounty') }}{% else %}{{ _('Add Bounty') }}{% endif %}</button>
        </div>
      </div>
    </form>

    <div class="d-flex gap-2 mt-3 flex-wrap">
      <a class="btn btn-sm btn-ghost" href="{{ url_for('profiler_view_only', eid=selected.id) }}">{{ _('View') }}</a>
      {% if selected.bounty_price is not none %}
      <form method="post" action="{{ url_for('bounty_remove') }}" onsubmit="return confirm('{{ _('Remove bounty from this profile?') }}');">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <input type="hidden" name="eid" value="{{ selected.id }}">
        <button class="btn btn-sm btn-ghost" type="submit">{{ _('Remove Bounty') }}</button>
      </form>
      {% endif %}
    </div>
  {% else %}
    <div class="small-muted">{{ _('Search and select a profile to add or edit a bounty.') }}</div>
  {% endif %}
</div>
{% endblock %}
"""

TEMPLATES["profiler_view.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="card-soft p-4">
  <div class="d-flex justify-content-between align-items-start gap-2">
    <div>
      <h3 class="mb-1">Profiler Entry #{{ e.id }}</h3>
      <div class="small-muted"> • Owner: {{ e.owner }}</div>
    </div>
    <a class="btn btn-ghost" href="{{ url_for('profiler') }}">{{ _('Back') }}</a>
  </div>
  <hr/>

  {% if e.bounty_price is not none %}
  <div class="card-soft p-3 mb-3">
    <div class="fw-bold mb-1">{{ _('Bounty') }}</div>
    <div><b>{{ e.bounty_price_display or e.bounty_price }}</b></div>
    <div class="small-muted">{{ _('Reason') }}: {{ e.bounty_reason or '—' }}</div>
    {% if e.bounty_updated_at or e.bounty_set_by %}
      <div class="small-muted">{% if e.bounty_updated_at %}{{ _('Updated') }} {{ e.bounty_updated_at }}{% endif %}{% if e.bounty_set_by %}{% if e.bounty_updated_at %} • {% endif %}{{ _('by') }} {{ e.bounty_set_by }}{% endif %}</div>
    {% endif %}
  </div>
  {% endif %}

  <form method="post" action="{{ url_for('profiler_update', eid=e.id) }}" enctype="multipart/form-data" data-first="{{ e.first|e }}" data-last="{{ e.last|e }}">
    <input type="hidden" name="confirm_full" value="">
    <div class="row g-2">
      <div class="col-12 col-md-6">
        <label class="form-label">{{ _('First Name') }}</label>
        <input class="form-control" name="first" value="{{ e.first }}" required maxlength="120">
      </div>
      <div class="col-12 col-md-6">
        <label class="form-label">{{ _('Last Name') }}</label>
        <input class="form-control" name="last" value="{{ e.last }}" required maxlength="120">
      </div>
      <div class="col-12">
        <label class="form-label">{{ _('Information') }}</label>
        <textarea class="form-control" name="info" rows="5" maxlength="10000" required>{{ e.info }}</textarea>
      </div>
        <div class="col-12 mt-2">
  <details class="opt-details">
    <summary class="opt-summary" data-closed="⬇️ Optional" data-open="⬆️ Optional">⬇️ Optional</summary>
    <div class="row g-2 mt-2">

        <div class="col-12 col-md-6">
          <label class="form-label">Phone Number (optional)</label>
          <input class="form-control" name="opt_phone" value="{{ e.opt.get('phone','') if e is defined else '' }}" maxlength="60">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Email (optional)</label>
          <input class="form-control" type="email" name="opt_email" value="{{ e.opt.get('email','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Car Model (optional)</label>
          <input class="form-control" name="opt_car_model" value="{{ e.opt.get('car_model','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">License Plate (optional)</label>
          <input class="form-control" name="opt_license_plate" value="{{ e.opt.get('license_plate','') if e is defined else '' }}" maxlength="60">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">ID Number (optional)</label>
          <input class="form-control" name="opt_id_number" value="{{ e.opt.get('id_number','') if e is defined else '' }}" maxlength="80">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Height (cm) (optional)</label>
          <input class="form-control" name="opt_height_cm" value="{{ e.opt.get('height_cm','') if e is defined else '' }}" maxlength="10" inputmode="numeric">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Weight (kg) (optional)</label>
          <input class="form-control" name="opt_weight_kg" value="{{ e.opt.get('weight_kg','') if e is defined else '' }}" maxlength="10" inputmode="numeric">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Eye Color (optional)</label>
          <input class="form-control" name="opt_eye_color" value="{{ e.opt.get('eye_color','') if e is defined else '' }}" maxlength="40">
        </div>
        <div class="col-12 col-md-3">
          <label class="form-label">Hair Color (optional)</label>
          <input class="form-control" name="opt_hair_color" value="{{ e.opt.get('hair_color','') if e is defined else '' }}" maxlength="40">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Job (optional)</label>
          <input class="form-control" name="opt_job" value="{{ e.opt.get('job','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Country (optional)</label>
          <input class="form-control" name="opt_country" value="{{ e.opt.get('country','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">State (optional)</label>
          <input class="form-control" name="opt_state" value="{{ e.opt.get('state','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Town (optional)</label>
          <input class="form-control" name="opt_town" value="{{ e.opt.get('town','') if e is defined else '' }}" maxlength="120">
        </div>
        <div class="col-12">
          <label class="form-label">Address (optional)</label>
          <input class="form-control" name="opt_address" value="{{ e.opt.get('address','') if e is defined else '' }}" maxlength="300">
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Family Members (up to 10) (optional)</label>
          <textarea class="form-control" name="opt_family_members" rows="4" maxlength="2000" placeholder="One per line">{{ e.opt.get('family_members','') if e is defined else '' }}</textarea>
          <div class="small-muted mt-1">Tip: one name per line (only first 10 saved).</div>
        </div>
        <div class="col-12 col-md-6">
          <label class="form-label">Close Friends (up to 10) (optional)</label>
          <textarea class="form-control" name="opt_close_friends" rows="4" maxlength="2000" placeholder="One per line">{{ e.opt.get('close_friends','') if e is defined else '' }}</textarea>
          <div class="small-muted mt-1">Tip: one name per line (only first 10 saved).</div>
        </div>

      <div class="col-12">
        <label class="form-label">Add attachment (optional)</label>
        <input class="form-control" type="file" name="att">
      </div>
    </div>
  </details>
</div>

      <div class="col-12 d-flex gap-2 flex-wrap">
        <button class="btn btn-accent" type="submit">{{ _('Save changes') }}</button>
        <button class="btn btn-ghost" type="submit" formaction="{{ url_for('profiler_delete', eid=e.id) }}" formmethod="post" onclick="return window.butConfirmProfilerDelete(this.form);">{{ _('Delete') }}</button>
      </div>
    </div>
  </form>

  <hr/>
  <h5 class="mb-2">{{ _('Attachments') }}</h5>
  {% if attachments %}
    <div class="d-flex flex-column gap-2">
      {% for a in attachments %}
        <div class="card-soft p-3 d-flex justify-content-between align-items-center flex-wrap gap-2">
          <div>
            <div><b>{{ a.filename }}</b></div>
            <div class="small-muted">{{ a.mime }}</div>
          </div>
          <div class="d-flex gap-2">
            <a class="btn btn-sm btn-ghost" href="{{ url_for('profiler_att_download', aid=a.id) }}">{{ _('Download') }}</a>
            <form method="post" action="{{ url_for('profiler_att_delete', aid=a.id) }}" style="display:inline;">
              <button class="btn btn-sm btn-ghost" type="submit" onclick='return confirm({{ _("Delete attachment?")|tojson }})'>{{ _('Delete') }}</button>
            </form>
          </div>
        </div>
      {% endfor %}
    </div>
  {% else %}
    <div class="small-muted">{{ _('No attachments.') }}</div>
  {% endif %}
</div>
{% endblock %}
"""

TEMPLATES["profiler_view_only.html"] = r"""{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">Profiler • View</h3>
    <div class="small-muted">Entry #{{ e.id }} • Updated {{ e.updated_at }}</div>
  </div>
  <div class="d-flex gap-2 flex-wrap">
    <a class="btn btn-ghost" href="{{ url_for('profiler') }}">{{ _('Back') }}</a>
    <a class="btn btn-accent" href="{{ url_for('profiler_view', eid=e.id) }}">{{ _('Edit') }}</a>
  </div>
</div>

<div class="card-soft p-3">
{% if e.bounty_price is not none %}
  <div class="card-soft p-3 mb-3">
    <div class="fw-bold mb-1">{{ _('Bounty') }}</div>
    <div><b>{{ e.bounty_price_display or e.bounty_price }}</b></div>
    <div class="small-muted">{{ _('Reason') }}: {{ e.bounty_reason or '—' }}</div>
    {% if e.bounty_updated_at or e.bounty_set_by %}
      <div class="small-muted">{% if e.bounty_updated_at %}{{ _('Updated') }} {{ e.bounty_updated_at }}{% endif %}{% if e.bounty_set_by %}{% if e.bounty_updated_at %} • {% endif %}{{ _('by') }} {{ e.bounty_set_by }}{% endif %}</div>
    {% endif %}
  </div>
  {% endif %}

  <div class="row g-3">
    <div class="col-12 col-md-6">
      <label class="form-label">{{ _('First Name') }}</label>
      <div class="read-box">{{ e.first }}</div>
    </div>
    <div class="col-12 col-md-6">
      <label class="form-label">{{ _('Last Name') }}</label>
      <div class="read-box">{{ e.last }}</div>
    </div>
    <div class="col-12">
      <label class="form-label">{{ _('Information') }}</label>
      <div class="read-box">{{ e.info }}</div>
    </div>
    {% set o = e.opt or {} %}
    {% if o and (o.get('phone') or o.get('email') or o.get('car_model') or o.get('license_plate') or o.get('id_number') or o.get('height_cm') or o.get('weight_kg') or o.get('eye_color') or o.get('hair_color') or o.get('job') or o.get('country') or o.get('state') or o.get('town') or o.get('address') or o.get('family_members') or o.get('close_friends')) %}
    <div class="col-12">
      <label class="form-label mt-2">{{ _('Optional details') }}</label>
      <div class="read-box">
        {% for key,label in [
          ('phone','Phone Number'),
          ('email','Email'),
          ('car_model','Car Model'),
          ('license_plate','License Plate'),
          ('id_number','ID Number'),
          ('height_cm','Height (cm)'),
          ('weight_kg','Weight (kg)'),
          ('eye_color','Eye Color'),
          ('hair_color','Hair Color'),
          ('job','Job'),
          ('country','Country'),
          ('state','State'),
          ('town','Town'),
          ('address','Address')
        ] %}
          {% if o.get(key) %}
            <div><b>{{ label }}:</b> {{ o.get(key) }}</div>
          {% endif %}
        {% endfor %}
        {% if o.get('family_members') %}
          <div class="mt-2"><b>Family Members:</b><br>{{ o.get('family_members')|e|replace('
','<br>')|safe }}</div>
        {% endif %}
        {% if o.get('close_friends') %}
          <div class="mt-2"><b>Close Friends:</b><br>{{ o.get('close_friends')|e|replace('
','<br>')|safe }}</div>
        {% endif %}
      </div>
    </div>
    {% endif %}

  </div>
</div>

<div class="card-soft p-3 mt-3">
  <div class="d-flex justify-content-between align-items-start gap-2">
    <div>
      <h5 class="mb-1">{{ _('Attachments') }}</h5>
      <div class="small-muted">Attachments stored inside Profiler.</div>
    </div>
    <a class="btn btn-ghost btn-sm" href="{{ url_for('profiler_view', eid=e.id) }}">{{ _('Add attachment') }}</a>
  </div>
  <hr/>
  {% if attachments %}
    <div class="d-grid gap-2">
      {% for a in attachments %}
        <div class="user-item">
          <div class="avatar-fallback">📎</div>
          <div class="flex-grow-1">
            <div class="fw-bold">{{ a.filename }}</div>
            <div class="small-muted">{{ a.size_h }}</div>
          </div>
          <a class="btn btn-ghost btn-sm" href="{{ url_for('profiler_att_download', aid=a.id) }}">{{ _('Download') }}</a>
        </div>
      {% endfor %}
    </div>
  {% else %}
    <div class="small-muted">{{ _('No attachments.') }}</div>
  {% endif %}
</div>

<div class="card-soft p-3 mt-3">
  <form method="post" action="{{ url_for('profiler_delete', eid=e.id) }}" data-first="{{ e.first|e }}" data-last="{{ e.last|e }}" onsubmit="return window.butConfirmProfilerDelete(this);">
    <input type="hidden" name="confirm_full" value="">
    <button class="btn btn-ghost" type="submit">{{ _('Delete') }}</button>
  </form>
</div>
{% endblock %}"""

# ---------------------------
# ---------------------------




TEMPLATES["admin_user_files.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">User Files – @{{ username }}</h3>
    <div class="small-muted">Path: /{{ relpath }}</div>
  </div>
  <div class="d-flex flex-wrap gap-2">
    <a class="btn btn-ghost" href="{{ url_for('admin_user_files', username=username, p=parent_relpath, sort=sort, order=order) }}">Up</a>
    <a class="btn btn-ghost" href="{{ url_for('admin_panel') }}">Back to Admin</a>
  </div>
</div>

<div class="card-soft p-3">
  <div class="table-responsive">
    <table class="table table-dark table-striped align-middle mb-0">
      <thead>
        <tr>
          <th style="width:40%">{{ _('Name') }}</th>
          <th style="width:18%">Type</th>
          <th style="width:12%">Size</th>
          <th style="width:18%">Modified</th>
          <th style="width:12%">{{ _('Actions') }}</th>
        </tr>
      </thead>
      <tbody>
        {% for e in entries %}
          <tr>
            <td>
              {% if e.is_dir %}
                📁 <a href="{{ url_for('admin_user_files', username=username, p=child_path(relpath, e.name), sort=sort, order=order) }}">{{ e.name }}</a>
              {% else %}
                📄 {{ e.name }}
              {% endif %}
            </td>
            <td><span class="small-muted">{{ e.kind }}</span></td>
            <td>{{ e.size_h }}</td>
            <td class="small-muted">{{ e.mtime_h }}</td>
            <td>
              {% if not e.is_dir %}
                <a class="btn btn-sm btn-ghost" href="{{ url_for('admin_user_download', username=username, p=child_path(relpath, e.name)) }}">{{ _('Download') }}</a>
              {% endif %}
            </td>
          </tr>
        {% endfor %}
        {% if not entries %}
          <tr><td colspan="5" class="small-muted">Empty folder.</td></tr>
        {% endif %}
      </tbody>
    </table>
  </div>
</div>
{% endblock %}
"""

# ---------------------------
# Load templates
# ---------------------------

TEMPLATES["settings_security.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row g-3">
  <div class="col-12 col-lg-6">
    <div class="card-soft p-4">
      <div class="d-flex justify-content-between align-items-start gap-2 flex-wrap mb-2"><div><h3 class="mb-1">{{ _("Settings") }}</h3></div><a class="btn btn-ghost" href="{{ request.referrer or url_for('profiler') }}">{{ _("Back") }}</a></div>
      <div class="small-muted">{{ _("Account security") }}</div>
      <hr class="my-3"/>

      <h5 class="mb-2">{{ _("Change password") }}</h5>
      <form method="post" action="{{ url_for('settings_change_password') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="mb-2">
          <label class="form-label">{{ _("Current password") }}</label>
          <input class="form-control" type="password" name="current_password" required>
        </div>
        <div class="mb-2">
          <label class="form-label">{{ _("New password") }}</label>
          <input class="form-control" type="password" name="new_password" required>
        </div>
        <div class="mb-3">
          <label class="form-label">{{ _("Confirm new password") }}</label>
          <input class="form-control" type="password" name="new_password2" required>
        </div>
        <button class="btn btn-accent" type="submit">{{ _("Update") }}</button>
      </form>
    </div>
  </div>

  <div class="col-12 col-lg-6">
    <div class="card-soft p-4">
      <h5 class="mb-2">{{ _("2-factor authentication (security questions)") }}</h5>
      <div class="small-muted mb-3">{{ _("Not as strong as an authenticator app, but it adds an extra step after your password.") }}</div>

      <form method="post" action="{{ url_for('settings_security_questions') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">

        <div class="mb-2">
          <label class="form-label">{{ _("Question 1") }}</label>
          <input class="form-control" name="q1" maxlength="120" value="{{ sec.q1 }}" placeholder="{{ _('e.g. What was your first pet\'s name?') }}">
        </div>
        <div class="mb-2">
          <label class="form-label">{{ _("Answer 1") }}</label>
          <input class="form-control" name="a1" maxlength="120" placeholder="{{ _("Leave blank to keep existing answer") }}">
        </div>

        <div class="mb-2">
          <label class="form-label">{{ _("Question 2") }}</label>
          <input class="form-control" name="q2" maxlength="120" value="{{ sec.q2 }}" placeholder="{{ _("e.g. City you were born in?") }}">
        </div>
        <div class="mb-2">
          <label class="form-label">{{ _("Answer 2") }}</label>
          <input class="form-control" name="a2" maxlength="120" placeholder="{{ _("Leave blank to keep existing answer") }}">
        </div>

        <div class="mb-2">
          <label class="form-label">{{ _("Question 3") }}</label>
          <input class="form-control" name="q3" maxlength="120" value="{{ sec.q3 }}" placeholder="{{ _('e.g. Favorite teacher\'s last name?') }}">
        </div>
        <div class="mb-3">
          <label class="form-label">{{ _("Answer 3") }}</label>
          <input class="form-control" name="a3" maxlength="120" placeholder="{{ _("Leave blank to keep existing answer") }}">
        </div>

        <div class="form-check mb-3">
          <input class="form-check-input" type="checkbox" id="en2fa" name="enable_2fa" value="1" {% if sec.enabled %}checked{% endif %}>
          <label class="form-check-label" for="en2fa">{{ _("Enable 2FA on login") }}</label>
        </div>

        <button class="btn btn-accent" type="submit">{{ _("Save") }}</button>
      </form>

      <div class="small-muted mt-3">{{ _("Password recovery uses these same questions at") }} <span class="kbd">/recover</span>.</div>
    </div>
  </div>

  <div class="col-12">
    <div class="card-soft p-4">
      <div class="d-flex justify-content-between align-items-center gap-2 mb-2"><h5 class="mb-0">{{ _("Appearance") }}</h5><a class="btn btn-sm btn-ghost" href="{{ url_for('settings_appearance_page') }}">{{ _("Open full appearance settings") }}</a></div>
      <div class="small-muted mb-3">{{ _("Customize theme style, accent color, and font (saved per account).") }}</div>

      <form method="post" action="{{ url_for('settings_appearance') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="row g-2">
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Theme style") }}</label>
            <select class="form-select" name="ui_theme">
              {% for t in ui_theme_choices %}
                <option value="{{ t.key }}" {% if prefs.ui_theme_key == t.key %}selected{% endif %}>{{ _(t.label) }}</option>
              {% endfor %}
            </select>
            <div class="small-muted mt-2">{{ _("This changes the saved color style for the interface.") }}</div>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Appearance mode") }}</label>
            <select class="form-select" id="themeModeSelect" name="theme_mode">
              <option value="dark">{{ _("Dark") }}</option>
              <option value="light">{{ _("Light") }}</option>
              <option value="system">{{ _("System") }}</option>
            </select>
            <div class="small-muted mt-2">{{ _("This changes only the dark/light mode for this browser on this device.") }}</div>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Accent color") }}</label>
            <select class="form-select" name="accent">
              {% for c in accent_choices %}
                <option value="{{ c.key }}" {% if prefs.accent_key == c.key %}selected{% endif %}>{{ c.label }}</option>
              {% endfor %}
            </select>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Font") }}</label>
            <select class="form-select" name="font">
              {% for f in font_choices %}
                <option value="{{ f.key }}" {% if prefs.font_key == f.key %}selected{% endif %}>{{ f.label }}</option>
              {% endfor %}
            </select>
          </div>
        </div>
        <button class="btn btn-accent mt-3" type="submit">{{ _("Save") }}</button>
      </form>
    </div>
  </div>

</div>
{% endblock %}
{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const form = document.querySelector('form[action="{{ url_for('settings_appearance') }}"]');
  const sel = document.getElementById('themeModeSelect');
  if(!sel) return;
  try{ if(window.butGetThemeMode) sel.value = window.butGetThemeMode(); }catch(e){}
  const applyNow = ()=>{ try{ if(window.butSetThemeMode) window.butSetThemeMode(sel.value || 'dark'); }catch(e){} };
  sel.addEventListener('change', applyNow);
  if(form){ form.addEventListener('submit', applyNow); }
})();
</script>
{% endblock %}
"""


TEMPLATES["settings_appearance.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row g-3">
  <div class="col-12 col-xl-8">
    <div class="card-soft p-4">
      <div class="d-flex flex-wrap justify-content-between gap-2 align-items-start mb-3">
        <div>
          <h3 class="mb-1">{{ _("Appearance") }}</h3>
          <div class="small-muted">{{ _("Themes and fonts are here. Choose your saved interface style for this account.") }}</div>
        </div>
        <div class="d-flex gap-2 flex-wrap">
          <a class="btn btn-ghost" href="{{ url_for('settings_root') }}">{{ _("Security settings") }}</a>
        </div>
      </div>
      <form method="post" action="{{ url_for('settings_appearance') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="row g-3">
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Theme style") }}</label>
            <select class="form-select" name="ui_theme">
              {% for t in ui_theme_choices %}
                <option value="{{ t.key }}" {% if prefs.ui_theme_key == t.key %}selected{% endif %}>{{ _(t.label) }}</option>
              {% endfor %}
            </select>
            <div class="small-muted mt-2">{{ _("30 saved color styles are available here.") }}</div>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Appearance mode") }}</label>
            <select class="form-select" id="themeModeSelect" name="theme_mode">
              <option value="dark">{{ _("Dark") }}</option>
              <option value="light">{{ _("Light") }}</option>
              <option value="system">{{ _("System") }}</option>
            </select>
            <div class="small-muted mt-2">{{ _("This changes only the dark/light mode for this browser on this device.") }}</div>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Accent color") }}</label>
            <select class="form-select" name="accent">
              {% for c in accent_choices %}
                <option value="{{ c.key }}" {% if prefs.accent_key == c.key %}selected{% endif %}>{{ c.label }}</option>
              {% endfor %}
            </select>
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label">{{ _("Font") }}</label>
            <select class="form-select" name="font">
              {% for f in font_choices %}
                <option value="{{ f.key }}" {% if prefs.font_key == f.key %}selected{% endif %}>{{ _(f.label) }}</option>
              {% endfor %}
            </select>
            <div class="small-muted mt-2">{{ _("12 Greek and English friendly font stacks are available here.") }}</div>
          </div>
        </div>
        <button class="btn btn-accent mt-3" type="submit">{{ _("Save") }}</button>
      </form>
    </div>
  </div>
</div>
{% endblock %}
{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const sel = document.getElementById('themeModeSelect');
  if(!sel) return;
  try{ if(window.butGetThemeMode) sel.value = window.butGetThemeMode(); }catch(e){}
  const applyNow = ()=>{ try{ if(window.butSetThemeMode) window.butSetThemeMode(sel.value || 'dark'); }catch(e){} };
  sel.addEventListener('change', applyNow);
})();
</script>
{% endblock %}
"""

TEMPLATES["two_factor.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center">
  <div class="col-12 col-md-8 col-lg-6">
    <div class="card-soft p-4">
      <h3 class="mb-1">2FA check</h3>
      <div class="small-muted mb-3">Answer the questions to finish logging in as <b>@{{ username }}</b>.</div>

      <form method="post" action="{{ url_for('two_factor') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        {% for i,q in qs %}
          <div class="mb-3">
            <label class="form-label">{{ q }}</label>
            <input class="form-control" type="password" name="a{{ i+1 }}" required>
          </div>
        {% endfor %}
        <button class="btn btn-accent w-100" type="submit">Verify</button>
      </form>
      <div class="text-center mt-3"><a class="link-light" href="{{ url_for('login') }}">Back to login</a></div>
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["recover.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center">
  <div class="col-12 col-md-10 col-lg-7">
    <div class="card-soft p-4">
      <h3 class="mb-1">Password recovery</h3>
      <div class="small-muted mb-3">Recover your account using your security questions.</div>

      {% if not ask %}
        <form method="post" action="{{ url_for('recover') }}">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
          <input type="hidden" name="step" value="user">
          <div class="mb-3">
            <label class="form-label">Username</label>
            <input class="form-control" name="username" required>
          </div>
          <button class="btn btn-accent" type="submit">Continue</button>
        </form>
      {% else %}
        <form method="post" action="{{ url_for('recover') }}">
          <input type="hidden" name="step" value="reset">
          <input type="hidden" name="username" value="{{ username }}">
          <div class="mb-3"><span class="badge badge-soft">@{{ username }}</span></div>

          {% for n,q in qs %}
            <div class="mb-3">
              <label class="form-label">{{ q }}</label>
              <input class="form-control" type="password" name="a{{ n }}" required>
            </div>
          {% endfor %}

          <hr class="my-3"/>

          <div class="mb-2">
            <label class="form-label">New password</label>
            <input class="form-control" type="password" name="new_password" required>
          </div>
          <div class="mb-3">
            <label class="form-label">Confirm new password</label>
            <input class="form-control" type="password" name="new_password2" required>
          </div>

          <button class="btn btn-accent" type="submit">Reset password</button>
        </form>
      {% endif %}

      <div class="text-center mt-3"><a class="link-light" href="{{ url_for('login') }}">Back to login</a></div>
    </div>
  </div>
</div>
{% endblock %}
"""

TEMPLATES["face_detector.html"] = r"""
{% extends "base.html" %}
{% block content %}
<div class="d-flex flex-column flex-md-row justify-content-between align-items-start gap-2 mb-3">
  <div>
    <h3 class="mb-1">{{ _("Face Detector") }}</h3>
  </div>
  <div class="small-muted">{{ _("Saved captures go to your Downloads/ButSystem/Face Detector folder when available.") }}</div>
</div>

<div class="card-soft p-3 p-md-4 fd-root">
  <div class="fd-top-info mb-3">
    <div class="fd-status-line" id="fdStatus">{{ _("Ready. Tap Start camera.") }}</div>
    <div class="fd-sub-line" id="fdServerStatus">{{ _("SERVER: STANDBY") }}</div>
    <div class="fd-sub-line" id="fdSourceStatus">{{ _("SOURCE: LIVE CAMERA") }}</div>
  </div>

  <div class="fd-controls mb-3">
    <button class="btn btn-ghost fd-ctrl" type="button" id="fdStart">{{ _("Start camera") }}</button>
    <button class="btn btn-ghost fd-ctrl" type="button" id="fdSwitch">{{ _("Switch camera") }}</button>
    <label class="btn btn-ghost mb-0 fd-ctrl" for="fdUpload">{{ _("Upload photo/video") }}</label>
    <input id="fdUpload" type="file" accept="image/*,video/*" hidden>
    <button class="btn btn-accent fd-ctrl" type="button" id="fdSave">{{ _("Save result") }}</button>