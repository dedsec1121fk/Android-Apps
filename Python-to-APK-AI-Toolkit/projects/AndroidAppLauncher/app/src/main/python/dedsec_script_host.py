"""Android-only bridge for the source-integrated original scripts."""
import builtins, os, re, runpy, sys, time
_bridge=None
_ALLOWED={"detective","tamagotchi","buzz","qr","ctfgod","filetype","password"}
_ANSI=re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")
class Output:
    encoding="utf-8"
    errors="replace"
    def write(self,text):
        text=str(text)
        if text:_bridge.appendOutput(_ANSI.sub("",text))
        return len(text)
    def flush(self):pass
    def isatty(self):return False
    def writable(self):return True
class Input:
    encoding="utf-8"
    def readline(self,*args):
        result=_bridge.readLine("",0,False)
        return "" if result is None else str(result)+"\n"
    def isatty(self):return False
def _input(prompt="",hidden=False):
    result=_bridge.readLine(str(prompt),0,hidden)
    if result is None:raise KeyboardInterrupt()
    return str(result)
def secret_input(prompt=""):return _input(prompt,True)
def timed_input(prompt,timeout):
    start=time.perf_counter()
    result=_bridge.readLine(str(prompt),max(0,int(timeout*1000)),False)
    if result is None and _bridge.isCancelled():raise KeyboardInterrupt()
    return ("" if result is None else str(result),time.perf_counter()-start,result is None and timeout>0)
def clear():_bridge.clearOutput()
def notify(title,text):_bridge.notifyUser(str(title),str(text))
def copy_clipboard(text):return bool(_bridge.copyValue(str(text)))
def run(key,language,home,bridge):
    global _bridge
    if key not in _ALLOWED or language not in ("en","el"):raise ValueError("Unknown edition")
    _bridge=bridge
    os.makedirs(home,exist_ok=True)
    os.environ["HOME"]=home
    os.environ.pop("TERMUX_VERSION",None)
    os.environ.pop("PREFIX",None)
    os.environ["TERM"]="dumb"
    os.chdir(home)
    sys.argv=[key+".py"]
    sys.stdout=Output()
    sys.stderr=Output()
    sys.stdin=Input()
    builtins.input=_input
    try:
        runpy.run_module("dedsec_original_scripts."+key+"_"+language,run_name="__main__")
    except (SystemExit,EOFError,KeyboardInterrupt):pass
    finally:_bridge.finished()
