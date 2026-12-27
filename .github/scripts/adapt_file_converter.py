"""Narrow Android compatibility patch, preserving original conversion algorithms."""
import ast
from pathlib import Path
def replace_function(source,name,body):
    node=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef) and n.name==name)
    lines=source.splitlines(keepends=True)
    return "".join(lines[:node.lineno-1])+body.rstrip()+"\n"+"".join(lines[node.end_lineno:])
def adapt(source):
    greek="Κύριο Μενού" in source
    source=source.replace("import curses","import dedsec_curses_compat as curses",1)
    source=source.replace("32 <= key <= 126","32 <= key <= 0x10ffff")
    source=source.replace("'.tiff', '.gif'","\x27.tiff\x27, \x27.tif\x27, \x27.gif\x27")
    # No runtime package installs, Termux private storage, shell converters or
    # unrestricted archive extraction. Only the prepackaged Pillow/stdlib path.
    source=replace_function(source,"install_termux_system_deps","def install_termux_system_deps():\n    return")
    source=replace_function(source,"check_and_install_python_deps","def check_and_install_python_deps():\n    import PIL")
    source=replace_function(source,"check_external_bins_status","def check_external_bins_status():\n    return")
    source=source.replace('IS_TERMUX = bool(os.environ.get("TERMUX_VERSION") or os.path.exists("/data/data/com.termux/files/usr/bin/pkg"))','IS_TERMUX = False',1)
    source=source.replace('STORAGE_PATH = "/storage/emulated/0" if IS_TERMUX else os.path.expanduser("~")','STORAGE_PATH = os.path.expanduser("~")',1)
    # Restrict original menu options to tested portable operations.
    tree=ast.parse(source)
    node=next(n for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(x,ast.Name) and x.id=="FOLDER_NAMES" for x in n.targets))
    lines=source.splitlines(keepends=True)
    formats=["JPG","PNG","WEBP","BMP","TIFF","GIF","ICO","TGA","PDF","TXT","CSV","JSON","ZIP","TAR","GZ","BZ2"]
    lines[node.lineno-1:node.end_lineno]=["FOLDER_NAMES = "+repr(formats)+"\n"]
    source="".join(lines)
    # Restore portable archive handlers with bounded private-workspace extraction.
    archive_adapter=Path(__file__).with_name("file_converter_archive_adapter.py").read_text(encoding="utf-8")
    source=replace_function(source,"handle_extraction",archive_adapter)
    # Guard the original router before it can open unsupported input types.
    marker="    in_ext = os.path.splitext(in_path)[1].lower()\n"
    start=source.index("def convert_file(")
    index=source.index(marker,start)+len(marker)
    source=source[:index]+"""    if in_ext not in IMAGE_EXTS+['.txt','.csv','.json','.zip','.tar','.gz','.bz2']:
        return False, "Unsupported input in Android port"
    if out_folder_name not in FOLDER_NAMES:
        return False, "Unsupported output in Android port"
    if out_folder_name == 'PDF' and in_ext in ('.txt','.csv','.json') and os.path.getsize(in_path)>262144:
        return False, "PDF: 256 KiB"
"""+source[index:]
    source=replace_function(source,"write_text_to_pdf","""def write_text_to_pdf(text_lines, output_path):
    import dedsec_script_console
    return dedsec_script_console._bridge.writeTextPdf(''.join(text_lines), str(output_path))
""")
    # Center short menus and scroll long file lists around the active item.
    source=source.replace("        for i, option in enumerate(options):","        capacity=max(1,h-9)\n        first=max(0,min(current_idx-capacity//2,len(options)-capacity))\n        for i in range(first,min(len(options),first+capacity)):\n            option=options[i]",1)
    source=source.replace("y = h // 2 - len(options) // 2 + i","y = 5 + i - first",1)
    help_text=("Import an image, CSV, JSON or TXT file with Android's Import button. Select its folder and output format. Save images, TXT, CSV and JSON as PDF. Text input limit 256 KiB, 128 pages. ZIP, TAR, GZ and BZ2 archives can be extracted (256 MiB output limit). Audio, video, other archive formats and document libraries are unavailable." if not greek else "Εισάγετε εικόνα, CSV, JSON ή TXT από το κουμπί εισαγωγής Android. Επιλέξτε φάκελο και μορφή εξόδου. Αποθήκευση εικόνων, TXT, CSV και JSON ως PDF. Όριο κειμένου 256 KiB, 128 σελίδες. Υποστηρίζεται εξαγωγή ZIP, TAR, GZ και BZ2 (όριο 256 MiB). Ήχος, βίντεο, άλλες μορφές συμπίεσης και βιβλιοθήκες εγγράφων δεν υποστηρίζονται.")
    source=replace_function(source,"run_help","def run_help(stdscr):\n    import textwrap\n    stdscr.clear()\n    h,w=stdscr.getmaxyx()\n    for i,line in enumerate(textwrap.wrap("+repr(help_text)+",max(8,w-4))[:h-3]):\n        stdscr.addstr(i+1,2,line)\n    stdscr.refresh()\n    stdscr.getch()")
    from adapt_downloads import adapt_downloads
    source = adapt_downloads("fileconverter", source)
    compile(source,"File Converter.py","exec")
    return source
