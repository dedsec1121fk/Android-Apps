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
 # Saturate both directions: the child writes more than the PTY queue
 # before reading a full frame. Synchronous writes used to deadlock here.
 live(b"stty raw -echo; printf 'RAW%s' OK; head -c 65536 /dev/zero; n=$(head -c 16384 | wc -c); stty sane; printf 'COUNT%s' $n\r")
 wait_for(b'RAWOK')
 live(b'x'*16384)
 wait_for(b'COUNT16384')
 wait_for_marker=b"READY_AFTER_DUPLEX"
 live(b"printf 'READY_AFTER_%s' DUPLEX\r")
 wait_for(wait_for_marker)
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

with socket.socket(socket.AF_UNIX,socket.SOCK_STREAM) as server:
 name='dedsec.'+str(uuid.uuid4())
 server.bind('\0'+name)
 server.listen(1)
 server.settimeout(4)
 for cmd in (['termux-clipboard-set'],['dedsec-api','share'],['termux-toast'],['termux-tts-speak'],['termux-notification']):
  with subprocess.Popen(['./pty-test',*cmd],env={'DEDSEC_SOCKET':name},stdin=subprocess.PIPE,stdout=subprocess.PIPE) as client:
   body='αβγ\nliteral $HOME\n'
   client.stdin.write(body.encode())
   client.stdin.close()
   with server.accept()[0] as connection:
    with connection.makefile('rb') as stream:
     assert [stream.read(getint()).decode() for _ in range(getint())]==cmd+[body]
     connection.sendall(b'\x00')
   assert client.wait(timeout=4)==0
 for payload in [b'a\0b',b'x'*8193]:
  assert subprocess.run(['./pty-test','termux-share'],input=payload,env={'DEDSEC_SOCKET':name},capture_output=True,timeout=4).returncode==2
 for cmd in (['termux-open','a b.txt'],['dedsec-api','open','--send','a b.txt'],['termux-share','--file','a b.txt'],['termux-open','https://ded-sec.space/']):
  with subprocess.Popen(['./pty-test',*cmd],env={'DEDSEC_SOCKET':name},stdout=subprocess.PIPE) as client:
   expected=list(cmd)
   if '://' not in expected[-1]:expected[-1]=os.path.abspath(expected[-1])
   with server.accept()[0] as connection:
    with connection.makefile('rb') as stream:
     assert [stream.read(getint()).decode() for _ in range(getint())]==expected
     connection.sendall(bytes([0]))
   assert client.wait(timeout=4)==0
print("PASS document paths relative to shell and unchanged web links")
print("PASS full-duplex PTY paste, piped API text and size limits")

with socket.socket(socket.AF_UNIX,socket.SOCK_STREAM) as server:
 name='dedsec.'+str(uuid.uuid4())
 server.bind('\0'+name)
 server.listen(1)
 server.settimeout(4)
 binary=bytes(range(256))*8
 for mode in ('write','read'):
  cmd=['termux-saf-'+mode,'content://example/tree/test/document/item']
  with subprocess.Popen(['./pty-test',*cmd],env={'DEDSEC_SOCKET':name},stdin=subprocess.PIPE,stdout=subprocess.PIPE) as client:
   if mode=='write':client.stdin.write(binary)
   client.stdin.close()
   with server.accept()[0] as connection:
    with connection.makefile('rb') as stream:
     assert [stream.read(getint()).decode() for _ in range(getint())]==cmd
     if mode=='write':assert stream.read()==binary
     connection.sendall(b'\x00'+(binary if mode=='read' else b''))
   assert client.wait(timeout=4)==0
   assert client.stdout.read()==(binary if mode=='read' else b'')
print("PASS SAF binary transport preserves NUL bytes and final newlines")

with socket.socket(socket.AF_UNIX,socket.SOCK_STREAM) as server:
 name='dedsec.'+str(uuid.uuid4())
 server.bind('\0'+name)
 server.listen(1)
 server.settimeout(4)
 for cmd in (['termux-keystore','sign','demo','SHA256withECDSA'],
             ['dedsec-api','keystore','verify','demo','SHA256withECDSA','sample.sig'],
             ['termux-job-scheduler','-s','task.sh','--job-id','8']):
  job=cmd[0]=='termux-job-scheduler'
  payload=b'' if job else bytes(range(256))*8
  response=b'ok\n' if job else b'\0binary\n\0'
  with subprocess.Popen(['./pty-test',*cmd],env={'DEDSEC_SOCKET':name},stdin=subprocess.PIPE,stdout=subprocess.PIPE) as client:
   client.stdin.write(payload)
   client.stdin.close()
   with server.accept()[0] as connection:
    with connection.makefile('rb') as stream:
     expected=list(cmd)
     if job:expected[2]=os.path.abspath(expected[2])
     if 'verify' in cmd:expected[-1]=os.path.abspath(expected[-1])
     assert [stream.read(getint()).decode() for _ in range(getint())]==expected
     if not job:assert stream.read()==payload
     connection.sendall(b'\x00'+response)
   assert client.wait(timeout=4)==0
   assert client.stdout.read()==response
print("PASS Keystore binary I/O and caller-relative script and signature paths")
