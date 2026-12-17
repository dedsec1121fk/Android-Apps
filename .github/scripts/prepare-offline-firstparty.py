#!/usr/bin/env python3
"""Package pinned-at-build public website and Offline Survival source snapshots.
No credentials, private repositories, or external APKs are embedded.
"""
from pathlib import Path
import io
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
import urllib.request
import zipfile
import re

ROOT = Path(__file__).resolve().parents[2]
DEST = ROOT / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/assets"
MAX_ARCHIVE = 240 * 1024 * 1024
REPOSITORIES = {
    "website": "dedsec1121fk.github.io",
    "survival": "Offline-Survival-Project",
}

def revision(name):
    # Git's public ref advertisement is not the REST API's anonymous quota.
    # Resolve the exact commit first and still download only that immutable SHA.
    if name not in REPOSITORIES.values():raise ValueError("Unknown first-party repository")
    url=f"https://github.com/dedsec1121fk/{name}.git"
    result=subprocess.run(["git","ls-remote","--exit-code",url,"refs/heads/main"],
                          check=True,capture_output=True,text=True,timeout=45)
    refs=result.stdout.strip().splitlines()
    if len(refs)!=1:raise RuntimeError("Unexpected public revision response")
    sha,ref=refs[0].split()
    if ref!="refs/heads/main" or not re.fullmatch(r"[a-f0-9]{40}",sha):
        raise RuntimeError("Invalid public source revision")
    print("[OFFLINE SOURCE]",name,sha,flush=True)
    return sha

def git_blob(file):
    raw=file.read_bytes()
    return hashlib.sha1(("blob "+str(len(raw))+"\0").encode()+raw).hexdigest()

def fetch(name, directory, sha):
    url = f"https://codeload.github.com/dedsec1121fk/{name}/zip/{sha}"
    request = urllib.request.Request(url, headers={"User-Agent": "DedSec-Android-offline-build"})
    with urllib.request.urlopen(request, timeout=100) as response:
        data = response.read(MAX_ARCHIVE + 1)
    if len(data) > MAX_ARCHIVE:
        raise RuntimeError(f"Repository archive too large: {name}")
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        for member in archive.infolist():
            parts = Path(member.filename).parts
            if len(parts) < 2 or member.is_dir():
                continue
            relative = Path(*parts[1:])
            if relative.is_absolute() or ".." in relative.parts:
                raise RuntimeError("Invalid archive entry")
            target = directory / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(member) as source, target.open("wb") as output:
                shutil.copyfileobj(source, output)
    return directory

# Modify only the disposable OFFLINE APK source and output directories,
# never the production website repository or deployed website.
ZYXEN_CREDIT = re.compile(
    rb'<p\b[^>]*>\s*<strong\b[^>]*\bdata-en=["\']Help By:["\'][^>]*>'
    rb'[^<]*</strong>\s*zyxen\.gr\s+Systems\s+Engineered\s*</p>',
    re.IGNORECASE,
)
LEGACY_AUDIT_LINE = re.compile(
    rb'(?m)^- Credits include .*?zyxen\.gr\s+Systems\s+Engineered.*(?:\r?\n|$)',
    re.IGNORECASE,
)
ENGLISH_METADATA_CREDIT = re.compile(
    rb'Help\s+By:?\s+zyxen\.gr\s+Systems\s+Engineered',
    re.IGNORECASE,
)
GREEK_METADATA_CREDITS = (
    "Βοήθεια zyxen.gr Systems Engineered".encode("utf-8"),
    "Βοήθεια από: zyxen.gr Systems Engineered".encode("utf-8"),
)

