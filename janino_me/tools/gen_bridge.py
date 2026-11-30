"""Генератор «моста» виртуальной машины JME VM к настоящим классам телефона.

  python -I gen_bridge.py <out_dir> <jar1> [jar2 ...]

Читает .class из jar с API (CLDC, MIDP), берёт публичные методы, конструкторы
и статические поля публичных классов и пишет:
  out_dir/jmevm/Bridge*.java  - switch по номеру: вызвать метод с аргументами из Object[]
  out_dir/vm/bridge.txt       - "владелец.имя дескриптор вид номер" для поиска при связывании
  out_dir/vm/types.txt        - иерархия классов API: "имя super интерфейсы..."
Без рефлексии (её нет в CLDC) это единственный способ вызывать API по имени.
"""
import os
import struct
import sys
import zipfile

CHUNK = 120  # случаев switch на один метод: лимит 64 КБ байт-кода на метод


def parse_class(b):
    if b[:4] != b'\xca\xfe\xba\xbe':
        raise ValueError('not a class')
    p = 8
    n = struct.unpack('>H', b[p:p + 2])[0]
    p += 2
    cp = [None] * n
    i = 1
    while i < n:
        tag = b[p]
        if tag == 1:
            ln = struct.unpack('>H', b[p + 1:p + 3])[0]
            cp[i] = ('u', b[p + 3:p + 3 + ln].decode('utf-8', 'replace'))
            p += 3 + ln
        elif tag in (3, 4):
            p += 5
        elif tag in (5, 6):
            p += 9
            i += 1
        elif tag in (7, 8):
            cp[i] = ('c' if tag == 7 else 's', struct.unpack('>H', b[p + 1:p + 3])[0])
            p += 3
        elif tag in (9, 10, 11, 12):
            p += 5
        else:
            raise ValueError('cp tag %d' % tag)
        i += 1

    def utf(k):
        return cp[k][1]

    def cls(k):
        return utf(cp[k][1]) if k else None

    acc, this, sup = struct.unpack('>HHH', b[p:p + 6])
    p += 6
    ni = struct.unpack('>H', b[p:p + 2])[0]
    p += 2
    ifaces = [cls(struct.unpack('>H', b[p + 2 * j:p + 2 * j + 2])[0]) for j in range(ni)]
    p += 2 * ni

    def members(p):
        cnt = struct.unpack('>H', b[p:p + 2])[0]
        p += 2
        out = []
        for _ in range(cnt):
            a, nm, ds, na = struct.unpack('>HHHH', b[p:p + 8])
            p += 8
            for _ in range(na):
                ln = struct.unpack('>I', b[p + 2:p + 6])[0]
                p += 6 + ln
            out.append((a, utf(nm), utf(ds)))
        return out, p

    fields, p = members(p)
    methods, p = members(p)
    return dict(access=acc, name=cls(this), super=cls(sup), ifaces=ifaces, fields=fields, methods=methods)


def java_hash(s):
    """String.hashCode() из Java: s[0]*31^(n-1) + ... со знаковым переполнением."""
    h = 0
    for ch in s:
        h = (31 * h + ord(ch)) & 0xFFFFFFFF
    return h - (1 << 32) if h & 0x80000000 else h


def jtype(d):
    """Дескриптор поля -> (тип Java, сколько символов занято)."""
    dims = 0
    while d[dims] == '[':
        dims += 1
    c = d[dims]
    base = {'B': 'byte', 'C': 'char', 'D': 'double', 'F': 'float', 'I': 'int', 'J': 'long',
            'S': 'short', 'Z': 'boolean', 'V': 'void'}.get(c)
    if base is None:
        end = d.index(';', dims)
        base = d[dims + 1:end].replace('/', '.').replace('$', '.')
        used = end + 1
    else:
        used = dims + 1
    return base + '[]' * dims, used


def split_desc(desc):
    args = []
    p = 1
    while desc[p] != ')':
        t, used = jtype(desc[p:])
        args.append((desc[p:p + used], t))
        p += used
    ret, _ = jtype(desc[p + 1:])
    return args, (desc[p + 1:], ret)


def unbox(d, t, expr):
    c = d[0]
    if c in 'IBSC':
        cast = '' if c == 'I' else '(%s) ' % t
        return '%sJ.i(%s)' % (cast, expr)
    if c == 'Z':
        return '(J.i(%s) != 0)' % expr
    if c == 'J':
        return 'J.l(%s)' % expr
    if c == 'F':
        return 'J.f(%s)' % expr
    if c == 'D':
        return 'J.d(%s)' % expr
    return '(%s) %s' % (t, expr)


def box(d, expr):
    c = d[0]
    if c == 'V':
        return None
    if c in 'IBS':
        return 'new Integer(%s)' % expr
    if c == 'C':
        return 'new Integer((int) %s)' % expr
    if c == 'Z':
        return 'new Integer((%s) ? 1 : 0)' % expr
    if c == 'J':
        return 'new Long(%s)' % expr
    if c == 'F':
        return 'new Float(%s)' % expr
    if c == 'D':
        return 'new Double(%s)' % expr
    return expr


