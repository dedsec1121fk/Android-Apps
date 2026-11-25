#!/usr/bin/env python3
"""Exercise the source-derived server before Android packaging."""
import http.client
import json
import pathlib
import sys
import tempfile
import urllib.parse

root=pathlib.Path(__file__).resolve().parents[2]/"Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app"
sys.path[:0]=[str(root/"src/main/python"),str(root/"generated-embedded/python")]
import dedsec_os_android as osport

def request(port,path,token=None,payload=None):
    conn=http.client.HTTPConnection("127.0.0.1",port,timeout=10)
    headers={} if token is None else {"Cookie":"dedsec_launcher_session="+token}
    if payload is not None:headers["Content-Type"]="application/json"
    conn.request("GET" if payload is None else "POST",path,None if payload is None else json.dumps(payload),headers)
    resp=conn.getresponse()
    result=resp.status,resp.read()
    conn.close();return result

with tempfile.TemporaryDirectory() as directory:
    try:
        session=json.loads(osport.start(directory,"en"))
        port=urllib.parse.urlsplit(session["url"]).port
        token=session["token"]
        assert request(port,"/")[0]==403
        status,html=request(port,"/",token)
        assert status==200 and b"DedSec OS" in html and len(html)>500000
        for path in ("/api/auth/status","/api/info","/api/config","/api/jobs","/api/status","/api/settings/meta"):
            code,body=request(port,path,token)
            assert code==200,(path,code,body[:300])
        info=json.loads(request(port,"/api/info",token)[1])
        workspace=pathlib.Path(info["home_dir"])
        target=str(workspace/"test.txt")
        assert request(port,"/api/notepad/save",token,{"path":target,"content":"hello"})[0]==200
        assert pathlib.Path(target).read_text()=="hello"
        assert request(port,"/api/files?path="+urllib.parse.quote(str(workspace)),token)[0]==200
        assert request(port,"/api/fs/read",token,{"path":"/etc/passwd"})[0]==400
        assert request(port,"/api/terminal/run",token,{"command":"pwd"})[0]==403
        print("[PASS] Original DedSec OS desktop, API boot, private file save/read boundary, blocked shell and unauthenticated access")
    finally:osport.stop()
