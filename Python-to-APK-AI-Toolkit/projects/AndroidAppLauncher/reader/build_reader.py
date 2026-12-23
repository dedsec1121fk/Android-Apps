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
    lines = raw.split("\n")
    parts = [STYLE, "<a href='index.html'>‹ Scripts / Σενάρια</a><h1>" + esc(name) + "</h1>"]
    parts.append("""<style>button{padding:.7rem;background:#d8b8ff;color:#211b2a;border:0;border-radius:.5rem}
    .continuous details>summary,.continuous details>p,.continuous details:not(.code){display:none}
    .continuous pre{margin:0;padding:0;overflow:visible}
    .continuous{overflow:auto;background:#211b2a;padding:1rem}
    .continuous code:empty:after{content:"\\00a0"}</style>
    <button id="whole" aria-pressed="false" hidden>Full source / Πλήρης κώδικας</button>
    <script>
    document.addEventListener('DOMContentLoaded', () => {
      const button = document.getElementById('whole');
      const view = document.getElementById('sections');
      button.hidden = false;
      button.onclick = () => {
        const full = view.classList.toggle('continuous');
        button.setAttribute('aria-pressed', String(full));
        button.textContent = full ? 'Sections / Ενότητες' : 'Full source / Πλήρης κώδικας';
        for (const section of view.querySelectorAll('details.code')) {
          if (full) section.dataset.wasOpen = String(section.open);
          section.open = full || section.dataset.wasOpen === 'true';
        }
      };
    });
    </script><div id="sections">""")
    # Keep large files readable without building a huge annotated syntax tree.
    nodes = ast.parse(raw).body if len(raw) < 1_000_000 else []
    if not nodes:
        for i in range(0, len(lines), 300):
            end = min(i+300, len(lines))
            content = esc("\n".join(lines[i:end]))
            parts.append(f'<details class="code"><summary>{i+1}–{end}</summary><pre><code>{content}</code></pre></details>')
        return "".join(parts) + "</div>"
    definitions = [(i, node.name) for i, node in enumerate(nodes)
                   if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef))]
    if definitions:
        links = "".join(f'<li><a href="#section-{i}">{esc(label)}</a></li>' for i, label in definitions)
        parts.append("<details><summary>Functions and classes / Συναρτήσεις και κλάσεις</summary><ul>" + links + "</ul></details>")
    start = 0
    for i, node in enumerate(nodes):
        end = len(lines) if i == len(nodes)-1 else node.end_lineno
        if end <= start:
            continue
        title, notes = describe(node)
        content = "\n".join(lines[start:end])
        parts.append(f'<a id="section-{i}"></a><details class="code"><summary>{start+1}–{end} · {esc(title)}</summary>')
        parts.extend("<p>" + esc(note) + "</p>" for note in notes)
        parts.append("<pre><code>" + esc(content) + "</code></pre></details>")
        start = end
    return "".join(parts) + "</div>"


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

GUIDES = {
    "Settings": [
        "Back up your preferences before changing desktop or shell settings. Test a single change and confirm that you can restore it.",
        "Κράτησε αντίγραφο των ρυθμίσεων πριν αλλάξεις την επιφάνεια εργασίας ή το κέλυφος. Δοκίμασε μία αλλαγή και έλεγξε την επαναφορά."
    ],
    "Trojan": [
        "Check app publishers and permissions. If a device may be compromised, disconnect it and secure accounts from a trusted device.",
        "Έλεγξε εκδότες και δικαιώματα εφαρμογών. Αν υποψιάζεσαι μόλυνση, αποσύνδεσε τη συσκευή και ασφάλισε τους λογαριασμούς από αξιόπιστη συσκευή."
    ],
    "Free Internet": [
        "Check who operates a network before joining. Avoid installing certificates from unknown hotspots and disable automatic reconnection.",
        "Έλεγξε τον πάροχο του δικτύου. Απόφυγε πιστοποιητικά από άγνωστα σημεία πρόσβασης και απενεργοποίησε την αυτόματη επανασύνδεση."
    ],
    "Bug Hunter": [
        "Keep a record of affected versions, observed behavior and fixes. Remove secrets and personal data before reporting a bug privately.",
        "Κατέγραψε εκδόσεις, συμπτώματα και διορθώσεις. Αφαίρεσε μυστικά και προσωπικά δεδομένα πριν αναφέρεις ιδιωτικά το σφάλμα."
    ],
    "Dark": [
        "Treat unfamiliar downloads as untrusted. Keep your browser updated and avoid opening unexpected attachments.",
        "Αντιμετώπισε άγνωστες λήψεις με προσοχή. Ενημέρωσε τον περιηγητή και απόφυγε απρόσμενα συνημμένα."
    ],
    "DedSec's Network": [
        "Review the devices on your router using its administration page. Update firmware and remove obsolete permissions.",
        "Έλεγξε τις συσκευές στη σελίδα διαχείρισης του δρομολογητή. Ενημέρωσε το υλικολογισμικό και αφαίρεσε περιττά δικαιώματα."
    ],
    "Digital Footprint Finder": [
        "Review your own public profiles while signed out. Remove old contact details and request deletion of accounts you no longer use.",
        "Έλεγξε τα δημόσια προφίλ σου χωρίς σύνδεση. Αφαίρεσε παλιά στοιχεία επικοινωνίας και ζήτησε διαγραφή ανενεργών λογαριασμών."
    ],
    "Masker": [
        "Short links hide their destination. For account alerts, open the official app directly instead of following the link.",
        "Οι σύντομοι σύνδεσμοι κρύβουν τον προορισμό. Για ειδοποιήσεις λογαριασμού άνοιξε απευθείας την επίσημη εφαρμογή."
    ],
    "Sod": [
        "If service availability drops, check the provider status page and record times and error messages for support.",
        "Αν υπάρχουν διακοπές υπηρεσίας, έλεγξε τη σελίδα κατάστασης του παρόχου και σημείωσε ώρες και μηνύματα σφάλματος για την υποστήριξη."
    ]
}

