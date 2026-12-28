"""Fixed Termux-side PTY adapter. No network listener, command argument or saved files."""
import errno
import fcntl
import os
import select
import signal
import socket
import struct
import sys
import termios
import time


def resize(fd, cols, rows):
    if not 2 <= cols <= 512 or not 2 <= rows <= 512:
        raise ValueError("size")
    fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack("HHHH", rows, cols, 0, 0))


def terminal():
    if hasattr(os, "openpty"):
        return os.openpty()
    # Some Android Python builds omit the openpty wrapper.
    fd = os.open("/dev/ptmx", os.O_RDWR | os.O_NOCTTY)
    try:
        fcntl.ioctl(fd, 0x40045431, struct.pack("i", 0))
        number, = struct.unpack("I", fcntl.ioctl(fd, 0x80045430, bytes(4)))
        return fd, os.open("/dev/pts/%d" % number, os.O_RDWR | os.O_NOCTTY)
    except BaseException:
        os.close(fd)
        raise


def relay(link, master):
    # Both directions can be busy simultaneously. Bound memory and preserve
    # partially written input and incomplete frame headers across wakeups.
    link.setblocking(False)
    os.set_blocking(master, False)
    incoming, outgoing, keys = bytearray(), bytearray(), bytearray()
    eof = False
    while True:
        while not keys and len(incoming) >= 5:
            kind, a, b = struct.unpack_from(">cHH", incoming)
            if kind == b"R":
                resize(master, a, b)
                del incoming[:5]
            elif kind == b"D" and a == 0 and 1 <= b <= 16384:
                if len(incoming) < b + 5:
                    break
                keys.extend(incoming[5:b + 5])
                del incoming[:b + 5]
            else:
                raise ValueError("frame")
        if eof and not outgoing:
            return
        reads, writes = [], []
        if not eof and len(incoming) < 32768:
            reads.append(link)
        if not eof and len(outgoing) < 65536:
            reads.append(master)
        if keys and not eof:
            writes.append(master)
        if outgoing:
            writes.append(link)
        readable, writable, _ = select.select(reads, writes, [])
        try:
            if link in readable:
                chunk = link.recv(16384)
                if not chunk:
                    return
                incoming.extend(chunk)
            if link in writable:
                del outgoing[:link.send(outgoing)]
            if master in readable:
                try:
                    chunk = os.read(master, 8192)
                except OSError as e:
                    if e.errno != errno.EIO:
                        raise
                    chunk = b""
                eof = not chunk
                outgoing.extend(chunk)
            if not eof and master in writable:
                del keys[:os.write(master, keys)]
        except BlockingIOError:
            continue


def session(link, cols, rows):
    master, slave = terminal()
    resize(slave, cols, rows)
    pid = os.fork()
    if pid == 0:
        try:
            link.close()
            os.close(master)
            os.setsid()
            fcntl.ioctl(slave, termios.TIOCSCTTY, 0)
            for fd in (0, 1, 2):
                os.dup2(slave, fd)
            if slave > 2:
                os.close(slave)
            for sig in (signal.SIGINT, signal.SIGPIPE, signal.SIGHUP, signal.SIGQUIT):
                signal.signal(sig, signal.SIG_DFL)
            os.environ.update(TERM="xterm-256color", COLORTERM="truecolor")
            os.execl("/data/data/com.termux/files/usr/bin/login", "login")
        finally:
            os._exit(125)
    os.close(slave)
    try:
        link.sendall(b"PTY1")
        relay(link, master)
    finally:
        os.close(master)
        for _ in range(25):
            if os.waitpid(pid, os.WNOHANG)[0]:
                break
            time.sleep(0.04)
        else:
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            os.waitpid(pid, 0)


stage = "setup"


def main():
    global stage
    address, owner, nonce, cols, rows = sys.argv[1:]
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as link:
        link.settimeout(4)
        stage = "connect"
        link.connect("\0" + address)
        stage = "identity"
        _, uid, _ = struct.unpack("3i", link.getsockopt(socket.SOL_SOCKET, getattr(socket, "SO_PEERCRED", 17), 12))
        if uid != int(owner):
            raise PermissionError()
        link.sendall(nonce.encode("ascii"))
        if link.recv(1) != b"Y":
            return
        stage = "terminal"
        session(link, int(cols), int(rows))


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print("DSVT:%s:%s:%d" % (stage, type(error).__name__, getattr(error,"errno",None) or 0),file=sys.stderr)
        sys.exit(1)
