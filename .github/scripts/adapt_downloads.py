"""Insert explicit success hooks into the pinned English and Greek scripts."""
import re

def adapt_downloads(key, source):
    def replace(before, after):
        nonlocal source
        if source.count(before) != 1:
            raise ValueError("Unexpected output adapter anchor: " + before)
        source = source.replace(before, after)

    if key == "qr":
        replace('file_name = f"{sanitized_link}.png"',
                'file_name = (sanitized_link.lstrip(".")[:48] or "QR") + ".png"')
        # Replace the success block so it cannot claim a public save on permission denial.
        start = source.index("        img.save(output_path)")
        end = source.index("    except Exception", start)
        source = source[:start] + """        from dedsec_script_console import save_unique, publish_output
        output_path = save_unique(output_path, lambda stream: img.save(stream, "PNG"))
        print(publish_output(output_path))
""" + source[end:]
        source = re.sub(r'^    print\(f".*\{output_dir\}.*$', '', source, flags=re.M)
    elif key == "tree":
        replace('        p.write_text(content, encoding="utf-8")',
                '''        from dedsec_script_console import save_unique, publish_output
        p = save_unique(p, lambda stream: stream.write(content.encode("utf-8")))
        print(publish_output(p))''')
    elif key == "fileconverter":
        # Leave imported originals intact, including a same-format conversion.
        replace('    out_path = os.path.join(out_folder_path, f"{base_name}{out_ext}")',
                '''    from dedsec_script_console import publish_output
    out_path = os.path.join(out_folder_path, f"{base_name}{out_ext}")
    counter = 1
    while os.path.lexists(out_path):
        out_path = os.path.join(out_folder_path, f"{base_name} ({counter}){out_ext}")
        counter += 1''')
        source, count = re.subn(r'return \(True, f"[^"\n]*\{out_path\}"\)',
                                'return (True, publish_output(out_path))', source)
        if count != 9:
            raise ValueError("Review converter output paths")
        replace('    out_path = os.path.join(out_folder_path, f"{filename}.pdf")',
                '''    filename = os.path.basename(filename.replace(chr(92), "/")).strip() or default_name
    out_path = os.path.join(out_folder_path, f"{filename}.pdf")
    counter = 1
    while os.path.lexists(out_path):
        out_path = os.path.join(out_folder_path, f"{filename} ({counter}).pdf")
        counter += 1''')
        source, count = re.subn(r'        draw_status\(stdscr, f".*/PDF/\{filename\}.pdf"\)',
                                '        from dedsec_script_console import publish_output\n'
                                '        draw_status(stdscr, publish_output(out_path))', source)
        if count != 1:
            raise ValueError("Review album output")
    else:
        raise ValueError(key)
    return source