def sanitize_offline_credits(root: Path) -> None:
    """Remove the obsolete helper credit from pages AND generated search/LLM text.

    Run on fetched website SOURCE before generators run, and on the portable
    PUBLICATION afterwards. This ensures regenerated search indexes cannot
    reintroduce a credit that was removed from the displayed HTML.
    """
    pages = sorted(root.rglob("contact-credits.html"))
    if len(pages) < 2:
        raise RuntimeError("Both English and Greek offline Credits pages must be present")
    removed = 0
    touched = 0
    for page in pages:
        raw = page.read_bytes()
        clean, count = ZYXEN_CREDIT.subn(b"", raw)
        removed += count
        if b"zyxen" in clean.lower():
            raise RuntimeError(f"Unrecognized Zyxen reference in offline credit page: {page}")
        if clean != raw:
            page.write_bytes(clean)
            touched += 1

    # The production website publishes derived keyword indexes and LLM guides
    # containing copies of the now-removed credit. Sanitize only the temporary
    # APK snapshot, preserving the names and links of all other contributors.
    for file in root.rglob("*"):
        if not file.is_file() or file.suffix.lower() not in {
            ".html", ".htm", ".json", ".js", ".md", ".txt"
        }:
            continue
        raw = file.read_bytes()
        if b"zyxen" not in raw.lower():
            continue
        clean = LEGACY_AUDIT_LINE.sub(b"", raw)
        clean = ENGLISH_METADATA_CREDIT.sub(b"", clean)
        for phrase in GREEK_METADATA_CREDITS:
            clean = clean.replace(phrase, b"")
        if b"zyxen" in clean.lower():
            raise RuntimeError(f"Unrecognized Zyxen reference in offline APK content: {file}")
        if clean != raw:
            file.write_bytes(clean)
            touched += 1
    print(f"[OFFLINE CREDITS] {root.name}: removed {removed} visible helper entries, "
          f"sanitized {touched} offline files; production source unchanged", flush=True)

def adapt_offline_boot(publish):
    boot=publish/"assets/boot.js"
    source=boot.read_text(encoding="utf-8")
    # This WebView already serves all resources from a local ZIP. It has no
    # network service-worker origin and must never wait for PWA warming.
    anchor="if(!published){state.cache={ratio:1,status:'source'};return;}"
    if anchor not in source:raise RuntimeError("Website boot contract changed")
    source=source.replace(anchor,"if(location.hostname==='dedsec.offline'){state.cache={ratio:1,status:'embedded-zip'};return;}\n  "+anchor,1)
    source=source.replace("function failure(reason){if(done||failed)return;","function failure(reason){if(done||failed)return;if(location.hostname==='dedsec.offline'){state.errors.push(reason);dismiss('degraded');return;}",1)
    source=source.replace("if(root.dataset.accountEmbedded==='true')","if(location.hostname==='dedsec.offline')foreground=false;\nif(root.dataset.accountEmbedded==='true')",1)
    boot.write_text(source,encoding="utf-8")
    if "embedded-zip" not in boot.read_text():raise RuntimeError("Offline boot adaptation failed")
    print("[OFFLINE] Embedded startup bypasses PWA warming; normal browser boot untouched")

