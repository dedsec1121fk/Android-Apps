#!/usr/bin/env python3
"""Publish one verified TEST distribution, never a stable APK channel.
Run only from the requested main workflow after all selected builds succeeded.
GH_TOKEN is the owner's narrowly scoped cross-repository publication credential.
"""
import hashlib, html, json, os, re, subprocess, tempfile
from pathlib import Path

SOURCE="dedsec1121fk/Android-Apps"
PUBLIC="dedsec1121fk/DedSec-Project"
TEST="dedsec1121fk/Test"
APK_TAG="dedsec-android-apps-v3.3.12-test"
APK_NAMES=["ButSystem.apk","Connections.apk","DeadMansSwitch.apk","DedSecsServer.apk","DevicesFinder.apk","DigitalFootprintFinder.apk","SimpleWebsitesCreator.apk","DedSecsNetwork-debug.apk","PhoneSpecs-debug.apk"]
# Independent packages retain their own versions and identities.
APK_LABELS=["ButSystem","Connections","Dead Man's Switch","DedSec's Server","Devices Finder","Digital Footprint Finder","Simple Websites Creator","DedSec's Network","Phone Specs"]

def run(*args,cwd=None):
    subprocess.run(args,cwd=cwd,check=True)
def output(*args,cwd=None):
    return subprocess.check_output(args,cwd=cwd,text=True)
def api(path):return json.loads(output("gh","api",path))
def require(condition,message):
    if not condition:raise RuntimeError(message)
def digest(path):
    h=hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    return h.hexdigest()
def latest(workflow):
    return api(f"repos/{SOURCE}/actions/workflows/{workflow}/runs?branch=main&event=push&per_page=1")["workflow_runs"][0]
def passed(run_id,workflow):
    r=api(f"repos/{SOURCE}/actions/runs/{run_id}")
    require(r["head_branch"]=="main" and r["conclusion"]=="success" and r["name"]==workflow,f"Build/test gate did not pass: {run_id}")
    return r
def release(repo,tag):
    try:return api(f"repos/{repo}/releases/tags/{tag}")
    except subprocess.CalledProcessError:
        # Draft releases may not yet have a Git tag. Authenticated listing
        # can see the draft, allowing safe verification before publication.
        items=api(f"repos/{repo}/releases?per_page=100")
        matches=[r for r in items if r["tag_name"]==tag]
        require(len(matches)==1,"Missing release "+tag)
        return matches[0]
def find_asset(rel,name):
    matches=[a for a in rel["assets"] if a["name"]==name and a["state"]=="uploaded"]
    require(len(matches)==1 and matches[0]["size"]>0 and re.fullmatch(r"sha256:[a-f0-9]{64}",matches[0].get("digest") or ""),f"Missing verified asset {name}")
    return matches[0]
def checked_asset(tag,name,platform,label,work):
    a=find_asset(release(SOURCE,tag),name)
    run("gh","release","download",tag,"--repo",SOURCE,"--pattern",name,"--dir",str(work))
    p=work/name
    require(p.stat().st_size==a["size"] and digest(p)==a["digest"][7:],f"Asset checksum mismatch: {name}")
    return {"platform":platform,"label":label,"filename":name,"bytes":a["size"],"sha256":a["digest"][7:],"sourceTag":tag,"sourceUrl":a["browser_download_url"]}

