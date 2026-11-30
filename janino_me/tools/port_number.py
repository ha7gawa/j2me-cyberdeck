"""Заменяет использование java.lang.Number на jme.lang.Num в исходниках порта.

  python -I port_number.py <каталог src>
"""
import os
import re
import sys

root = sys.argv[1]
total = 0
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('.java'):
            continue
        p = os.path.join(dp, f)
        s = open(p, encoding='iso-8859-1', newline='').read()
        n0 = s
        s, a = re.subn(r'\(\(Number\)\s*(\w+)\)\.(int|long|float|double|short|byte)Value\(\)',
                       r'jme.lang.Num.\2Value(\1)', s)
        s, b = re.subn(r'(\w+)\s+instanceof\s+Number\b', r'jme.lang.Num.is(\1)', s)
        if s != n0:
            open(p, 'w', encoding='iso-8859-1', newline='').write(s)
            total += a + b
            print(f, a, b)
print('replacements:', total)