def adapt_survival_layout(root):
    """Apply only the responsive interaction repair to the original web UI."""
    web=root/"web"
    index=web/"index.html"
    markup=index.read_text(encoding="utf-8")
    start=markup.index('      <div class="card hero">')
    end=markup.index('      <div class="card panel-pad"',start)
    markup=markup[:start]+'''      <div class="card hero"><div class="quick">
      <button onclick="go('search')" data-t="searchAll">Search everything</button>
      <button onclick="go('emergency')" data-t="emergencyNow">Emergency quick access</button>
      <button onclick="go('library')" data-t="library">Library</button>
      </div></div>
'''+markup[end:]
    stats=markup.index('      <div class="grid stats">')
    hero=markup.index('      <div class="card hero">',stats)
    after=markup.index('      <div class="card panel-pad"',hero)
    markup=markup[:stats]+markup[hero:after]+markup[stats:hero]+markup[after:]
    index.write_text(markup,encoding="utf-8")
    css=web/"styles.css"
    original=css.read_text(encoding="utf-8")
    if ".sidebar" not in original or ".mobile-nav" not in original or ".searchbox" not in original:
        raise RuntimeError("Survival layout contract changed")
    css.write_text(original+"""
/* DedSec packaged layout: navigation and content own separate scroll regions. */
@media screen {
  html,body{height:100%;margin:0;overflow:hidden;scroll-behavior:auto}
  body{display:flex;flex-direction:column;height:100vh;height:100dvh}
  .shell{flex:1 1 auto;min-height:0;height:auto;overflow:hidden;align-items:stretch}
  .sidebar{position:relative;top:auto;height:auto;min-height:0;min-width:0;max-width:100%;overflow:hidden;display:flex;flex-direction:column}
  .sidebar .nav{min-width:0;min-height:0;overflow-x:hidden;overflow-y:auto;overscroll-behavior:contain}
  .sidebar .nav button{min-width:0}
  .sidebar .nav button span{min-width:0;overflow-wrap:anywhere}
  .main{min-width:0;min-height:0;max-width:100%;overflow:auto;scroll-behavior:auto;overflow-wrap:anywhere}
  .searchbox{position:relative;top:auto;z-index:auto}
}
@media screen and (min-width:761px){
  .shell{display:grid;grid-template-columns:250px minmax(0,1fr)}
  .mobile-nav{display:none}
}
@media screen and (max-width:760px){
  .shell{display:flex;flex-direction:column}
  .sidebar{display:none}
  .main{flex:1 1 auto;padding-bottom:24px}
  .mobile-nav{position:relative;inset:auto;width:100%;max-width:100vw;box-sizing:border-box;border-radius:14px 14px 0 0;flex:none;overflow-x:auto;overflow-y:hidden;scroll-snap-type:none;padding-bottom:calc(7px + env(safe-area-inset-bottom,0px))}
  .searchbox{flex-wrap:wrap}
  .searchbox input{flex:1 1 130px}
}
@media print{html,body,.shell,.main{height:auto;overflow:visible}}
""",encoding="utf-8")
    app=web/"app.js"
    script=app.read_text(encoding="utf-8")
    anchor="window.scrollTo({top:0});"
    if anchor not in script:raise RuntimeError("Survival navigation scroll contract changed")
    script=script.replace(anchor,"var pane=document.querySelector('.main');if(pane)pane.scrollTop=0;window.scrollTo(0,0);",1)
    # Rebuilding the navigation buttons should not reset horizontal or vertical scroll.
    anchor="function nav(){"
    if anchor not in script:raise RuntimeError("Survival navigation renderer changed")
    script=script.replace(anchor,anchor+"var desktopScroll=$('#desktopNav').scrollTop,mobileScroll=$('#mobileNav').scrollLeft;",1)
    anchor="$('[data-go]').forEach(b=>b.onclick=()=>go(b.dataset.go));}"
    if anchor not in script:raise RuntimeError("Survival navigation binding changed")
    script=script.replace(anchor,"$('[data-go]').forEach(b=>b.onclick=()=>go(b.dataset.go));$('#desktopNav').scrollTop=desktopScroll;$('#mobileNav').scrollLeft=mobileScroll;}",1)
    app.write_text(script,encoding="utf-8")
    print("[OFFLINE SURVIVAL] Responsive navigation/content scroll repair applied",flush=True)

