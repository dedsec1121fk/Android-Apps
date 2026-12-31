"""Signed Termux Main client. Use the Android-installed runtime and a private, versioned package tree."""
import contextlib
import email.utils
import fcntl
import gzip
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import posixpath
import re
import shutil
import ssl
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.request

BASE = "https://packages.termux.dev/apt/termux-main/"
KEY_HASH = "21c385d5a30107453bd60582d64e2f6e5f5ce11e340ac05e57f943f9c0235420"
ORIGINAL = "/data/data/com.termux/files/usr"
# Termux uses underscores for architecture names, e.g. qemu-system-x86_64.
PACKAGE = r"[a-z0-9][a-z0-9+._-]*"
NAME = re.compile(PACKAGE)
MIB = 1024 * 1024

class Problem(Exception):
    pass

def require(test, reason):
    if not test:
        raise Problem(reason)

def sha(file):
    with open(file,"rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def verified(file, digest):
    require(re.fullmatch(r"[a-f0-9]{64}", digest) and sha(file) == digest, "SHA-256 mismatch · " + file.name)

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*_):
        raise Problem("Unexpected repository redirect")

def fetch(relative, dest, limit):
    require(re.fullmatch(r"[a-zA-Z0-9_./:+~%-]+", relative) and ".." not in relative, "Invalid repository filename")
    tls=ssl.create_default_context(cafile=os.environ["SSL_CERT_FILE"])
    web=urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect(),
                                     urllib.request.HTTPSHandler(context=tls))
    for attempt in range(3):
        try:
            with web.open(BASE+relative,timeout=22) as response, dest.open("wb") as stream:
                require(response.status==200,"HTTP "+str(response.status))
                count=0
                while chunk:=response.read(131072):
                    count+=len(chunk)
                    require(count<=limit,"Repository file exceeds declared size")
                    stream.write(chunk)
            return
        except OSError:
            if attempt==2:
                raise
            time.sleep(1+attempt)

def deb_payload(stream):
    require(stream.read(8)==b"!<arch>\n", "Invalid deb archive")
    while head:=stream.read(60):
        require(len(head)==60 and head[58:]==b"\x60\n", "Invalid ar member")
        name=head[:16].strip().rstrip(b"/")
        size=int(head[48:58].strip())
        require(size>=0,"Negative payload size")
        if name in (b"data.tar.xz",b"data.tar.gz",b"data.tar.bz2",b"data.tar"):
            return
        stream.seek(size+(size&1),1)
    raise Problem("Unsupported deb payload")

def relative(path):
    clean=path.removeprefix("./")
    if clean.startswith("/"):
        clean=clean[1:]
    require(".." not in clean.split("/") and "\0" not in clean, "Invalid archive path")
    base=ORIGINAL[1:]+"/"
    if not clean.startswith(base):
        return None
    name=clean[len(base):].rstrip("/")
    if not name:
        return None
    require(not name.startswith("/") and not re.search(r"[\n\r]",name), "Invalid package path")
    return str(PurePosixPath(name))

def symlink_target(name,value):
    if value.startswith("/"):
        target=relative(value)
        require(target,"External symlink · "+name)
        value=posixpath.relpath(target,posixpath.dirname(name))
    resolved=posixpath.normpath(posixpath.join(posixpath.dirname(name),value))
    require(resolved not in (".","..") and not resolved.startswith(("../","/")),"External symlink · "+name)
    return value

