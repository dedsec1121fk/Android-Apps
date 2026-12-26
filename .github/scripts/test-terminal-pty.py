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
