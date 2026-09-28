from pathlib import Path
import re
import sys

root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()

html_path = root / "app/src/main/assets/index.html"
java_path = root / "app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"
core_path = root / "app/src/main/python/dead_switch_core.py"
gradle_path = root / "app/build.gradle"
manifest_path = root / "app/src/main/AndroidManifest.xml"
readme_path = root / "README-ANDROID.md"

def require_replace(text, old, new, label):
    if old not in text:
        raise RuntimeError(f"Patch anchor missing: {label}")
    return text.replace(old, new, 1)

html = html_path.read_text(encoding="utf-8")
if "DMS_V110_PATCHED" not in html:
    old_root = ":root{--bg:#09070d;--panel:#15101c;--panel2:#20152b;--line:#54346d;--purple:#c69bff;--purple2:#9d56ff;--text:#f8f2fb;--muted:#c6b8cf;--danger:#ff6f91;--good:#6de29d;--warn:#ffc86b}"
    new_root = """:root{--bg:#09070d;--panel:#15101c;--panel2:#20152b;--line:#54346d;--purple:#c69bff;--purple2:#9d56ff;--text:#f8f2fb;--muted:#c6b8cf;--danger:#ff6f91;--good:#6de29d;--warn:#ffc86b;--top:rgba(9,7,13,.96);--input:#0f0b14}
html[data-theme="light"]{--bg:#f7f4f9;--panel:#ffffff;--panel2:#f1e9f7;--line:#cbb3dc;--purple:#7e2bb2;--purple2:#9d56ff;--text:#1d1523;--muted:#66576f;--danger:#b72852;--good:#237a49;--warn:#9b6500;--top:rgba(255,255,255,.96);--input:#ffffff}
html[data-theme="amoled"]{--bg:#000000;--panel:#080808;--panel2:#101010;--line:#4d2b66;--purple:#d2a6ff;--purple2:#a85cff;--text:#ffffff;--muted:#b7aebd;--danger:#ff648b;--good:#67e39b;--warn:#ffca6d;--top:rgba(0,0,0,.98);--input:#050505}
html[data-theme="ocean"]{--bg:#06121b;--panel:#0b1d2a;--panel2:#102b3c;--line:#285873;--purple:#75d8ff;--purple2:#8a7dff;--text:#eefaff;--muted:#a9c6d4;--danger:#ff7897;--good:#62e7b1;--warn:#ffd075;--top:rgba(6,18,27,.96);--input:#071923}
@media(prefers-color-scheme:light){html[data-theme="system"]{--bg:#f7f4f9;--panel:#ffffff;--panel2:#f1e9f7;--line:#cbb3dc;--purple:#7e2bb2;--purple2:#9d56ff;--text:#1d1523;--muted:#66576f;--danger:#b72852;--good:#237a49;--warn:#9b6500;--top:rgba(255,255,255,.96);--input:#ffffff}}"""
    html = require_replace(html, old_root, new_root, "theme root")
    html = html.replace("background:rgba(9,7,13,.96)", "background:var(--top)")
    html = html.replace("background:#15101c;border:1px solid var(--line)", "background:var(--panel);border:1px solid var(--line)")
    html = html.replace("background:#0f0b14;color:var(--text)", "background:var(--input);color:var(--text)")
    html = html.replace("background:#21162d;border:1px solid var(--line)", "background:var(--panel2);border:1px solid var(--line)")
    html = html.replace("background:#0d0a11;border:1px solid var(--line)", "background:var(--input);border:1px solid var(--line)")
    html = html.replace("<body>", "<body><!-- DMS_V110_PATCHED -->", 1)

    old_tabs = """<button data-tab="home" class="active">Home</button><button data-tab="github">GitHub</button><button data-tab="settings">I Need Help Setup</button><button data-tab="personal">Personal Details</button><button data-tab="files">Files</button><button data-tab="tools">Tools</button>"""
    new_tabs = """<button data-tab="home" class="active">Home</button><button data-tab="github">GitHub</button><button data-tab="appearance">Appearance</button><button data-tab="settings">I Need Help Setup</button><button data-tab="personal">Personal Details</button><button data-tab="files">Files</button><button data-tab="tools">Tools</button>"""
    html = require_replace(html, old_tabs, new_tabs, "tabs")

    html = html.replace('<span class="badge">No Termux required</span>', '<span class="badge">Standalone Android app</span>')
    html = html.replace("The Android app talks directly to GitHub's API, replacing the Termux <code>git</code> and <code>gh</code> commands.", "Connect the app directly to GitHub to create, update, publish, and manage your Dead Man's Switch repository.")
    html = html.replace("This replaces the old Termux:Widget file with a real launcher widget containing Update and I Need Help buttons.", "Add the native Android home-screen widget for quick Update and I Need Help actions.")

    appearance = """
  <section id="tab-appearance" class="tab">
    <div class="hero"><h1>Appearance</h1><p class="muted">Choose a theme for the app. Your choice is saved on this phone.</p></div>
    <div class="grid">
      <div class="card"><h2>Theme</h2>
        <div class="field"><label>App theme</label><select id="themeSelect" onchange="setTheme(this.value)">
          <option value="system">System</option><option value="purple">Dark Purple</option><option value="light">Light</option><option value="amoled">AMOLED Black</option><option value="ocean">Ocean</option>
        </select></div>
        <p class="muted small">System follows Android light/dark appearance. The other themes stay fixed until you change them.</p>
      </div>
      <div class="card"><h2>Preview</h2><div class="stat">Dead Man's Switch</div><p class="muted">Theme colors apply to navigation, cards, fields, dialogs inside the app, and the native system bars.</p><div class="actions"><button class="btn primary">Primary</button><button class="btn good">Success</button><button class="btn warn">Warning</button></div></div>
    </div>
  </section>

"""
    html = require_replace(html, '  <section id="tab-github" class="tab">', appearance + '  <section id="tab-github" class="tab">', "appearance section")

    old_github = """  <section id="tab-github" class="tab">
    <div class="hero"><h1>GitHub</h1><p class="muted">Connect the app directly to GitHub to create, update, publish, and manage your Dead Man's Switch repository.</p></div>
    <div class="notice danger"><strong>Token permissions:</strong> use a GitHub token that can create/update/delete your repositories and manage Pages. It is encrypted at rest with Android Keystore and is never written into your workspace files.</div>
    <div class="card">
      <div class="field"><label>GitHub personal access token</label><input id="githubToken" type="password" autocomplete="off" placeholder="github_pat_… or ghp_…"></div>
      <div class="actions"><button class="btn primary" onclick="saveToken()">Save & verify</button><button class="btn danger" onclick="native.clearGithubToken()">Clear token</button></div>
      <div class="sep"></div><div>Connected owner: <strong id="githubOwner">Not verified</strong></div><div class="small muted">Token configured: <span id="tokenConfigured">No</span></div>
    </div>
  </section>"""
    new_github = """  <section id="tab-github" class="tab">
    <div class="hero"><h1>GitHub</h1><p class="muted">Connect the app directly to GitHub to create, update, publish, and manage your Dead Man's Switch repository.</p></div>
    <div class="notice good"><strong>Recommended:</strong> use GitHub's official browser verification flow. Your GitHub password is never entered into this app, and the resulting authorization token is encrypted with Android Keystore.</div>
    <div class="card">
      <h2>Sign in with GitHub</h2>
      <div class="field"><label>GitHub OAuth App Client ID</label><input id="githubClientId" type="text" autocomplete="off" placeholder="Ov23li..."></div>
      <div class="actions"><button class="btn primary" onclick="startGithubLogin()">Sign in with GitHub</button><button class="btn danger" onclick="native.clearGithubToken()">Disconnect</button></div>
      <div id="githubDeviceCodeBox" class="notice" style="display:none;margin-top:12px"><strong>Verification code:</strong> <span class="mono" id="githubDeviceCode"></span><div class="small muted" style="margin-top:6px">The GitHub verification page was opened in your browser. If needed, tap <a id="githubDeviceLink" href="https://github.com/login/device">github.com/login/device</a> and enter the code above.</div></div>
      <div class="sep"></div><div>Connected owner: <strong id="githubOwner">Not verified</strong></div><div class="small muted">Authorization configured: <span id="tokenConfigured">No</span></div>
      <p class="small muted">The Client ID identifies your OAuth App and is not a secret. Device Flow must be enabled for that OAuth App. For a long-lived connection with this version, disable expiring user access tokens in the OAuth App settings.</p>
    </div>
    <div class="card">
      <details><summary><strong>Advanced: connect with a personal access token instead</strong></summary>
        <p class="muted small">Use this fallback if you do not want to configure an OAuth App. The token needs repository access and delete permission if you use the Kill Switch.</p>
        <div class="field"><label>GitHub personal access token</label><input id="githubToken" type="password" autocomplete="off" placeholder="github_pat_… or ghp_…"></div>
        <div class="actions"><button class="btn" onclick="saveToken()">Save & verify token</button></div>
      </details>
    </div>
    <div class="notice"><strong>Account verification:</strong> sign-in and two-factor/passkey checks happen on GitHub's own page. A Google account by itself cannot grant this app GitHub repository permissions.</div>
  </section>"""
    html = require_replace(html, old_github, new_github, "GitHub section")

    native_anchor = "const native=window.DeadSwitchAndroid||{getState:()=>'{" + '"settings"' + ":{}}'};"
    native_insert = native_anchor + """
const themeMedia=window.matchMedia('(prefers-color-scheme: light)');
function currentTheme(){return localStorage.getItem('dead_switch_theme')||'system'}
function applyTheme(theme){theme=theme||'system';document.documentElement.dataset.theme=theme;const light=theme==='light'||(theme==='system'&&themeMedia.matches);document.querySelectorAll('img[src*="dead_switch_logo"]').forEach(i=>i.src=light?'file:///android_res/drawable/dead_switch_logo_light.jpg':'file:///android_res/drawable/dead_switch_logo.jpg');const s=el('themeSelect');if(s)s.value=theme;try{if(native.setTheme)native.setTheme(theme)}catch(e){}}
function setTheme(theme){localStorage.setItem('dead_switch_theme',theme);applyTheme(theme)}
themeMedia.addEventListener&&themeMedia.addEventListener('change',()=>{if(currentTheme()==='system')applyTheme('system')});"""
    html = require_replace(html, native_anchor, native_insert, "theme JavaScript")

    html = require_replace(html,
        "function saveToken(){native.saveGithubToken(el('githubToken').value.trim());el('githubToken').value=''}",
        """function saveToken(){native.saveGithubToken(el('githubToken').value.trim());el('githubToken').value=''}
function startGithubLogin(){const id=el('githubClientId').value.trim();if(!id){alert('Enter your GitHub OAuth App Client ID first.');return}native.saveGithubClientId(id);native.startGithubLogin()}
window.githubDeviceCode=function(json){let o={};try{o=JSON.parse(json)}catch(e){};el('githubDeviceCode').textContent=o.user_code||'';el('githubDeviceLink').href=o.verification_uri||'https://github.com/login/device';el('githubDeviceCodeBox').style.display='block'};""",
        "GitHub login JavaScript")

    html = html.replace("el('tokenConfigured').textContent=state.token_configured?'Yes':'No';", "el('tokenConfigured').textContent=state.token_configured?'Yes':'No';if(el('githubClientId'))el('githubClientId').value=state.github_client_id||'';")
    html = require_replace(html,
        "renderPersonal();refreshState();setInterval(refreshState,3000);",
        "applyTheme(currentTheme());renderPersonal();refreshState();setInterval(refreshState,3000);",
        "theme initialization")

    new_result = """window.nativeResult=function(kind,json){el('progress').classList.remove('show');let o;try{o=JSON.parse(json)}catch(e){o={raw:json}}el('result').textContent=kind+':\\n'+JSON.stringify(o,null,2);if(o&&o.error)alert(o.error);if(kind==='github_oauth'&&o&&o.ok){el('githubDeviceCodeBox').style.display='none';alert('GitHub connected as '+(o.owner||'your account'))}setTimeout(refreshState,250)};"""
    html, n = re.subn(r"window\.nativeResult=function\(kind,json\)\{.*?\};", new_result, html, count=1)
    if n != 1:
        raise RuntimeError("Patch anchor missing: nativeResult")

    if "Termux" in html:
        raise RuntimeError("Visible Termux reference remains in app HTML")