def unpack(deb, out, linkroot, maximum):
    # Extract regular files before creating any links, and never invoke control scripts.
    links={}
    hard={}
    total=0
    count=0
    with deb.open("rb") as stream:
        deb_payload(stream)
        with tarfile.open(fileobj=stream,mode="r|*") as archive:
            for entry in archive:
                if entry.isdir():
                    continue
                count+=1
                require(count<=180000,"Package has too many files")
                path=relative(entry.name)
                require(path,"Files outside the Termux prefix")
                target=out/path
                target.parent.mkdir(exist_ok=True,parents=True)
                if entry.issym():
                    links[path]=symlink_target(path,entry.linkname)
                elif entry.islnk():
                    src=relative(entry.linkname)
                    require(src,"External hard link")
                    hard[path]=src
                elif entry.isfile():
                    total+=entry.size
                    require(0<=entry.size and total<=maximum, "Package exceeds storage budget")
                    source=archive.extractfile(entry)
                    with target.open("xb") as file:
                        head=source.read(4096)
                        # Relocate text launchers only. Never patch native binaries.
                        if head.startswith(b"#!") and b"\x00" not in head and entry.size<=MIB:
                            head=(head+source.read()).replace(ORIGINAL.encode(),os.fsencode(linkroot))
                            for cmd in ("bash","sh","python","python3","env","perl"):
                                start=b"#!"+os.fsencode(linkroot)+b"/bin/"+cmd.encode()
                                if head.startswith(start) and not (linkroot/"bin"/cmd).exists():
                                    head=b"#!"+os.fsencode(Path(os.environ["PREFIX"])/"bin"/cmd)+head[len(start):]
                                    break
                        file.write(head)
                        shutil.copyfileobj(source,file,131072)
                    target.chmod(0o700 if entry.mode&0o111 else 0o600)
                else:
                    raise Problem("Unsupported archive member · "+path)
    for path,src in hard.items():
        require((out/src).is_file(),"Missing hard link target")
        shutil.copyfile(out/src,out/path)
        (out/path).chmod((out/src).stat().st_mode & 0o700)
    for path,dest in links.items():
        os.symlink(dest,out/path)
    require(count>0,"Empty package")

def index_rows(text,arch):
    rows={}
    for raw in text.split("\n\n"):
        row=dict(line.split(": ",1) for line in raw.splitlines() if not line.startswith(" ") and ": " in line)
        name=row.get("Package","")
        if row.get("Architecture") in ("all",arch) and NAME.fullmatch(name):
            previous=rows.get(name)
            if not previous or version_order(row["Version"],previous["Version"])>0:
                rows[name]=row
    require(rows,"Empty package index")
    return rows

def version_order(left,right):
    # Debian epoch, upstream version and revision. Tilde sorts before the empty suffix.
    def parts(value):
        epoch,sep,rest=value.partition(":")
        if not sep: epoch,rest="0",epoch
        upstream,sep,revision=rest.rpartition("-")
        return (int(epoch),upstream,revision) if sep else (int(epoch),rest,"0")
    def order(ch):
        if ch=="~": return -1
        if not ch or ch.isdigit():return 0
        return ord(ch)+(0 if ch.isalpha() else 256)
    a,b=parts(left),parts(right)
    if a[0]!=b[0]:return a[0]-b[0]
    for x,y in zip(a[1:],b[1:]):
        while x or y:
            while (x and not x[0].isdigit()) or (y and not y[0].isdigit()):
                diff=order(x[:1])-order(y[:1])
                if diff:return diff
                x,y=x[1:],y[1:]
            dx,dy=re.match(r"\d*",x)[0],re.match(r"\d*",y)[0]
            diff=int(dx or "0")-int(dy or "0")
            if diff:return diff
            x,y=x[len(dx):],y[len(dy):]
    return 0

def matches(actual,op,needed):
    if not op:return True
    c=version_order(actual,needed)
    return {"=":c==0,">=":c>=0,"<=":c<=0,">>":c>0,"<<":c<0}.get(op,False)

# Debian dependency alternatives, including virtual packages with an explicit version.
ATOM = re.compile(rf"\s*({PACKAGE})(?::[a-z0-9_-]+)?(?:\s*\((>=|<=|<<|>>|=)\s*([^ )]+)\))?\s*")
RELATIONS = ("Depends","Pre-Depends","Provides","Conflicts","Breaks")

