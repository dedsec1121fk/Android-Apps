"""Android presentation for the original script's stored username observations."""

def profile_section(evidence, greek):
    from html import escape
    from urllib.parse import urlsplit

    groups = []
    for entry in evidence:
        if entry.get("kind") != "native_username_sweep":
            continue
        metadata = entry.get("metadata") or {}
        handle = escape(str(metadata.get("username", "")))
        rows = []
        for row in metadata.get("results", []):
            result = row.get("result")
            if result not in ("probable", "possible"):
                continue
            site = escape(str(row.get("site", "")))
            url = str(row.get("url") or "")
            link = escape(url)
            if urlsplit(url).scheme.lower() in ("http", "https"):
                link = f'<a href="{escape(url, quote=True)}">{link}</a>'
            label = {"probable": "Πιθανό", "possible": "Ενδεχόμενο"}[result] if greek else result
            rows.append(f"<li><strong>{site} · @{handle}</strong> ({label})<br>{link}</li>")
        empty = "Καμία πιθανή αντιστοίχιση." if greek else "No probable or possible matches."
        groups.append("<ul>" + "".join(rows) + "</ul>" if rows else f"<p>@{handle} · {empty}</p>")
    if not groups:
        return ""
    title = "Προφίλ ανά πλατφόρμα" if greek else "Profiles by platform"
    return f'<section class="card"><h2>{title}</h2>{"".join(groups)}</section>'


def patch_report(source, greek):
    import inspect

    if "def profile_section(" in source:
        return source
    for anchor in ("def export_html(", "</header>", "</style>"):
        if anchor not in source:
            raise ValueError(f"Missing Digital Footprint report anchor {anchor}")
    source = source.replace("def export_html(", inspect.getsource(profile_section) + "\n\ndef export_html(", 1)
    source = source.replace("</header>", "</header>\n{profile_section(d['evidence'], " + str(greek) + ")}", 1)
    return source.replace("</style>", """
body {{ background:#100e15; color:#f8f6ff; line-height:1.55; }}
.card {{ background:#1b1721; color:#f8f6ff; overflow-wrap:anywhere; }}
.small {{ color:#ded6e6; opacity:1; }}
a,h1,h2,h3 {{ color:#d5c1ff; }}
svg text {{ fill:currentColor; }}
</style>""", 1)