def update_readme(root,rows):
    def table(gr=False):
        chunks=["### Apps","",("[Λήψεις και SHA-256](Apps/README.md) — δοκιμαστικές εκδόσεις, όχι πιστοποιημένες παραγωγής." if gr else "[Downloads and SHA-256](Apps/README.md) — verified TEST packages, not production-certified releases."),""]
        for platform in ("Android","Linux"):
            chunks += ["<details>",f"<summary><strong>{platform}</strong></summary>",""]
            for a in rows:
                if a["platform"]==platform:
                    chunks.append(f"- **{a['label']}** — [{a['filename']}]({a['url']})")
            chunks+=["","</details>",""]
        return "\n".join(chunks)
    path=root/"README.md";s=path.read_text(encoding="utf-8")
    pattern=r"(?ms)^### Mobile Apps\s*\n.*?(?=^---\s*$)"
    matches=list(re.finditer(pattern,s))
    if len(matches)==2:
        for i,m in reversed(list(enumerate(matches))):s=s[:m.start()]+table(bool(i))+"\n\n"+s[m.end():]
    elif len(matches)==0:
        # Reruns after a previous successful migration replace marked blocks.
        for lang in ("en","el"):
            pattern=r"(?s)<!-- APPS_CATALOG_"+lang+r"_START -->.*?<!-- APPS_CATALOG_"+lang+r"_END -->"
            require(len(re.findall(pattern,s))==1,"Apps README markers unavailable")
            s=re.sub(pattern,lambda _:marked(lang,table(lang=="el")),s,count=1)
    else:raise RuntimeError("Unexpected Mobile Apps headings")
    if matches:
        for lang in ("en","el"):
            block=table(lang=="el")
            s=s.replace(block,marked(lang,block),1)
    old=r"(?s)<details>\s*<summary>APK's</summary>.*?</details>"
    s=re.sub(old,'<details>\n<summary>Apps</summary>\n\n[Apps downloads / Λήψεις εφαρμογών](Apps/README.md)\n\n</details>',s)
    s=s.replace("APK%27s/","Apps/").replace("`APK's/`","`Apps/`")
    path.write_text(s,encoding="utf-8")
def marked(lang,block):return f"<!-- APPS_CATALOG_{lang}_START -->\n{block}\n<!-- APPS_CATALOG_{lang}_END -->"
def text_attrs(en,gr):return f'data-en="{html.escape(en,quote=True)}" data-gr="{html.escape(gr,quote=True)}"'
def update_test(root,rows,version):
    path=root/"DedSec-Project-Website/android-apps-test.html";s=path.read_text(encoding="utf-8")
    h=lambda tag,en,gr:f"<{tag} {text_attrs(en,gr)}>{html.escape(en)}</{tag}>"
    parts=['<main><p class="kicker">TEST / Android · Linux</p>',h("h1","DedSec Apps — TEST Downloads","Εφαρμογές DedSec — Δοκιμαστικές λήψεις"),
      h("p","Permanent public downloads from the DedSec Project. Test builds are not full physical-device or feature-parity certification.","Μόνιμες δημόσιες λήψεις από το DedSec Project. Οι δοκιμαστικές εκδόσεις δεν πιστοποιούν πλήρη λειτουργία σε κάθε συσκευή."),
      f'<section class="card latest">{h("h2","Latest Launcher "+version,"Νέος Launcher "+version)}']
    launcher=next(a for a in rows if a["filename"].startswith("DedSec-Launcher-"))
    parts.append(f'<a class="primary" href="{html.escape(launcher["url"],quote=True)}" {text_attrs("Download ARM64 APK","Λήψη ARM64 APK")}>Download ARM64 APK</a></section>')
    descriptions={
      "ButSystem":("Local workspace and web tools","Τοπικός χώρος εργασίας και εργαλεία ιστού"),
      "Connections":("Trusted connection diagnostics","Διαγνωστικά έμπιστων συνδέσεων"),
      "Dead Man's Switch":("Configured local workflows; not safety-certified","Τοπικές ροές εργασίας· χωρίς πιστοποίηση ασφάλειας"),
      "DedSec's Server":("Local server utilities","Εργαλεία τοπικού διακομιστή"),
      "Devices Finder":("Authorized local network discovery","Εντοπισμός σε εξουσιοδοτημένα τοπικά δίκτυα"),
      "Digital Footprint Finder":("Public-source research","Έρευνα δημόσιων πηγών"),
      "Simple Websites Creator":("Local HTML authoring and preview","Δημιουργία και προεπισκόπηση HTML"),
      "DedSec's Network":("Network diagnostics","Διαγνωστικά δικτύου"),
      "Phone Specs":("Offline hardware and OS report","Τοπική αναφορά υλικού και λειτουργικού"),
    }
    for platform in ("Android","Linux"):
        parts.append(f'<section class="card"><details open><summary>{platform}</summary><div class="apk-grid">')
        for a in rows:
            if a["platform"]!=platform:continue
            desc=next((d for key,d in descriptions.items() if a["label"].startswith(key)),None)
            detail=h("p",*desc) if desc else ""
            parts.append(f'<article class="apk-card"><div class="apk-title"><strong>{html.escape(a["label"])}</strong></div>{detail}<p>{html.escape(a["filename"])} · {a["bytes"]/1000000:.2f} MB</p><a class="primary" href="{html.escape(a["url"],quote=True)}" {text_attrs("Download","Λήψη")}>Download</a><p><small>SHA-256: <code style="overflow-wrap:anywhere">{a["sha256"]}</code></small></p></article>')
        parts.append('</div></details></section>')
    parts+=['<section class="card">',h("p","Linux .deb packages share one amd64 runtime; install the matching runtime and app packages together. Linux TAR.GZ contains the executable and supporting files.","Τα πακέτα Linux .deb χρειάζονται το κοινό runtime amd64. Το TAR.GZ Linux περιέχει το εκτελέσιμο και τα βοηθητικά αρχεία."),
      '<a href="https://github.com/dedsec1121fk/DedSec-Project/tree/main/Apps">Apps · GitHub</a></section><footer><a href="index.html" class="home">DedSec Project TEST</a></footer></main>']
    s,count=re.subn(r"(?s)<main>.*?</main>",lambda _: "\n".join(parts),s,count=1);require(count==1,"TEST downloads page structure changed")
    s=s.replace("DedSec Android Apps — TEST preview","DedSec Apps — TEST preview").replace("DedSec Project Android Apps TEST preview","DedSec Project Apps TEST preview")
    s=re.sub(r'(<meta (?:name="description"|property="og:description") content=")[^"]*(">)',r'\1Verified TEST downloads for Android and Linux.\2',s)
    path.write_text(s,encoding="utf-8")
    for path in (root/"DedSec-Project-Website").rglob("*.html"):
        if path.name=="android-apps-test.html":continue
        s=path.read_text(encoding="utf-8")
        if "android-apps-test.html" not in s:continue
        changed=s.replace("Android Apps (TEST)","Apps (TEST)").replace("Εφαρμογές Android (TEST)","Εφαρμογές (TEST)")
        if changed!=s:path.write_text(changed,encoding="utf-8")