def atom(text):
    m=ATOM.fullmatch(text)
    require(m,"Unsupported dependency · "+text)
    return m.groups()

def groups(row,*fields):
    for key in fields:
        for group in row.get(key,"").split(","):
            if group.strip():yield group.strip()

def providers(entries, *, catalog=False):
    result={}
    for name,row in entries.items():
        for value in groups(row,"Provides"):
            # One unrelated alias must not block the entire catalog. Validate
            # every relationship strictly when its owner enters a transaction.
            if catalog:
                match=ATOM.fullmatch(value)
                if not match or match[2] not in (None,"="):continue
                alias,op,v=match.groups()
            else:
                alias,op,v=atom(value)
                require(op in (None,"="),"Invalid Provides · "+value)
            result.setdefault(alias,[]).append((name,v))
    return result

def candidates(group,entries,provided):
    for alt in group.split("|"):
        name,op,v=atom(alt)
        if name in entries and matches(entries[name]["Version"],op,v):
            yield name
        for other,version in provided.get(name,()):
            if not op or version and matches(version,op,v):
                yield other

def resolve(selected,base,required=()):
    """Check the final versions, not the versions replaced by this transaction."""
    active={**base,**selected}
    aliases=providers(active)
    edges={name:[] for name in selected}
    for name,row in selected.items():
        for group in groups(row,"Breaks","Conflicts"):
            clash=next((k for k in candidates(group,active,aliases) if k!=name),None)
            require(not clash,"Package conflict · "+name+" / "+str(clash))
    for group in required:
        if not next(candidates(group,active,aliases),None):return None,("request",group)
    for name,row in selected.items():
        # Keep the actual edges for installations from 0.12, whose database
        # predates Debian relationship metadata.
        deps=(groups(row,"Pre-Depends","Depends") if "Depends" in row or "Pre-Depends" in row
              else row.get("depends",()))
        for group in deps:
            provider=next(candidates(group,active,aliases),None)
            if provider is None:return None,(name,group)
            if provider!=name and provider not in edges[name]:edges[name].append(provider)
    return edges,None

def solve(requested, rows, base, installed):
    # Most transactions have a single path. Only keep alternatives for an
    # unsatisfied clause. Recheck earlier clauses after every version change.
    requested=list(dict.fromkeys(requested))
    virtual=[n for n in requested if n not in rows and n not in base]
    plan={n:rows[n] for n in requested if n in rows and n not in base}
    provided=providers(rows,catalog=True)
    stack=[plan]
    attempts=0
    detail=None
    while stack:
        plan=stack.pop()
        attempts+=1
        require(attempts<=8192,"Dependency plan too complex. Try fewer packages.")
        try:
            edges,missing=resolve({**installed,**plan},base,virtual)
        except Problem as e:
            if detail is None:detail=str(e)
            continue
        if not missing:
            return {k:edges[k] for k in plan}
        parent,group=missing
        options=list(dict.fromkeys(k for k in candidates(group,rows,provided)
            if k not in base and k not in plan and
            (k not in installed or version_order(rows[k]["Version"],installed[k]["Version"])>=0)))
        if not options and detail is None:
            detail=("Package not found in Termux Main · "+group if parent=="request" else
                    "Missing or incompatible dependency for "+parent+" · "+group)
        for k in reversed(options):stack.append({**plan,k:rows[k]})
    raise Problem(detail or "No compatible package combination")

def checked_state(state,base):
    edges,missing=resolve(state,base)
    if missing:
        parent,group=missing
        raise Problem("Required by "+parent+" · "+group)
    return {name:{**row,"depends":edges[name]} for name,row in state.items()}

def object_id(row):
    digest=row["SHA256"]
    key=row.get("object",digest)
    require(re.fullmatch(r"[a-f0-9]{64}",digest) and
            re.fullmatch(digest+r"(?:-[a-f0-9]{16})?",key),"Invalid package state")
    return key

