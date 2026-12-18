# Drives an interactive program in a pty: ptyrun.py <out> <cwd> <cmd...> ; stdin lines = inputs (### = wait longer)
import os, pty, sys, time, select, json
out, cwd, argv = sys.argv[1], sys.argv[2], sys.argv[3:]
inputs = [l.rstrip('\n') for l in sys.stdin]
pid, fd = pty.fork()
if pid == 0:
    os.chdir(cwd)
    os.environ['COLUMNS'] = '110'; os.environ['LINES'] = '40'
    os.execvp(argv[0], argv)
import fcntl, termios, struct
fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack('HHHH', 40, 110, 0, 0))
buf = b''
def drain(idle):
    global buf
    last = time.time()
    while time.time() - last < idle:
        r, _, _ = select.select([fd], [], [], 0.1)
        if r:
            try: data = os.read(fd, 65536)
            except OSError: return False
            if not data: return False
            buf += data; last = time.time()
    return True
drain(2.5)
for line in inputs:
    os.write(fd, line.encode() + b'\r')
    drain(4.0 if line.startswith('/') else 6.0)
try: os.kill(pid, 9)
except: pass
open(out, 'wb').write(buf)
