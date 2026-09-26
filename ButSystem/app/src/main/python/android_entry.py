import os
import socket
import threading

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
}


def _register_android_routes(bs):
    from flask import request, redirect, url_for, render_template_string, flash, session, send_from_directory

    asset_dir = os.path.join(os.path.dirname(__file__), "android_static")

    if "android_static" not in bs.app.view_functions:
        @bs.app.route("/android-static/<path:name>")
        def android_static(name):
            return send_from_directory(asset_dir, name, conditional=True, max_age=86400)

    try:
        bs.LOGO_DARK_URL = "/android-static/butterfly_logo.jpg"
        bs.LOGO_LIGHT_URL = "/android-static/butterfly_logo.jpg"
        replacements = {
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css": "/android-static/bootstrap.min.css",
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/js/bootstrap.bundle.min.js": "/android-static/bootstrap.bundle.min.js",
            'href="https://ded-sec.space"': 'href="{{ url_for(\'index\') }}"',
        }
        for template_name, template_body in list(bs.TEMPLATES.items()):
            updated = template_body
            for old, new in replacements.items():
                updated = updated.replace(old, new)
            if updated != template_body:
                bs.TEMPLATES[template_name] = updated
        mapping = getattr(bs.app.jinja_loader, "mapping", None)
        if mapping is not None:
            mapping.update(bs.TEMPLATES)
    except Exception:
        pass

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
                        return redirect(url_for("profiler"))

            return render_template_string(
                r'''{% extends "base.html" %}
{% block content %}
<div class="row justify-content-center py-4">
  <div class="col-12 col-md-7 col-lg-5">
    <div class="card-soft p-4">
      <h3 class="mb-2">Create Creator account</h3>
      <p class="small-muted">First-run setup. This account is the device owner and administrator.</p>
      {% with messages = get_flashed_messages() %}
        {% if messages %}{% for m in messages %}<div class="alert alert-warning">{{ m }}</div>{% endfor %}{% endif %}
      {% endwith %}
      <form method="post">
        <input type="hidden" name="csrf_token" value="{{ csrf_token }}">
        <div class="mb-3"><label class="form-label">Username</label><input class="form-control" name="username" minlength="3" maxlength="32" required></div>
        <div class="mb-3"><label class="form-label">Password</label><input class="form-control" name="password" type="password" minlength="8" required></div>
        <div class="mb-3"><label class="form-label">Confirm password</label><input class="form-control" name="confirm" type="password" minlength="8" required></div>
        <button class="btn btn-accent w-100" type="submit">Create Creator</button>
      </form>
    </div>
  </div>
</div>
{% endblock %}''',
                csrf_token=bs.csrf_token(),
            )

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
        if t and "android_pending_signups" not in t and marker in t:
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
