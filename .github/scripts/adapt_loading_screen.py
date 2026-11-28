"""Adapt original Loading Screen menu to the local Android terminal, without shell rc execution."""
import ast
def adapt(source):
    greek="Προσαρμοσμένη οθόνη φόρτωσης" in source
    def replace(name,body):
        nonlocal source
        node=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef) and n.name==name)
        lines=source.splitlines(keepends=True)
        lines[node.body[0].lineno-1:node.end_lineno]=["    "+line+"\n" for line in body.splitlines()]
        source="".join(lines)
    def message(en,el):return repr(el if greek else en)
    installed=message("Loading screen installed for the DedSec local terminal.","Η οθόνη φόρτωσης εγκαταστάθηκε στο τοπικό τερματικό DedSec.")
    failed=message("Unable to save loading screen. Delay must be 0–30 seconds; artwork at most 8000 characters.","Αδυναμία αποθήκευσης. Καθυστέρηση 0–30 δευτερόλεπτα, έως 8000 χαρακτήρες.")
    replace("install_loading_screen","from dedsec_script_console import set_terminal_banner\nprint("+installed+" if set_terminal_banner(center_ascii(ART1),seconds) else "+failed+")")
    replace("install_custom_loading_screen","from dedsec_script_console import set_terminal_banner\nprint("+message("Paste custom ASCII art; submit an empty line to finish.","Επικολλήστε ASCII art· στείλτε κενή γραμμή για ολοκλήρωση.")+")\nlines=[]\nwhile True:\n    line=input()\n    if not line.strip():break\n    lines.append(line)\n    if sum(len(x)+1 for x in lines)>8000:\n        print("+failed+");return\nprint("+installed+" if lines and set_terminal_banner(center_ascii('\\n'.join(lines)),seconds) else "+failed+")")
    replace("remove_loading_screen","from dedsec_script_console import remove_terminal_banner\nprint("+message("Loading screen removed.","Η οθόνη φόρτωσης αφαιρέθηκε.")+" if remove_terminal_banner() else "+failed+")")
    replace("update_delay","from dedsec_script_console import update_terminal_banner_delay\nprint("+message("Loading screen delay updated.","Η καθυστέρηση ενημερώθηκε.")+" if update_terminal_banner_delay(seconds) else "+failed+")")
    # Unused Termux rc helpers cannot change any system or user shell configuration.
    for name in ("patch_bashrc","revert_bashrc"):replace(name,"return")
    compile(source,"Loading Screen.py","exec")
    return source
