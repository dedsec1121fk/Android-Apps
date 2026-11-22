#!/usr/bin/env python3
"""Audit real APK payloads for attribution strings without changing signed APKs.

Reads APK ZIP resources, DEX, native libraries, assets and nested ZIPs (including
offline website snapshots). Reports literal matches only; obfuscated/encrypted
content and runtime downloaded pages cannot be certified by a static scan.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import zipfile
from collections import defaultdict
from pathlib import Path

NAMES = {
    "zyxen": r"zyxen(?:\.gr)?",
    "systems_engineered": r"systems[\s_\x00-]{0,8}engineered",
    "help_by": r"help[\s_\x00-]{0,5}by\s*:",
    "credits": r"(?<![a-z])credits?(?![a-z])",
    "acknowledgements": r"acknowledg(?:e)?ments?|special\s+thanks",
    "author_attribution": r"(?:developed|created|designed|made|built)[\s_-]{1,8}by\s*:",
}
PATTERNS = {name: re.compile(expr, re.IGNORECASE) for name, expr in NAMES.items()}
HEX = {name: re.compile(pat.pattern.encode("ascii"), re.IGNORECASE)
       for name, pat in PATTERNS.items()}
MAX_MATCHES_PER_KIND = 24
MAX_SCAN_BYTES_PER_MEMBER = 250 * 1024 * 1024
MAX_NESTED_ARCHIVE = 140 * 1024 * 1024
TEXT_EXTENSIONS = {".html", ".htm", ".txt", ".xml", ".json", ".md", ".js",
                   ".css", ".py", ".properties", ".svg", ".yaml", ".yml"}


def audit_apk(path: Path, label: str) -> dict:
    record = {"apk": label, "filename": str(path), "bytes": path.stat().st_size,
              "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
              "members_scanned": 0, "truncated_members": [], "matches": [],
              "errors": []}
    counts = defaultdict(int)

    def capture(blob: bytes, entry: str) -> None:
        # DEX/.arsc strings are encoded as modified UTF-8 or UTF-16LE. Raw
        # substring matching remains reliable for ordinary ASCII name labels.
        for kind, rx in HEX.items():
            for match in rx.finditer(blob):
                if counts[kind] >= MAX_MATCHES_PER_KIND:
                    break
                counts[kind] += 1
                around = blob[max(0, match.start()-48): min(len(blob),match.end()+85)]
                excerpt = "".join(chr(c) if 32 <= c < 127 else " " for c in around)
                record["matches"].append(
                    {"kind": kind, "entry": entry, "encoding": "ascii",
                     "excerpt": excerpt[:180]})
            if counts[kind] >= MAX_MATCHES_PER_KIND:
                continue
            # Any attribution can also appear in UTF-16 XML/Android resources.
            if kind == "zyxen":
                needles = (b"z\x00y\x00x\x00e\x00n\x00", b"\x00z\x00y\x00x\x00e\x00n")
            elif kind == "credits":
                needles = (b"c\x00r\x00e\x00d\x00i\x00t\x00",)
            else:
                continue
            lower = blob.lower()
            for needle in needles:
                pos = lower.find(needle)
                if pos >= 0 and counts[kind] < MAX_MATCHES_PER_KIND:
                    counts[kind] += 1
                    record["matches"].append(
                        {"kind": kind, "entry": entry, "encoding": "utf16",
                         "excerpt": repr(blob[max(0, pos-20):pos+85])[:180]})

    def walk_zip(container: zipfile.ZipFile, prefix: str, depth: int = 0) -> None:
        for member in container.infolist():
            if member.is_dir():
                continue
            identity = f"{prefix}/{member.filename}"
            if member.file_size > MAX_SCAN_BYTES_PER_MEMBER:
                record["truncated_members"].append(identity + " (oversize)")
                continue
            try:
                with container.open(member) as fp:
                    payload = fp.read(MAX_SCAN_BYTES_PER_MEMBER + 1)
                if len(payload) > MAX_SCAN_BYTES_PER_MEMBER:
                    record["truncated_members"].append(identity + " (read limit)")
                    continue
                record["members_scanned"] += 1
                capture(payload, identity)
                if depth < 2 and member.filename.lower().endswith(
                        (".zip", ".jar", ".apk", ".whl", ".aar")) and (
                        len(payload) < MAX_NESTED_ARCHIVE):
                    try:
                        with zipfile.ZipFile(io.BytesIO(payload)) as inner:
                            walk_zip(inner, identity, depth + 1)
                    except (zipfile.BadZipFile, OSError, RuntimeError) as error:
                        record["errors"].append(identity + ": " + str(error)[:90])
            except (OSError, RuntimeError, zipfile.BadZipFile) as error:
                record["errors"].append(identity + ": " + str(error)[:90])

    try:
        with zipfile.ZipFile(path) as apk:
            record["zip_integrity"] = apk.testzip() is None
            walk_zip(apk, label)
    except (OSError, zipfile.BadZipFile) as error:
        record["errors"].append(str(error))
        record["zip_integrity"] = False
    record["counts"] = dict(counts)
    return record


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--report-dir", default="/tmp/apk-credits-audit")
    ap.add_argument("--fail-on-legacy-credit", action="store_true",
                    help="Fail CI if Zyxen or Systems Engineered is found in a compiled APK")
    ap.add_argument("roots", nargs="+")
    args = ap.parse_args()
    roots = [Path(r) for r in args.roots]
    files = []
    for root in roots:
        files += [root] if root.is_file() and root.suffix.lower() == ".apk" else (
            list(root.rglob("*.apk")) if root.is_dir() else [])
    files = sorted(set(f for f in files if "qa-fixtures" not in str(f)))
    if not files:
        raise SystemExit("ERROR: zero APKs available to inspect")
    out = Path(args.report_dir)
    out.mkdir(parents=True, exist_ok=True)
    reports = []
    for path in files:
        report = audit_apk(path, path.as_posix())
        reports.append(report)
        print(f"[APK] {path} | scanned {report['members_scanned']} ZIP members | "
              f"zyxen={report['counts'].get('zyxen',0)} "
              f"credits={report['counts'].get('credits',0)} "
              f"errors={len(report['errors'])}", flush=True)
        for finding in report["matches"]:
            if finding["kind"] in ("zyxen", "systems_engineered", "help_by",
                                   "author_attribution", "acknowledgements"):
                print("   [ATTRIBUTION]", finding["kind"], finding["entry"],
                      finding["excerpt"], flush=True)
    (out / "apk-credit-audit.json").write_text(
        json.dumps(reports, ensure_ascii=False, indent=2), encoding="utf-8")
    rows = ["# DedSec APK binary credits/attribution audit",
            "",
            "Static literal scan of compiled APK entries, including bundled DEX,",
            "resources, native libraries and up to two layers of nested ZIP assets.",
            "No signed APKs were modified. Encrypted, obfuscated, dynamically loaded",
            "or invisible resources cannot be ruled out by this test.",
            "",
            "| APK | ZIP valid | Members | Zyxen | Systems Engineered | Help By | Credits string |",
            "|---|---|---:|---:|---:|---:|---:|"]
    for x in reports:
        c = x["counts"]
        rows.append(f"| {x['apk']} | {x['zip_integrity']} | {x['members_scanned']} "
                    f"| {c.get('zyxen',0)} | {c.get('systems_engineered',0)} "
                    f"| {c.get('help_by',0)} | {c.get('credits',0)} |")
    rows += ["", "## Attribution/string locations", ""]
    for x in reports:
        hits = [y for y in x["matches"]
                if y["kind"] not in ("credits",)]
        if not hits:
            continue
        rows.append("### " + x["apk"])
        rows.extend("- " + h["kind"] + " in \`" + h["entry"] +
                    "\` — \`" + h["excerpt"].replace("|", "¦") + "\`" for h in hits)
    (out / "apk-credit-audit.md").write_text(
        "\n".join(rows) + "\n", encoding="utf-8")
    if any(x["counts"].get("zyxen") or x["counts"].get("systems_engineered")
           for x in reports):
        print("[RESULT] Legacy third-party attribution found in one or more APKs")
        if args.fail_on_legacy_credit:
            raise SystemExit("ERROR: APK still contains the obsolete Zyxen attribution")
    else:
        print("[RESULT] No literal Zyxen / Systems Engineered references in scanned APK entries")
    if any(not x["zip_integrity"] for x in reports):
        raise SystemExit("ERROR: invalid signed APK archive found")


if __name__ == "__main__":
    main()
