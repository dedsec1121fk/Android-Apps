#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, re, sys

repo=Path(sys.argv[1] if len(sys.argv)>1 else ".").resolve()
d=repo/"Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src=d/"DeadMansSwitch-Android-Source.zip.b64"
work=Path("/tmp/dms-github-ux-fix")
zin=Path("/tmp/dms-github-ux-fix-in.zip")
zout=Path("/tmp/dms-github-ux-fix-out.zip")

shutil.rmtree(work,ignore_errors=True)
work.mkdir(parents=True)
zin.write_bytes(base64.b64decode(src.read_text(encoding="utf-8")))
with zipfile.ZipFile(zin) as z:
    z.extractall(work)

html=work/"app/src/main/assets/index.html"
main=work/"app/src/main/java/com/dedsec/deadmansswitch/MainActivity.java"

# ---------- HTML ----------
h=html.read_text(encoding="utf-8")

github_section=r'''  <section id="tab-github" class="tab">
    <div class="hero"><h1>GitHub</h1><p class="muted">Connect GitHub using a browser verification code. GitHub requires an app Client ID for this flow, so the app validates it before saving it.</p></div>

    <div id="githubSetupCard" class="card">
      <h2>Set up verification once</h2>
      <p class="muted">GitHub will not issue a verification code unless Device Flow is enabled for a GitHub OAuth App or GitHub App. The Client ID is public; it is not a password or secret.</p>
      <ol class="github-steps">
        <li>Open GitHub Developer settings and create or select an OAuth App / GitHub App.</li>
        <li>Enable <strong>Device Flow</strong> in that app's settings.</li>
        <li>Copy the app's <strong>Client ID</strong> and paste it below.</li>
        <li>Tap <strong>Save & get code</strong>. The app tests it immediately.</li>
      </ol>
      <div class="actions" style="margin-top:12px">
        <button class="btn" type="button" onclick="native.openExternal('https://github.com/settings/developers')">Open GitHub Developer settings</button>
      </div>
      <div class="field" style="margin-top:12px"><label>GitHub App / OAuth App Client ID</label><input id="githubClientId" type="text" autocomplete="off" placeholder="Iv1... or Ov23li..."></div>
      <div class="actions"><button class="btn primary" type="button" onclick="configureGithubLogin()">Save & get code</button></div>
      <div class="small muted" id="githubSetupStatus" style="margin-top:10px"></div>
    </div>

    <div id="githubConnectCard" class="card" style="display:none">
      <h2>Connect with verification code</h2>
      <ol class="github-steps">
        <li>Tap <strong>Get verification code</strong>.</li>
        <li>Copy the one-time code shown below.</li>
        <li>Open GitHub's verification page and enter the code.</li>
        <li>Approve access and return to the app. Connection finishes automatically.</li>
      </ol>

      <div class="actions" style="margin-top:14px">
        <button class="btn primary" id="githubStartButton" onclick="startGithubLogin()">Get verification code</button>
        <button class="btn" type="button" onclick="editGithubSetup()">Change Client ID</button>
        <button class="btn danger" onclick="native.clearGithubToken()">Disconnect</button>
      </div>

      <div id="githubDeviceCodeBox" class="github-code-box" style="display:none">
        <div class="small muted">One-time GitHub verification code</div>
        <div class="device-code" id="githubDeviceCode"></div>
        <div class="actions" style="margin-top:12px">
          <button class="btn" type="button" onclick="copyGithubCode()">Copy code</button>
          <button class="btn primary" type="button" onclick="openGithubVerification()">Open GitHub verification</button>
        </div>
        <div class="small muted" id="githubDeviceStatus" style="margin-top:10px">Waiting for approval…</div>
      </div>
    </div>

    <div class="card">
      <div>Connected owner: <strong id="githubOwner">Not verified</strong></div>
      <div class="small muted">Authorization configured: <span id="tokenConfigured">No</span></div>
    </div>

    <div class="card">
      <details><summary><strong>Advanced: connect with a personal access token instead</strong></summary>
        <p class="muted small">Use this fallback if you do not want to register an app for Device Flow.</p>
        <div class="field"><label>GitHub personal access token</label><input id="githubToken" type="password" autocomplete="off" placeholder="github_pat_… or ghp_…"></div>
        <div class="actions"><button class="btn" onclick="saveToken()">Save & verify token</button></div>
      </details>
    </div>
  </section>'''

pattern=r'  <section id="tab-github" class="tab">.*?</section>\s*\n\s*<section id="tab-settings" class="tab">'
h,n=re.subn(pattern,github_section+'\n\n  <section id="tab-settings" class="tab">',h,count=1,flags=re.S)
if n!=1:
    raise RuntimeError("GitHub section replacement failed")

