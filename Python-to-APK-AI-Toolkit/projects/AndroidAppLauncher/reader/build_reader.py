"""Generate offline reading pages from pinned project source. Never execute a script."""
import argparse
import ast
import hashlib
from collections import defaultdict, deque
from itertools import islice
import html
import json
from pathlib import Path
from urllib.parse import quote
from urllib.request import urlopen

STYLE = """<meta charset=utf-8><meta name=viewport content="width=device-width, initial-scale=1">
<style>body{background:#16121c;color:#eee5f8;font:17px/1.5 system-ui;max-width:60rem;margin:auto;padding:1.2rem}
a,summary{color:#d8b8ff}summary{cursor:pointer;padding:.6rem 0}pre{overflow:auto;background:#211b2a;padding:1rem}
input{width:100%;padding:.75rem;box-sizing:border-box;font:inherit;color:inherit;background:#211b2a;border:1px solid #9380a1;border-radius:8px}li{margin:.5rem 0}h1{line-height:1.2}</style>"""
esc = html.escape

def section_notes(node):
    """Describe control flow at its own scope, without walking nested functions."""
    children = deque(ast.iter_child_nodes(node))
    while children:
        child = children.popleft()
        if isinstance(child, ast.If):
            yield ("Branch / Συνθήκη: " + ast.unparse(child.test))[:240]
        elif isinstance(child, (ast.For, ast.AsyncFor)):
            expression = f"{ast.unparse(child.target)} ← {ast.unparse(child.iter)}"
            yield ("Iteration / Επανάληψη: " + expression)[:240]
        elif isinstance(child, ast.While):
            yield ("Loop condition / Συνθήκη βρόχου: " + ast.unparse(child.test))[:240]
        elif isinstance(child, ast.ExceptHandler):
            handled = ast.unparse(child.type) if child.type else "all exceptions"
            yield ("Handles / Χειρίζεται: " + handled)[:240]
        elif isinstance(child, ast.With):
            contexts = ", ".join(ast.unparse(item.context_expr) for item in child.items)
            yield ("Managed resources / Πόροι: " + contexts)[:240]
        if not isinstance(child, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef, ast.Lambda)):
            children.extend(ast.iter_child_nodes(child))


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
            parts.extend(islice(dict.fromkeys(islice(section_notes(node), 25)), 8))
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
    definitions = [(i, node.name) for i, node in enumerate(nodes)
                   if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef))]
    if definitions:
        links = "".join(f'<li><a href="#section-{i}">{esc(label)}</a></li>' for i, label in definitions)
        parts.append("<details><summary>Functions and classes / Συναρτήσεις και κλάσεις</summary><ul>" + links + "</ul></details>")
    start = 0
    for i, node in enumerate(nodes):
        end = len(lines) if i == len(nodes)-1 else node.end_lineno
        title, notes = describe(node)
        content = "\n".join(lines[start:end])
        parts.append(f'<a id="section-{i}"></a><details><summary>{start+1}–{end} · {esc(title)}</summary>')
        parts.extend("<p>" + esc(note) + "</p>" for note in notes)
        parts.append("<pre><code>" + esc(content) + "</code></pre></details>")
        start = end
    return "".join(parts)


# Catalog entries in these folders share an offline defensive lesson.
DEFENSIVE_LESSONS = {
    "Fake Pages": (
        "Recognizing impersonation / Αναγνώριση πλαστοπροσωπίας",
        "A familiar logo or a promised reward does not establish who operates a page. "
        "Open the service through its saved address or official app. Check the full domain. "
        "If you already entered a password, change it from the official service, revoke other sessions, and report the incident.",
        "Ένα γνωστό λογότυπο ή μια υπόσχεση ανταμοιβής δεν αποδεικνύει ποιος διαχειρίζεται τη σελίδα. "
        "Άνοιξε την υπηρεσία από την αποθηκευμένη διεύθυνση ή την επίσημη εφαρμογή. Έλεγξε ολόκληρο το όνομα τομέα. "
        "Αν έδωσες ήδη κωδικό, άλλαξέ τον στην επίσημη υπηρεσία, αποσύνδεσε τις υπόλοιπες συνεδρίες και ανέφερε το συμβάν.",
    ),
    "Personal Information Capture": (
        "Protecting sensitive information / Προστασία ευαίσθητων πληροφοριών",
        "Review why a site needs access to a camera, microphone, location, or other sensitive information. "
        "Deny unexpected requests and review previously granted site permissions in browser settings. "
        "If you entered payment details on a suspicious page, contact the card issuer through its official channel.",
        "Έλεγξε γιατί ένας ιστότοπος ζητά κάμερα, μικρόφωνο, τοποθεσία ή άλλες ευαίσθητες πληροφορίες. "
        "Απόρριψε απρόσμενα αιτήματα και έλεγξε τις άδειες ιστοτόπων στις ρυθμίσεις του προγράμματος περιήγησης. "
        "Αν έδωσες στοιχεία κάρτας σε ύποπτη σελίδα, επικοινώνησε με τον εκδότη από επίσημο κανάλι.",
    ),
}