def adapt_survival_web(root):
    """Keep original scripts and global bindings; normalize syntax for older Android WebView."""
    web=root/"web"
    scripts=("app.js","field-operations.js","continuity-operations.js","resilience-operations.js","decision-support.js","knowledge-atlas.js")
    for name in scripts:
        file=web/name
        original=file.read_text(encoding="utf-8")
        if name=="app.js":
            anchor="function showRecord(r){"
            if anchor not in original:raise RuntimeError("Survival record renderer changed")
            original=original.replace(anchor,r"""function showRecord(source){
    const r=Object.assign({},source);
    const normalize=value=>String(value||'').trim().toLowerCase().replace(/\s+/g,' ');
    const steps=Array.isArray(r.steps)?r.steps.filter(x=>typeof x==='string').map(normalize):[];
    const content=normalize(r.content);
    const plain=content.replace(/^(working sequence|action sequence|core sequence|ακολουθία εφαρμογής):\s*/,'');
    if(steps.length&&plain===steps.join(' '))delete r.content;
    const short=normalize(r.short_term);
    if(steps.some(step=>step.length>20&&(short===step||
      (/^(for the first operating cycle of |στον πρώτο κύκλο εφαρμογής του θέματος )/.test(short)&&short.endsWith(step)))))delete r.short_term;
""",1)
            # Present direct instructions before the source record's extended metadata.
            record_order="'summary','_detail','content','urgency','priority','materials','steps','warnings'"
            if record_order not in original:raise RuntimeError("Survival record field order changed")
            original=original.replace(record_order,"'summary','warnings','steps','materials','content','_detail','urgency','priority'",1)
            # The APK already bundles all local assets. A service worker may
            # otherwise cache an incompatible or stale application shell.
            anchor="async function registerOfflineShell(){"
            if anchor not in original:raise RuntimeError("Survival offline shell contract changed")
            original=original.replace(anchor,anchor+"return false;",1)
            original=original.replace("localStorage.getItem('osp-lang')||'en'","(function(){try{return localStorage.getItem('osp-lang')||'en'}catch(e){return 'en'}})()",1)
            # APIs introduced after Android 8's WebView; leave original semantics intact.
            original="""if(!String.prototype.replaceAll){Object.defineProperty(String.prototype,'replaceAll',{value:function(search,replacement){if(search instanceof RegExp){if(!search.global)throw new TypeError('replaceAll requires a global RegExp');return this.replace(search,replacement)}return this.split(String(search)).join(String(replacement))},configurable:true,writable:true})}
if(!Object.fromEntries){Object.fromEntries=function(entries){var out={};for(var pair of entries){Object.defineProperty(out,pair[0],{value:pair[1],writable:true,enumerable:true,configurable:true})}return out}}
if(!Array.prototype.at){Object.defineProperty(Array.prototype,'at',{value:function(index){index=Math.trunc(Number(index)||0);if(index<0)index+=this.length;return index<0||index>=this.length?undefined:this[index]},configurable:true,writable:true})}
if(!Array.prototype.flatMap){Object.defineProperty(Array.prototype,'flatMap',{value:function(fn,ctx){var out=[];this.forEach(function(item,i,array){var mapped=fn.call(ctx,item,i,array);if(Array.isArray(mapped))mapped.forEach(function(v){out.push(v)});else out.push(mapped)});return out},configurable:true,writable:true})}
if(!String.prototype.matchAll){Object.defineProperty(String.prototype,'matchAll',{value:function(regexp){if(regexp instanceof RegExp&&!regexp.global)throw new TypeError('matchAll requires global RegExp');var re=regexp instanceof RegExp?new RegExp(regexp.source,regexp.flags):new RegExp(regexp,'g');re.lastIndex=regexp instanceof RegExp?regexp.lastIndex:0;var matches=[],m;while((m=re.exec(String(this)))!==null){matches.push(m);if(m[0]==='')re.lastIndex++}return matches},configurable:true,writable:true})}
if(window.Blob&&!Blob.prototype.text){Blob.prototype.text=function(){var blob=this;return new Promise(function(resolve,reject){var reader=new FileReader();reader.onload=function(){resolve(reader.result)};reader.onerror=function(){reject(reader.error)};reader.readAsText(blob)})}}

"""+original
        if name==scripts[-1]:
            original+="\nwindow.__dedsecSurvivalScriptsLoaded=true;\n"
        source=file.with_name(name+".source")
        source.write_text(original,encoding="utf-8")
        # No bundling, IIFE or module format: the original extension scripts
        # intentionally use the base script's shared global scope.
        subprocess.run(["npx","--yes","--package=esbuild@0.25.12","esbuild",str(source),
                        "--loader:.source=js","--target=chrome65","--charset=utf8","--outfile="+str(file)],check=True,timeout=120)
        source.unlink()
    print("[OFFLINE SURVIVAL] Original web scripts adapted for Android WebView; database and Python source unchanged",flush=True)

def pack(source, output):
    files = 0
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as bundle:
        for file in sorted(source.rglob("*")):
            if not file.is_file() or ".git" in file.relative_to(source).parts:
                continue
            relative = file.relative_to(source)
            bundle.write(file, relative.as_posix())
            files += 1
    if files < 3:
        raise RuntimeError("Incomplete offline content package")
    print(f"[OFFLINE CONTENT] {output.name}: {files} files, {output.stat().st_size} bytes")

def offline_search_index(publish):
    """Build the public static page index; bound actual encoded bytes."""
    import html
    rows=[]
    for page in sorted(publish.rglob("*.html")):
        rel=page.relative_to(publish).as_posix()
        if not re.fullmatch(r"[A-Za-z0-9_./-]{1,240}\.html?",rel):continue
        if any(part.lower() in {"account","accounts","admin","login","register","profile","dashboard","forum"} for part in page.relative_to(publish).parts):continue
        if re.search(r"(?i)(?:^|[/_-])(account|login|register|profile|password|admin|forum)(?:[/_.-]|$)",rel):continue
        if page.stat().st_size>2*1024*1024:continue
        markup=page.read_text(encoding="utf-8",errors="replace")
        match=re.search(r"(?is)<h1\b[^>]*>(.*?)</h1>",markup) or re.search(r"(?is)<title\b[^>]*>(.*?)</title>",markup)
        if not match:continue
        title=" ".join(html.unescape(re.sub(r"<[^>]*>"," ",match.group(1))).split())[:180]
        if title:rows.append({"title":title,"path":rel})
    index=json.dumps(rows,ensure_ascii=False,separators=(",",":")).encode("utf-8")
    if not rows or len(rows)>5000 or len(index)>1024*1024:
        raise RuntimeError(f"Offline search index invalid: {len(rows)} entries, {len(index)} bytes")
    return index,len(rows)