def commit(root,message):
    run("git","-C",str(root),"diff","--check")
    run("git","-C",str(root),"add","-A")
    if subprocess.run(["git","-C",str(root),"diff","--cached","--quiet"]).returncode:
        run("git","-C",str(root),"-c","user.name=DedSec Release","-c","user.email=actions@users.noreply.github.com","commit","-m",message)
        run("git","-C",str(root),"push","origin","main")
def main():
    # Exact, explicitly authorized distribution; never publish a newer unreviewed build.
    version="3.3.69"
    linux_version="0.2.3"
    # Never publish a partially built pair or an older release.
    launcher=latest("native-bilingual-android.yml")
    linux=latest("dedsec-desktop-windows-linux.yml")
    if launcher["conclusion"]!="success" or linux["conclusion"]!="success":
        print("Publication deferred: both latest Android and Linux jobs must finish successfully",flush=True)
        return
    run_id=launcher["id"]
    linux_id=linux["id"]
    production="dedsec1121fk/dedsec1121fk.github.io"
    lt=f"dedsec-launcher-v{version}-test-{run_id}"
    linux_tag=f"dedsec-desktop-linux-v{linux_version}-test-{linux_id}"
    passed(run_id,"Build DedSec Launcher and standalone Network (requested, main only)")
    passed(linux_id,"Build DedSec Desktop Linux (TEST only)")
    passed(46211145127,"Smoke Test Standalone DedSec Tools on Android")
    for evidence in (45165966758,45073984936,45167735824,45168638945):
        require(api(f"repos/{SOURCE}/actions/runs/{evidence}")["conclusion"]=="success",f"Prior standalone evidence missing: {evidence}")
    steps=[s for job in api(f"repos/{SOURCE}/actions/runs/{run_id}/jobs")["jobs"] for s in job["steps"]]
    for gate in ("Enforce successful full HOME validation","Install exact signed ARM64 release on Android 11 ARM-translating emulator","Publish verified private ARM64 TEST release"):
        require(any(s["name"]==gate and s["conclusion"]=="success" for s in steps),"Missing launcher release gate: "+gate)
    for repo in (PUBLIC,TEST,production):
        require(api("repos/"+repo).get("permissions",{}).get("push"),"Cross-repository write permission missing: "+repo)
    require(not api("repos/"+PUBLIC)["private"],"Download repository must be public")
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp);work=root/"assets";work.mkdir()
        rows=[checked_asset(lt,f"DedSec-Launcher-{version}-ARM64-test.apk","Android","DedSec Launcher "+version+" ARM64 TEST",work)]
        for name,label in zip(APK_NAMES,APK_LABELS):
            rows.append(checked_asset(APK_TAG,name,"Android",label+" — individual TEST",work))
        tools=Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0"
        for row in rows:
            run(str(tools/"apksigner"),"verify",str(work/row["filename"]))
            badge=output(str(tools/"aapt"),"dump","badging",str(work/row["filename"]))
            version_match=re.search(r"versionName='([^']+)'",badge)
            package_match=re.search(r"package: name='([^']+)'",badge)
            require(version_match and package_match,"Missing APK metadata "+row["filename"])
            row["version"]=version_match.group(1);row["packageName"]=package_match.group(1)
            if row["filename"].startswith("DedSec-Launcher-"):require(row["version"]==version and row["packageName"]=="com.dedsec.applauncher","Launcher metadata mismatch")
        rows.append(checked_asset(linux_tag,"DedSecDesktop-Linux.tar.gz","Linux","DedSec Desktop "+linux_version+" portable TEST",work))
        expected=["desktop-runtime","desktop","network","butsystem","connections","deadmansswitch","server","devices","footprint","webcreator","phonespecs","fk","transfer","survival"]
        for name in expected:
            file=f"dedsec-{name}_{linux_version}_"+("amd64" if name=="desktop-runtime" else "all")+".deb"
            row=checked_asset(linux_tag,file,"Linux","DedSec "+name.replace("-"," ").title()+" "+linux_version+" TEST",work)
            require(output("dpkg-deb","-f",str(work/file),"Version").strip()==linux_version,"Wrong DEB version "+file)
            rows.append(row)
        require(len(rows)==25,"Incomplete platform catalog")
        tag=f"apps-v{version}-test-{run_id}-{linux_id}"
        for a in rows:a["url"]=f"https://github.com/{PUBLIC}/releases/download/{tag}/{a['filename']}"
        checksum=work/"SHA256SUMS.txt";checksum.write_text("".join(f"{a['sha256']}  {a['filename']}\n" for a in rows))
        run("gh","auth","setup-git")
        site=root/"test";main_site=root/"production"
        run("git","clone","--depth","1","--branch","main",f"https://github.com/{TEST}.git",str(site))
        run("git","clone","--depth","1","--branch","main",f"https://github.com/{production}.git",str(main_site))
        update_test(site,rows,version)
        page=Path("DedSec-Project-Website/android-apps-test.html")
        index=Path("DedSec-Project-Website/index.html")
        test_html=(site/page).read_text(encoding="utf-8")
        require(all(a["url"] in test_html for a in rows),"TEST page missing download")
        require("actions/runs/" not in test_html.split("<main>",1)[1].split("</main>",1)[0],"Expired workflow links retained")
        # Promote only the download page and its navigation, not unrelated TEST changes.
        prod_page=page.with_name("apps.html")
        prod_html=test_html.replace("https://ded-sec.space/Test/DedSec-Project-Website/","https://ded-sec.space/DedSec-Project-Website/").replace("android-apps-test.html","apps.html").replace("DedSec Project TEST</a>","DedSec Project</a>")
        (main_site/prod_page).write_text(prod_html,encoding="utf-8")
        prod_index=(main_site/index).read_text(encoding="utf-8")
        if 'href="apps.html"' not in prod_index:
            link='<a href="apps.html" data-en="Apps — Downloads" data-gr="Εφαρμογές — Λήψεις">Apps — Downloads</a>'
            anchor='<footer class="merged-footer" id="site-footer"><div class="footer-buttons">'
            require(prod_index.count(anchor)==1,"Production navigation anchor changed")
            prod_index=prod_index.replace(anchor,anchor+link,1)
            (main_site/index).write_text(prod_index,encoding="utf-8")
        require(all(a["url"] in prod_html for a in rows),"Production page missing download")
        run("git","-C",str(site),"diff","--check");run("git","-C",str(main_site),"diff","--check")
        existing=subprocess.run(["gh","release","view",tag,"--repo",PUBLIC],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode==0
        if not existing:
            run("gh","release","create",tag,*[str(work/a["filename"]) for a in rows],str(checksum),"--repo",PUBLIC,"--draft","--prerelease","--title",f"DedSec Apps {version} / Linux {linux_version} TEST","--notes","Verified TEST distribution. Physical device and Mint desktop testing remain outstanding. Independent APK versions and signatures preserved.")
        rel=release(PUBLIC,tag)
        for a in rows:
            asset=find_asset(rel,a["filename"])
            require(asset["size"]==a["bytes"] and asset["digest"]=="sha256:"+a["sha256"],"Public asset mismatch: "+a["filename"])
        sums=find_asset(rel,"SHA256SUMS.txt")
        require(sums["size"]==checksum.stat().st_size and sums["digest"]=="sha256:"+digest(checksum),"Checksum asset mismatch")
        require(latest("native-bilingual-android.yml")["id"]==run_id and latest("dedsec-desktop-windows-linux.yml")["id"]==linux_id,"Newer build requested; do not promote obsolete downloads")
        if rel["draft"]:run("gh","release","edit",tag,"--repo",PUBLIC,"--draft=false","--prerelease","--latest=false")
        # Unauthenticated requests must reach every published download before either site changes.
        import urllib.request
        for a in rows:
            request=urllib.request.Request(a["url"],method="HEAD",headers={"User-Agent":"DedSec-release-verifier/1.0"})
            with urllib.request.urlopen(request,timeout=60) as response:
                require(response.status==200 and int(response.headers.get("Content-Length","0"))==a["bytes"],"Public download unavailable: "+a["filename"])
        manifest={"schema":1,"channel":"test","launcherVersion":version,"linuxVersion":linux_version,"releaseTag":tag,"assets":rows}
        (site/page.with_name("apps-downloads.json")).write_text(json.dumps(manifest,indent=2)+"\n")
        (main_site/page.with_name("apps-downloads.json")).write_text(json.dumps(manifest,indent=2)+"\n")
        commit(site,"Update TEST Android and Linux download catalog")
        # Verify pushed TEST content before promoting production.
        run("git","-C",str(site),"fetch","origin","main")
        require(output("git","-C",str(site),"rev-parse","HEAD").strip()==output("git","-C",str(site),"rev-parse","origin/main").strip(),"TEST push not verified")
        require(output("git","-C",str(site),"show",f"origin/main:{page.as_posix()}")==test_html,"TEST remote page mismatch")
        print("Verified TEST website catalog:",tag,flush=True)
        commit(main_site,"Promote verified Android and Linux downloads from TEST")
        run("git","-C",str(main_site),"fetch","origin","main")
        require(output("git","-C",str(main_site),"rev-parse","HEAD").strip()==output("git","-C",str(main_site),"rev-parse","origin/main").strip(),"Production push not verified")
        require(output("git","-C",str(main_site),"show",f"origin/main:{prod_page.as_posix()}")==prod_html,"Production remote page mismatch")
        print("Verified production website repository:",tag,flush=True)
if __name__=="__main__":main()