LESSON_TOPICS = {
    "Πλαστές Σελίδες": "Fake Pages",
    "Συλλογή Προσωπικών Πληροφοριών": "Personal Information Capture",
}

def build(destination, checkout=None):
    catalog = json.loads(Path(__file__).with_name("catalog.json").read_text())
    folder = destination / "reader"
    folder.mkdir(parents=True, exist_ok=True)
    groups = defaultdict(list)
    lesson_pages = {}
    for i, record in enumerate(catalog["scripts"]):
        name = record["path"]
        path = Path(name)
        group = str(path.parent.relative_to("Scripts"))
        links = groups[group]
        topic = LESSON_TOPICS.get(path.parent.name, path.parent.name)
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
            links.append(f'<li><a href="{page}">{esc(path.name)}</a></li>')
        elif topic in DEFENSIVE_LESSONS:
            if topic not in lesson_pages:
                page = f"lesson-{len(lesson_pages)}.html"
                title, english, greek = DEFENSIVE_LESSONS[topic]
                lesson_pages[topic] = page
                (folder / page).write_text(
                    STYLE + "<a href='index.html'>‹ Scripts / Σενάρια</a>"
                    + f"<h1>{esc(title)}</h1><p lang='en'>{esc(english)}</p><p lang='el'>{esc(greek)}</p>",
                    encoding="utf-8",
                )
            links.append(f'<li>{esc(path.name)} · <a href="{lesson_pages[topic]}">'
                         'Defensive lesson / Μάθημα προστασίας</a></li>')
        else:
            links.append("<li>" + esc(path.name) + " · Catalog only / Μόνο κατάλογος</li>")
    sections = []
    for group, links in groups.items():
        heading = "Project scripts / Σενάρια έργου" if group == "." else esc(group)
        sections.append(f"<details><summary>{heading}</summary><ul>{''.join(links)}</ul></details>")
    total = len(catalog["scripts"])
    offline = sum(bool(record.get("blob")) for record in catalog["scripts"])
    intro = (f"<h1>DedSec Scripts Reader</h1><p>{total} indexed · {offline} with offline source"
             f"<br>{total} στον κατάλογο · {offline} με πηγαίο κώδικα εκτός σύνδεσης</p>"
             "<label for='query'>Search scripts / Αναζήτηση σεναρίων</label>"
             "<input id='query' type='search' autocomplete='off'>"
             "<p id='count' aria-live='polite'></p>")
    filter_script = """<script>
    const query = document.getElementById('query');
    const groups = document.querySelectorAll('details');
    query.addEventListener('input', () => {
      const term = query.value.trim().toLocaleLowerCase();
      let count = 0;
      for (const group of groups) {
        const heading = group.querySelector('summary').textContent.toLocaleLowerCase();
        let hits = 0;
        for (const row of group.querySelectorAll('li')) {
          const match = !term || (heading + ' ' + row.textContent.toLocaleLowerCase()).includes(term);
          row.hidden = !match;
          if (match) hits++;
        }
        group.hidden = hits === 0;
        group.open = Boolean(term);
        count += hits;
      }
      document.getElementById('count').textContent = term ? count + ' results / αποτελέσματα' : '';
    });
    </script>"""
    (folder/"index.html").write_text(STYLE+intro+"".join(sections)+filter_script, encoding="utf-8")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("destination", type=Path)
    parser.add_argument("--checkout", type=Path)
    args = parser.parse_args()
    build(args.destination, args.checkout)