html_path.write_text(html, encoding="utf-8")

java = java_path.read_text(encoding="utf-8")
if "githubDeviceStart" not in java:
    java = java.replace('toast("Add a GitHub token in Settings first.");', 'toast("Connect GitHub first from the GitHub tab.");')

    helper_methods = r'''
    private void applyNativeTheme(String theme) {
        boolean light = "light".equals(theme)
                || ("system".equals(theme) && (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES);
        int bar;
        if ("ocean".equals(theme)) bar = Color.rgb(6, 18, 27);
        else if ("amoled".equals(theme)) bar = Color.BLACK;
        else if (light) bar = Color.rgb(255, 255, 255);
        else bar = Color.rgb(9, 7, 13);
        getWindow().setStatusBarColor(bar);
        getWindow().setNavigationBarColor(bar);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (light) flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags &= ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (light) flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                else flags &= ~android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void githubDeviceStart() {
        final String clientId = prefs.getString("github_client_id", "").trim();
        if (clientId.isEmpty()) {
            toast("Enter your GitHub OAuth App Client ID first.");
            js("window.showTab && window.showTab('github');");
            return;
        }
        jsProgress("Starting secure GitHub sign-in…");
        worker.execute(() -> {
            try {
                String start = core().callAttr("github_device_start_json", workspace().getAbsolutePath(), clientId).toString();
                JSONObject s = new JSONObject(start);
                if (!s.optBoolean("ok")) {
                    jsResult("github_oauth", start);
                    return;
                }
                final String deviceCode = s.optString("device_code", "");
                final String verificationUri = s.optString("verification_uri", "https://github.com/login/device");
                final int interval = Math.max(5, s.optInt("interval", 5));
                final int expiresIn = Math.max(60, s.optInt("expires_in", 900));

                JSONObject ui = new JSONObject(start);
                ui.remove("device_code");
                final String uiJson = ui.toString();
                js("window.githubDeviceCode && window.githubDeviceCode(" + JSONObject.quote(uiJson) + ");");
                runOnUiThread(() -> open(verificationUri));

                String out = core().callAttr("github_device_poll_json",
                        workspace().getAbsolutePath(), clientId, deviceCode, interval, expiresIn).toString();
                JSONObject o = new JSONObject(out);
                if (o.optBoolean("ok")) {
                    String token = o.optString("access_token", "");
                    if (token.isEmpty()) throw new IllegalStateException("GitHub did not return an access token");
                    secure.put(token);
                    prefs.edit().putString("github_owner", o.optString("owner", "")).apply();
                    o.remove("access_token");
                    o.remove("refresh_token");
                    out = o.toString();
                }
                jsResult("github_oauth", out);
            } catch (Throwable t) {
                jsResult("github_oauth", new JSONObjectSafe().put("ok", false).put("error", t.toString()).toString());
            }
        });
    }

'''
    java = require_replace(java, "    private void open(String url) {", helper_methods + "    private void open(String url) {", "Java helper insertion")
    java = java.replace('o.put("token_configured", secure.has());', 'o.put("token_configured", secure.has());\n                o.put("github_client_id", prefs.getString("github_client_id", ""));')
    java = require_replace(java,
        '        @JavascriptInterface public void clearGithubToken() { secure.clear(); prefs.edit().remove("github_owner").apply(); jsResult("token", "{\\"ok\\":true,\\"cleared\\":true}"); }',
        '        @JavascriptInterface public void saveGithubClientId(String clientId) { prefs.edit().putString("github_client_id", clientId == null ? "" : clientId.trim()).apply(); }\n        @JavascriptInterface public void startGithubLogin() { runOnUiThread(MainActivity.this::githubDeviceStart); }\n        @JavascriptInterface public void setTheme(String theme) { runOnUiThread(() -> applyNativeTheme(theme == null ? "system" : theme)); }\n        @JavascriptInterface public void clearGithubToken() { secure.clear(); prefs.edit().remove("github_owner").apply(); jsResult("token", "{\\"ok\\":true,\\"cleared\\":true}"); }',
        "Bridge GitHub methods")

