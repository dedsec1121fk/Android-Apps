"""An offline CPython prompt for the private Terminal Python process."""
import builtins, code, getpass, io, os, runpy, sys, zipfile, re, importlib
from pathlib import Path

class Display(io.TextIOBase):
    encoding = "utf-8"
    def __init__(self, bridge):
        self.bridge = bridge
    def writable(self):
        return True
    def write(self, text):
        text = str(text)
        for start in range(0, len(text), 4096):
            if self.bridge.isCancelled():
                raise SystemExit
            self.bridge.write(text[start:start+4096])
        return len(text)

class Keyboard(io.TextIOBase):
    encoding = "utf-8"
    def __init__(self, read):
        self.read_prompt, self.tail = read, ""
    def readable(self):
        return True
    def isatty(self):
        return True
    def readline(self, size=-1):
        if size == 0:
            return ""
        if not self.tail:
            try:
                self.tail = self.read_prompt() + "\n"
            except EOFError:
                return ""
        split = len(self.tail) if size is None or size < 0 else size
        result, self.tail = self.tail[:split], self.tail[split:]
        return result
    def read(self, size=-1):
        lines = []
        left = -1 if size is None else size
        while left:
            line = self.readline(left)
            if not line:
                break
            lines.append(line)
            if left > 0:
                left -= len(line)
        return "".join(lines)

def session(lang, home, bridge):
    root = Path(home).resolve()
    downloads = root / "Downloads"
    downloads.mkdir(parents=True, exist_ok=True)
    saved_stdin, saved_path = sys.stdin, sys.path[:]
    old = sys.stdout, sys.stderr, builtins.input, getpass.getpass, os.getcwd(), os.getenv("HOME"), sys.argv
    def read(prompt="", secret=False):
        print(prompt, end="", flush=True)
        line = bridge.readLine(0, secret)
        if bridge.isCancelled():
            raise SystemExit
        if line is None:
            raise EOFError
        if not secret:
            print(str(line))
        else:
            print()
        return str(line)
    def files():
        return sorted(p.name for p in downloads.glob("*.py") if p.is_file())
    def pdf(text,name="notes.pdf"):
        if not name.endswith(".pdf") or (downloads/name).resolve().parent != downloads:
            raise ValueError("PDF")
        if Path(name).name != name or name == ".pdf":
            raise ValueError("PDF")
        dest = downloads/name
        index = 1
        while dest.exists() or dest.is_symlink():
            dest = downloads / (name[:-4] + " (" + str(index) + ").pdf")
            index += 1
        pages = bridge.writeTextPdf(str(text),str(dest))
        try:
            print(bridge.publishOutput(str(dest)))
        except Exception:
            print(bridge.privateOutputMessage())
        return pages
    def wheels():
        return sorted(p.name for p in downloads.glob("*.whl") if p.is_file())
    def use(name):
        # zipimport only. No extraction, setup scripts or automatic startup hooks.
        path = (downloads / name).resolve()
        if path.parent != downloads or not re.fullmatch(r"[\w.]+-[\w.!+]+-(?:[0-9][\w.]*-)?(?:py2\.)?py3-none-any\.whl", path.name):
            raise ValueError("Choose a py3-none-any.whl file" if lang=="en" else "Επίλεξε αρχείο py3-none-any.whl")
        if path.stat().st_size > 32*1024*1024:
            raise ValueError("32 MiB")
        with zipfile.ZipFile(path) as archive:
            members = archive.infolist()
            if len(members)>4096 or sum(m.file_size for m in members)>64*1024*1024:
                raise ValueError("4096 files / 64 MiB")
            for item in members:
                if (item.flag_bits & 1 or item.filename.startswith("/") or ".." in item.filename.split("/")
                    or "\\" in item.filename or item.filename.endswith((".so",".pyd",".pth",".dll"))
                    or ".data/" in item.filename):
                    raise ValueError(item.filename)
            meta = [m for m in members if m.filename.endswith(".dist-info/WHEEL")]
            if len(meta)!=1 or meta[0].file_size>16384 or b"root-is-purelib: true" not in archive.read(meta[0]).lower().splitlines():
                raise ValueError("Pure Python only" if lang=="en" else "Μόνο καθαρή Python")
        if str(path) not in sys.path:
            sys.path.append(str(path))
            importlib.invalidate_caches()
        return path.name
    def run(name, *args):
        path = (downloads / name).resolve()
        if path.parent != downloads or path.suffix != ".py" or not path.is_file():
            raise ValueError("Choose an imported .py file" if lang=="en" else "Επίλεξε εισαγόμενο αρχείο .py")
        argv, search = sys.argv, sys.path[:]
        saved_io = sys.stdin, sys.stdout, sys.stderr, builtins.input, getpass.getpass
        saved_cwd, saved_home = os.getcwd(), os.getenv("HOME")
        try:
            sys.argv = [str(path), *map(str, args)]
            sys.path.insert(0, str(downloads))
            runpy.run_path(str(path), run_name="__main__")
        except SystemExit as exc:
            if bridge.isCancelled():
                raise
            print("Exit", exc.code)
        finally:
            sys.path[:] = search
            sys.argv = argv
            sys.stdin, sys.stdout, sys.stderr, builtins.input, getpass.getpass = saved_io
            if saved_home is None:
                os.environ.pop("HOME", None)
            else:
                os.environ["HOME"] = saved_home
            try:
                os.chdir(saved_cwd)
            except OSError:
                os.chdir(root)
    def leave():
        raise SystemExit
    try:
        os.chdir(root)
        os.environ["HOME"] = str(root)
        sys.stdout = sys.stderr = Display(bridge)
        sys.stdin = Keyboard(read)
        builtins.input = read
        getpass.getpass = lambda prompt="Password: ",stream=None:read(prompt, True)
        sys.argv = [""]
        console = code.InteractiveConsole({"__name__":"__main__", "files":files, "run":run, "pdf":pdf, "wheels":wheels, "use":use,
            "battery":bridge.batteryPercent, "exit":leave, "quit":leave})
        print("Python", sys.version.split()[0])
        print(("Import trusted .py files only. Code can access this app’s data and permissions."
               if lang=="en" else "Εισάγετε μόνο αξιόπιστα αρχεία .py. Ο κώδικας έχει πρόσβαση στα δεδομένα και τα δικαιώματα της εφαρμογής."))
        print("files()   run('example.py')   pdf(text, name)   battery()   exit()")
        print("wheels()   use('name-1.0-py3-none-any.whl')   Ctrl+D = EOF")
        more = False
        while not bridge.isCancelled():
            line = read("... " if more else ">>> ")
            more = console.push(line)
    except (KeyboardInterrupt, SystemExit, EOFError):
        pass
    finally:
        sys.stdout, sys.stderr, builtins.input, getpass.getpass, cwd, original, sys.argv = old
        sys.stdin = saved_stdin
        sys.path[:] = saved_path
        os.chdir(cwd)
        if original is None:
            os.environ.pop("HOME", None)
        else:
            os.environ["HOME"] = original
