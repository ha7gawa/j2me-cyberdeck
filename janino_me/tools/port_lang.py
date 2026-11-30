"""Переводит исходники Janino на классы-замены из jme.lang для CLDC 1.1.

  python -I port_lang.py <каталог src>

Повторный запуск безопасен: уже заменённые имена не трогаются.
"""
import os
import re
import sys

RULES = [
    (r'(?<![\w.])UnsupportedOperationException\b', 'jme.lang.UnsupportedOperationException'),
    (r'(?<![\w.])ClassFormatError\b', 'jme.lang.ClassFormatError'),
    (r'(?<![\w.])ClassNotFoundException\b', 'jme.lang.ClassNotFoundException'),
    (r'\bCharacter\.(isLetter|isWhitespace|isJavaIdentifierStart|isJavaIdentifierPart)\(',
     r'jme.lang.Chars.\1('),
]

root = sys.argv[1]
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('.java'):
            continue
        p = os.path.join(dp, f)
        s = open(p, encoding='iso-8859-1', newline='').read()
        orig = s
        counts = []
        for pat, rep in RULES:
            s, n = re.subn(pat, rep, s)
            counts.append(n)
        if s != orig:
            open(p, 'w', encoding='iso-8859-1', newline='').write(s)
            print(f, counts)
