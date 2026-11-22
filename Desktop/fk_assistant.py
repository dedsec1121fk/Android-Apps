#!/usr/bin/env python3
"""FK desktop command assistant: local text commands and opt-in speech output.
No always-on microphone, cloud AI, background services or broad OS permissions.
"""
from __future__ import annotations
from datetime import datetime
import os
from pathlib import Path
import shutil
import subprocess
import sys
from urllib.parse import quote_plus

def respond(message: str, greek: bool = False) -> tuple[str, tuple[str, str] | None]:
    value = message.strip()
    v = value.casefold()
    if not v:
        return ("Γράψε μια εντολή." if greek else "Type a command.", None)
    if v in {"time", "ώρα", "τι ώρα είναι"}:
        return (datetime.now().strftime("%H:%M"), None)
    if v in {"date", "ημερομηνία", "σήμερα"}:
        return (datetime.now().strftime("%A, %d %B %Y"), None)
    if v in {"help", "βοήθεια", "commands"}:
        return (("Ώρα, ημερομηνία, άνοιξε αρχεία, άνοιξε μεταφορά, αναζήτησε θέμα."
                 if greek else
                 "Time, date, open files, open transfer, search QUERY."), None)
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
    if sys.platform == "win32":
        exe = shutil.which("powershell") or shutil.which("pwsh")
        if not exe:
            return False
        # Send text through stdin rather than interpolating it into a command.
        script = ("Add-Type -AssemblyName System.Speech; "
                  "$s=New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                  "$s.Speak([Console]::In.ReadToEnd())")
        cmd = [exe, "-NoProfile", "-NonInteractive", "-Command", script]
    else:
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
