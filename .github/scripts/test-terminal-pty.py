import os,subprocess,select,time
def wait_for(match):
 deadline=time.monotonic()+6
 data=b''
 while time.monotonic()<deadline:
  if select.select([p.stdout],[],[],0.1)[0]:
   part=os.read(p.stdout.fileno(),4096)
   if not part:break
   data+=part
   if match in data:return
 raise AssertionError(data)
def send(b):p.stdin.write(b);p.stdin.flush()
p=subprocess.Popen(['./pty-test'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,env={'PATH':'/usr/bin:/bin','PS1':'ready> '})
try:
 wait_for(b'ready> ')
 send(b'test -t 0 && test -t 1 && echo tty-ok\n')
 wait_for(b'tty-ok')
 send(b'echo start; sleep 40\n')
 wait_for(b'start')
 time.sleep(.1)
 send(b'\x03')
 wait_for(b'ready> ')
 send('echo Καλημέρα\n'.encode())
 wait_for('Καλημέρα'.encode())
 send(b'exit\n')
 assert p.wait(timeout=2)==0
 print("PASS PTY, TTY descriptors, interrupt, Unicode, clean shell exit")
finally:
 if p.poll() is None:p.kill()

# Exercise the exact framed protocol the offline terminal display uses.
import struct, socket, uuid, json
def frame(code,a,b):
 return struct.pack('>cHH',code,a,b)
def live(data):
 send(frame(b'D',0,len(data))+data)
p=subprocess.Popen(['./pty-test'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,env={'PATH':'/usr/bin:/bin','PS1':'ready> ','DEDSEC_LIVE':'1'})
try:
 wait_for(b'ready> ')
 for w,h in [(42,19),(112,37)]:
  send(frame(b'R',w,h))
  live(b'stty size\r')
  wait_for(f"{h} {w}".encode())
 live(b'printf "\\033[31mred\\033[0m\\n"\r')
 wait_for(b'\x1b[31mred\x1b[0m')
 live(b'exit\r')
 assert p.wait(timeout=3)==0
finally:
 if p.poll() is None:p.kill()
print("PASS live mode dynamic PTY rows, columns, escape sequences and exit")
with socket.socket(socket.AF_UNIX,socket.SOCK_STREAM) as server:
 name='dedsec.'+str(uuid.uuid4())
 server.bind('\0'+name)
 server.listen(1)
 server.settimeout(4)
 with subprocess.Popen(['./pty-test','termux-toast','Κείμενο $(literal)'],env={'DEDSEC_SOCKET':name},stdout=subprocess.PIPE) as client:
  with server.accept()[0] as connection:
   stream=connection.makefile('rb')
   def getint():return struct.unpack('>I',stream.read(4))[0]
   assert [stream.read(getint()).decode() for _ in range(getint())]==['termux-toast','Κείμενο $(literal)']
   connection.sendall(b'\x00ok\n')
   stream.close()
  assert client.communicate(timeout=4)[0]==b'ok\n' and client.returncode==0
print("PASS same-UID local API client, literal UTF-8 argument boundaries")