def test_offline_search_index():
    with tempfile.TemporaryDirectory(prefix="offline-search-fixture-") as directory:
        root=Path(directory)
        fixtures={
            "en/lesson-1.html":"<html><title>Fallback</title><h1>English &amp; lesson</h1></html>",
            "el/lesson-1.html":"<html><title>Ελληνικό μάθημα</title></html>",
            "en/account.html":"<h1>Private account</h1>",
            "admin/index.html":"<title>Private admin</title>",
            "en/no-heading.html":"<p>No heading</p>",
        }
        for name,markup in fixtures.items():
            dest=root/name
            dest.parent.mkdir(parents=True,exist_ok=True)
            dest.write_text(markup,encoding="utf-8")
        payload,count=offline_search_index(root)
        assert count==2 and json.loads(payload)==[
            {"title":"Ελληνικό μάθημα","path":"el/lesson-1.html"},
            {"title":"English & lesson","path":"en/lesson-1.html"},
        ],"Offline search extraction or exclusion failed"
    print("[PASS] Offline search index bilingual extraction and private path exclusion",flush=True)

def main():
    test_offline_search_index()
    DEST.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="dedsec-android-content-") as temp:
        scratch = Path(temp)
        website_revision=revision(REPOSITORIES["website"])
        website = fetch(REPOSITORIES["website"], scratch / "website", website_revision)
        sanitize_offline_credits(website / "DedSec-Project-Website")
        publish = website / ".offline-publish"
        subprocess.run(["python3", "scripts/build_portable_site.py", "--target", "main",
                        "--output", str(publish)], cwd=website, check=True, timeout=300)
        if not (publish / "index.html").is_file():
            raise RuntimeError("Website publication lacks index.html")
        sanitize_offline_credits(publish)
        adapt_offline_boot(publish)
        # Offline content is intentionally sanitized, so record the live site's
        # startup manifest version independently instead of comparing altered hashes.
        live_version=""
        try:
            request=urllib.request.Request("https://ded-sec.space/startup-manifest.json",headers={"User-Agent":"DedSec-Android-offline-build","Cache-Control":"no-cache"})
            with urllib.request.urlopen(request,timeout=15) as response:
                candidate=json.loads(response.read(2*1024*1024)).get("version","")
            if re.fullmatch(r"[a-f0-9]{24}",candidate):live_version=candidate
        except Exception as exc:
            print("[WEBSITE] live baseline unavailable:",type(exc).__name__,flush=True)
        (publish/".dedsec-source.json").write_text(json.dumps({"revision":website_revision,"liveVersionAtBuild":live_version}),encoding="utf-8")
        index,count=offline_search_index(publish)
        (DEST / "offline-page-search.json").write_bytes(index)
        print(f"[PASS] Bounded static offline page search index: {count} entries, {len(index)} bytes",flush=True)
        pack(publish, DEST / "dedsec_website_snapshot.zip")

        survival_revision=revision(REPOSITORIES["survival"])
        survival = fetch(REPOSITORIES["survival"], scratch / "survival", survival_revision)
        if not (survival / "Offline Survival.py").is_file():
            raise RuntimeError("Offline Survival source was not downloaded")
        if not (survival / "Offline Survival Database.json").is_file():
            raise RuntimeError("Offline Survival database is missing")
        if not (survival / "Offline Survival Reader.html").is_file():
            raise RuntimeError("Offline Survival bilingual Reader is missing")
        adapt_survival_layout(survival)
        adapt_survival_web(survival)
        (survival/".dedsec-source.json").write_text(json.dumps({"revision":survival_revision,
            "databaseBlob":git_blob(survival/"Offline Survival Database.json"),
            "scriptBlob":git_blob(survival/"Offline Survival.py")}),encoding="utf-8")
        pack(survival, DEST / "dedsec_survival_snapshot.zip")

if __name__ == "__main__":
    main()
