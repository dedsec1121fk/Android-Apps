"""Compatibility names referenced by the original scripts' Android-only patches."""
import dedsec_script_console as console

def clear():
    console._bridge.clearOutput()
def notify(title,text):
    console.notify(title,text)
def timed_input(prompt,timeout):
    return console.timed_input(prompt,timeout)
def secret_input(prompt=""):
    return console.password_line(prompt)
def copy_clipboard(text):
    console.clipboard_set(text)
    return True

def workspace_path(value):
    from pathlib import Path
    root=Path.home().resolve()
    path=Path(value).expanduser().resolve()
    if not path.is_relative_to(root):
        raise PermissionError("Select a file inside the imported script workspace.")
    return path

def whois(domain):
    # Read-only public registry lookup replacing Termux's external whois binary.
    import re,socket
    try:
        name=domain.encode("idna").decode("ascii").lower().rstrip(".")
        if len(name)>253 or not re.fullmatch(r"[a-z0-9-]+(?:\.[a-z0-9-]+)+",name):
            return None
        def query(host,value):
            with socket.create_connection((host,43),timeout=6) as connection:
                connection.settimeout(6)
                connection.sendall((value+"\r\n").encode("ascii"))
                chunks=[]
                total=0
                while total<65536:
                    chunk=connection.recv(min(4096,65536-total))
                    if not chunk:break
                    chunks.append(chunk);total+=len(chunk)
                return b"".join(chunks).decode("utf-8","replace")
        # IANA returns the public registry referral for a TLD.
        data=query("whois.iana.org",name.rsplit(".",1)[-1])
        match=re.search(r"(?im)^refer:\s*(whois\.[a-z0-9.-]+)\s*$",data)
        if not match:return None
        host=match.group(1)
        import ipaddress
        if not all(ipaddress.ip_address(addr[4][0]).is_global for addr in socket.getaddrinfo(host,43,type=socket.SOCK_STREAM)):return None
        return "\n".join(query(host,name).splitlines()[:80]).strip() or None
    except (OSError,UnicodeError,ValueError):
        return None
