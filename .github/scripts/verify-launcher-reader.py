#!/usr/bin/env python3
"""Check signed APK contents without executing any embedded code."""
from pathlib import Path
import collections, hashlib, html, json, re, sys, zipfile

root = Path(__file__).resolve().parents[2]
reader = root / "Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/reader"
scripts = json.loads((reader / "catalog.json").read_text())["scripts"]
savior = (root / "Android Savior.py").read_bytes()
activity = (reader / "src/main/java/com/dedsec/scriptsreader/ReaderActivity.java").read_text()
pattern = json.loads(re.search(r'path\.matches\(("[^"]+")\)', activity)[1])
forbidden = ["../other.html", "other.html", "s1.html/extra", "index.js"]
assert not any(re.fullmatch(pattern, "/android_asset/reader/" + p) for p in forbidden)

def blob(data):
    return hashlib.sha1(f"blob {len(data)}\0".encode() + data).hexdigest()

def verify(apk):
    with zipfile.ZipFile(apk) as archive:
        assert archive.read("assets/Android Savior.py") == savior, "Stale Savior script"
        def page(name):
            assert re.fullmatch(pattern, "/android_asset/reader/" + name), name
            return archive.read("assets/reader/" + name).decode()
        index = page("index.html")
        links = re.findall(r'<li[^>]*>.*?href="([^"]+)"', index)
        assert len(links) == len(scripts) + 1 and "Catalog only" not in index
        wanted = collections.Counter(r["blob"] for r in scripts if r.get("blob"))
        wanted[blob(savior)] += 1
        found = collections.Counter()
        for name, count in collections.Counter(links).items():
            data = page(name)
            assert "index.html" in data
            if name.startswith("s"):
                sections = re.findall(r"<pre><code>(.*?)</code></pre>", data, re.S)
                assert sections, name
                raw = "\n".join(map(html.unescape, sections)).encode()
                if name == "savior.html":
                    assert raw == savior
                found[blob(raw)] += count
            else:
                assert "lang='en'" in data and "lang='el'" in data
        assert found == wanted, "Missing, changed or duplicated offline source"
        print(f"[PASS] {Path(apk).name}: {len(links)} Reader links, {sum(found.values())} source entries and exact Android Savior script")
if __name__ == "__main__":
    verify(sys.argv[1])
