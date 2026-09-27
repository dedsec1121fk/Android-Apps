import os
import socket
import threading
import hashlib
import secrets
import glob
import time
import zipfile

_bs = None
_started = False
_lock = threading.RLock()
_httpd_lan = None
_httpd_local = None
_status = {
    "local_url": "",
    "lan_url": "",
    "lan_port": 0,
    "local_port": 0,
    "onion_url": "",
    "cloudflare_url": "",
}


def _register_android_routes(bs):
    from flask import request, redirect, url_for, render_template_string, flash, session, abort, Response, send_file

    if "android_static" not in bs.app.view_functions:
        @bs.app.route("/android-static/<path:name>")
        def android_static(name):
            # Chaquopy extracts package data to app-private storage when the
            # package is imported. Read from that extracted package directory
            # rather than through pkgutil/AssetFinder, which is unreliable for
            # nested binary/static resources on Android.
            import android_static as android_static_pkg
            import mimetypes

            clean = (name or "").replace("\\", "/").strip("/")
            parts = [p for p in clean.split("/") if p and p != "."]
            if (not parts) or any(p == ".." for p in parts):
                abort(404)

            root = os.path.realpath(os.path.dirname(android_static_pkg.__file__))
            target = os.path.realpath(os.path.join(root, *parts))
            try:
                if os.path.commonpath((root, target)) != root:
                    abort(404)
            except ValueError:
                abort(404)

            try:
                with open(target, "rb") as fh:
                    data = fh.read()
            except (FileNotFoundError, IsADirectoryError, PermissionError, OSError):
                abort(404)

            mime = mimetypes.guess_type(clean)[0] or "application/octet-stream"
            resp = Response(data, mimetype=mime)
            resp.headers["Cache-Control"] = "public, max-age=86400"
            resp.headers["Content-Length"] = str(len(data))
            return resp

    try:
        bs.LOGO_DARK_URL = "/android-static/butterfly_logo.jpg"
        bs.LOGO_LIGHT_URL = "/android-static/butterfly_logo_light.jpg"
        replacements = {
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css": "/android-static/bootstrap.min.css",
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/js/bootstrap.bundle.min.js": "/android-static/bootstrap.bundle.min.js",
            "https://cdn.jsdelivr.net/npm/@mediapipe/face_mesh/face_mesh.js": "/android-static/mediapipe/face_mesh/face_mesh.js",
            "https://cdn.jsdelivr.net/npm/@mediapipe/drawing_utils/drawing_utils.js": "/android-static/mediapipe/drawing_utils.js",
            "https://cdn.jsdelivr.net/npm/@mediapipe/camera_utils/camera_utils.js": "/android-static/mediapipe/camera_utils.js",
            "https://cdn.jsdelivr.net/npm/@mediapipe/face_mesh/${file}": "/android-static/mediapipe/face_mesh/${file}",
            'href="https://ded-sec.space"': 'href="{{ url_for(\'index\') }}"',
            'document.body.classList.toggle("light-theme", eff === "light");':
                'document.body.classList.toggle("light-theme", eff === "light"); try{ if(window.AndroidBridge && AndroidBridge.setSystemTheme){ AndroidBridge.setSystemTheme(eff); } }catch(e){}',
        }
        for template_name, template_body in list(bs.TEMPLATES.items()):
            updated = template_body
            for old, new in replacements.items():
                updated = updated.replace(old, new)
            if updated != template_body:
                bs.TEMPLATES[template_name] = updated
        # Keep the Android shell feature-compatible with the Python UI.
        base_t = bs.TEMPLATES.get("base.html", "")
        base_marker = '    </a>\n\n    {% set hide_burger ='
        if base_t and "android_links_page" not in base_t and base_marker in base_t:
            bs.TEMPLATES["base.html"] = base_t.replace(
                base_marker,
                '    </a>\n    <a class="btn btn-ghost btn-sm ms-1" href="{{ url_for(\'android_links_page\') }}">Links</a>\n\n    {% set hide_burger =',
                1,
            )

        profiler_t = bs.TEMPLATES.get("profiler.html", "")
        combine_old = r'''    <form method="post" action="{{ url_for('profiler_combine') }}">
      <button class="btn btn-ghost" type="submit">{{ _('Combine Profiles') }}</button>
    </form>'''
        combine_new = r'''    <form method="post" action="{{ url_for('android_profiler_combine_upload') }}" enctype="multipart/form-data" class="d-flex gap-2 flex-wrap align-items-center">
      <input class="form-control form-control-sm" style="max-width:230px" type="file" name="profiler_zip" accept=".zip,application/zip" required>
      <button class="btn btn-ghost" type="submit">{{ _('Combine Profiles') }}</button>
    </form>'''
        if profiler_t and "android_profiler_combine_upload" not in profiler_t and combine_old in profiler_t:
            bs.TEMPLATES["profiler.html"] = profiler_t.replace(combine_old, combine_new, 1)

        loading_t = bs.TEMPLATES.get("loading.html", "")
        preload_marker = r'''try{ await fetch("{{ url_for('api_bootstrap') }}"); }catch(e){}'''
        if loading_t and "/android/preload" not in loading_t and preload_marker in loading_t:
            bs.TEMPLATES["loading.html"] = loading_t.replace(
                preload_marker,
                preload_marker + '\n  try{ await fetch("/android/preload", {cache:"no-store"}); }catch(e){}',
                1,
            )

        mapping = getattr(bs.app.jinja_loader, "mapping", None)
        if mapping is not None:
            mapping.update(bs.TEMPLATES)
    except Exception:
        pass

    # Android-only biometric authentication. The server stores only a SHA-256
    # hash of a random app token; the token itself remains in Android app-private storage.
    try:
        conn = bs.db_connect()
        conn.execute("""
            CREATE TABLE IF NOT EXISTS android_biometric_tokens(
                token_hash TEXT PRIMARY KEY,
                username TEXT NOT NULL,
                created_at TEXT NOT NULL,
                last_used_at TEXT
            )
        """)
        conn.execute("CREATE INDEX IF NOT EXISTS idx_android_bio_user ON android_biometric_tokens(username)")
        conn.commit()
        conn.close()
    except Exception:
        pass

    def _android_local_request():
        host = (request.host or "").lower()
        return (
            host == "127.0.0.1"
            or host.startswith("127.0.0.1:")
            or host == "localhost"
            or host.startswith("localhost:")
            or host == "[::1]"
            or host.startswith("[::1]:")
        )

    def _android_links_cards():
        cards = []
        for label, url in (
            ("Same Wi-Fi", _status.get("lan_url")),
            ("Worldwide HTTPS", _status.get("cloudflare_url")),
            ("Tor private link", _status.get("onion_url")),
        ):
            value = str(url or "").strip().rstrip("/")
            if value:
                cards.append({"label": label, "url": value, "qr": bs._link_barcode_data_uri(value)})
        return cards

    if "android_links_page" not in bs.app.view_functions:
        @bs.app.route("/android/links")
        def android_links_page():
            cards = _android_links_cards()
            waiting = []
            if not (_status.get("lan_url") or "").strip(): waiting.append("Same Wi-Fi")
            if not (_status.get("cloudflare_url") or "").strip(): waiting.append("Worldwide HTTPS")
            if not (_status.get("onion_url") or "").strip(): waiting.append("Tor private link")
            return render_template_string(r'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="color-scheme" content="dark light"><title>ButSystem Links</title>
<style>*{box-sizing:border-box}body{margin:0;min-height:100vh;padding:18px;background:#0b0f14;color:#f4f6fa;font-family:system-ui,-apple-system,"Segoe UI",sans-serif}.wrap{width:min(100%,760px);margin:auto}.top{display:flex;align-items:center;gap:12px;margin-bottom:18px}.logo{width:48px;height:48px;border-radius:14px;object-fit:cover}.btn{display:inline-flex;align-items:center;justify-content:center;padding:10px 14px;border-radius:12px;border:1px solid #465064;color:#f4f6fa;background:#151a22;text-decoration:none;font-weight:700}h1{font-size:1.4rem;margin:0}.muted{color:#aeb7c5;line-height:1.45}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px;margin-top:16px}.card{background:#151a22;border:1px solid #303743;border-radius:20px;padding:16px;text-align:center}.qr{width:min(100%,230px);background:#fff;border-radius:14px;padding:10px}.url{margin-top:10px;color:#c9c1d4;font-size:.86rem;word-break:break-all}.actions{display:flex;gap:8px;justify-content:center;flex-wrap:wrap;margin-top:12px}.accent{background:#7c5cff;border-color:#7c5cff}.waiting{margin-top:16px;padding:12px;border:1px solid #594b2b;background:#2b2415;border-radius:14px;color:#ffe3a0}body.light{background:#f3f5f8;color:#151820}.light .card,.light .btn{background:#fff;color:#151820;border-color:#d0d6df}.light .muted,.light .url{color:#596477}</style></head>
<body><div class="wrap"><div class="top"><img class="logo" src="/android-static/butterfly_logo_light.jpg" alt="ButSystem logo"><a class="btn" href="/">Back</a><div><h1>Links &amp; QR codes</h1><div class="muted">Scan a QR code from another device or copy the link.</div></div></div>
{% if cards %}<div class="grid">{% for item in cards %}<div class="card"><img class="qr" src="{{ item.qr }}" alt="{{ item.label }} QR code"><div style="font-weight:800;margin-top:10px">{{ item.label }}</div><div class="url">{{ item.url }}</div><div class="actions"><a class="btn accent" href="{{ item.url }}">Open</a><button class="btn copy" type="button" data-url="{{ item.url }}">Copy</button></div></div>{% endfor %}</div>{% endif %}
{% if waiting %}<div class="waiting">Still starting: {{ waiting|join(', ') }}. This page refreshes automatically.</div><script>setTimeout(()=>location.reload(),3000);</script>{% endif %}</div>
<script>try{if(localStorage.getItem("but_theme_mode")==="light")document.body.classList.add("light")}catch(e){}document.querySelectorAll(".copy").forEach(b=>b.addEventListener("click",async()=>{try{await navigator.clipboard.writeText(b.dataset.url);b.textContent="Copied";setTimeout(()=>b.textContent="Copy",1200)}catch(e){}}));</script></body></html>''', cards=cards, waiting=waiting)

    if "android_preload" not in bs.app.view_functions:
        @bs.app.route("/android/preload")
        @bs.login_required
        def android_preload():
            if not _android_local_request():
                return bs.jsonify({"ok": False, "error": "Local Android app only."}), 403
            me = bs.current_user()
            warmed = []
            for label, fn in (
                ("profile", lambda: bs.get_profile(me)),
                ("preferences", lambda: bs.get_user_prefs(me)),
                ("notifications", lambda: bs.dm_unread_counts(me)),
                ("profiler", lambda: bs.profiler_list(me)),
                ("links", _android_links_cards),
            ):
                try:
                    fn()
                    warmed.append(label)
                except Exception:
                    pass
            return bs.jsonify({"ok": True, "warmed": warmed})

    if "android_runtime_status" not in bs.app.view_functions:
        @bs.app.route("/android/status")
        def android_runtime_status():
            if not _android_local_request():
                return bs.jsonify({"ok": False, "error": "Local Android app only."}), 403
            out = dict(_status)
            out["ok"] = True
            out["server_ready"] = bool(_started)
            return bs.jsonify(out)

    if "android_biometric_enroll" not in bs.app.view_functions:
        @bs.app.route("/android/biometric/enroll", methods=["POST"])
        @bs.login_required
        def android_biometric_enroll():
            if not _android_local_request():
                return bs.jsonify({"ok": False, "error": "Local Android app only."}), 403
            username = (session.get("u") or "").strip()
            if not username:
                return bs.jsonify({"ok": False}), 401
            token = secrets.token_urlsafe(48)
            token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
            conn = bs.db_connect()
            try:
                conn.execute("DELETE FROM android_biometric_tokens WHERE username=?", (username,))
                conn.execute(
                    "INSERT INTO android_biometric_tokens(token_hash, username, created_at, last_used_at) VALUES(?,?,?,NULL)",
                    (token_hash, username, bs.now_z()),
                )
                conn.commit()
            finally:
                conn.close()
            return bs.jsonify({"ok": True, "token": token, "username": username})

        @bs.app.route("/android/biometric/revoke", methods=["POST"])
        @bs.login_required
        def android_biometric_revoke():
            if not _android_local_request():
                return bs.jsonify({"ok": False, "error": "Local Android app only."}), 403
            username = (session.get("u") or "").strip()
            conn = bs.db_connect()
            try:
                conn.execute("DELETE FROM android_biometric_tokens WHERE username=?", (username,))
                conn.commit()
            finally:
                conn.close()
            return bs.jsonify({"ok": True})

        @bs.app.route("/android/biometric/login", methods=["POST"])
        def android_biometric_login():
            if not _android_local_request():
                return bs.jsonify({"ok": False, "error": "Local Android app only."}), 403
            token = (request.form.get("token") or "").strip()
            if not token:
                return bs.jsonify({"ok": False, "error": "Missing biometric token."}), 400
            token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
            conn = bs.db_connect()
            try:
                row = conn.execute(
                    """SELECT b.username, u.is_admin, u.admin_device_id
                       FROM android_biometric_tokens b
                       JOIN users u ON u.username=b.username
                       WHERE b.token_hash=?""",
                    (token_hash,),
                ).fetchone()
                if not row:
                    return bs.jsonify({"ok": False, "error": "Biometric login is not enrolled."}), 401
                is_admin = bool(int(row["is_admin"] or 0) == 1)
                if is_admin:
                    bound = (row["admin_device_id"] or "").strip()
                    if bound and bound != bs.DEVICE_ID:
                        return bs.jsonify({"ok": False, "error": "Admin profile is bound to another device."}), 403
                conn.execute(
                    "UPDATE android_biometric_tokens SET last_used_at=? WHERE token_hash=?",
                    (bs.now_z(), token_hash),
                )
                conn.commit()
                username = row["username"]
            finally:
                conn.close()
            return bs._complete_login_session(username, is_admin)

    # Add biometric controls only when the page is running inside the Android WebView.
    try:
        login_t = bs.TEMPLATES.get("login.html", "")
        if login_t and "androidBiometricLoginBtn" not in login_t:
            login_t = login_t.replace(
                '<button class="btn btn-accent w-100" type="submit">{{ _(\'Enter\') }}</button>',
                '<button class="btn btn-accent w-100" type="submit">{{ _(\'Enter\') }}</button>\n'
                '        <button id="androidBiometricLoginBtn" class="btn btn-ghost w-100 mt-2" type="button" style="display:none">Fingerprint / Face login</button>'
            )
            login_t = login_t.replace(
                "{% endblock %}",
                """{% endblock %}
{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  const btn = document.getElementById('androidBiometricLoginBtn');
  if(!btn || !window.AndroidBridge) return;
  try{
    if(AndroidBridge.hasBiometricToken() && AndroidBridge.isBiometricAvailable()){
      btn.style.display = '';
      btn.addEventListener('click', ()=>{
        const csrf = document.querySelector('input[name="csrf_token"]');
        AndroidBridge.biometricLogin(csrf ? csrf.value : '');
      });
    }
  }catch(e){}
})();
</script>
{% endblock %}""",
                1
            )
            bs.TEMPLATES["login.html"] = login_t

        settings_t = bs.TEMPLATES.get("settings_security.html", "")
        if settings_t and "androidBiometricSettings" not in settings_t:
            marker = '<div class="col-12">\n    <div class="card-soft p-4">\n      <div class="d-flex justify-content-between align-items-center gap-2 mb-2"><h5 class="mb-0">{{ _("Appearance") }}</h5>'
            card = r'''
  <div class="col-12" id="androidBiometricSettings" style="display:none">
    <div class="card-soft p-4">
      <h5 class="mb-2">Fingerprint / Face login</h5>
      <div class="small-muted mb-3">Use Android biometrics as an alternative to typing your password in this app. Enrollment stays on this device.</div>
      <div class="d-flex gap-2 flex-wrap">
        <button class="btn btn-accent" type="button" id="androidBioEnable">Enable biometric login</button>
        <button class="btn btn-ghost" type="button" id="androidBioDisable">Disable biometric login</button>
      </div>
      <div id="androidBioStatus" class="small-muted mt-2"></div>
    </div>
  </div>

'''
            if marker in settings_t:
                settings_t = settings_t.replace(marker, card + marker, 1)
            settings_t = settings_t.replace(
                "{% block scripts %}",
                """{% block scripts %}
<script nonce="{{ csp_nonce }}">
(function(){
  if(!window.AndroidBridge) return;
  const box = document.getElementById('androidBiometricSettings');
  const en = document.getElementById('androidBioEnable');
  const dis = document.getElementById('androidBioDisable');
  const st = document.getElementById('androidBioStatus');
  if(!box || !en || !dis || !st) return;
  box.style.display = '';
  const refresh = ()=>{
    try{
      const available = AndroidBridge.isBiometricAvailable();
      const saved = AndroidBridge.hasBiometricToken();
      st.textContent = !available ? 'No enrolled fingerprint/face is available in Android settings.' :
                       (saved ? 'Biometric login is enabled on this device.' : 'Biometric login is available but not enabled.');
      en.disabled = !available;
      dis.disabled = !saved;
    }catch(e){}
  };
  window.butAndroidCompleteBiometricEnrollment = async function(){
    try{
      const csrfEl = document.querySelector('input[name="csrf_token"]');
      const body = new URLSearchParams();
      body.set('csrf_token', csrfEl ? csrfEl.value : '');
      const r = await fetch('/android/biometric/enroll', {
        method:'POST',
        headers:{'Content-Type':'application/x-www-form-urlencoded'},
        body:body.toString(),
        credentials:'same-origin'
      });
      const data = await r.json();
      if(!r.ok || !data.ok || !data.token) throw new Error(data.error || 'Enrollment failed');
      AndroidBridge.commitBiometricToken(data.token);
      refresh();
    }catch(e){ st.textContent = 'Could not enable biometric login: ' + e; }
  };
  en.addEventListener('click', ()=> AndroidBridge.requestBiometricEnrollment());
  dis.addEventListener('click', async ()=>{
    try{
      const csrfEl = document.querySelector('input[name="csrf_token"]');
      const body = new URLSearchParams();
      body.set('csrf_token', csrfEl ? csrfEl.value : '');
      await fetch('/android/biometric/revoke', {
        method:'POST',
        headers:{'Content-Type':'application/x-www-form-urlencoded'},
        body:body.toString(),
        credentials:'same-origin'
      });
    }catch(e){}
    AndroidBridge.clearBiometricToken();
    refresh();
  });
  refresh();
})();
</script>""",
                1
            )
            bs.TEMPLATES["settings_security.html"] = settings_t

        mapping = getattr(bs.app.jinja_loader, "mapping", None)
        if mapping is not None:
            mapping.update(bs.TEMPLATES)
    except Exception:
        pass

    if "android_profiler_export_download" not in bs.app.view_functions:
        @bs.app.route("/android/profiler/export/download/<path:name>")
        @bs.login_required
        def android_profiler_export_download(name):
            safe = os.path.basename(name or "")
            if safe != name or not safe.startswith("Profiler") or not safe.lower().endswith(".zip"):
                abort(404)
            path = os.path.realpath(os.path.join(bs.downloads_dir(), safe))
            root = os.path.realpath(bs.downloads_dir())
            try:
                if os.path.commonpath((root, path)) != root:
                    abort(404)
            except ValueError:
                abort(404)
            if not os.path.isfile(path):
                abort(404)
            return send_file(
                path,
                mimetype="application/zip",
                as_attachment=True,
                download_name=safe,
                conditional=True,
                max_age=0,
            )

    original_profiler_export = bs.app.view_functions.get("profiler_export")
    if original_profiler_export and not getattr(original_profiler_export, "_android_download_wrapped", False):
        def android_profiler_export():
            ddir = bs.downloads_dir()
            os.makedirs(ddir, exist_ok=True)
            before = set(glob.glob(os.path.join(ddir, "Profiler*.zip")))
            response = original_profiler_export()
            fresh = [p for p in (set(glob.glob(os.path.join(ddir, "Profiler*.zip"))) - before) if os.path.isfile(p)]
            if fresh:
                newest = max(fresh, key=os.path.getmtime)
                return redirect(url_for("android_profiler_export_download", name=os.path.basename(newest)))
            return response
        android_profiler_export = bs.login_required(android_profiler_export)
        android_profiler_export._android_download_wrapped = True
        bs.app.view_functions["profiler_export"] = android_profiler_export

    original_profiler_combine = bs.app.view_functions.get("profiler_combine")
    if "android_profiler_combine_upload" not in bs.app.view_functions:
        @bs.app.route("/android/profiler/combine", methods=["POST"])
        @bs.login_required
        def android_profiler_combine_upload():
            upload = request.files.get("profiler_zip")
            if upload is None or not (upload.filename or "").lower().endswith(".zip"):
                flash("Choose a Profiler ZIP export.")
                return redirect(url_for("profiler"))
            if request.content_length and request.content_length > 350 * 1024 * 1024:
                flash("Profiler ZIP is too large.")
                return redirect(url_for("profiler"))
            ddir = bs.downloads_dir()
            os.makedirs(ddir, exist_ok=True)
            dst = os.path.join(ddir, f"Profiler-Android-Import-{int(time.time() * 1000)}.zip")
            try:
                upload.save(dst)
                with zipfile.ZipFile(dst, "r") as zf:
                    total, has_profiles = 0, False
                    for info in zf.infolist():
                        raw = (info.filename or "").replace("\\", "/")
                        norm = os.path.normpath(raw).replace("\\", "/")
                        if raw.startswith("/") or norm == ".." or norm.startswith("../"):
                            raise ValueError("Unsafe ZIP path")
                        if norm == "profiles.json": has_profiles = True
                        total += max(0, int(info.file_size or 0))
                        if total > 1024 * 1024 * 1024: raise ValueError("Expanded ZIP is too large")
                    if not has_profiles: raise ValueError("profiles.json is missing")
                os.utime(dst, None)
            except Exception:
                try: os.remove(dst)
                except Exception: pass
                flash("Invalid Profiler ZIP.")
                return redirect(url_for("profiler"))
            if original_profiler_combine is None:
                flash("Combine Profiles is unavailable.")
                return redirect(url_for("profiler"))
            return original_profiler_combine()

    if "android_setup" not in bs.app.view_functions:
        @bs.app.route("/android/setup", methods=["GET", "POST"])
        def android_setup():
            if bs.any_admin_exists():
                return redirect(url_for("login"))

            if request.method == "POST":
                username = (request.form.get("username") or "").strip()
                password = request.form.get("password") or ""
                confirm = request.form.get("confirm") or ""

                if not bs.re.fullmatch(r"[A-Za-z0-9_.-]{3,32}", username):
                    flash("Username must be 3-32 chars: letters, numbers, _ . -")
                elif password != confirm:
                    flash("Passwords do not match.")
                else:
                    try:
                        err = bs._password_strength_error(password, username)
                    except Exception:
                        err = None if len(password) >= 8 else "Password must be at least 8 characters."
                    if err:
                        flash(err)
                    else:
                        conn = bs.db_connect()
                        try:
                            conn.execute(
                                "INSERT INTO users(username, pw_hash, is_admin, created_at, admin_device_id) VALUES(?,?,1,?,?)",
                                (username, bs.generate_password_hash(password), bs.now_z(), bs.DEVICE_ID),
                            )
                            conn.commit()
                        finally:
                            conn.close()

                        bs.user_root(username)
                        bs.ensure_profile_row(username)
                        try:
                            bs.set_profile(username, username, "", [])
                        except Exception:
                            pass

                        session["u"] = username
                        session["login_at"] = bs.now_z()
                        session.permanent = True
                        return redirect(url_for("loading"))

            # First-run setup must be able to render before any user/profile
            # state exists. Keep this bootstrap page self-contained instead of
            # extending base.html, whose normal context processors intentionally
            # assume a fully initialized application session.
            import html as _html
            from flask import get_flashed_messages as _get_flashed_messages

            token = _html.escape(bs.csrf_token(), quote=True)
            messages = "".join(
                '<div class="alert">' + _html.escape(str(message)) + '</div>'
                for message in _get_flashed_messages()
            )
            page = f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
  <meta name="color-scheme" content="dark">
  <meta name="but-theme-storage-key" content="but_theme_mode">
  <title>ButSystem — Creator setup</title>
  <style>
    *{{box-sizing:border-box}}
    body{{margin:0;min-height:100vh;display:grid;place-items:center;padding:24px;
      background:#0b0f14;color:#f4f6fa;font-family:system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif}}
    main{{width:min(100%,520px);padding:28px;border:1px solid #303743;border-radius:22px;
      background:#151a22;box-shadow:0 18px 55px rgba(0,0,0,.35)}}
    h1{{margin:0 0 8px;font-size:1.65rem}} p{{margin:0 0 22px;color:#aeb7c5;line-height:1.5}}
    label{{display:block;margin:14px 0 6px;font-weight:650}}
    input{{width:100%;padding:12px 13px;border:1px solid #3b4554;border-radius:12px;
      background:#0f141b;color:#fff;font:inherit;outline:none}}
    input:focus{{border-color:#8d69ff;box-shadow:0 0 0 3px rgba(141,105,255,.16)}}
    button{{width:100%;margin-top:20px;padding:12px 14px;border:0;border-radius:12px;
      background:#7c5cff;color:white;font:700 1rem system-ui;cursor:pointer}}
    .alert{{margin:10px 0;padding:10px 12px;border-radius:10px;background:#342b16;
      border:1px solid #6f5923;color:#ffe4a1}}
    .setup-top{{display:flex;align-items:center;gap:12px;margin:0 0 16px}} .logo{{display:block;width:58px;height:58px;object-fit:cover;border-radius:15px;margin:0}} .links{{display:inline-flex;align-items:center;justify-content:center;padding:10px 14px;border:1px solid #4a5568;border-radius:12px;color:#fff;text-decoration:none;font-weight:700;background:#10151d}}
    body.light-theme{{background:#f3f5f8;color:#151820}}
    body.light-theme main{{background:#fff;border-color:#d6dbe3;box-shadow:0 18px 55px rgba(30,40,55,.12)}}
    body.light-theme p,body.light-theme .note{{color:#596477}}
    body.light-theme input{{background:#fff;color:#151820;border-color:#b9c2cf}}
    .note{{font-size:.88rem;color:#8994a5;margin-top:14px}}
  </style>
</head>
<body>
  <main>
    <div class="setup-top"><img class="logo" src="/android-static/butterfly_logo_light.jpg" alt="ButSystem logo"><a class="links" href="/android/links">Links</a></div>
    <h1>Create Creator account</h1>
    <p>First-run setup. This account is the device owner and administrator.</p>
    {messages}
    <form method="post" action="/android/setup">
      <input type="hidden" name="csrf_token" value="{token}">
      <label for="creator-username">Username</label>
      <input id="creator-username" name="username" minlength="3" maxlength="32"
             autocomplete="username" required>
      <label for="creator-password">Password</label>
      <input id="creator-password" name="password" type="password" minlength="8"
             autocomplete="new-password" required>
      <label for="creator-confirm">Confirm password</label>
      <input id="creator-confirm" name="confirm" type="password" minlength="8"
             autocomplete="new-password" required>
      <button type="submit">Create Creator</button>
    </form>
    <div class="note">Your Creator account and app data stay in Android app storage and are preserved when signed ButSystem updates are installed.</div>
  </main>
  <script>
    (() => {{
      const key = "but_theme_mode";
      if (localStorage.getItem(key) === "light") document.body.classList.add("light-theme");
    }})();
  </script>
</body>
</html>"""
            return Response(page, mimetype="text/html")

    if "android_pending_signups" not in bs.app.view_functions:
        @bs.app.route("/android/admin/signups")
        @bs.login_required
        def android_pending_signups():
            bs.require_admin()
            conn = bs.db_connect()
            rows = conn.execute(
                "SELECT id, username, requested_ip, requested_at, status FROM pending_users ORDER BY id DESC LIMIT 300"
            ).fetchall()
            conn.close()
            return render_template_string(
                r'''{% extends "base.html" %}
{% block content %}
<div class="d-flex justify-content-between align-items-start gap-2 mb-3">
  <div><h3 class="mb-1">Signup requests</h3><div class="small-muted">Approve or deny access requests without a terminal.</div></div>
  <a class="btn btn-ghost" href="{{ url_for('admin_panel') }}">Back to Admin</a>
</div>
<div class="card-soft p-3">
  <div class="table-responsive"><table class="table table-sm align-middle mb-0">
    <thead><tr><th>User</th><th>IP</th><th>Requested</th><th>Status</th><th class="text-end">Actions</th></tr></thead>
    <tbody>
    {% for r in rows %}
      <tr>
        <td class="mono">@{{ r['username'] }}</td>
        <td class="small-muted">{{ r['requested_ip'] }}</td>
        <td class="small-muted">{{ r['requested_at'] }}</td>
        <td>{{ r['status'] }}</td>
        <td class="text-end">
        {% if r['status'] == 'pending' %}
          <form class="d-inline" method="post" action="{{ url_for('android_signup_approve') }}">
            <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
            <input type="hidden" name="username" value="{{ r['username'] }}">
            <button class="btn btn-sm btn-ghost">Approve</button>
          </form>
          <form class="d-inline" method="post" action="{{ url_for('android_signup_deny') }}">
            <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
            <input type="hidden" name="username" value="{{ r['username'] }}">
            <button class="btn btn-sm btn-danger">Deny</button>
          </form>
        {% endif %}
        </td>
      </tr>
    {% else %}
      <tr><td colspan="5" class="small-muted">No signup requests.</td></tr>
    {% endfor %}
    </tbody>
  </table></div>
</div>
{% endblock %}''',
                rows=rows,
                csrf_token=bs.csrf_token(),
            )

        @bs.app.route("/android/admin/signups/approve", methods=["POST"])
        @bs.login_required
        def android_signup_approve():
            bs.require_admin()
            username = (request.form.get("username") or "").strip()
            conn = bs.db_connect()
            try:
                row = conn.execute(
                    "SELECT username, pw_hash, status FROM pending_users WHERE username=?",
                    (username,),
                ).fetchone()
                if not row or row["status"] != "pending":
                    flash("Request not found or already handled.")
                    return redirect(url_for("android_pending_signups"))
                conn.execute(
                    "INSERT OR IGNORE INTO users(username, pw_hash, is_admin, created_at) VALUES(?,?,0,?)",
                    (row["username"], row["pw_hash"], bs.now_z()),
                )
                conn.execute(
                    "UPDATE pending_users SET status='approved' WHERE username=?",
                    (username,),
                )
                conn.commit()
            finally:
                conn.close()
            bs.user_root(username)
            bs.ensure_profile_row(username)
            try:
                bs.set_profile(username, username, "", [])
            except Exception:
                pass
            flash(f"Approved @{username}.")
            return redirect(url_for("android_pending_signups"))

        @bs.app.route("/android/admin/signups/deny", methods=["POST"])
        @bs.login_required
        def android_signup_deny():
            bs.require_admin()
            username = (request.form.get("username") or "").strip()
            conn = bs.db_connect()
            try:
                conn.execute(
                    "UPDATE pending_users SET status='denied' WHERE username=? AND status='pending'",
                    (username,),
                )
                conn.commit()
            finally:
                conn.close()
            flash(f"Denied @{username}.")
            return redirect(url_for("android_pending_signups"))

    original_index = bs.app.view_functions.get("index")
    if original_index and not getattr(original_index, "_android_wrapped", False):
        def index_wrapper():
            if not bs.any_admin_exists():
                return redirect(url_for("android_setup"))
            return original_index()
        index_wrapper._android_wrapped = True
        bs.app.view_functions["index"] = index_wrapper

    original_landing = bs.app.view_functions.get("landing")
    if original_landing and not getattr(original_landing, "_android_wrapped", False):
        def landing_wrapper():
            if not bs.any_admin_exists():
                return redirect(url_for("android_setup"))
            return original_landing()
        landing_wrapper._android_wrapped = True
        bs.app.view_functions["landing"] = landing_wrapper

    try:
        t = bs.TEMPLATES.get("admin.html", "")
        marker = '<div class="card-soft p-3 mt-3">\n  <h5 class="mb-2 text-danger">Danger zone</h5>'
        if t and "admin_signup_approve" not in t and "android_pending_signups" not in t and marker in t:
            addon = r'''
<div class="card-soft p-3 mt-3">
  <div class="d-flex justify-content-between align-items-center gap-2">
    <div>
      <h5 class="mb-1">Signup requests</h5>
      <div class="small-muted">Approve or deny new accounts without a terminal.</div>
    </div>
    <a class="btn btn-accent" href="{{ url_for('android_pending_signups') }}">Open requests</a>
  </div>
</div>

'''
            bs.TEMPLATES["admin.html"] = t.replace(marker, addon + marker, 1)
            mapping = getattr(bs.app.jinja_loader, "mapping", None)
            if mapping is not None:
                mapping["admin.html"] = bs.TEMPLATES["admin.html"]
    except Exception:
        pass


def _free_loopback_port(preferred):
    p = preferred
    while p < 65535:
        s = socket.socket()
        try:
            s.bind(("127.0.0.1", p))
            return p
        except OSError:
            p += 1
        finally:
            try:
                s.close()
            except Exception:
                pass
    raise RuntimeError("No local port available")


def start(files_dir: str, preferred_lan_ip: str = ""):
    global _bs, _started, _httpd_lan, _httpd_local, _status

    with _lock:
        if _started:
            return dict(_status)

        os.environ["HOME"] = files_dir
        os.environ.pop("EXTERNAL_STORAGE", None)
        os.environ["BUTSYSTEM_ANDROID"] = "1"

        import ButSystem as bs
        _bs = bs
        _register_android_routes(bs)

        lan_port = bs.find_free_port(6969)
        local_port = _free_loopback_port(6970 if lan_port != 6970 else 6971)
        lan_ip = (preferred_lan_ip or "").strip() or bs.local_ip()

        _httpd_lan = bs.start_server("0.0.0.0", lan_port, use_https=True, lan_ip=lan_ip)
        threading.Thread(target=_httpd_lan.serve_forever, daemon=True, name="ButSystem-LAN").start()

        _httpd_local = bs.start_server("127.0.0.1", local_port, use_https=False, lan_ip=lan_ip)
        threading.Thread(target=_httpd_local.serve_forever, daemon=True, name="ButSystem-Local").start()

        bs.CURRENT_LOCAL_URL = f"https://{lan_ip}:{lan_port}"
        bs.CURRENT_LOCALHOST_URL = f"http://127.0.0.1:{local_port}"
        bs.CLOUDFLARED_URL = None
        bs.TOR_ONION = None

        _status = {
            "local_url": bs.CURRENT_LOCALHOST_URL,
            "lan_url": bs.CURRENT_LOCAL_URL,
            "lan_port": lan_port,
            "local_port": local_port,
            "onion_url": "",
            "cloudflare_url": "",
        }
        _started = True
        return dict(_status)


def set_lan_ip(ip: str):
    global _status
    ip = (ip or "").strip()
    if not ip or _bs is None:
        return _status.get("lan_url", "")
    port = int(_status.get("lan_port") or 0)
    if port <= 0:
        return _status.get("lan_url", "")
    url = f"https://{ip}:{port}"
    _status["lan_url"] = url
    _bs.CURRENT_LOCAL_URL = url
    return url


def set_cloudflared_url(url: str):
    global _status
    url = (url or "").strip().rstrip("/")
    if url and not url.startswith("https://"):
        url = "https://" + url
    if _bs is not None:
        _bs.CLOUDFLARED_URL = url or None
    _status["cloudflare_url"] = url
    return url


def set_onion_hostname(hostname: str):
    global _status
    hostname = (hostname or "").strip()
    if not hostname:
        return ""
    if hostname.startswith("http://"):
        hostname = hostname[len("http://"):]
    elif hostname.startswith("https://"):
        hostname = hostname[len("https://"):]
    hostname = hostname.strip("/")

    if _bs is not None:
        _bs.TOR_ONION = hostname
    _status["onion_url"] = "http://" + hostname
    return _status["onion_url"]


def get_status():
    return dict(_status)


def stop():
    global _started, _httpd_lan, _httpd_local
    with _lock:
        for server in (_httpd_lan, _httpd_local):
            if server is not None:
                try:
                    server.shutdown()
                except Exception:
                    pass
        _httpd_lan = None
        _httpd_local = None
        _started = False
