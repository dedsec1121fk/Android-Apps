"""Offline behavior checks for the same module the two apps ship."""
from pathlib import Path
import tempfile, sys, os, builtins, zipfile
app=Path(__file__).resolve().parents[2]/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher"
sys.path.insert(0,str(app/"terminal/src/main/python"))
import dedsec_python

class Bridge:
    def __init__(self):
        self.log=""
        self.lines=iter(["x = 21","x*2","for n in range(2):","    print('loop', n)","","files()",
                         "run('hello.py','Ελλάδα')","world","battery()","run('../outside.py')",
                         "import getpass","len(getpass.getpass())","private-sample","import sys","sys.stdin.read(2)","αβγ","sys.stdin.readline().strip()",
                         "sys.stdin.read()","one","two",None,"wheels()","use('demo-1-py3-none-any.whl')",
                         "run('reset.py')","import os","print('reset-ok' if os.getcwd()==os.getenv('HOME') else 'lost')",
                         "import demo","demo.answer","use('bad-1-py3-none-any.whl')","exit()"])
    def readLine(self,timeout,secret):
        line=next(self.lines)
        assert secret==(line=="private-sample")
        return line
    def batteryPercent(self):return 87
    def isCancelled(self):return False
    def write(self,s):self.log+=s

for lang in ["en","el"]:
    with tempfile.TemporaryDirectory() as home:
        path=Path(home)
        (path/"Downloads").mkdir()
        (path/"Downloads"/"hello.py").write_text("import sys\nprint('ok',sys.argv[1],input())\n")
        (path/"Downloads"/"reset.py").write_text("import sys,os,io\nos.chdir('Downloads')\nos.environ.pop('HOME')\nsys.stdout=io.StringIO()\nraise SystemExit(4)\n")
        (path/"outside.py").write_text("print('escaped workspace')\n")
        for name in ("demo","bad"):
            with zipfile.ZipFile(path/"Downloads"/(name+"-1-py3-none-any.whl"),"w") as whl:
                whl.writestr(name+"-1.dist-info/WHEEL","Root-Is-Purelib: true\nTag: py3-none-any\n")
                whl.writestr(name+".py","answer=398112")
                if name=="bad":whl.writestr("../bad.py","")
        before=(sys.stdin,sys.path[:])
        sys.modules.pop("demo",None)
        original=(os.getcwd(),os.getenv("HOME"),sys.argv,builtins.input,sys.stdout,sys.stderr)
        b=Bridge()
        dedsec_python.session(lang,home,b)
        assert original==(os.getcwd(),os.getenv("HOME"),sys.argv,builtins.input,sys.stdout,sys.stderr)
        assert before==(sys.stdin,sys.path)
        for expected in ["'αβ'","'γ'","one\\ntwo\\n","398112","ValueError: ../bad.py","42\n","loop 1","['hello.py', 'reset.py']","reset-ok\n","ok Ελλάδα world","87\n","ValueError","14\n"]:
            assert expected in b.log,(expected,b.log)
        assert "escaped workspace" not in b.log and "private-sample" not in b.log
        print("PASS",lang,"REPL, multiline, arguments, script input, secret input, import boundary, API, cleanup")
