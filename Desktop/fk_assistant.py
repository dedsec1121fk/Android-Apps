#!/usr/bin/env python3
"""FK desktop command assistant: local text commands and opt-in speech output.
No always-on microphone, cloud AI, background services or broad OS permissions.
"""
from __future__ import annotations
from datetime import datetime
import os
import ast
import operator
import platform
import re
import math
import unicodedata
from pathlib import Path
import shutil
import subprocess
import sys
from urllib.parse import quote_plus

def calculate(value: str) -> str:
    value=value.replace("×","*").replace("÷","/").replace("−","-")
    value=re.sub(r"(?<=[0-9])%", "/100", value)
    if len(value)>160 or not re.fullmatch(r"[0-9 .+*/()-]+",value):
        raise ValueError("Invalid expression")
    tree=ast.parse(value.strip(),mode="eval")
    ops={ast.Add:operator.add,ast.Sub:operator.sub,ast.Mult:operator.mul,ast.Div:operator.truediv}
    def visit(node,depth=0):
        if depth>24:raise ValueError("Expression too deep")
        if isinstance(node,ast.Constant) and type(node.value) in (int,float):result=float(node.value)
        elif isinstance(node,ast.UnaryOp) and type(node.op) in (ast.UAdd,ast.USub):
            result=visit(node.operand,depth+1)*(-1 if isinstance(node.op,ast.USub) else 1)
        elif isinstance(node,ast.BinOp) and type(node.op) in ops:result=ops[type(node.op)](visit(node.left,depth+1),visit(node.right,depth+1))
        else:raise ValueError("Unsupported expression")
        if not math.isfinite(result):raise ValueError("Result out of range")
        return result
    return format(visit(tree.body),".12g")

def fold(value):
    return "".join(c for c in unicodedata.normalize("NFD",value.casefold()) if not unicodedata.combining(c))

def respond(message: str, greek: bool = False) -> tuple[str, tuple[str, str] | None]:
    value = message.strip()
    value=re.sub(r"^(?:hey|hi|hello|γεια)\s+fk[\s,:!]+","",value,flags=re.I).strip()
    v = value.casefold()
    normalized=fold(value)
    for prefix in ("calculate ","compute ","υπολογισε "):
        if normalized.startswith(prefix):
            try:return (calculate(normalized[len(prefix):]),None)
            except (ValueError,SyntaxError,ArithmeticError):return ("Μη έγκυρος υπολογισμός." if greek else "Invalid calculation.",None)
    if normalized in {"disk space","free space","storage","αποθηκευτικος χωρος"}:
        total,used,free=shutil.disk_usage(Path.home())
        return (f"{'Ελεύθερα' if greek else 'Free'}: {free/2**30:.2f} GiB / {total/2**30:.2f} GiB",None)
    if normalized in {"system info","device specs","computer specs","πληροφοριες συστηματος"}:
        return (f"{platform.system()} {platform.release()} · {platform.machine()} · CPU threads: {os.cpu_count() or '?'}",None)
    if normalized in {"ram","memory usage","μνημη"}:
        try:
            values={line.split(":")[0]:int(line.split()[1]) for line in Path("/proc/meminfo").read_text().splitlines() if line.startswith(("MemTotal:","MemAvailable:"))}
            return (f"RAM: {values['MemAvailable']/1024:.0f} MiB / {values['MemTotal']/1024:.0f} MiB available",None)
        except (OSError,KeyError,ValueError):return ("RAM data unavailable",None)
    if normalized in {"downloads","open downloads","ληψεις","ανοιξε ληψεις"}:
        return ("Άνοιγμα λήψεων" if greek else "Opening Downloads",("folder",str(Path.home()/"Downloads")))
    if normalized in {"chatgpt","open chatgpt","ανοιξε chatgpt"}:
        return ("ChatGPT", ("url", "https://chatgpt.com/"))
    if normalized in {"website","open website","ιστοσελιδα"}:
        return ("DedSec Project",("url","https://ded-sec.space/"))
    if normalized in {"offline","do you need internet","χρειαζεσαι ιντερνετ"}:
        return ("Οι τοπικές εντολές λειτουργούν χωρίς σύνδεση." if greek else "Local commands run offline. Browser searches need internet.",None)
    if not v:
        return ("Γράψε μια εντολή." if greek else "Type a command.", None)
    if v in {"time", "ώρα", "τι ώρα είναι"}:
        return (datetime.now().strftime("%H:%M"), None)
    if v in {"date", "ημερομηνία", "σήμερα"}:
        return (datetime.now().strftime("%A, %d %B %Y"), None)
    if v in {"help", "βοήθεια", "commands"}:
        return (("Ώρα, ημερομηνία, υπολόγισε, μνήμη, πληροφορίες συστήματος, λήψεις, άνοιξε αρχεία, μεταφορά, αναζήτησε θέμα."
                 if greek else
                 "Time, date, calculate EXPRESSION, system info, RAM, disk space, downloads, open ChatGPT, website, open files, open transfer, search QUERY."), None)
    if v in {"transfer", "μεταφορά", "άνοιξε μεταφορά"}:
        return (("Άνοιγμα DedSec Transfer" if greek else "Opening DedSec Transfer",
                 ("transfer", "")))
    if v in {"open files", "files", "αρχεία", "άνοιξε αρχεία"}:
        return (("Άνοιγμα φακέλου χρήστη" if greek else "Opening your home folder",
                 ("folder", str(Path.home()))))
    for prefix in ("search ", "αναζήτησε ", "ψάξε "):
        if v.startswith(prefix):
            query = value[len(prefix):].strip()
            if query:
                return (("Άνοιγμα αναζήτησης" if greek else "Opening browser search",
                         ("url", "https://www.google.com/search?q=" + quote_plus(query))))
    return (("Η έκδοση υπολογιστή του FK υποστηρίζει συγκεκριμένες τοπικές εντολές. "
             "Γράψε «βοήθεια»." if greek else
             "FK Desktop supports a limited set of local commands. Type help."), None)

def speak(message: str) -> bool:
    """Speak only when user presses Read aloud. Never invokes a shell."""
    executable = shutil.which("espeak-ng") or shutil.which("espeak")
    if not executable:
        return False
    cmd = [executable, "--stdin"]
    try:
        subprocess.run(cmd, input=message, text=True, timeout=22, check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        return True
    except (OSError, subprocess.SubprocessError):
        return False
