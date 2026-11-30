"""Ищет остатки разметки исходников в тексте книги SPRAVBOOK (вне блоков кода).

    booklint.py <книга.spb> [макс_примеров]
"""
import re
import sys

PATTERNS = [
    ('html tag', re.compile(r'</?[a-zA-Z][a-zA-Z0-9]*(\s[^<>]*)?>')),
    ('entity', re.compile(r'&[a-z]+;|&#\d+;')),
    ('md link', re.compile(r'\]\([^)]*\)')),
    ('md bold', re.compile(r'\*\*\S')),
    ('mustache', re.compile(r'\{\{')),
    ('backtick', re.compile(r'`')),
    ('heading 3+', re.compile(r'^#{3,}')),
    ('tex', re.compile(r'\\(frac|sum|int|cdot|mathbf|vec|begin)\b')),
]

data = open(sys.argv[1], 'rb').read()
end = data.index(b'\nEND\n') + 5
text = data[end:].decode('utf-8').split('\n')
limit = int(sys.argv[2]) if len(sys.argv) > 2 else 5
hits = {}
in_code = False
for k, l in enumerate(text):
    if l.startswith('```'):
        in_code = not in_code
        continue
    if in_code:
        continue
    for name, rx in PATTERNS:
        if rx.search(l):
            hits.setdefault(name, []).append((k, l))
for name, lst in hits.items():
    sys.stdout.buffer.write(('%s: %d\n' % (name, len(lst))).encode('utf-8'))
    for k, l in lst[:limit]:
        m = [rx for n, rx in PATTERNS if n == name][0].search(l)
        a = max(0, m.start() - 50)
        sys.stdout.buffer.write(('   %d: ...%s...\n' % (k, l[a:m.end() + 50])).encode('utf-8'))
