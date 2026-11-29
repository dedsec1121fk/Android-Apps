#!/usr/bin/env python3
"""Publish one verified TEST distribution, never a stable APK channel.
Run only from the requested main workflow after all selected builds succeeded.
GH_TOKEN is the owner's narrowly scoped cross-repository publication credential.
"""
import hashlib, html, json, os, re, subprocess, tempfile
from pathlib import Path

SOURCE="dedsec1121fk/Android-Apps"
PUBLIC="dedsec1121fk/DedSec"
TEST="dedsec1121fk/Test"
APK_TAG="dedsec-android-apps-v3.3.12-test"
LINUX_TAG="dedsec-desktop-linux-v0.2.0-test-46155575746"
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
        for platform in ("Android","Windows","Linux"):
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
    parts=['<main><p class="kicker">TEST / Android · Windows · Linux</p>',h("h1","DedSec Apps — TEST Downloads","Εφαρμογές DedSec — Δοκιμαστικές λήψεις"),
      h("p","Permanent public downloads from the DedSec Project. Test builds are not full physical-device or feature-parity certification.","Μόνιμες δημόσιες λήψεις από το DedSec Project. Οι δοκιμαστικές εκδόσεις δεν πιστοποιούν πλήρη λειτουργία σε κάθε συσκευή."),
      f'<section class="card latest">{h("h2","Latest Launcher "+version,"Νέος Launcher "+version)}']
    launcher=next(a for a in rows if a["filename"].startswith("DedSec-Launcher-"))
    parts.append(f'<a class="primary" href="{html.escape(launcher["url"],quote=True)}" {text_attrs("Download ARM64 APK","Λήψη ARM64 APK")}>Download ARM64 APK</a></section>')
    for platform in ("Android","Windows","Linux"):
        parts.append(f'<section class="card"><details open><summary>{platform}</summary><div class="apk-grid">')
        for a in rows:
            if a["platform"]!=platform:continue
            parts.append(f'<article class="apk-card"><div class="apk-title"><strong>{html.escape(a["label"])}</strong></div><p>{html.escape(a["filename"])} · {a["bytes"]/1000000:.2f} MB</p><a class="primary" href="{html.escape(a["url"],quote=True)}" {text_attrs("Download","Λήψη")}>Download</a><p><small>SHA-256: <code style="overflow-wrap:anywhere">{a["sha256"]}</code></small></p></article>')
        parts.append('</div></details></section>')
    parts+=['<section class="card">',h("p","Linux .deb packages share one amd64 runtime; install the matching runtime and app packages together. Windows ZIP and Linux TAR.GZ contain the executable and supporting files.","Τα πακέτα Linux .deb χρειάζονται το κοινό runtime amd64. Τα ZIP Windows και TAR.GZ Linux περιέχουν το εκτελέσιμο και τα βοηθητικά αρχεία."),
      '<a href="https://github.com/dedsec1121fk/DedSec/tree/main/Apps">Apps · GitHub</a></section><footer><a href="index.html" class="home">DedSec Project TEST</a></footer></main>']
    s,count=re.subn(r"(?s)<main>.*?</main>",lambda _: "\n".join(parts),s,count=1);require(count==1,"TEST downloads page structure changed")
    s=s.replace("DedSec Android Apps — TEST preview","DedSec Apps — TEST preview").replace("DedSec Project Android Apps TEST preview","DedSec Project Apps TEST preview")
    s=re.sub(r'(<meta (?:name="description"|property="og:description") content=")[^"]*(">)',r'\1Verified TEST downloads for Android, Windows and Linux.\2',s)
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
    version=re.search(r'versionName\s+"([0-9]+\.[0-9]+\.[0-9]+)"',Path("Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/build.gradle").read_text()).group(1)
    # This explicit request is limited to 3.3.58; future versions need a new reviewed distribution request.
    if version!="3.3.58":print("Distribution request not for this version");return
    launcher=latest("native-bilingual-android.yml")
    windows=latest("dedsec-desktop-windows-linux.yml")
    if launcher["conclusion"]!="success" or windows["conclusion"]!="success" or "windows-desktop-only" not in windows["display_title"]:
        print("Publication deferred: latest requested launcher and Windows runs must both succeed.");return
    run_id=launcher["id"];win_id=windows["id"]
    passed(run_id,"Build DedSec Launcher and standalone Network (requested, main only)")
    passed(win_id,"Build DedSec Desktop Windows and Linux (manual, TEST only)")
    passed(46155575746,"Build DedSec Desktop Windows and Linux (manual, TEST only)")
    passed(46211145127,"Smoke Test Standalone DedSec Tools on Android")
    # The nine separate APKs already have their own immutable release/signatures.
    # Confirm the older combined release's underlying successful build too.
    for evidence in (45165966758,45073984936,45167735824,45168638945):
        require(api(f"repos/{SOURCE}/actions/runs/{evidence}")["conclusion"]=="success",f"Prior standalone distribution evidence did not pass: {evidence}")
    steps=[s for job in api(f"repos/{SOURCE}/actions/runs/{run_id}/jobs")["jobs"] for s in job["steps"]]
    for gate in ("Enforce successful full HOME validation","Enforce exact signed ARM64 install evidence","Publish verified private ARM64 TEST release"):
        require(any(s["name"]==gate and s["conclusion"]=="success" for s in steps),"Missing launcher release gate: "+gate)
    for repo in (PUBLIC,TEST):
        require(api("repos/"+repo).get("permissions",{}).get("push"),"Cross-repository write permission missing: "+repo)
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp);work=root/"assets";work.mkdir()
        lt=f"dedsec-launcher-v{version}-test-{run_id}";wt=f"dedsec-desktop-windows-v0.2.0-test-{win_id}"
        rows=[checked_asset(lt,f"DedSec-Launcher-{version}-ARM64-test.apk","Android","DedSec Launcher "+version+" ARM64 TEST",work)]
        for name,label in zip(APK_NAMES,APK_LABELS):
            row=checked_asset(APK_TAG,name,"Android",label+" — individual TEST",work)
            local=Path("APPS")/Path(name).stem/name
            if local.is_file():require(digest(local)==row["sha256"],"Standalone APK changed since verified release: "+name)
            rows.append(row)
        tools=Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0"
        for row in rows:
            run(str(tools/"apksigner"),"verify",str(work/row["filename"]))
            badge=output(str(tools/"aapt"),"dump","badging",str(work/row["filename"]))
            version_match=re.search(r"versionName='([^']+)'",badge)
            package_match=re.search(r"package: name='([^']+)'",badge)
            require(version_match and package_match,"Missing APK metadata "+row["filename"])
            row["version"]=version_match.group(1);row["packageName"]=package_match.group(1)
            if row["filename"].startswith("DedSec-Launcher-"):require(row["version"]==version and row["packageName"]=="com.dedsec.applauncher","Launcher metadata mismatch")
        rows.append(checked_asset(wt,"DedSecDesktop-Windows.zip","Windows","DedSec Desktop 0.2.0 TEST",work))
        rows.append(checked_asset(LINUX_TAG,"DedSecDesktop-Linux.tar.gz","Linux","DedSec Desktop 0.2.0 TEST",work))
        linux=release(SOURCE,LINUX_TAG)
        expected=["desktop-runtime","desktop","network","butsystem","connections","deadmansswitch","server","devices","footprint","webcreator","phonespecs","fk","transfer"]
        for name in expected:
            file=f"dedsec-{name}_0.2.0_"+("amd64" if name=="desktop-runtime" else "all")+".deb"
            rows.append(checked_asset(LINUX_TAG,file,"Linux","DedSec "+name.replace("-"," ").title()+" 0.2.0 TEST",work))
        tag=f"apps-v{version}-test-{run_id}-{win_id}"
        for a in rows:a["url"]=f"https://github.com/{PUBLIC}/releases/download/{tag}/{a['filename']}"
        checksum=work/"SHA256SUMS.txt";checksum.write_text("".join(f"{a['sha256']}  {a['filename']}\n" for a in rows))
        # Ensure catalogs can be generated before any release is made public.
        run("gh","auth","setup-git")
        project=root/"project";site=root/"test"
        run("git","clone","--depth","1","--branch","main",f"https://github.com/{PUBLIC}.git",str(project))
        run("git","clone","--depth","1","--branch","main",f"https://github.com/{TEST}.git",str(site))
        old=project/"APK's";apps=project/"Apps"
        if old.exists():
            require(not apps.exists(),"Both old and new Apps folders exist")
            run("git","mv","APK's","Apps",cwd=project)
        apps.mkdir(exist_ok=True)
        manifest={"schema":1,"channel":"test","launcherVersion":version,"launcherRun":run_id,"windowsRun":win_id,"linuxRun":46155575746,"releaseTag":tag,"assets":rows}
        (apps/"downloads.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
        header="# Apps — Android, Windows and Linux\n\nVerified TEST packages, not production-certified releases. Physical-device and full feature parity remain unverified.\n"
        sections=[header]
        for platform in ("Android","Windows","Linux"):
            d=apps/platform;d.mkdir(exist_ok=True)
            lines=[f"# {platform} TEST downloads\n"]
            for a in rows:
                if a["platform"]==platform:lines.append(f"- [{a['label']} — {a['filename']}]({a['url']}) · {a['bytes']} bytes · SHA-256 `{a['sha256']}`")
            (d/"README.md").write_text("\n".join(lines)+"\n",encoding="utf-8")
            sections.append(f"<details>\n<summary>{platform}</summary>\n\n[All {platform} downloads]({platform}/README.md)\n\n</details>")
        sections.append(f"\n[Release checksums](https://github.com/{PUBLIC}/releases/download/{tag}/SHA256SUMS.txt)\n")
        (apps/"README.md").write_text("\n\n".join(sections),encoding="utf-8")
        update_readme(project,rows);update_test(site,rows,version)
        run("git","-C",str(project),"diff","--check");run("git","-C",str(site),"diff","--check")
        # Draft until every remote asset matches the original size and digest.
        existing=subprocess.run(["gh","release","view",tag,"--repo",PUBLIC],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode==0
        if not existing:
            run("gh","release","create",tag,*[str(work/a["filename"]) for a in rows],str(checksum),"--repo",PUBLIC,"--draft","--prerelease","--title",f"DedSec Apps {version} TEST","--notes","Verified TEST distribution. Independent platform versions and signing identities preserved. No stable updater publication.")
        rel=release(PUBLIC,tag)
        for a in rows:
            asset=find_asset(rel,a["filename"])
            require(asset["size"]==a["bytes"] and asset["digest"]=="sha256:"+a["sha256"],"Public upload does not match original: "+a["filename"])
        sums=find_asset(rel,"SHA256SUMS.txt")
        require(sums["size"]==checksum.stat().st_size and sums["digest"]=="sha256:"+digest(checksum),"Public checksum asset mismatch")
        require(latest("native-bilingual-android.yml")["id"]==run_id and latest("dedsec-desktop-windows-linux.yml")["id"]==win_id,"A newer build was requested during upload; do not publish obsolete assets")
        if rel["draft"]:run("gh","release","edit",tag,"--repo",PUBLIC,"--draft=false","--prerelease","--latest=false")
        commit(project,"Distribute verified Android and desktop TEST apps in Apps catalog")
        commit(site,"Update TEST Apps category and verified public downloads")
        print("Verified public release and both catalogs:",tag)
        # Build a fresh export after the public folder and links exist. Never
        # include release binaries in the APK itself or nest it in its own ZIP.
        final=work/"Save-DedSec-Project.zip"
        sums=work/"Save-DedSec-Project.zip.sha256"
        current=release(PUBLIC,tag)
        if any(a["name"]==final.name for a in current["assets"]):
            for p in (final,sums):run("gh","release","download",tag,"--repo",PUBLIC,"--pattern",p.name,"--dir",str(work))
        else:
            subprocess.run(["python3",".github/scripts/prepare-preservation-archive.py"],check=True)
            archive=Path("Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets/save_dedsec_project.zip")
            archive.rename(final)
            sums.write_text(digest(final)+"  "+final.name+"\n")
            run("gh","release","upload",tag,str(final),str(sums),"--repo",PUBLIC)
        current=release(PUBLIC,tag)
        require(sums.read_text().split()[0]==digest(final),"Preservation checksum mismatch")
        for p in (final,sums):
            a=find_asset(current,p.name)
            require(a["size"]==p.stat().st_size and a["digest"]=="sha256:"+digest(p),"Public preservation export digest mismatch")
        print("Verified standalone preservation ZIP:",final.stat().st_size)
        run("gh","workflow","run","internet-archive.yml","--repo","dedsec1121fk/Save-DedSec-Project","-f","group=dedsec-project")
        print("Preservation workflow dispatched; archive completion must be verified independently.")
if __name__=="__main__":main()
