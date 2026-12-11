"""Generate offline reading pages from pinned project source. Never execute a script."""
import argparse
import ast
import hashlib
import html
import json
from pathlib import Path
from urllib.parse import quote
from urllib.request import urlopen

STYLE = """<meta charset=utf-8><meta name=viewport content="width=device-width, initial-scale=1">
<style>body{background:#16121c;color:#eee5f8;font:17px/1.5 system-ui;max-width:60rem;margin:auto;padding:1.2rem}
a,summary{color:#d8b8ff}summary{cursor:pointer;padding:.6rem 0}pre{overflow:auto;background:#211b2a;padding:1rem}
li{margin:.5rem 0}h1{line-height:1.2}</style>"""
esc = html.escape

def describe(node):
    if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)):
        doc = ast.get_docstring(node)
        parts = [doc] if doc else []
        if isinstance(node, ast.ClassDef):
            parts.append("Methods / Μέθοδοι: " + ", ".join(n.name for n in node.body if isinstance(n, ast.FunctionDef)))
        else:
            args = [a.arg for a in node.args.posonlyargs + node.args.args + node.args.kwonlyargs]
            parts.append("Parameters / Παράμετροι: " + (", ".join(args) or "—"))
            calls = list(dict.fromkeys(ast.unparse(n.func) for n in ast.walk(node) if isinstance(n, ast.Call)))
            if calls:
                parts.append("Calls / Κλήσεις: " + ", ".join(calls[:12]))
            returns = [ast.unparse(n.value) for n in ast.walk(node) if isinstance(n, ast.Return) and n.value]
            if returns:
                parts.append("Return values / Επιστρεφόμενες τιμές: " + ", ".join(returns)[:460])
        return node.name, parts
    if isinstance(node, (ast.Import, ast.ImportFrom)):
        return "Imports / Εισαγωγές", ["Dependencies / Εξαρτήσεις: " + ast.unparse(node)]
    if isinstance(node, ast.If):
        return "Branch / Συνθήκη", ["Condition / Έλεγχος: " + ast.unparse(node.test)]
    if isinstance(node, (ast.Assign, ast.AnnAssign)):
        targets = node.targets if isinstance(node, ast.Assign) else [node.target]
        return "Definition / Ορισμός", [", ".join(ast.unparse(t) for t in targets)]
    return type(node).__name__, []

def script_page(raw, name):
    lines = raw.splitlines()
    nodes = ast.parse(raw).body
    parts = [STYLE, "<a href='index.html'>‹ Scripts / Σενάρια</a><h1>" + esc(name) + "</h1>"]
    start = 0
    for i, node in enumerate(nodes):
        end = len(lines) if i == len(nodes)-1 else node.end_lineno
        title, notes = describe(node)
        content = "\n".join(lines[start:end])
        parts.append(f"<details><summary>{start+1}–{end} · {esc(title)}</summary>")
        parts.extend("<p>" + esc(note) + "</p>" for note in notes)
        parts.append("<pre><code>" + esc(content) + "</code></pre></details>")
        start = end
    return "".join(parts)

def build(destination, checkout=None):
    catalog = json.loads(Path(__file__).with_name("catalog.json").read_text())
    folder = destination / "reader"
    folder.mkdir(parents=True, exist_ok=True)
    links = []
    for i, record in enumerate(catalog["scripts"]):
        name = record["path"]
        if record.get("blob"):
            if checkout:
                data = (checkout / name).read_bytes()
            else:
                url = "https://raw.githubusercontent.com/dedsec1121fk/DedSec/" + catalog["revision"] + "/" + quote(name)
                with urlopen(url, timeout=90) as src:
                    data = src.read()
            if hashlib.sha1(f"blob {len(data)}\0".encode()+data).hexdigest() != record["blob"]:
                raise ValueError("Source revision mismatch: " + name)
            page = f"s{i}.html"
            (folder/page).write_text(script_page(data.decode("utf-8-sig"), name), encoding="utf-8")
            links.append(f'<li><a href="{page}">{esc(name)}</a></li>')
        else:
            links.append("<li>" + esc(name) + " · Catalog only / Μόνο κατάλογος</li>")
    (folder/"index.html").write_text(STYLE+"<h1>DedSec Scripts Reader</h1><ul>"+"".join(links)+"</ul>", encoding="utf-8")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("destination", type=Path)
    parser.add_argument("--checkout", type=Path)
    args = parser.parse_args()
    build(args.destination, args.checkout)
