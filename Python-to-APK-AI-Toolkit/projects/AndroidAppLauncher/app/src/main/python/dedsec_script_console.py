"""Android text-console compatibility layer for pinned, allowlisted scripts."""
import builtins
import getpass
import io
import os
import runpy
import sys
import time

KEYS={"ctfgod","detective","tamagotchi","buzz","qr","filetype","password","tree","linkshield","smartnotes","fileconverter","petfriends","terminalarcade","loadingscreen"}
_bridge=None

class Output(io.TextIOBase):
    encoding="utf-8"
    def writable(self):return True
    def isatty(self):return False
    def write(self,s):
        s=str(s)
        _bridge.write(s)
        return len(s)
    def flush(self):pass

def read(prompt="",timeout=0,secret=False):
    if _bridge.isCancelled():raise KeyboardInterrupt()
    if prompt:print(prompt,end="",flush=True)
    result=_bridge.readLine(int(timeout*1000),bool(secret))
    if _bridge.isCancelled():raise KeyboardInterrupt()
    if result is None:return None
    return str(result)

def input_line(prompt=""):
    result=read(prompt)
    if result is None:raise KeyboardInterrupt()
    return result

def password_line(prompt="Password: ",stream=None):
    result=read(prompt,secret=True)
    if result is None:raise KeyboardInterrupt()
    return result

def timed_input(prompt,timeout):
    start=time.perf_counter()
    result=read(prompt,timeout=max(0,timeout))
    return result or "",time.perf_counter()-start,result is None

def save_unique(path, writer):
    """Reserve a filename exclusively, removing only our own incomplete output."""
    from pathlib import Path
    dest = original = Path(path)
    counter = 0
    while True:
        try:
            stream = dest.open("xb")
        except FileExistsError:
            counter += 1
            dest = original.with_name(f"{original.stem} ({counter}){original.suffix}")
            continue
        try:
            with stream:
                writer(stream)
        except BaseException:
            dest.unlink(missing_ok=True)
            raise
        return dest

def publish_output(path):
    """Only explicit completed writes reach this bridge, never a directory scan at exit."""
    if _bridge is None or not hasattr(_bridge, "publishOutput"):
        return str(path)  # Desktop fixture without Android storage.
    if _bridge.isCancelled():
        raise KeyboardInterrupt
    try:
        return str(_bridge.publishOutput(os.path.abspath(path)))
    except Exception:
        return str(_bridge.privateOutputMessage())

def publish_extraction(directory):
    if _bridge is None or not hasattr(_bridge, "publishOutput"):
        return "Extracted to: " + str(directory)
    from pathlib import Path
    results = []
    for item in Path(directory).rglob("*"):
        if item.is_file() and not item.is_symlink():
            result = publish_output(item)
            if not result.startswith("Downloads/"):
                return str(len(results)) + " → Downloads. " + result
            results.append(result)
    return str(len(results)) + " → Downloads/" + str(Path(directory).relative_to(Path.home() / "Downloads"))

def notify(title,text):
    _bridge.notifyMessage(str(title),str(text))

def play_game_audio(path,loop):
    bridge=_bridge
    if bridge is not None and not bridge.isCancelled():
        return bool(bridge.playGameAudio(str(path),bool(loop)))
    return False

def stop_game_audio(loop):
    bridge=_bridge
    if bridge is not None:bridge.stopGameAudio(bool(loop))

def open_game_url(url):
    bridge=_bridge
    return bool(bridge is not None and bridge.openGameUrl(str(url)))

def set_terminal_banner(art,seconds):
    return bool(_bridge.setTerminalBanner(str(art),int(seconds)))

def remove_terminal_banner():
    return bool(_bridge.removeTerminalBanner())

def update_terminal_banner_delay(seconds):
    return bool(_bridge.updateTerminalBannerDelay(int(seconds)))

def schedule_note_reminder(title, dt, text):
    """Only the Smart Notes activity can schedule its user-created reminder."""
    try:
        return bool(_bridge.scheduleNoteReminder(str(title),dt.isoformat(),str(text or ""),int(dt.timestamp()*1000)))
    except Exception:
        return False

def clipboard_get():
    return str(_bridge.getClipboard() or "")

def clipboard_set(text):
    _bridge.setClipboard(str(text))

def run(key,language,workspace,bridge):
    global _bridge
    if key not in KEYS or language not in ("en","el"):
        raise ValueError("Invalid original module")
    _bridge=bridge
    old_stdout,old_stderr,old_input,old_getpass,old_system,old_argv=sys.stdout,sys.stderr,builtins.input,getpass.getpass,os.system,sys.argv
    old_cwd=os.getcwd()
    old_home=os.environ.get("HOME")
    old_termux=os.environ.pop("TERMUX_VERSION",None)
    old_prefix=os.environ.pop("PREFIX",None)
    def clear_only(command):
        if command.strip() in ("clear","cls"):
            bridge.clearOutput()
            return 0
        return 1
    try:
        os.makedirs(workspace,exist_ok=True)
        os.makedirs(os.path.join(workspace,"Downloads"),exist_ok=True)
        os.environ["HOME"]=workspace
        os.chdir(workspace)
        sys.stdout=sys.stderr=Output()
        builtins.input=input_line
        getpass.getpass=password_line
        os.system=clear_only
        module="dedsec_original_scripts."+key+"_"+language
        sys.argv=[key+".py"]
        runpy.run_module(module,run_name="__main__")
    except (KeyboardInterrupt, SystemExit):
        pass
    except Exception as exc:
        print("\n"+type(exc).__name__+": "+str(exc))
    finally:
        sys.stdout,sys.stderr,builtins.input,getpass.getpass,os.system,sys.argv=old_stdout,old_stderr,old_input,old_getpass,old_system,old_argv
        os.chdir(old_cwd)
        if old_home is None:os.environ.pop("HOME",None)
        else:os.environ["HOME"]=old_home
        if old_termux is not None:os.environ["TERMUX_VERSION"]=old_termux
        if old_prefix is not None:os.environ["PREFIX"]=old_prefix
        _bridge=None
