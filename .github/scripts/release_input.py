"""Share immutable URLs within a runner. Each caller checks its pinned digest."""
import hashlib, os, time, urllib.request, urllib.error
from pathlib import Path

def read_input(url, limit):
    root=os.environ.get("RUNNER_TEMP")
    cache=Path(root)/("launcher-input-"+hashlib.sha256(url.encode()).hexdigest()) if root else None
    if cache and cache.is_file():
        with cache.open("rb") as stream:
            return stream.read(limit)
    for delay in (0, 10, 30, 60):
        time.sleep(delay)
        try:
            with urllib.request.urlopen(url,timeout=60) as response:
                data=response.read(limit)
            if cache and len(data)<limit:
                cache.write_bytes(data)
            return data
        except OSError as error:
            if delay==60 or (isinstance(error,urllib.error.HTTPError) and error.code not in (429,500,502,503,504)):
                raise
            print("Transient source download failure, retrying",error,flush=True)