# Replace old GitHub JS helpers with explicit setup + validated flow.
# Remove old helper definitions if present.
h=re.sub(r'function saveGithubClientId\(\)\{.*?\}\s*', '', h, count=1, flags=re.S)
h=re.sub(r'function startGithubLogin\(\)\{.*?\}\s*', '', h, count=1, flags=re.S)
h=h.replace("native.saveGithubClientId(id);el('githubDeviceCodeBox').style.display='none';native.startGithubLogin()}","")
h=re.sub(r'window\.githubDeviceCode=function\(json\)\{.*?\};\s*', '', h, count=1, flags=re.S)
h=h.replace("try{o=JSON.parse(json)}catch(e){};el('githubDeviceCode').textContent=o.user_code||'';el('githubDeviceLink').href=o.verification_uri||'https://github.com/login/device';el('githubDeviceCodeBox').style.display='block';if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Waiting for browser verification…'};","")

js_insert=r'''
let githubVerificationCode='';
let githubVerificationUrl='https://github.com/login/device';

function renderGithubSetup(){
  const hasClient=!!(state&&state.github_client_id);
  if(el('githubSetupCard'))el('githubSetupCard').style.display=hasClient?'none':'block';
  if(el('githubConnectCard'))el('githubConnectCard').style.display=hasClient?'block':'none';
  if(el('githubClientId')&&!el('githubClientId').value)el('githubClientId').value=(state&&state.github_client_id)||'';
}
function editGithubSetup(){
  if(el('githubSetupCard'))el('githubSetupCard').style.display='block';
  if(el('githubConnectCard'))el('githubConnectCard').style.display='none';
  if(el('githubClientId'))el('githubClientId').value=(state&&state.github_client_id)||'';
}
function configureGithubLogin(){
  const id=(el('githubClientId').value||'').trim();
  if(!id){alert('Paste the GitHub App / OAuth App Client ID first.');return}
  if(el('githubSetupStatus'))el('githubSetupStatus').textContent='Testing Client ID and requesting a code…';
  native.configureGithubLogin(id);
}
function startGithubLogin(){
  if(!state||!state.github_client_id){editGithubSetup();alert('Complete the one-time GitHub Device Flow setup first.');return}
  if(el('githubDeviceCodeBox'))el('githubDeviceCodeBox').style.display='none';
  native.startGithubLogin();
}
window.githubDeviceCode=function(json){
  let o={};try{o=JSON.parse(json)}catch(e){}
  githubVerificationCode=o.user_code||'';
  githubVerificationUrl=o.verification_uri||'https://github.com/login/device';
  if(el('githubDeviceCode'))el('githubDeviceCode').textContent=githubVerificationCode;
  if(el('githubDeviceCodeBox'))el('githubDeviceCodeBox').style.display='block';
  if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Waiting for approval…';
  if(el('githubSetupStatus'))el('githubSetupStatus').textContent='Client ID accepted. Complete verification below.';
  if(el('githubSetupCard'))el('githubSetupCard').style.display='none';
  if(el('githubConnectCard'))el('githubConnectCard').style.display='block';
}
function copyGithubCode(){
  if(!githubVerificationCode){alert('Get a verification code first.');return}
  native.copyText(githubVerificationCode);
  if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Code copied. Open GitHub and paste it.';
}
function openGithubVerification(){native.openExternal(githubVerificationUrl||'https://github.com/login/device')}
'''
# Insert before nativeResult definition.
anchor="window.nativeResult=function(kind,json)"
idx=h.find(anchor)
if idx<0:
    raise RuntimeError("nativeResult anchor missing")
h=h[:idx]+js_insert+"\n"+h[idx:]

# Ensure refreshState updates setup visibility and client ID.
old_state="el('tokenConfigured').textContent=state.token_configured?'Yes':'No';"
if old_state in h and "renderGithubSetup();" not in h[h.find(old_state):h.find(old_state)+250]:
    h=h.replace(old_state,old_state+"renderGithubSetup();",1)

# Remove stale client-id assignment if present.
h=h.replace("if(el('githubClientId'))el('githubClientId').value=state.github_client_id||'';","")

html.write_text(h,encoding="utf-8")

# ---------- Java ----------
j=main.read_text(encoding="utf-8")

# Clipboard imports.
if "import android.content.ClipData;" not in j:
    j=j.replace("import android.content.Context;\n","import android.content.Context;\nimport android.content.ClipData;\nimport android.content.ClipboardManager;\n",1)

# Dedicated OAuth executor.
if "private ExecutorService oauthWorker;" not in j:
    j=j.replace("    private ExecutorService worker;\n","    private ExecutorService worker;\n    private ExecutorService oauthWorker;\n",1)
if "oauthWorker = Executors.newSingleThreadExecutor();" not in j:
    j=j.replace("        worker = Executors.newSingleThreadExecutor();\n","        worker = Executors.newSingleThreadExecutor();\n        oauthWorker = Executors.newSingleThreadExecutor();\n",1)

# Replace githubDeviceStart with parameterized validated flow.
start=j.find("    private void githubDeviceStart() {")
end=j.find("    private void open(String url) {",start)
if start<0 or end<0:
    raise RuntimeError("githubDeviceStart/open anchors missing")

