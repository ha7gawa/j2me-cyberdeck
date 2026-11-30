"""Печать главы книги SPRAVBOOK для проверки глазами.

    bookshow.py <книга.spb> <подстрока названия главы или номер> [строк] [с_строки]
"""
import sys

data = open(sys.argv[1], 'rb').read()
end = data.index(b'\nEND\n') + 5
head = data[:end].decode('utf-8').split('\n')
chs = []
for l in head:
    if l.startswith('C|'):
        _, o, ln, t = l.split('|', 3)
        chs.append((int(o), int(ln), t))
key = sys.argv[2]
nlines = int(sys.argv[3]) if len(sys.argv) > 3 else 60
start = int(sys.argv[4]) if len(sys.argv) > 4 else 0
if key.isdigit():
    sel = [chs[int(key)]]
else:
    sel = [c for c in chs if key in c[2]][:1]
for o, ln, t in sel:
    text = data[end + o:end + o + ln].decode('utf-8').split('\n')
    sys.stdout.buffer.write(('=== %s (%d bytes, %d lines)\n' % (t, ln, len(text))).encode('utf-8'))
    sys.stdout.buffer.write('\n'.join(text[start:start + nlines]).encode('utf-8') + b'\n')