java_path.write_text(java, encoding="utf-8")

core = core_path.read_text(encoding="utf-8")
core = core.replace('DeadMansSwitch-Android/1.0.0', 'DeadMansSwitch-Android/1.1.0')
if "def github_device_start_json" not in core:
    oauth = r'''
def github_device_start(workspace, client_id, scope="repo delete_repo"):
    root = _root(workspace)
    client_id = (client_id or "").strip()
    if not client_id:
        return {"ok": False, "error": "GitHub OAuth App Client ID is required"}
    try:
        r = SESSION.post(
            "https://github.com/login/device/code",
            headers={"Accept": "application/json"},
            data={"client_id": client_id, "scope": scope},
            timeout=30,
        )
        data = r.json()
        if r.status_code >= 400 or data.get("error"):
            return {"ok": False, "error": data.get("error_description") or data.get("error") or f"GitHub returned HTTP {r.status_code}"}
        needed = ("device_code", "user_code", "verification_uri")
        if not all(data.get(k) for k in needed):
            return {"ok": False, "error": "GitHub did not return a complete device authorization response"}
        _log(root, "GitHub browser verification started")
        return {
            "ok": True,
            "device_code": data["device_code"],
            "user_code": data["user_code"],
            "verification_uri": data["verification_uri"],
            "expires_in": int(data.get("expires_in", 900)),
            "interval": max(5, int(data.get("interval", 5))),
        }
    except Exception as e:
        _log(root, f"GitHub browser verification could not start: {e}")
        return {"ok": False, "error": str(e)}


def github_device_start_json(workspace, client_id):
    return json.dumps(github_device_start(workspace, client_id), ensure_ascii=False)


def github_device_poll(workspace, client_id, device_code, interval=5, expires_in=900):
    root = _root(workspace)
    client_id = (client_id or "").strip()
    device_code = (device_code or "").strip()
    wait = max(5, int(interval or 5))
    deadline = time.monotonic() + max(60, int(expires_in or 900))
    if not client_id or not device_code:
        return {"ok": False, "error": "GitHub device authorization data is missing"}

    while time.monotonic() < deadline:
        time.sleep(wait)
        try:
            r = SESSION.post(
                "https://github.com/login/oauth/access_token",
                headers={"Accept": "application/json"},
                data={
                    "client_id": client_id,
                    "device_code": device_code,
                    "grant_type": "urn:ietf:params:oauth:grant-type:device_code",
                },
                timeout=30,
            )
            data = r.json()
        except Exception as e:
            _log(root, f"GitHub authorization polling error: {e}")
            continue

        token = (data.get("access_token") or "").strip()
        if token:
            verified = verify_token(workspace, token)
            if not verified.get("ok"):
                return verified
            _log(root, f"GitHub browser verification completed for {verified.get('owner', '')}")
            return {
                "ok": True,
                "owner": verified.get("owner", ""),
                "name": verified.get("name", ""),
                "access_token": token,
                "token_type": data.get("token_type", "bearer"),
                "scope": data.get("scope", ""),
                "expires_in": data.get("expires_in"),
            }

        error = data.get("error")
        if error == "authorization_pending":
            continue
        if error == "slow_down":
            wait += 5
            continue
        if error == "expired_token":
            return {"ok": False, "error": "The GitHub verification code expired. Start sign-in again."}
        if error == "access_denied":
            return {"ok": False, "error": "GitHub authorization was cancelled."}
        if error:
            return {"ok": False, "error": data.get("error_description") or error}
        if r.status_code >= 400:
            return {"ok": False, "error": f"GitHub returned HTTP {r.status_code}"}

    return {"ok": False, "error": "GitHub sign-in timed out. Start sign-in again."}


def github_device_poll_json(workspace, client_id, device_code, interval=5, expires_in=900):
    return json.dumps(github_device_poll(workspace, client_id, device_code, interval, expires_in), ensure_ascii=False)


'''
    core = require_replace(core, "def verify_token(workspace, token):", oauth + "def verify_token(workspace, token):", "OAuth core functions")
