#!/usr/bin/env python3
from pathlib import Path
import base64, zipfile, shutil, re, sys

repo=Path(sys.argv[1] if len(sys.argv)>1 else ".").resolve()
d=repo/"Python-to-APK-AI-Toolkit/projects/DeadMansSwitch"
src=d/"DeadMansSwitch-Android-Source.zip.b64"
work=Path("/tmp/dms-menu-github")
zin=Path("/tmp/dms-menu-github-in.zip")
zout=Path("/tmp/dms-menu-github-out.zip")

shutil.rmtree(work,ignore_errors=True)
work.mkdir(parents=True)
zin.write_bytes(base64.b64decode(src.read_text(encoding="utf-8")))
with zipfile.ZipFile(zin) as z:
    z.extractall(work)

html=work/"app/src/main/assets/index.html"
s=html.read_text(encoding="utf-8")

if "DMS_BURGER_VERIFY_PATCH" not in s:
    css = r'''
/* DMS_BURGER_VERIFY_PATCH */
.head{position:relative;padding-right:54px}
.menu-toggle{position:absolute;right:0;top:50%;transform:translateY(-50%);width:44px;height:44px;border:1px solid var(--line);background:var(--panel2);color:var(--text);font-size:25px;line-height:1;border-radius:10px;display:grid;place-items:center;cursor:pointer}
.menu-toggle:active{transform:translateY(-50%) scale(.96)}
.menu-backdrop{position:fixed;inset:0;background:rgba(0,0,0,.58);opacity:0;pointer-events:none;transition:opacity .2s ease;z-index:240}
.menu-backdrop.open{opacity:1;pointer-events:auto}
.tabs{position:fixed!important;top:0!important;right:0!important;bottom:0!important;width:min(84vw,330px)!important;height:100dvh!important;display:flex!important;flex-direction:column!important;gap:0!important;overflow-y:auto!important;padding:0 0 max(18px,env(safe-area-inset-bottom))!important;background:var(--panel)!important;border-left:1px solid var(--line)!important;box-shadow:-20px 0 55px rgba(0,0,0,.42)!important;transform:translateX(105%)!important;transition:transform .22s ease!important;z-index:250!important}
.tabs.open{transform:translateX(0)!important}
.menu-header{display:flex;align-items:center;justify-content:space-between;padding:max(18px,env(safe-area-inset-top)) 18px 14px;border-bottom:1px solid var(--line);min-height:60px}
.menu-header strong{font-size:18px}
.menu-close{border:0;background:transparent;color:var(--text);font-size:31px;line-height:1;padding:4px 8px;cursor:pointer}
.tabs button[data-tab]{display:block!important;width:100%!important;text-align:left!important;border:0!important;border-bottom:1px solid var(--line)!important;border-radius:0!important;background:transparent!important;color:var(--text)!important;padding:16px 20px!important;font-size:15px!important;font-weight:750!important;white-space:normal!important;cursor:pointer!important}
.tabs button[data-tab].active{color:var(--purple)!important;background:var(--panel2)!important;box-shadow:inset 4px 0 0 var(--purple)!important}
.tabs button[data-tab]:active{background:var(--panel2)!important}
body.menu-open{overflow:hidden}
.device-code{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:30px;font-weight:900;letter-spacing:3px;line-height:1.25;color:var(--purple);padding:14px 0;word-break:break-word}
.github-steps{margin:8px 0 0;padding-left:20px;color:var(--muted)}
.github-steps li{margin:7px 0}
.github-code-box{margin-top:14px;padding:15px;border:1px solid var(--line);background:var(--panel2)}
@media(max-width:620px){.head{padding-right:50px}.menu-toggle{right:0}.tabs{width:min(88vw,330px)!important}}
'''
    if "</style>" not in s:
        raise RuntimeError("style closing tag not found")
    s=s.replace("</style>",css+"\n</style>",1)

    s=s.replace(
        '<div><div class="title">Dead Man\'s Switch</div><div class="sub" id="versionLine">Standalone Android • loading…</div></div>',
        '<div><div class="title">Dead Man\'s Switch</div><div class="sub" id="versionLine">Loading…</div></div>',
        1,
    )
    s=s.replace(
        '    <div class="status-dot" id="statusDot"></div>\n',
        '    <div class="status-dot" id="statusDot"></div>\n'
        '    <button class="menu-toggle" id="menuToggle" type="button" aria-label="Open menu" aria-expanded="false" onclick="toggleMenu()">☰</button>\n',
        1,
    )
    s=s.replace(
        '  <div class="tabs" id="tabs">\n',
        '  <div class="menu-backdrop" id="menuBackdrop" onclick="closeMenu()" aria-hidden="true"></div>\n'
        '  <div class="tabs" id="tabs" role="navigation" aria-label="Main menu">\n'
        '    <div class="menu-header"><strong>Menu</strong><button class="menu-close" type="button" aria-label="Close menu" onclick="closeMenu()">×</button></div>\n',
        1,
    )

    s=s.replace('<span class="badge">Standalone Android app</span>','',1)
    s=s.replace("Dead Man's Switch • standalone Android build • by dedsec1121fk","Dead Man's Switch • by dedsec1121fk",1)

    github_section = r'''  <section id="tab-github" class="tab">
    <div class="hero"><h1>GitHub</h1><p class="muted">Connect the app directly to GitHub to create, update, publish, and manage your Dead Man's Switch repository.</p></div>
    <div class="notice good"><strong>Recommended:</strong> connect with GitHub's browser verification code flow. Your GitHub password is entered only on GitHub's own page, and the resulting authorization token is encrypted with Android Keystore.</div>

    <div class="card">
      <h2>Connect with verification code</h2>
      <ol class="github-steps">
        <li>Tap <strong>Get verification code</strong>.</li>
        <li>The app opens GitHub's verification page in your browser.</li>
        <li>Enter the one-time code shown below and approve access.</li>
        <li>Return to the app; it finishes the connection automatically.</li>
      </ol>
      <div class="actions" style="margin-top:14px"><button class="btn primary" onclick="startGithubLogin()">Get verification code</button><button class="btn danger" onclick="native.clearGithubToken()">Disconnect</button></div>

      <div id="githubDeviceCodeBox" class="github-code-box" style="display:none">
        <div class="small muted">One-time GitHub verification code</div>
        <div class="device-code" id="githubDeviceCode"></div>
        <div class="small muted">Enter the code exactly as GitHub shows it. GitHub controls the code format.</div>
        <div class="actions" style="margin-top:12px"><a class="btn primary" id="githubDeviceLink" href="https://github.com/login/device">Open GitHub verification page</a></div>
        <div class="small muted" id="githubDeviceStatus" style="margin-top:10px">Waiting for browser verification…</div>
      </div>

      <div class="sep"></div>
      <div>Connected owner: <strong id="githubOwner">Not verified</strong></div>
      <div class="small muted">Authorization configured: <span id="tokenConfigured">No</span></div>

      <details style="margin-top:14px">
        <summary><strong>One-time OAuth setup</strong></summary>
        <p class="muted small">Unlike the GitHub CLI used by terminal scripts, this Android app needs its own GitHub OAuth App Client ID. Create or use an OAuth App with Device Flow enabled, enter its Client ID once here, and the app remembers it on this phone. The Client ID is not a password or secret.</p>
        <div class="field"><label>GitHub OAuth App Client ID</label><input id="githubClientId" type="text" autocomplete="off" placeholder="Ov23li..."></div>
        <div class="actions"><button class="btn" type="button" onclick="saveGithubClientId()">Save Client ID</button></div>
      </details>
    </div>

    <div class="card">
      <details><summary><strong>Advanced: connect with a personal access token instead</strong></summary>
        <p class="muted small">Use this fallback only if you prefer a token. The token needs repository access and delete permission if you use the Kill Switch.</p>
        <div class="field"><label>GitHub personal access token</label><input id="githubToken" type="password" autocomplete="off" placeholder="github_pat_… or ghp_…"></div>
        <div class="actions"><button class="btn" onclick="saveToken()">Save & verify token</button></div>
      </details>
    </div>
  </section>'''

    pattern=r'  <section id="tab-github" class="tab">.*?</section>\s*\n\s*<section id="tab-settings" class="tab">'
    repl=github_section+'\n\n  <section id="tab-settings" class="tab">'
    s,n=re.subn(pattern,repl,s,count=1,flags=re.S)
    if n!=1:
        raise RuntimeError("GitHub section replacement failed")

    old_show="function showTab(name){document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x.id==='tab-'+name));document.querySelectorAll('#tabs button').forEach(x=>x.classList.toggle('active',x.dataset.tab===name));window.scrollTo(0,0)}\nwindow.showTab=showTab;document.querySelectorAll('#tabs button').forEach(b=>b.onclick=()=>showTab(b.dataset.tab));"
    new_show="""function setMenu(open){const menu=el('tabs'),back=el('menuBackdrop'),toggle=el('menuToggle');if(menu)menu.classList.toggle('open',!!open);if(back)back.classList.toggle('open',!!open);document.body.classList.toggle('menu-open',!!open);if(toggle){toggle.setAttribute('aria-expanded',open?'true':'false');toggle.setAttribute('aria-label',open?'Close menu':'Open menu')}}
function toggleMenu(){setMenu(!(el('tabs')&&el('tabs').classList.contains('open')))}
function closeMenu(){setMenu(false)}
function showTab(name){document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x.id==='tab-'+name));document.querySelectorAll('#tabs button[data-tab]').forEach(x=>x.classList.toggle('active',x.dataset.tab===name));closeMenu();window.scrollTo(0,0)}
window.showTab=showTab;window.toggleMenu=toggleMenu;window.closeMenu=closeMenu;document.querySelectorAll('#tabs button[data-tab]').forEach(b=>b.onclick=()=>showTab(b.dataset.tab));document.addEventListener('keydown',e=>{if(e.key==='Escape')closeMenu()});"""
    if old_show not in s:
        raise RuntimeError("showTab JavaScript anchor not found")
    s=s.replace(old_show,new_show,1)

    old_login="function startGithubLogin(){const id=el('githubClientId').value.trim();if(!id){alert('Enter your GitHub OAuth App Client ID first.');return}native.saveGithubClientId(id);native.startGithubLogin()}"
    new_login="""function saveGithubClientId(){const id=el('githubClientId').value.trim();native.saveGithubClientId(id);alert(id?'GitHub OAuth Client ID saved on this phone.':'GitHub OAuth Client ID cleared.')}
function startGithubLogin(){const id=el('githubClientId').value.trim();if(!id){alert('Open One-time OAuth setup, enter your GitHub OAuth App Client ID, and save it first.');return}native.saveGithubClientId(id);el('githubDeviceCodeBox').style.display='none';native.startGithubLogin()}"""
    if old_login not in s:
        raise RuntimeError("GitHub login JavaScript anchor not found")
    s=s.replace(old_login,new_login,1)

    old_code="window.githubDeviceCode=function(json){let o={};try{o=JSON.parse(json)}catch(e){};el('githubDeviceCode').textContent=o.user_code||'';el('githubDeviceLink').href=o.verification_uri||'https://github.com/login/device';el('githubDeviceCodeBox').style.display='block'};"
    new_code="window.githubDeviceCode=function(json){let o={};try{o=JSON.parse(json)}catch(e){};el('githubDeviceCode').textContent=o.user_code||'';el('githubDeviceLink').href=o.verification_uri||'https://github.com/login/device';el('githubDeviceCodeBox').style.display='block';if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Waiting for browser verification…'};"
    if old_code not in s:
        raise RuntimeError("GitHub device code JavaScript anchor not found")
    s=s.replace(old_code,new_code,1)

    old_result="if(kind==='github_oauth'&&o&&o.ok){el('githubDeviceCodeBox').style.display='none';alert('GitHub connected as '+(o.owner||'your account'))}"
    new_result="if(kind==='github_oauth'&&o&&o.ok){if(el('githubDeviceStatus'))el('githubDeviceStatus').textContent='Connected successfully.';el('githubDeviceCodeBox').style.display='none';alert('GitHub connected as '+(o.owner||'your account'))}"
    if old_result in s:
        s=s.replace(old_result,new_result,1)

html.write_text(s,encoding="utf-8")

check=html.read_text(encoding="utf-8")
required=[
    "DMS_BURGER_VERIFY_PATCH",
    'class="menu-toggle"',
    'class="menu-backdrop"',
    'class="menu-header"',
    "button[data-tab]",
    "Connect with verification code",
    "Get verification code",
    "github.com/login/device",
    "One-time OAuth setup",
    "saveGithubClientId()",
]
missing=[x for x in required if x not in check]
if missing:
    raise RuntimeError("UI patch validation failed: "+repr(missing))
for forbidden in ["Standalone Android app","Standalone Android • loading…","standalone Android build"]:
    if forbidden in check:
        raise RuntimeError("Removed standalone UI text still present: "+forbidden)

if zout.exists(): zout.unlink()
with zipfile.ZipFile(zout,"w",compression=zipfile.ZIP_DEFLATED,compresslevel=9) as z:
    for p in sorted(work.rglob("*")):
        if p.is_file():
            z.write(p,p.relative_to(work).as_posix())
src.write_text(base64.b64encode(zout.read_bytes()).decode("ascii"),encoding="utf-8")
print("Dead Man's Switch burger menu and GitHub verification-code UI applied.")