def main():
    out = sys.argv[1]
    classes = {}
    for jar in sys.argv[2:]:
        z = zipfile.ZipFile(jar)
        for n in z.namelist():
            if n.endswith('.class'):
                c = parse_class(z.read(n))
                classes[c['name']] = c
    entries = []  # (key, kind, code)
    arrays = []
    types = []
    for name in sorted(classes):
        c = classes[name]
        types.append(' '.join([name, c['super'] or '-'] + c['ifaces']))
        if not c['access'] & 0x0001:
            continue
        jn = name.replace('/', '.').replace('$', '.')
        arrays.append((name, jn))
        is_iface = bool(c['access'] & 0x0200)
        is_abstract = bool(c['access'] & 0x0400)
        for acc, mname, desc in c['methods']:
            if not acc & 0x0001 or mname == '<clinit>' or acc & 0x1000:
                continue
            args, (rd, rt) = split_desc(desc)
            argx = ', '.join(unbox(d, t, 'a[%d]' % k) for k, (d, t) in enumerate(args))
            if mname == '<init>':
                if is_iface or is_abstract:
                    continue
                code = 'return new %s(%s);' % (jn, argx)
                kind = 'c'
            else:
                static = bool(acc & 0x0008)
                call = '%s.%s(%s)' % (jn if static else '((%s) t)' % jn, mname, argx)
                b = box(rd, call)
                code = ('%s; return null;' % call) if b is None else ('return %s;' % b)
                kind = 's' if static else 'v'
            entries.append(('%s.%s%s' % (name, mname, desc), kind, code))
        for acc, fname, desc in c['fields']:
            if acc & 0x0001 and acc & 0x0008:
                entries.append(('%s.%s:%s' % (name, fname, desc), 'f',
                                'return %s;' % box(desc, '%s.%s' % (jn, fname))))

    os.makedirs(os.path.join(out, 'jmevm'), exist_ok=True)
    os.makedirs(os.path.join(out, 'vm'), exist_ok=True)
    chunks = [entries[i:i + CHUNK] for i in range(0, len(entries), CHUNK)]
    for ci, chunk in enumerate(chunks):
        lines = ['package jmevm;', '', '/** Сгенерировано tools/gen_bridge.py. Не править вручную. */',
                 'final class Bridge%d {' % ci,
                 '    static Object call(int id, Object t, Object[] a) throws Throwable {',
                 '        switch (id) {']
        for k, (key, kind, code) in enumerate(chunk):
            lines.append('            case %d: %s // %s' % (ci * CHUNK + k, code, key))
        lines += ['            default: throw new IllegalStateException("bridge id " + id);',
                  '        }', '    }', '}', '']
        open(os.path.join(out, 'jmevm', 'Bridge%d.java' % ci), 'w', encoding='utf-8', newline='\n').write(
            '\n'.join(lines))
    lines = ['package jmevm;', '', '/** Сгенерировано tools/gen_bridge.py. Не править вручную. */',
             'final class Bridge {', '    static final int CHUNK = %d;' % CHUNK, '',
             '    static Object call(int id, Object t, Object[] a) throws Throwable {',
             '        switch (id / CHUNK) {']
    for ci in range(len(chunks)):
        lines.append('            case %d: return Bridge%d.call(id, t, a);' % (ci, ci))
    lines += ['            default: throw new IllegalStateException("bridge id " + id);', '        }', '    }', '',
              '    /** Массив настоящего типа для класса API: нужен, чтобы String[] передавался в API. */',
              '    static Object[] newArray(String cls, int n) {']
    for name, jn in arrays:
        lines.append('        if (cls.equals("%s")) return new %s[n];' % (name, jn))
    lines += ['        return null;', '    }', '}', '']
    open(os.path.join(out, 'jmevm', 'Bridge.java'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines))
    with open(os.path.join(out, 'vm', 'bridge.txt'), 'w', encoding='utf-8', newline='\n') as f:
        for k, (key, kind, _) in enumerate(entries):
            f.write('%s %s %d\n' % (key, kind, k))
    # Компактная таблица для телефона: пары (String.hashCode() ключа, номер),
    # отсортированные по хешу. Совпадений хешей быть не должно.
    pairs = sorted((java_hash(key), k) for k, (key, _, _) in enumerate(entries))
    for i in range(1, len(pairs)):
        if pairs[i][0] == pairs[i - 1][0]:
            raise SystemExit('hash collision: %s / %s' % (entries[pairs[i][1]][0], entries[pairs[i - 1][1]][0]))
    with open(os.path.join(out, 'vm', 'bridge.bin'), 'wb') as f:
        f.write(struct.pack('>i', len(pairs)))
        for h, k in pairs:
            f.write(struct.pack('>ii', h, k))
    with open(os.path.join(out, 'vm', 'types.txt'), 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(types) + '\n')
    print('classes', len(classes), '| bridge entries', len(entries), '| chunks', len(chunks))


if __name__ == '__main__':
    main()