core_path.write_text(core, encoding="utf-8")

gradle = gradle_path.read_text(encoding="utf-8")
gradle = re.sub(r'versionCode\s+\d+', 'versionCode 2', gradle, count=1)
gradle = re.sub(r'versionName\s+"[^"]+"', 'versionName "1.1.0"', gradle, count=1)
gradle = re.sub(r'resValue "string", "app_version_display", "[^"]+"', 'resValue "string", "app_version_display", "1.1.0"', gradle, count=1)
gradle_path.write_text(gradle, encoding="utf-8")

manifest = manifest_path.read_text(encoding="utf-8")
manifest = re.sub(r'(com\.dedsec\.deadmansswitch\.VERSION" android:value=")[^"]+(")', r'\g<1>1.1.0\2', manifest, count=1)
manifest_path.write_text(manifest, encoding="utf-8")

if readme_path.exists():
    rd = readme_path.read_text(encoding="utf-8")
    rd = rd.replace("version 1.0.0", "version 1.1.0")
    if "GitHub browser verification" not in rd:
        rd += "\n\n## GitHub connection\n\nVersion 1.1.0 supports GitHub browser verification through an OAuth App with Device Flow enabled, while keeping personal access token login as an advanced fallback. The OAuth Client ID is not secret; the resulting authorization token is stored encrypted by Android Keystore.\n\n## Themes\n\nThe app includes System, Dark Purple, Light, AMOLED Black, and Ocean themes.\n"
    readme_path.write_text(rd, encoding="utf-8")

print("Dead Man's Switch v1.1.0 patch applied.")
