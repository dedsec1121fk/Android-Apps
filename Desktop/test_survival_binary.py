#!/usr/bin/env python3
"""Verify packaged original Survival server and two language databases on loopback."""
import json, os, socket, subprocess, sys, tempfile, time, urllib.request
from pathlib import Path

def main(binary):
    with tempfile.TemporaryDirectory() as temp:
        with socket.socket() as sock:
            sock.bind(("127.0.0.1",0))
            port=sock.getsockname()[1]
        base=f"http://127.0.0.1:{port}"
        log=Path(temp)/"server.log"
        with log.open("w+") as stream:
            process=subprocess.Popen([binary,"--survival-server",str(port)],stdout=stream,stderr=subprocess.STDOUT,env={**os.environ,"HOME":temp,"PYTHONUNBUFFERED":"1"},start_new_session=True)
            try:
                def get(path):
                    with urllib.request.urlopen(base+path,timeout=60) as response:
                        return response.read()
                for _ in range(120):
                    if process.poll() is not None:raise RuntimeError("Packaged Survival server exited")
                    try:
                        html=get("/")
                        if b"Offline Survival" in html:break
                    except OSError:pass
                    time.sleep(.5)
                else:raise RuntimeError("Packaged Survival startup timed out")
                assert b"Offline Survival" in get("/reader.html")
                assert b"function go(" in get("/app.js")
                for language in ("en","el"):
                    data=json.loads(get("/api/categories?lang="+language))
                    assert data["categories"],language
                    cat=urllib.parse.quote(data["categories"][0]["name"])
                    rows=json.loads(get("/api/category?lang="+language+"&name="+cat))["results"]
                    assert rows,language
                    record=json.loads(get("/api/record?lang="+language+"&id="+urllib.parse.quote(str(rows[0]["id"]))))
                    assert record.get("id"),language
                    print("[PASS] Packaged original Survival category and record",language,flush=True)
            except Exception:
                stream.flush();print(log.read_text(errors="replace")[-6000:]);raise
            finally:
                if process.poll() is None:process.terminate()
                process.wait(timeout=20)
if __name__=="__main__":main(sys.argv[1])