new_methods=r'''    private void githubDeviceStart() {
        String clientId = prefs.getString("github_client_id", "").trim();
        if (clientId.isEmpty()) {
            toast("Set up GitHub Device Flow first.");
            js("window.showTab && window.showTab('github');");
            return;
        }
        githubDeviceStart(clientId, false);
    }

    private void githubDeviceStart(final String clientId, final boolean persistClientId) {
        if (clientId == null || clientId.trim().isEmpty()) {
            jsResult("github_oauth", new JSONObjectSafe().put("ok", false).put("error", "GitHub Client ID is required.").toString());
            return;
        }
        jsProgress("Requesting GitHub verification code…");
        oauthWorker.execute(() -> {
            try {
                String start = core().callAttr("github_device_start_json", workspace().getAbsolutePath(), clientId.trim()).toString();
                JSONObject s = new JSONObject(start);
                if (!s.optBoolean("ok")) {
                    jsResult("github_oauth", start);
                    return;
                }

                if (persistClientId) {
                    prefs.edit().putString("github_client_id", clientId.trim()).apply();
                }

                final String deviceCode = s.optString("device_code", "");
                final int interval = Math.max(5, s.optInt("interval", 5));
                final int expiresIn = Math.max(60, s.optInt("expires_in", 900));

                JSONObject ui = new JSONObject(start);
                ui.remove("device_code");
                final String uiJson = ui.toString();
                js("window.githubDeviceCode && window.githubDeviceCode(" + JSONObject.quote(uiJson) + ");");

                String out = core().callAttr("github_device_poll_json",
                        workspace().getAbsolutePath(), clientId.trim(), deviceCode, interval, expiresIn).toString();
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
j=j[:start]+new_methods+j[end:]

# Add/replace bridges.
old_save='        @JavascriptInterface public void saveGithubClientId(String clientId) { prefs.edit().putString("github_client_id", clientId == null ? "" : clientId.trim()).apply(); }\n'
if old_save in j:
    j=j.replace(old_save,
'''        @JavascriptInterface public void configureGithubLogin(String clientId) { runOnUiThread(() -> githubDeviceStart(clientId, true)); }
        @JavascriptInterface public void copyText(String text) {
            runOnUiThread(() -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("GitHub verification code", text == null ? "" : text));
                    toast("Verification code copied.");
                } catch (Throwable t) { toast("Could not copy code."); }
            });
        }
        @JavascriptInterface public void openExternal(String url) { runOnUiThread(() -> open(url)); }
''',1)
else:
    if "configureGithubLogin(String clientId)" not in j:
        # Insert directly before startGithubLogin bridge.
        bridge_anchor='        @JavascriptInterface public void startGithubLogin() { runOnUiThread(MainActivity.this::githubDeviceStart); }\n'
        if bridge_anchor not in j: raise RuntimeError("startGithubLogin bridge anchor missing")
        j=j.replace(bridge_anchor,
'''        @JavascriptInterface public void configureGithubLogin(String clientId) { runOnUiThread(() -> githubDeviceStart(clientId, true)); }
        @JavascriptInterface public void copyText(String text) {
            runOnUiThread(() -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("GitHub verification code", text == null ? "" : text));
                    toast("Verification code copied.");
                } catch (Throwable t) { toast("Could not copy code."); }
            });
        }
        @JavascriptInterface public void openExternal(String url) { runOnUiThread(() -> open(url)); }
'''+bridge_anchor,1)

if "oauthWorker != null" not in j:
    j=j.replace("        if (worker != null) worker.shutdownNow();\n","        if (worker != null) worker.shutdownNow();\n        if (oauthWorker != null) oauthWorker.shutdownNow();\n",1)

main.write_text(j,encoding="utf-8")

# ---------- Validation ----------
hh=html.read_text(encoding="utf-8")
jj=main.read_text(encoding="utf-8")
required_html=[
    "Set up verification once",
    "Save & get code",
    "Open GitHub Developer settings",
    "configureGithubLogin()",
    "Copy code",
    "Open GitHub verification",
]
required_java=[
    "private ExecutorService oauthWorker;",
    "githubDeviceStart(final String clientId, final boolean persistClientId)",
    "configureGithubLogin(String clientId)",
    "public void copyText(String text)",
    "public void openExternal(String url)",
]
for name,txt,reqs in [("HTML",hh,required_html),("Java",jj,required_java)]:
    missing=[x for x in reqs if x not in txt]
    if missing: raise RuntimeError(f"{name} validation missing: {missing}")

if zout.exists():zout.unlink()
with zipfile.ZipFile(zout,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for f in sorted(work.rglob("*")):
        if f.is_file(): z.write(f,f.relative_to(work).as_posix())
src.write_text(base64.b64encode(zout.read_bytes()).decode("ascii"),encoding="utf-8")
print("Dead Man's Switch GitHub verification setup/flow fixed.")