def build(destination, checkout=None):
    catalog = json.loads(Path(__file__).with_name("catalog.json").read_text())
    folder = destination / "reader"
    folder.mkdir(parents=True, exist_ok=True)
    groups = defaultdict(list)
    lesson_pages = {}
    sources = {}
    records = catalog["scripts"]
    names = {r["path"] for r in records}
    if len(names) != len(records):
        raise ValueError("Duplicate reader paths")
    savior = Path(__file__).resolve().parents[4] / "Android Savior.py"
    if savior.is_file():
        records.append({"path": "Scripts/Android Savior.py", "local": savior})
    for i, record in enumerate(records):
        name = record["path"]
        path = Path(name)
        group = str(path.parent.relative_to("Scripts"))
        links = groups[group]
        topic = LESSON_TOPICS.get(path.parent.name, path.parent.name)
        if "local" in record:
            page = "savior.html"
            data = record["local"].read_text(encoding="utf-8-sig")
            (folder/page).write_text(script_page(data, path.name), encoding="utf-8")
            links.append(f'<li data-source="yes"><a href="{page}">{esc(path.name)}</a></li>')
        elif topic in DEFENSIVE_LESSONS and record.get("blob"):
            raise ValueError("Lesson-only entry: " + name)
        elif record.get("blob"):
            if record["blob"] in sources:
                page = sources[record["blob"]]
                links.append(f'<li data-source="yes"><a href="{page}">{esc(path.name)}</a></li>')
                continue
            if checkout:
                data = (checkout / name).read_bytes()
            else:
                url = "https://raw.githubusercontent.com/dedsec1121fk/DedSec-Project/" + catalog["revision"] + "/" + quote(name)
                with urlopen(url, timeout=90) as src:
                    data = src.read()
            if hashlib.sha1(f"blob {len(data)}\0".encode()+data).hexdigest() != record["blob"]:
                raise ValueError("Source revision mismatch: " + name)
            page = f"s{i}.html"
            sources[record["blob"]] = page
            (folder/page).write_text(script_page(data.decode("utf-8-sig"), path.name), encoding="utf-8")
            links.append(f'<li data-source="yes"><a href="{page}">{esc(path.name)}</a></li>')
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
            english, greek = GUIDES[path.stem]
            page = f"guide-{i}.html"
            (folder/page).write_text(
                STYLE + "<a href='index.html'>‹ Scripts / Σενάρια</a>"
                + f"<h1>{esc(path.name)}</h1><p lang='en'>{esc(english)}</p><p lang='el'>{esc(greek)}</p>",
                encoding="utf-8",
            )
            links.append(f'<li><a href="{page}">{esc(path.name)}</a> · Guide / Οδηγός</li>')
    sections = []
    for group, links in groups.items():
        heading = "Project scripts / Σενάρια έργου" if group == "." else esc(group)
        sections.append(f"<details><summary>{heading}</summary><ul>{''.join(links)}</ul></details>")
    total = len(catalog["scripts"])
    offline = sum(bool(record.get("blob") or record.get("local")) for record in records)
    intro = (f"<h1>DedSec Scripts Reader</h1><p>{total} indexed · {offline} with offline source · {total-offline} guides"
             f"<br>{total} στον κατάλογο · {offline} με πηγαίο κώδικα εκτός σύνδεσης · {total-offline} οδηγοί</p>"
             "<label for='query'>Search scripts / Αναζήτηση σεναρίων</label>"
             "<input id='query' type='search' autocomplete='off'>"
             "<label><input id='onlySource' type='checkbox' style='width:auto'> Full source only / Μόνο πλήρης κώδικας</label>"
             "<p id='count' aria-live='polite'></p>")
    filter_script = """<script>
    const query = document.getElementById('query');
    const groups = document.querySelectorAll('details');
    const onlySource = document.getElementById('onlySource');
    function filterRows() {
      const term = query.value.trim().toLocaleLowerCase();
      let count = 0;
      for (const group of groups) {
        const heading = group.querySelector('summary').textContent.toLocaleLowerCase();
        let hits = 0;
        for (const row of group.querySelectorAll('li')) {
          const match = (!onlySource.checked || row.dataset.source === 'yes') &&
            (!term || (heading + ' ' + row.textContent.toLocaleLowerCase()).includes(term));
          row.hidden = !match;
          if (match) hits++;
        }
        group.hidden = hits === 0;
        group.open = Boolean(term) || onlySource.checked;
        count += hits;
      }
      document.getElementById('count').textContent = term || onlySource.checked ? count + ' results / αποτελέσματα' : '';
    }
    query.addEventListener('input', filterRows);
    onlySource.addEventListener('change', filterRows);
    </script>"""
    (folder/"index.html").write_text(STYLE+intro+"".join(sections)+filter_script, encoding="utf-8")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("destination", type=Path)
    parser.add_argument("--checkout", type=Path)
    args = parser.parse_args()
    build(args.destination, args.checkout)
