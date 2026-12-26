"""An offline CPython prompt for the private Terminal Python process."""
import builtins, code, getpass, io, os, runpy, sys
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

def session(lang, home, bridge):
    root = Path(home).resolve()
    downloads = root / "Downloads"
    downloads.mkdir(parents=True, exist_ok=True)
    old = sys.stdout, sys.stderr, builtins.input, getpass.getpass, os.getcwd(), os.getenv("HOME"), sys.argv
    def read(prompt="", secret=False):
        print(prompt, end="", flush=True)
        line = bridge.readLine(0, secret)
        if line is None or bridge.isCancelled():
            raise SystemExit
        if not secret:
            print(str(line))
        else:
            print()
        return str(line)
    def files():
        return sorted(p.name for p in downloads.glob("*.py") if p.is_file())
    def run(name, *args):
        path = (downloads / name).resolve()
        if path.parent != downloads or path.suffix != ".py" or not path.is_file():
            raise ValueError("Choose an imported .py file" if lang=="en" else "Επίλεξε εισαγόμενο αρχείο .py")
        argv, search = sys.argv, sys.path[:]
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
    def leave():
        raise SystemExit
    try:
        os.chdir(root)
        os.environ["HOME"] = str(root)
        sys.stdout = sys.stderr = Display(bridge)
        builtins.input = read
        getpass.getpass = lambda prompt="Password: ",stream=None:read(prompt, True)
        sys.argv = [""]
        console = code.InteractiveConsole({"__name__":"__main__", "files":files, "run":run,
            "battery":bridge.batteryPercent, "exit":leave, "quit":leave})
        print("Python", sys.version.split()[0])
        print(("Import trusted .py files only. Code can access this app’s data and permissions."
               if lang=="en" else "Εισάγετε μόνο αξιόπιστα αρχεία .py. Ο κώδικας έχει πρόσβαση στα δεδομένα και τα δικαιώματα της εφαρμογής."))
        print("files()   run('example.py')   battery()   exit()")
        more = False
        while not bridge.isCancelled():
            line = read("... " if more else ">>> ")
            more = console.push(line)
    except (KeyboardInterrupt, SystemExit, EOFError):
        pass
    finally:
        sys.stdout, sys.stderr, builtins.input, getpass.getpass, cwd, original, sys.argv = old
        os.chdir(cwd)
        if original is None:
            os.environ.pop("HOME", None)
        else:
            os.environ["HOME"] = original