def inventory(root):
    # Hash regular files and record link text, without following symbolic links.
    h=hashlib.sha256()
    for parent,dirs,files in os.walk(root,followlinks=False):
        dirs.sort()
        for name in sorted(dirs+files):
            path=Path(parent)/name
            if path.is_symlink():value=["link",os.readlink(path)]
            elif path.is_dir():continue
            else:
                require(path.is_file(),"Unexpected package entry · "+name)
                value=[path.stat().st_mode & 0o777,sha(path)]
            h.update(json.dumps([str(path.relative_to(root)),value],ensure_ascii=True).encode()+b"\n")
    return h.hexdigest()

class Repo:
    def __init__(self):
        self.prefix=Path(os.environ["PREFIX"])
        self.root=Path(os.environ["DEDSEC_REPOSITORY"])
        self.share=self.prefix/"share/dedsec"
        self.root.mkdir(mode=0o700,parents=True,exist_ok=True)
        self.live=self.root/"current"
        self.arch=(self.share/"arch").read_text().strip()
        self.base=json.loads((self.share/"sources.json").read_text())
        self.catalog=json.loads((self.share/"commands.json").read_text())
        self.aliases={cmd:name for name,item in self.catalog.items() for cmd in item["commands"]}
        self.aliases["termux-api"]="termux-api"
        # An exact package name takes precedence over another package's command.
        self.aliases.update({n:n for n in self.catalog})
        self.base["termux-api"]={"Version":os.getenv("TERMUX_APP__APP_VERSION_NAME","0.15")}
        self.base["termux-tools"]={"Version":"0"}
        self.index=self.root/"index.gz"
        self.objects=self.root/"packages"
        self.objects.mkdir(exist_ok=True)
        self.db=self.live/".installed.json"
        self.current=json.loads(self.db.read_text()) if self.db.exists() else {}

    def local(self,args):
        result=subprocess.run([os.environ["DEDSEC_API"],"dedsec-pkg",*args])
        if result.returncode:raise SystemExit(result.returncode)

    def verify_index(self,signed,packages,tmp,download=True):
        key=self.share/"termux.gpg"
        verified(key,KEY_HASH)
        release=tmp/"Release"
        result=subprocess.run([str(self.prefix/"libexec/dedsec/gpgv"),"--keyring",str(key),
                              "--output",str(release),str(signed)],capture_output=True,timeout=25)
        require(result.returncode==0,"Invalid Termux signature · "+result.stderr.decode(errors="replace")[-350:])
        text=release.read_text()
        require("Origin: termux-main stable\n" in text,"Wrong repository")
        stamp=int(email.utils.parsedate_to_datetime(re.search("^Date: (.+)$",text,re.M)[1]).timestamp())
        require(stamp<=time.time()+86400 and stamp>=int((self.share/"snapshot").read_text()),
                "Stale or future repository metadata")
        require(stamp>=int((self.root/"date").read_text() if (self.root/"date").exists() else 0),
                "Repository date went backwards")
        path="main/binary-"+self.arch+"/Packages.gz"
        table={name:(digest,int(sz)) for digest,sz,name in re.findall(r"^ ([0-9a-f]{64})\s+(\d+)\s+(\S+)$",text,re.M)}
        require(path in table,"Missing architecture · "+self.arch)
        digest,size=table[path]
        require(size<=16*MIB,"Oversized package index")
        if download:fetch("dists/stable/"+path,packages,size)
        verified(packages,digest)
        return stamp

    def update(self):
        with tempfile.TemporaryDirectory(dir=self.root) as scratch:
            tmp=Path(scratch)
            signed,tmpindex=tmp/"InRelease",tmp/"index.gz"
            fetch("dists/stable/InRelease",signed,512*1024)
            stamp=self.verify_index(signed,tmpindex,tmp)
            rows=self.read_index(tmpindex)
            (tmp/"date").write_text(str(stamp))
            os.replace(signed,self.root/"InRelease")
            os.replace(tmp/"date",self.root/"date")
            os.replace(tmpindex,self.index)
            (tmp/"package-names").write_text("\n".join(sorted(n for n in rows if NAME.fullmatch(n)))+"\n")
            os.replace(tmp/"package-names",self.root/"package-names")
            print("Termux Main ·",self.arch,"·",len(rows),"packages · signature verified",flush=True)
            return rows

    def read_index(self,path):
        with gzip.open(path) as gz:data=gz.read(32*MIB)
        require(len(data)<32*MIB,"Invalid index size")
        return index_rows(data.decode(),self.arch)

    def rows(self):
        if self.index.is_file() and (self.root/"InRelease").is_file() and time.time()-self.index.stat().st_mtime<86400:
            try:
                with tempfile.TemporaryDirectory(dir=self.root) as scratch:
                    self.verify_index(self.root/"InRelease",self.index,Path(scratch),download=False)
                return self.read_index(self.index)
            except (Problem,OSError,ValueError):
                # APK updates can advance the minimum trusted snapshot date.
                # Never consume cached rows that failed verification.
                pass
        return self.update()

    def object(self,name,row,force=False):
        digest=row["SHA256"]
        require(re.fullmatch(r"[a-f0-9]{64}",digest),"Invalid digest")
        previous=self.current.get(name,{})
        key=object_id(previous) if previous.get("SHA256")==digest else digest
        dest=self.objects/key
        if not force and dest.is_dir() and not dest.is_symlink():
            return key,previous.get("inventory") if previous.get("SHA256")==digest else None
        if force or dest.exists() or dest.is_symlink():
            key=digest+"-"+os.urandom(8).hex()
            dest=self.objects/key
        size=int(row["Size"])
        require(row["Filename"].startswith("pool/") and 0<size<=512*MIB,"Invalid package metadata")
        budget=min(2048*MIB, max(8*MIB,int(row.get("Installed-Size",0))*1024+4*MIB,size*4))
        require(shutil.disk_usage(self.root).free>size+budget+32*MIB,"Insufficient storage for "+name)
        with tempfile.TemporaryDirectory(dir=self.root) as path:
            tmp=Path(path)
            deb=tmp/"package.deb"
            print("Fetching",name,row["Version"],flush=True)
            fetch(row["Filename"],deb,size)
            verified(deb,digest)
            (tmp/"out").mkdir()
            unpack(deb,tmp/"out",self.live,budget)
            signature=inventory(tmp/"out")
            (tmp/"out").rename(dest)
            return key,signature

    def activate(self,state):
        # Resolve all packages into a new tree, then switch a single relative link.
        with tempfile.TemporaryDirectory(dir=self.root) as temp:
            temp=Path(temp)
            tree=temp/"tree"
            tree.mkdir()
            links={}
            for name,item in sorted(state.items()):
                source=self.objects/object_id(item)
                require(source.is_dir() and not source.is_symlink(),"Missing package · "+name)
                for parent,dirs,files in os.walk(source,followlinks=False):
                    for path in [Path(parent)/p for p in dirs+files]:
                        if not path.is_symlink() and path.is_dir():continue
                        rel=path.relative_to(source)
                        dst=tree/rel
                        require(not dst.exists() and dst not in links,"File conflict · "+str(rel))
                        dst.parent.mkdir(exist_ok=True,parents=True)
                        if path.is_symlink():
                            links[dst]=symlink_target(str(rel),os.readlink(path))
                        else:
                            # Android Python omits os.link. Publish an internal reference to
                            # the verified package object without copying every installed file.
                            os.symlink(path,dst)
            for dst,value in links.items():os.symlink(value,dst)
            (tree/".installed.json").write_text(json.dumps(state,sort_keys=True))
            generation="set-"+os.urandom(8).hex()
            os.symlink(generation,temp/"next")
            tree.rename(self.root/generation)
            os.replace(temp/"next",self.live)
        self.current=state
        self.clean()

    def clean(self):
        keep={object_id(row) for row in self.current.values()}
        for obj in self.objects.iterdir():
            if re.fullmatch(r"[a-f0-9]{64}(?:-[a-f0-9]{16})?",obj.name) and obj.name not in keep and obj.is_dir() and not obj.is_symlink():
                shutil.rmtree(obj)
        active=os.readlink(self.live) if self.live.is_symlink() else None
        for tree in self.root.glob("set-*"):
            if re.fullmatch(r"set-[0-9a-f]{16}",tree.name) and tree.name!=active and not tree.is_symlink():
                shutil.rmtree(tree)

    def check(self):
        checked_state(self.current,self.base)
        for name,row in sorted(self.current.items()):
            root=self.objects/object_id(row)
            error="Damaged package · "+name+" · pkg reinstall "+name
            require(root.is_dir() and not root.is_symlink(),error)
            signature=row.get("inventory")
            if signature:require(inventory(root)==signature,error)
            for parent,dirs,files in os.walk(root,followlinks=False):
                for part in dirs+files:
                    path=Path(parent)/part
                    if not path.is_symlink() and path.is_dir():continue
                    active=self.live/path.relative_to(root)
                    expected=os.readlink(path) if path.is_symlink() else str(path)
                    require(active.is_symlink() and os.readlink(active)==expected,error)
            if not signature:print(name,"· legacy install, links only · pkg reinstall",name)
        print("Checked",len(self.current),"downloaded packages · OK")

    def install(self,names,rows,reinstall=False,preview=False):
        plan=solve(names,rows,self.base,self.current)
        state=self.current.copy()
        for name,deps in plan.items():
            row=rows[name]
            previous=state.get(name)
            if previous and version_order(previous["Version"],row["Version"])>0:
                raise Problem("Refusing package downgrade · "+name)
            state[name]={k:row.get(k,"") for k in RELATIONS+("Architecture","Description")}
            state[name].update(Version=row["Version"],SHA256=row["SHA256"],depends=deps)
        state=checked_state(state,self.base)
        if preview:
            for name in plan:print(name,state[name]["Version"],"[planned]")
            return
        for name in plan:
            key,signature=self.object(name,rows[name],reinstall and name in names)
            state[name]["object"]=key
            if signature:state[name]["inventory"]=signature
        if state!=self.current or reinstall and plan:self.activate(state)
        for name in plan:print(name,state[name]["Version"],"[installed]")

    def upgradable(self,rows):
        for name,row in sorted(self.current.items()):
            if name in rows and version_order(rows[name]["Version"],row["Version"])>0:
                print(name,row["Version"],"→",rows[name]["Version"])

    def installed_rows(self):
        for name,row in sorted({**self.base,**self.current}.items()):
            # A disabled bundled group still has native files in the APK.
            # Only its enabled command links count as installed.
            if name in self.catalog:
                commands=self.catalog[name]["commands"]
                if not any((self.prefix/"bin"/cmd).is_file() for cmd in commands):continue
            yield name,row

    def dpkg(self,args):
        import fnmatch
        if args==["--print-architecture"]:
            print(self.arch)
            return
        if args and args[0]=="--compare-versions":
            require(len(args)==4,"Expected VERSION OP VERSION")
            order=version_order(args[1],args[3])
            ops={"lt":order<0,"le":order<=0,"eq":order==0,"ne":order!=0,"ge":order>=0,"gt":order>0}
            require(args[2] in ops,"Unsupported comparison")
            if not ops[args[2]]:raise SystemExit(1)
            return
        if not args or args[0] in ("--help","-h"):
            print("DedSec · dpkg-query -W [-f=FORMAT] | -s NAME | -l [PATTERN] | -L NAME")
            print("dpkg --print-architecture | --compare-versions A OP B · use pkg for changes")
            return
        mode=None
        fmt=r"${binary:Package}\t${Version}\n"
        names=[]
        while args:
            arg=args.pop(0)
            if arg in ("-f","--showformat"):
                require(args,"Missing format")
                fmt=args.pop(0)
            elif arg.startswith(("-f","--showformat=")):
                fmt=arg[2:].removeprefix("=") if arg.startswith("-f") else arg.split("=",1)[1]
            elif arg.startswith("-"):
                op={"-s":"status","--status":"status","-l":"list","--list":"list",
                    "-L":"files","--listfiles":"files","-W":"show","--show":"show"}.get(arg)
                require(op and mode is None,"Read-only package queries only · see dpkg --help")
                mode=op
            else:names.append(arg)
        require(mode and (names or mode in ("list","show")),"Expected a query and package name")
        found=set()
        fmt=fmt.replace(r"\n","\n").replace(r"\t","\t")
        for name,row in self.installed_rows():
            matches=[p for p in names if fnmatch.fnmatchcase(name,p)]
            if names and not matches:continue
            found.update(matches)
            desc=self.catalog.get(name,{}).get("description",row.get("Description",""))
            fields={"Package":name,"binary:Package":name,"Version":row["Version"],
                "Architecture":row.get("Architecture") or self.arch,
                "Status":"install ok installed","db:Status-Status":"installed",
                "db:Status-Abbrev":"ii ","Description":desc,"Depends":row.get("Depends","")}
            if mode=="show":
                print(re.sub(r"\$\{([^{}]+)\}",lambda m:fields.get(m[1],""),fmt),end="")
            elif mode=="list":
                print("ii ",name,row["Version"],fields["Architecture"],desc)
            elif mode=="status":
                for field in ("Package","Status","Architecture","Version","Depends","Description"):
                    if fields[field]:print(field+":",fields[field])
                print()
            elif name in self.current:
                folder=self.objects/object_id(row)
                for path in sorted(folder.rglob("*")):
                    if not path.is_dir():print(self.live/path.relative_to(folder))
            else:
                commands=self.catalog.get(name,{}).get("commands",{})
                require(commands,"No command inventory for bundled runtime · "+name)
                for cmd in sorted(commands):print(self.prefix/"bin"/cmd)
        require(set(names)<=found,"No matching installed package · "+" ".join(sorted(set(names)-found)))

    def main(self,args):
        if os.getenv("DEDSEC_FRONTEND") in ("dpkg","dpkg-query"):
            return self.dpkg(list(args))
        preview=any(a in ("-s","--simulate","--dry-run") for a in args)
        args=[a for a in args if a not in ("--yes","--assume-yes","-y","-q","-qq","-yq","-qy","--no-install-recommends","-s","--simulate","--dry-run")]
        op=args.pop(0) if args else "help"
        op={"up":"upgrade","upg":"upgrade","full-upgrade":"upgrade","dist-upgrade":"upgrade",
            "inst":"install","un":"uninstall","se":"search","sh":"show","lis":"list-installed",
            "fi":"files","rei":"reinstall","autoclean":"clean"}.get(op,op)
        if op in ("--version","-v","version"):
            print("DedSec pkg",os.environ.get("TERMUX_APP__APP_VERSION_NAME","0.15"),"·",self.arch)
            return
        if preview:require(op in ("install","reinstall","in","i","upgrade","remove","rm","uninstall"),"Unsupported preview operation")
        if op in ("help","-h","--help"):
            print("pkg update | search WORD | show NAME | install NAME... | reinstall NAME... | remove NAME...")
            print("pkg upgrade | list-upgradable | list-installed | list-all | files NAME | check | clean")
            print("pkg search --offline WORD | apt list --installed | apt-cache policy NAME | pkg depends NAME")
            print("Preview package changes with --dry-run. Termux Main + APK · signed packages only · maintainer scripts are not run")
            return
        if op=="update":self.update();return
        if op=="upgrade":
            rows=self.rows() if preview else self.update()
            self.install(list(self.current),rows,preview=preview)
            print("Bundled tools are updated with the APK.")
            return
        if op=="check":self.check();return
        if op=="clean":self.clean();return
        if op=="list-upgradable" or op=="list" and "--upgradable" in args:
            self.upgradable(self.rows());return
        if op=="list-installed" or op=="list" and "--installed" in args:
            filters=[a for a in args if a!="--installed"]
            self.local(["list-installed"]+filters)
            for name,item in sorted(self.current.items()):
                if all(word.lower() in name.lower() for word in filters):
                    print(name,item["Version"],"[installed]")
            return
        if op in ("search","list","list-all"):
            if "--offline" in args:
                self.local(["search"]+[word for word in args if word!="--offline"])
                return
            query=" ".join(args).lower()
            for name,row in sorted(self.rows().items()):
                if query in (name+" "+row.get("Description","")).lower():
                    print(name,row["Version"],"·",row.get("Description",""))
            return
        require(args and all(NAME.fullmatch(arg) for arg in args),"Expected package names")
        names=list(dict.fromkeys(self.aliases.get(k,k) for k in args))
        local=[n for n in names if n in self.catalog or n=="termux-api"]
        online=[n for n in names if n not in self.base]
        deps=[n for n in names if n not in local+online]
        if op in ("policy","depends"):
            rows=self.rows()
            for name in names:
                if name not in rows and name not in self.base and name not in self.current:
                    raise Problem("Package not found · "+name)
                row=rows.get(name,{})
                if op=="depends":
                    print(name, "·", row.get("Depends") or "—")
                else:
                    installed=self.current.get(name,{})
                    print(name)
                    if name in self.base:print("  Bundled:",self.base[name]["Version"])
                    else:print("  Installed:",installed.get("Version","(none)"))
                    print("  Repository:",row.get("Version","(none)"))
            return
        if op in ("show","info","files"):
            if local:self.local([op]+local)
            for n in deps:print(n,self.base[n]["Version"],"[bundled runtime]")
            rows=self.rows() if online and op!="files" else {}
            for n in online:
                if op=="files":
                    require(n in self.current,"Package not installed · "+n)
                    root=self.objects/object_id(self.current[n])
                    for path in root.rglob("*"):
                        if not path.is_dir():print(self.live/path.relative_to(root))
                else:
                    row=rows.get(n)
                    require(row,"Package not found · "+n)
                    print(n,row["Version"],row.get("Description",""),"\nDepends:",row.get("Depends","—"))
            return
        if op in ("install","reinstall","in","i"):
            if online:self.install(online,self.rows(),op=="reinstall",preview)
            if local:
                if preview:print("Enable bundled:"," ".join(local))
                else:self.local(["install"]+local)
            for n in deps:print(n,self.base[n]["Version"],"[bundled runtime]")
            return
        if op in ("remove","uninstall","rm"):
            require(not deps,"Cannot remove runtime dependencies")
            require(all(n in self.current for n in online),"Package not installed")
            state={k:v for k,v in self.current.items() if k not in online}
            state=checked_state(state,self.base)
            for k,v in state.items():
                require(not set(v["depends"]).intersection(local),"Required by "+k)
            if preview:
                print("Would remove"," ".join(names))
                return
            if local:self.local(["remove"]+local)
            if online:
                self.activate(state)
                print("Removed"," ".join(online))
            return
        raise Problem("Unknown operation · "+op)

if __name__=="__main__":
    try:
        os.umask(0o077)
        root=Path(os.environ["DEDSEC_REPOSITORY"])
        root.mkdir(parents=True,exist_ok=True)
        with (root/".lock").open("a") as lock:
            fcntl.flock(lock,fcntl.LOCK_EX)
            Repo().main(sys.argv[1:])
    except KeyboardInterrupt:
        sys.exit(130)
    except BrokenPipeError:
        sys.exit(1)
    except Exception as e:
        print("pkg ·",str(e),file=sys.stderr)
        sys.exit(1)
