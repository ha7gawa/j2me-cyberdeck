"""Конвертер свободных книг в формат справочника для Nokia 3109c.

Формат книги (один файл UTF-8):
    SPRAVBOOK 1
    T|Название книги
    A|Автор, лицензия
    S|Раздел
    C|смещение|длина|Глава      (в байтах от начала содержимого)
    END
    <главы подряд в разметке справочника: # ## - > ```>

Запуск (python -I):
    bookconv.py crypto101 <папка src из репозитория crypto101/book> <выход.txt>
    bookconv.py rtiow     <RayTracingInOneWeekend.html> <выход.txt>
    bookconv.py webgl2    <клон gfxfundamentals/webgl2-fundamentals> <выход.spb>
    bookconv.py vulkan    <клон Overv/VulkanTutorial> <выход.spb>
    bookconv.py wikibooks-gl <папка с pages.tsv и raw/*.json из API Wikibooks> <выход.spb>
    bookconv.py check     <файл книги>
"""
import html
import math
import re
from html.parser import HTMLParser
import sys
import unicodedata

MAX_CHAPTER_BYTES = 24000
BS = chr(92)  # обратный слеш

# ---------------------------------------------------------------- текст

REPL = {
    '\u2018': "'", '\u2019': "'", '\u201a': "'", '\u201b': "'",
    '\u201c': '"', '\u201d': '"', '\u201e': '"', '\u00ab': '"', '\u00bb': '"',
    '\u2013': '-', '\u2014': ' - ', '\u2212': '-', '\u2010': '-', '\u2011': '-',
    '\u2026': '...', '\u00a0': ' ', '\u2009': ' ', '\u200b': '', '\u202f': ' ',
    '\u00d7': 'x', '\u2192': '->', '\u2190': '<-', '\u21d2': '=>', '\u2194': '<->',
    '\u2260': '!=', '\u2264': '<=', '\u2265': '>=', '\u2248': '~', '\u2261': '==',
    '\u2295': ' xor ', '\u221e': 'inf', '\u2022': '-', '\u00b7': '*', '\u2208': ' in ',
    '\u221a': 'sqrt', '\u2211': 'sum', '\u220f': 'prod', '\u2032': "'", '\u00b0': ' deg',
    '\u2264': '<=', '\u2265': '>=', '\u00bd': '1/2', '\u00bc': '1/4', '\u00be': '3/4',
    '\u2713': 'v', '\u2717': 'x', '\u2500': '-', '\u2502': '|',
}
GREEK = {
    'α': 'alpha', 'β': 'beta', 'γ': 'gamma', 'δ': 'delta', 'ε': 'epsilon',
    'ζ': 'zeta', 'η': 'eta', 'θ': 'theta', 'λ': 'lambda', 'μ': 'mu', 'ν': 'nu',
    'ξ': 'xi', 'π': 'pi', 'ρ': 'rho', 'σ': 'sigma', 'τ': 'tau', 'φ': 'phi',
    'χ': 'chi', 'ψ': 'psi', 'ω': 'omega', 'Δ': 'Delta', 'Σ': 'Sigma',
    'Φ': 'Phi', 'Ω': 'Omega', 'Π': 'Pi', 'Θ': 'Theta', 'Λ': 'Lambda',
}


def norm(s):
    """Оставляет символы, которые есть в шрифтах телефона."""
    out = []
    for ch in s:
        if ch in REPL:
            out.append(REPL[ch])
        elif ch in GREEK:
            out.append(GREEK[ch])
        elif ch == '\t':
            out.append('  ')
        elif ord(ch) < 0x80 or 0xA0 <= ord(ch) <= 0xFF or 0x400 <= ord(ch) <= 0x4FF:
            out.append(ch)
        else:
            d = unicodedata.normalize('NFKD', ch)
            d = ''.join(c for c in d if ord(c) < 0x80)
            out.append(d if d else '?')
    return ''.join(out)


# ---------------------------------------------------------------- TeX

TEX_WORDS = [
    ('oplus', ' xor '), ('bigoplus', ' xor '), ('cdot', '*'), ('times', 'x'),
    ('equiv', ' == '), ('bmod', ' mod '), ('mod', ' mod '), ('ldots', '...'),
    ('cdots', '...'), ('dots', '...'), ('rightarrow', '->'), ('to', '->'),
    ('leftarrow', '<-'), ('gets', '<-'), ('Rightarrow', '=>'), ('Leftarrow', '<='),
    ('leftrightarrow', '<->'), ('neq', '!='), ('ne', '!='), ('leq', '<='),
    ('le', '<='), ('geq', '>='), ('ge', '>='), ('approx', '~'), ('sim', '~'),
    ('infty', 'inf'), ('mid', '|'), ('lfloor', 'floor('), ('rfloor', ')'),
    ('lceil', 'ceil('), ('rceil', ')'), ('left', ''), ('right', ''), ('big', ''),
    ('Big', ''), ('quad', ' '), ('qquad', '  '), ('in', ' in '), ('notin', ' not in '),
    ('sum', 'sum '), ('prod', 'prod '), ('log', 'log'), ('ln', 'ln'), ('exp', 'exp'),
    ('sin', 'sin'), ('cos', 'cos'), ('tan', 'tan'), ('max', 'max'), ('min', 'min'),
    ('langle', '<'), ('rangle', '>'), ('circ', 'o'), ('land', ' and '),
    ('wedge', ' and '), ('lor', ' or '), ('vee', ' or '), ('neg', 'not '),
    ('lnot', 'not '), ('pm', '+-'), ('partial', 'd'), ('nabla', 'grad'),
    ('forall', 'for all '), ('exists', 'exists '), ('cup', ' U '), ('cap', ' n '),
    ('subset', ' subset '), ('subseteq', ' subset= '), ('emptyset', '{}'),
    ('star', '*'), ('ast', '*'), ('prime', "'"), ('deg', ' deg'), ('degree', ' deg'),
    ('cdotp', '*'), ('colon', ':'), ('vert', '|'), ('lvert', '|'), ('rvert', '|'),
    ('Vert', '||'), ('lVert', '||'), ('rVert', '||'), ('backslash', BS),
    ('alpha', 'alpha'), ('beta', 'beta'), ('gamma', 'gamma'), ('delta', 'delta'),
    ('epsilon', 'eps'), ('varepsilon', 'eps'), ('theta', 'theta'), ('lambda', 'lambda'),
    ('mu', 'mu'), ('pi', 'pi'), ('rho', 'rho'), ('sigma', 'sigma'), ('tau', 'tau'),
    ('phi', 'phi'), ('varphi', 'phi'), ('omega', 'omega'), ('Omega', 'Omega'),
    ('Delta', 'Delta'), ('Sigma', 'Sigma'), ('Phi', 'Phi'), ('Theta', 'Theta'),
]
TEX_UNWRAP = ['text', 'textrm', 'textit', 'textbf', 'texttt', 'mathrm', 'mathbf',
              'mathit', 'mathcal', 'mathbb', 'mathsf', 'mathtt', 'operatorname',
              'boldsymbol', 'bm', 'mbox', 'emph', 'mathfrak', 'textsf', 'rm', 'bf']


def tex(s):
    s = s.strip()
    s = re.sub(r'\\hspace\*?\{[^{}]*\}', ' ', s)
    s = re.sub(r'\\begin\{[^{}]*\}(\{(?:[^{}]|\{[^{}]*\})*\})?', ' ', s)
    s = re.sub(r'\\end\{[^{}]*\}', ' ', s)
    s = s.replace(BS + BS, ' ; ')
    for sym, rep in ((BS + ',', ' '), (BS + ';', ' '), (BS + '!', ''), (BS + ':', ' '),
                     (BS + '{', '{'), (BS + '}', '}'), (BS + ' ', ' '), (BS + '|', '||'),
                     (BS + '%', '%'), (BS + '&', '&'), (BS + '#', '#'), (BS + '_', '_')):
        s = s.replace(sym, rep)
    s = s.replace('&', ' ')
    for _ in range(6):
        s2 = re.sub(r'\\pmod\{([^{}]*)\}', r' (mod \1)', s)
        s2 = re.sub(r'\\frac\{([^{}]*)\}\{([^{}]*)\}', r'(\1)/(\2)', s2)
        s2 = re.sub(r'\\sqrt\{([^{}]*)\}', r'sqrt(\1)', s2)
        s2 = re.sub(r'\\(?:hat|widehat)\{([^{}]*)\}', r'\1^', s2)
        s2 = re.sub(r'\\(?:vec|overrightarrow)\{([^{}]*)\}', r'\1', s2)
        s2 = re.sub(r'\\(?:overline|bar)\{([^{}]*)\}', r'~\1', s2)
        s2 = re.sub(r'\\(' + '|'.join(TEX_UNWRAP) + r')\s*\{([^{}]*)\}', r'\2', s2)
        s2 = re.sub(r'\^\{([^{}]*)\}', lambda m: '^' + (m.group(1) if len(m.group(1)) <= 1 else '(' + m.group(1) + ')'), s2)
        s2 = re.sub(r'_\{([^{}]*)\}', lambda m: '_' + (m.group(1) if len(m.group(1)) <= 1 else '(' + m.group(1) + ')'), s2)
        if s2 == s:
            break
        s = s2

    def word(m):
        w = m.group(1)
        for k, v in TEX_WORDS:
            if k == w:
                return v
        return w

    s = re.sub(r'\\([A-Za-z]+)', word, s)
    s = s.replace('{', '').replace('}', '')
    s = re.sub(r'[ ]{2,}', ' ', s)
    return norm(s.strip())


# ---------------------------------------------------------------- RST

ADORN = set('=-~^"\'`#*+:._')


def is_adorn(line):
    t = line.rstrip()
    return len(t) >= 3 and t[0] in ADORN and t == t[0] * len(t)


def rst_inline(s):
    s = re.sub(r':math:`([^`]*)`', lambda m: tex(m.group(1)), s)
    s = re.sub(r':(?:term|ref|doc):`([^`<]*?)\s*<[^`>]*>`', r'\1', s)
    s = re.sub(r':(?:term|doc):`([^`]*)`', r'\1', s)
    s = re.sub(r':ref:`([^`]*)`', lambda m: m.group(1).replace('-', ' '), s)
    s = re.sub(r':numref:`[^`]*`', 'the figure', s)
    s = re.sub(r':cite:`([^`]*)`', r'[\1]', s)
    s = re.sub(r':sup:`([^`]*)`', r'^\1', s)
    s = re.sub(r':sub:`([^`]*)`', r'_\1', s)
    s = re.sub(r':[a-z]+:`([^`]*)`', r'\1', s)
    s = re.sub(r'``([^`]+)``', r'\1', s)
    s = re.sub(r'`([^`<]*?)\s*<([^`>]*)>`__?',
               lambda m: ('%s (%s)' % (m.group(1), m.group(2))) if m.group(1).strip() else m.group(2), s)
    s = re.sub(r'`([^`]*)`__?', r'\1', s)
    s = re.sub(r'\[#[^\]]*\]_', '', s)
    s = re.sub(r'\[([A-Za-z0-9-]+)\]_', r'[\1]', s)
    s = re.sub(r'\*\*([^*]+)\*\*', r'\1', s)
    s = re.sub(r'(?<![\w*])\*([^*\s][^*]*?)\*(?![\w*])', r'\1', s)
    s = re.sub(r'(\w)_(?=[\s.,;:)]|$)', r'\1', s)
    s = s.replace(BS + ' ', '').replace(BS + '*', '*').replace(BS + '_', '_').replace(BS + BS, BS)
    s = re.sub(r'[ ]{2,}', ' ', s)
    return norm(s)


def collect_indented(lines, j, min_ind=0):
    body = []
    n = len(lines)
    while j < n:
        l = lines[j]
        if l.strip() == '':
            body.append(l)
            j += 1
        else:
            exp_l = l.expandtabs(4)
            if len(exp_l) - len(exp_l.lstrip(' ')) > min_ind:
                body.append(l)
                j += 1
            else:
                break
    while body and body[-1].strip() == '':
        body.pop()
    exp = [l.expandtabs(4) for l in body]
    ind = min((len(l) - len(l.lstrip(' ')) for l in exp if l.strip()), default=0)
    return [l[ind:] if l.strip() else '' for l in exp], j


def code_lines(body):
    """Сокращает отступы по 4 пробела до 2, чтобы код влезал в экран."""
    out = []
    for l in body:
        lead = len(l) - len(l.lstrip(' '))
        out.append(' ' * (lead // 2) + norm(l.strip(' ').rstrip()))
    return out


def rst_to_markup(text, levels=None, base_dir=None, label_admon=False):
    import os
    lines = text.replace('\r', '').split('\n')
    levels = [] if levels is None else levels
    out = []
    i = 0
    n = len(lines)

    def heading(title, key):
        if key not in levels:
            levels.append(key)
        lvl = levels.index(key) + 1
        out.append('')
        out.append(('# ' if lvl == 1 else '## ') + rst_inline(title.strip()))
        out.append('')

    while i < n:
        line = lines[i]
        s = line.strip()
        if is_adorn(line) and i + 2 < n and lines[i + 1].strip() and is_adorn(lines[i + 2]) \
                and lines[i + 2].strip()[0] == s[0]:
            heading(lines[i + 1], (s[0], True))
            i += 3
            continue
        if s and not line[:1].isspace() and i + 1 < n and is_adorn(lines[i + 1]) \
                and len(lines[i + 1].strip()) >= len(s) and not s.startswith('..'):
            heading(s, (lines[i + 1].strip()[0], False))
            i += 2
            continue
        if s == '':
            out.append('')
            i += 1
            continue
        m = re.match(r'^(\s*)\.\.\s+([A-Za-z][\w:-]*)::\s*(.*)$', line)
        if m:
            d_ind = len(m.group(1).expandtabs(4))
            name, arg = m.group(2), m.group(3)
            body, i = collect_indented(lines, i + 1, min_ind=d_ind)
            text_body = [l for l in body if not re.match(r'\s*:[\w-]+:', l)]
            if name == 'math':
                eq = ([arg] if arg.strip() else []) + [l for l in text_body if l.strip()]
                out.append('```')
                for e in ' '.join(eq).split(BS + BS):
                    e = tex(e)
                    if e.strip():
                        out.append(e)
                out.append('```')
            elif name in ('code', 'code-block', 'sourcecode', 'highlight'):
                while text_body and not text_body[0].strip():
                    text_body.pop(0)
                if text_body:
                    out.append('```')
                    out.extend(code_lines(text_body))
                    out.append('```')
            elif name == 'literalinclude' and base_dir is not None and arg.strip():
                fp = os.path.normpath(os.path.join(base_dir, arg.strip()))
                if os.path.exists(fp):
                    src_txt = open(fp, encoding='utf-8', errors='replace').read()
                    code = expand_code(src_txt)
                    if code:
                        out += ['', '```'] + code + ['```', '']
            elif name in ('figure', 'subfigure', 'image', 'figmatrix'):
                cap = ' '.join(l.strip() for l in text_body
                               if l.strip() and not l.strip().startswith('..'))
                out.append('> [Figure] ' + rst_inline(cap) if cap else '> [Figure]')
            elif name == 'glossary':
                k = 0
                while k < len(body):
                    term = body[k].strip()
                    k += 1
                    if not term or term.startswith(':'):
                        continue
                    d = []
                    while k < len(body) and (body[k].strip() == '' or body[k][:1] == ' '):
                        d.append(body[k].strip())
                        k += 1
                    out.append('- ' + rst_inline(term) + ': ' + rst_inline(' '.join(x for x in d if x)))
            elif name in ('note', 'warning', 'tip', 'important', 'attention', 'caution',
                          'admonition', 'seealso'):
                if label_admon:
                    label = (arg.strip() if name == 'admonition' and arg.strip()
                             else ('See also' if name == 'seealso' else name.capitalize()))
                    inner_lines = ([arg.strip()] if arg.strip() and name != 'admonition' else []) + text_body
                    sub = rst_to_markup('\n'.join(inner_lines), levels=list(levels),
                                        base_dir=base_dir, label_admon=True)
                    in_code = False
                    first = True
                    out.append('')
                    for sl in sub:
                        if sl.startswith('```'):
                            in_code = not in_code
                            out.append(sl)
                        elif in_code:
                            out.append(sl)
                        elif sl.strip():
                            clean_sl = sl[2:] if sl.startswith(('> ', '- ')) else sl.lstrip('# ')
                            if first:
                                out.append('> %s: %s' % (label, clean_sl))
                                first = False
                            else:
                                out.append('> ' + clean_sl)
                        else:
                            out.append('')
                    out.append('')
                else:
                    out.append('> ' + rst_inline(' '.join(l.strip() for l in [arg] + text_body if l.strip())))
            # toctree, raw, bibliography и прочее: пропускаем
            continue
        if s.startswith('..'):
            d_ind = len(line.expandtabs(4)) - len(line.expandtabs(4).lstrip(' '))
            _, i = collect_indented(lines, i + 1, min_ind=d_ind)
            continue
        m = re.match(r'^(\s*)([*+-]|#\.|\d+[.)])\s+(.*)$', line)
        if m:
            ind = len(m.group(1)) + len(m.group(2)) + 1
            first_part = re.sub(r'^\|\s*', '', m.group(3).strip())
            parts = [first_part] if first_part else []
            i += 1
            while i < n and lines[i].strip() and (len(lines[i]) - len(lines[i].lstrip())) >= ind:
                if re.match(r'^\s*\.\.\s+[A-Za-z][\w:-]*::', lines[i]):
                    break
                p = re.sub(r'^\|\s*', '', lines[i].strip())
                if p:
                    parts.append(p)
                i += 1
            item = rst_inline(' '.join(parts))
            if item.endswith('::'):
                item = item[:-1]
            if item:
                out.append('- ' + item)
            continue
        # абзац
        parts = []
        while i < n and lines[i].strip():
            nxt_is_adorn = i + 1 < n and is_adorn(lines[i + 1]) and not lines[i][:1].isspace()
            if parts and nxt_is_adorn:
                break  # следующая строка это заголовок
            if re.match(r'^\s*\.\.\s', lines[i]) or (parts and re.match(r'^([*+-]|#\.|\d+[.)])\s+', lines[i])):
                break
            p = re.sub(r'^\|\s*', '', lines[i].strip())
            if p:
                parts.append(p)
            i += 1
        para = ' '.join(parts)
        literal = para.endswith('::')
        if literal:
            para = para[:-2].rstrip()
            if para and not para.endswith(':'):
                para += ':'
        if para:
            out.append(rst_inline(para))
        if literal:
            while i < n and lines[i].strip() == '':
                i += 1
            body, i = collect_indented(lines, i)
            out.append('')
            out.append('```')
            out.extend(code_lines(body))
            out.append('```')
    return out


# ---------------------------------------------------------------- Markdeep

def md_inline(s):
    s = re.sub(r'\$\$(.+?)\$\$', lambda m: tex(m.group(1)), s)
    s = re.sub(r'(?<![\w$\\])\$([^$]+?)\$', lambda m: tex(m.group(1)), s)
    s = re.sub(r'<kbd>(.*?)</kbd>', r'\1', s)
    s = re.sub(r'<[^>]+>', '', s)
    s = re.sub(r'!\[([^\]]*)\]\([^)]*\)', r'[Figure: \1]', s)
    s = re.sub(r'\[([^\]]+)\]\(([^)]+)\)', r'\1', s)
    s = re.sub(r'\[([^\]]+)\]\[[^\]]*\]', r'\1', s)
    s = re.sub(r'`([^`]+)`', r'\1', s)
    s = re.sub(r'\*\*([^*]+)\*\*', r'\1', s)
    s = re.sub(r'(?<![\w*])\*([^*\s][^*]*?)\*(?![\w*])', r'\1', s)
    s = html.unescape(s)
    s = re.sub(r'[ ]{2,}', ' ', s)
    return norm(s)


def md_to_markup(text):
    lines = text.replace('\r', '').split('\n')
    out = []
    i = 0
    n = len(lines)
    meta = []
    # начало документа до первого заголовка: название, авторы, версия
    while i < n and not (i + 1 < n and re.match(r'^=+\s*$', lines[i + 1]) and lines[i].strip()):
        t = lines[i].strip()
        if t and not t.startswith('<'):
            meta.append(md_inline(t))
        i += 1
    while i < n:
        line = lines[i]
        s = line.strip()
        if s.startswith('<!-- Markdeep') or s.startswith('<script') or s.startswith('<link'):
            break
        if re.match(r'^\[[^\]]+\]:\s+\S+', s):
            i += 1
            continue
        if s and i + 1 < n and re.match(r'^=+\s*$', lines[i + 1]) and not line[:1].isspace():
            out.append('')
            out.append('# ' + md_inline(s))
            out.append('')
            i += 2
            continue
        if s and i + 1 < n and re.match(r'^-{3,}\s*$', lines[i + 1]) and not line[:1].isspace():
            out.append('')
            out.append('## ' + md_inline(s))
            out.append('')
            i += 2
            continue
        if re.match(r'^#{1,6}\s', s):
            out.append('')
            out.append('## ' + md_inline(s.lstrip('#').strip().rstrip(':')))
            out.append('')
            i += 1
            continue
        if s.startswith('~~~~~') or s.startswith('```'):
            ind = len(line) - len(line.lstrip())
            i += 1
            body = []
            while i < n:
                t = lines[i].strip()
                if t.startswith('~~~~~') or t.startswith('```'):
                    # строка забора с языком делит листинг на куски,
                    # пустой забор закрывает листинг
                    if t.lstrip('~`').strip():
                        i += 1
                        continue
                    break
                l = lines[i]
                body.append(l[ind:] if len(l) - len(l.lstrip()) >= ind else l.lstrip())
                i += 1
            i += 1
            while body and not body[-1].strip():
                body.pop()
            out.append('```')
            out.extend(code_lines(body))
            out.append('```')
            # подпись листинга
            if i < n and lines[i].strip().startswith('[Listing'):
                cap = lines[i].strip()
                cap = re.sub(r'^\[Listing \[[^\]]*\]:\s*', '', cap).rstrip(']')
                out.append('> Listing: ' + md_inline(cap))
                i += 1
            continue
        if s.startswith('!['):
            cap = s
            while not re.search(r'\]\([^)]*\)', cap) and i + 1 < n:
                i += 1
                cap += ' ' + lines[i].strip()
            m = re.match(r'!\[(.*?)\]\(', cap)
            c = md_inline(m.group(1) if m else '')
            c = re.sub(r'^Figure \[[^\]]*\]:\s*', '', c)
            out.append('> [Figure] ' + c)
            i += 1
            continue
        if s.startswith('<') and s.endswith('>') and not s.startswith('<kbd>'):
            i += 1
            continue
        if s == '':
            out.append('')
            i += 1
            continue
        if s.startswith('>'):
            parts = []
            while i < n and lines[i].strip().startswith('>'):
                parts.append(lines[i].strip()[1:].strip())
                i += 1
            out.append('> ' + md_inline(' '.join(parts)))
            continue
        m = re.match(r'^(\s*)([-*+]|\d+\.)\s+(.*)$', line)
        if m:
            ind = len(m.group(1)) + len(m.group(2)) + 1
            parts = [m.group(3).strip()]
            i += 1
            while i < n and lines[i].strip() and (len(lines[i]) - len(lines[i].lstrip())) >= ind \
                    and not re.match(r'^\s*([-*+]|\d+\.)\s+', lines[i]):
                parts.append(lines[i].strip())
                i += 1
            num = m.group(2) if m.group(2)[0].isdigit() else ''
            out.append('- ' + (num + ' ' if num else '') + md_inline(' '.join(parts)))
            continue
        if s.startswith('$$'):
            eq = s
            while not (eq.count('$$') >= 2) and i + 1 < n:
                i += 1
                eq += ' ' + lines[i].strip()
            out.append('```')
            out.append(tex(eq.strip('$ ')))
            out.append('```')
            i += 1
            continue
        parts = []
        while i < n and lines[i].strip() and not lines[i].strip().startswith(('~~~~~', '```', '![', '>')) \
                and not (i + 1 < n and re.match(r'^(=+|-{3,})\s*$', lines[i + 1])) \
                and not re.match(r'^\s*([-*+]|\d+\.)\s+', lines[i]) \
                and not (lines[i].strip().startswith('<') and lines[i].strip().endswith('>')):
            parts.append(lines[i].strip())
            i += 1
        if parts:
            out.append(md_inline(' '.join(parts)))
        else:
            i += 1
    return meta, out


# ---------------------------------------------------------------- HTML

HTML_SKIP = {'script', 'style', 'nav', 'iframe', 'canvas', 'svg', 'noscript', 'button',
             'form', 'select', 'textarea', 'object', 'video', 'audio', 'math', 'template'}
HTML_BLOCK = {'p', 'div', 'section', 'article', 'main', 'header', 'footer', 'figure',
              'figcaption', 'center', 'dl', 'dt', 'dd', 'aside', 'details', 'summary',
              'caption', 'hr', 'table', 'thead', 'tbody', 'tfoot', 'span_block'}
HTML_VOID = {'img', 'br', 'hr', 'meta', 'link', 'input', 'col', 'source', 'area', 'wbr', 'embed'}


def expand_code(text):
    """Текст листинга -> строки разметки: табы, общий отступ, пустые края."""
    lines = text.replace('\r', '').expandtabs(4).split('\n')
    while lines and not lines[0].strip():
        lines.pop(0)
    while lines and not lines[-1].strip():
        lines.pop()
    ind = min((len(l) - len(l.lstrip(' ')) for l in lines if l.strip()), default=0)
    lines = [l[ind:].rstrip() for l in lines]
    # отступы с шагом 4 и больше сжимаем вдвое (как code_lines), с шагом 2 оставляем
    unit = 0
    for l in lines:
        if l.strip():
            unit = math.gcd(unit, len(l) - len(l.lstrip(' ')))
    if unit >= 4:
        return code_lines(lines)
    return [norm(l) for l in lines]


def format_table(rows, fig):
    """Строки таблицы -> разметка: короткие ячейки выравниваем блоком кода, иначе 'a | b'."""
    rows = [r for r in rows if any(c.strip() for c in r)]
    if not rows:
        return []
    cells = [c for r in rows for c in r if c]
    if all(re.match(r'^\[%s\]$' % re.escape(fig), c) for c in cells):
        return ['[%s]' % fig]
    ncol = max(len(r) for r in rows)
    if len(rows) >= 2 and ncol >= 2 and all(len(c) <= 16 for c in cells):
        w = [max(len(r[k]) if k < len(r) else 0 for r in rows) for k in range(ncol)]
        return ['```'] + ['  '.join(c.ljust(w[k]) for k, c in enumerate(r)).rstrip() for r in rows] + ['```']
    return [' | '.join(r) for r in rows]


class HtmlToMarkup(HTMLParser):
    """HTML -> строки разметки справочника (заголовки, абзацы, списки, код, таблицы).

    heads: тег заголовка -> префикс ('# ' или '## '); остальные заголовки -> '## '.
    fig: подпись для картинок ('рисунок' / 'Figure').
    skip_classes / skip_ids: элементы, которые выбрасываются целиком (навигация и пр.).
    """

    def __init__(self, heads=None, fig='Figure', skip_classes=(), skip_ids=(), img_hook=None,
                 md=False):
        super().__init__(convert_charrefs=True)
        self.md = md
        self.heads = heads or {}
        self.fig = fig
        self.skip_classes = set(skip_classes)
        self.skip_ids = set(skip_ids)
        self.img_hook = img_hook
        self.out = []
        self.buf = []
        self.skip_tag, self.skip_depth = None, 0
        self.pre = None
        self.heading = None
        self.lists = 0
        self.quote = 0
        self.row = None
        self.cell = None
        self.trows = None
        self.tdepth = 0

    # ---- служебное
    def text(self, s):
        if self.cell is not None:
            self.cell.append(s)
        else:
            self.buf.append(s)

    def flush(self):
        t = re.sub(r'\s+', ' ', ''.join(self.buf)).strip()
        self.buf = []
        if not t:
            return
        if self.md:  # markdown внутри HTML-блоков markdown-файла
            t = re.sub(r'!\[([^\]]*)\]\([^)]*\)', lambda m: '[%s: %s]' % (self.fig, m.group(1)), t)
            t = re.sub(r'\[([^\]]*)\]\((?:[^()]|\([^)]*\))*\)', r'\1', t)
            t = re.sub(r'\*\*(.+?)\*\*', r'\1', t)
            t = re.sub(r'(?<![\w*\\])\*([^*\s][^*]*?)\*(?![\w*])', r'\1', t)
            t = re.sub(r'`([^`]+)`', r'\1', t)
        t = norm(t)
        if self.heading:
            self.out += ['', self.heading + t, '']
        elif self.quote:
            self.out += ['> ' + t, '']
        elif self.lists:
            self.out.append('- ' + t)
        else:
            self.out += [t, '']

    def img_text(self, attrs):
        if self.img_hook:
            r = self.img_hook(attrs)
            if r is not None:
                return r
        alt = (attrs.get('alt') or attrs.get('title') or '').strip()
        return ' [%s: %s] ' % (self.fig, alt) if alt else ' [%s] ' % self.fig

    # ---- события парсера
    def handle_starttag(self, tag, attrs):
        a = dict((k, v or '') for k, v in attrs)
        if self.skip_tag:
            if tag == self.skip_tag:
                self.skip_depth += 1
            return
        if self.pre is not None:
            if tag == 'br':
                self.pre.append('\n')
            return
        cls = set(a.get('class', '').split())
        if tag in HTML_SKIP or (cls & self.skip_classes) or a.get('id') in self.skip_ids \
                or 'display:none' in a.get('style', '').replace(' ', ''):
            if tag not in HTML_VOID:
                self.skip_tag, self.skip_depth = tag, 1
            return
        if tag == 'pre':
            self.flush()
            self.pre = []
        elif re.match(r'^h[1-6]$', tag):
            self.flush()
            self.heading = self.heads.get(tag, '## ')
        elif tag in ('ul', 'ol'):
            self.flush()
            self.lists += 1
        elif tag == 'li':
            self.flush()
        elif tag == 'blockquote':
            self.flush()
            self.quote += 1
        elif tag == 'table':
            self.flush()
            self.tdepth += 1
            if self.tdepth == 1:
                self.trows = []
        elif tag == 'tr':
            self.flush()
            self.row = []
        elif tag in ('td', 'th'):
            self.cell = []
        elif tag == 'br':
            if self.cell is not None:
                self.cell.append(' ')
            else:
                self.flush()
        elif tag == 'img':
            self.text(self.img_text(a))
        elif tag in HTML_BLOCK:
            self.flush()

    def handle_startendtag(self, tag, attrs):
        self.handle_starttag(tag, attrs)
        if tag not in HTML_VOID:
            self.handle_endtag(tag)

    def handle_endtag(self, tag):
        if self.skip_tag:
            if tag == self.skip_tag:
                self.skip_depth -= 1
                if self.skip_depth == 0:
                    self.skip_tag = None
            return
        if self.pre is not None:
            if tag == 'pre':
                body = expand_code(''.join(self.pre))
                self.pre = None
                if body:
                    self.out += ['```'] + body + ['```', '']
            return
        if re.match(r'^h[1-6]$', tag):
            self.flush()
            self.heading = None
        elif tag in ('ul', 'ol'):
            self.flush()
            self.lists = max(0, self.lists - 1)
            if not self.lists:
                self.out.append('')
        elif tag == 'li':
            self.flush()
        elif tag == 'blockquote':
            self.flush()
            self.quote = max(0, self.quote - 1)
        elif tag in ('td', 'th'):
            if self.cell is not None and self.row is not None:
                self.row.append(norm(re.sub(r'\s+', ' ', ''.join(self.cell)).strip()))
            self.cell = None
        elif tag == 'tr':
            if self.row and any(self.row):
                if self.trows is not None:
                    self.trows.append(self.row)
                else:
                    self.out += format_table([self.row], self.fig)
            self.row = None
        elif tag == 'table':
            if self.trows is not None and self.tdepth == 1:
                self.out += format_table(self.trows, self.fig) + ['']
                self.trows = None
            self.tdepth = max(0, self.tdepth - 1)
        elif tag in HTML_BLOCK:
            self.flush()

    def handle_data(self, data):
        if self.skip_tag:
            return
        if self.pre is not None:
            self.pre.append(data)
        else:
            self.text(data)

    def result(self):
        self.close()
        if self.pre is not None:
            self.handle_endtag('pre')
        self.flush()
        return self.out


def html_to_markup(text, **kw):
    p = HtmlToMarkup(**kw)
    p.feed(text)
    return p.result()


# ---------------------------------------------------------------- GitHub Markdown

GFM_HTML_START = re.compile(r'^\s{0,3}<(/?)(div|p|pre|table|ul|ol|li|h[1-6]|img|canvas|iframe|style|'
                            r'script|blockquote|figure|hr|center|dl|details|svg|object|video|'
                            r'audio|tr|td|thead|tbody|br|span|a|code)\b', re.I)
GFM_LIST = re.compile(r'^(\s*)([-*+]|\d{1,3}[.)])(\s+)(.*)$')
GFM_TABLE_SEP = re.compile(r'^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$')


def gfm_inline(s, fig='Figure'):
    codes = []

    def keep(m):
        codes.append(m.group(2).strip() if m.group(2).strip() else m.group(2))
        return '\x00%d\x00' % (len(codes) - 1)

    s = re.sub(r'(`+)(.+?)\1', keep, s)
    s = re.sub(r'!\[([^\]]*)\]\([^)]*\)', lambda m: '[%s: %s]' % (fig, m.group(1)) if m.group(1).strip()
               else '[%s]' % fig, s)
    s = re.sub(r'!\[([^\]]*)\]\[[^\]]*\]', lambda m: '[%s: %s]' % (fig, m.group(1)), s)
    s = re.sub(r'\[([^\]]*)\]\((?:[^()]|\([^)]*\))*\)', r'\1', s)
    s = re.sub(r'\[([^\]]+)\]\[[^\]]*\]', r'\1', s)
    s = re.sub(r'<(https?://[^>\s]+)>', r'\1', s)
    s = re.sub(r'<img\b[^>]*?alt="([^"]+)"[^>]*>', lambda m: '[%s: %s]' % (fig, m.group(1)), s)
    s = re.sub(r'<br\s*/?>', ' ', s)
    s = re.sub(r'</?[A-Za-z][^<>]*>', '', s)
    s = re.sub(r'<!--.*?-->', '', s)
    s = re.sub(r'\*\*(.+?)\*\*', r'\1', s)
    s = re.sub(r'(?<![\w\\])__(.+?)__(?!\w)', r'\1', s)
    s = re.sub(r'(?<![\w*\\])\*([^*\s][^*]*?)\*(?![\w*])', r'\1', s)
    s = re.sub(r'(?<![\w\\])_([^_\s][^_]*?)_(?!\w)', r'\1', s)
    s = re.sub(r'~~(.+?)~~', r'\1', s)
    s = re.sub(r'\\([\\`*_{}\[\]()#+\-.!<>|~])', r'\1', s)
    s = html.unescape(s)
    s = re.sub(r'\x00(\d+)\x00', lambda m: codes[int(m.group(1))], s)
    s = re.sub(r'[ ]{2,}', ' ', s)
    return norm(s.strip())


def html_block_end(lines, i, tag):
    """Индекс строки после HTML-блока, начинающегося в строке i."""
    n = len(lines)
    first = lines[i]
    if first.lstrip().startswith('<!--'):
        j = i
        while j < n and '-->' not in lines[j]:
            j += 1
        return min(j + 1, n)
    if tag in ('pre', 'script', 'style', 'table', 'div', 'canvas', 'svg', 'ul', 'ol',
               'blockquote', 'iframe', 'figure', 'details', 'center', 'dl', 'object', 'video'):
        depth = 0
        j = i
        while j < n and j - i < 400:
            depth += len(re.findall(r'<%s\b' % tag, lines[j], re.I))
            depth -= len(re.findall(r'</%s\s*>' % tag, lines[j], re.I))
            j += 1
            if depth <= 0:
                return j
    j = i
    while j < n and lines[j].strip():
        j += 1
    return j


def gfm_to_markup(text, fig='Figure', html_kw=None, repair=False):
    """GitHub-markdown -> разметка; все заголовки становятся '## ' (глава задаётся вызывающим)."""
    html_kw = dict(html_kw or {})
    html_kw.setdefault('fig', fig)
    html_kw.setdefault('md', True)
    lines = text.replace('\r', '').split('\n')
    out = []
    n = len(lines)
    i = 0
    item_ind = 0  # отступ содержимого текущего пункта списка (для кода внутри списков)
    prev_blank = True

    def is_block_start(k):
        s = lines[k].strip()
        return (s.startswith(('```', '~~~')) or re.match(r'^#{1,6}(\s|$)', s) or s.startswith('>')
                or GFM_LIST.match(lines[k]) or GFM_HTML_START.match(lines[k])
                or re.match(r'^\s*([-*_])(\s*\1){2,}\s*$', lines[k]))

    while i < n:
        line = lines[i]
        s = line.strip()
        ind = len(line) - len(line.lstrip(' '))
        if s == '':
            out.append('')
            i += 1
            prev_blank = True
            continue
        if item_ind and ind < item_ind and not GFM_LIST.match(line) and prev_blank:
            item_ind = 0
        # забор кода
        m = re.match(r'^(\s*)(`{3,}|~{3,})', line)
        if m:
            fence, find = m.group(2), len(m.group(1))
            i += 1
            body = []
            closer = re.compile(r'^\s*' + re.escape(fence[0]) + '{%d,}\\s*$' % len(fence))
            while i < n and not closer.match(lines[i]):
                l = lines[i]
                # починка исходников с забытым закрывающим забором:
                # новый забор с языком или русский абзац после пустой строки
                if re.match(r'^\s*(`{3,}|~{3,})\S', l) or (
                        repair and body and not body[-1].strip() and
                        re.match(r'^[А-ЯЁ][а-яё]+[ ,]', l) and not re.search(r'[;{}=]|//', l)):
                    print('  repair: unclosed code fence before line %d: %s' % (i + 1, l[:50]),
                          file=sys.stderr)
                    i -= 1
                    break
                lead = len(l) - len(l.lstrip(' '))
                body.append(l[min(lead, find):])
                i += 1
            i += 1
            code = expand_code('\n'.join(body))
            if code:
                out += ['```'] + code + ['```', '']
            prev_blank = False
            continue
        # код с отступом
        if prev_blank and ind >= item_ind + 4 or line.startswith('\t') and prev_blank and not item_ind:
            body = []
            while i < n and (not lines[i].strip() or
                             len(lines[i].expandtabs(4)) - len(lines[i].expandtabs(4).lstrip(' ')) >= item_ind + 4):
                body.append(lines[i].expandtabs(4)[item_ind + 4:])
                i += 1
            code = expand_code('\n'.join(body))
            if code:
                out += ['```'] + code + ['```', '']
            prev_blank = True
            continue
        # заголовки
        m = re.match(r'^#{1,6}\s+(.*?)\s*#*\s*$', s)
        if m or re.match(r'^#{1,6}$', s):
            t = gfm_inline(m.group(1), fig) if m else ''
            if t:
                out += ['', '## ' + t.rstrip(':'), '']
            item_ind = 0
            i += 1
            prev_blank = True
            continue
        if i + 1 < n and re.match(r'^\s{0,3}(=+|-+)\s*$', lines[i + 1]) and prev_blank \
                and not GFM_LIST.match(line) and ind < 4:
            out += ['', '## ' + gfm_inline(s, fig), '']
            i += 2
            prev_blank = True
            continue
        if re.match(r'^\s*([-*_])(\s*\1){2,}\s*$', line):
            i += 1
            continue
        if re.match(r'^\s{0,3}\[[^\]]+\]:\s+\S+', line):
            i += 1
            continue
        # HTML-блок
        m = GFM_HTML_START.match(line)
        if (m and m.group(2).lower() not in ('a', 'code', 'span')) or s.startswith('<!--'):
            tag = m.group(2).lower() if m else '!--'
            j = html_block_end(lines, i, tag)
            chunk = '\n'.join(lines[i:j])
            i = j
            if not s.startswith('<!--'):
                out += html_to_markup(chunk, **html_kw)
            prev_blank = True
            continue
        # цитата
        if s.startswith('>'):
            parts = []
            while i < n and lines[i].strip().startswith('>'):
                parts.append(re.sub(r'^\s*> ?', '', lines[i]))
                i += 1
            sub_md = '\n'.join(parts)
            sub = gfm_to_markup(sub_md, fig, html_kw, repair)
            # содержимое цитаты: абзацы -> '> ', код оставляем кодом
            in_code = False
            for l in sub:
                if l.startswith('```'):
                    in_code = not in_code
                    out.append(l)
                elif in_code:
                    out.append(l)
                elif l.strip():
                    out.append('> ' + (l[2:] if l.startswith(('- ', '> ')) else l.lstrip('# ')))
                else:
                    out.append('')
            out.append('')
            prev_blank = True
            continue
        # таблица
        if '|' in s and i + 1 < n and GFM_TABLE_SEP.match(lines[i + 1]):
            rows = [s]
            i += 2
            while i < n and '|' in lines[i] and lines[i].strip():
                rows.append(lines[i].strip())
                i += 1
            trows = []
            for r in rows:
                r = r.strip()
                if r.startswith('|'):
                    r = r[1:]
                if r.endswith('|') and not r.endswith('\\|'):
                    r = r[:-1]
                trows.append([gfm_inline(c.replace('\\|', '|'), fig) for c in re.split(r'(?<!\\)\|', r)])
            out += format_table(trows, fig) + ['']
            prev_blank = True
            continue
        # пункт списка
        m = GFM_LIST.match(line)
        if m:
            item_ind = len(m.group(1)) + len(m.group(2)) + min(len(m.group(3)), 4)
            parts = [m.group(4).strip()]
            i += 1
            while i < n and lines[i].strip() and not is_block_start(i):
                parts.append(lines[i].strip())
                i += 1
            num = m.group(2) if m.group(2)[0].isdigit() else ''
            out.append('- ' + (num + ' ' if num else '') + gfm_inline(' '.join(parts), fig))
            prev_blank = False
            continue
        # абзац
        parts = []
        while i < n and lines[i].strip():
            if parts and is_block_start(i):
                break
            if parts and '|' in lines[i] and i + 1 < n and GFM_TABLE_SEP.match(lines[i + 1]):
                break
            parts.append(lines[i].strip())
            i += 1
        t = gfm_inline(' '.join(parts), fig)
        if t:
            out += [t, '']
        prev_blank = False
    return out


# ---------------------------------------------------------------- главы и упаковка

def tidy(lines):
    """Убирает лишние пустые строки."""
    res = []
    for l in lines:
        if l == '' and (not res or res[-1] == ''):
            continue
        res.append(l.rstrip())
    while res and res[-1] == '':
        res.pop()
    return res


def split_block(lines, limit=MAX_CHAPTER_BYTES - 400):
    """Слишком большой кусок без подзаголовков делит по абзацам, огромный листинг по строкам."""
    def size(ls):
        return len(('\n'.join(ls) + '\n').encode('utf-8'))
    if size(lines) <= limit:
        return [lines]
    # 1) по пустым строкам вне кода; огромный листинг становится отдельным абзацем
    paras, cur, in_code = [], [], False
    for l in lines:
        if l.startswith('```'):
            if not in_code and cur:
                paras.append(cur)
                cur = []
            cur.append(l)
            in_code = not in_code
            if not in_code:
                paras.append(cur)
                cur = []
            continue
        if l == '' and not in_code:
            cur.append(l)
            paras.append(cur)
            cur = []
        else:
            cur.append(l)
    if cur:
        paras.append(cur)
    # 2) листинг больше лимита режем по строкам, закрывая и открывая забор
    pieces = []
    for p in paras:
        if size(p) > limit and p and p[0].startswith('```'):
            body = p[1:-1] if p[-1].startswith('```') and len(p) > 1 else p[1:]
            chunk = []
            for l in body:
                if chunk and size(chunk) + len(l.encode('utf-8')) + 10 > limit:
                    pieces.append(['```'] + chunk + ['```'])
                    chunk = []
                chunk.append(l)
            pieces.append(['```'] + chunk + ['```'])
        else:
            pieces.append(p)
    res, cur = [], []
    for p in pieces:
        if cur and size(cur) + size(p) > limit:
            res.append(cur)
            cur = []
        cur = cur + p
    if cur:
        res.append(cur)
    return res


def split_chapter(title, lines):
    """Делит главу на части по подзаголовкам, если она слишком большая."""
    text = '\n'.join(lines) + '\n'
    if len(text.encode('utf-8')) <= MAX_CHAPTER_BYTES:
        return [(title, text)]
    blocks, cur = [], []
    in_code = False
    for l in lines:
        if l.startswith('```'):
            in_code = not in_code
        if l.startswith('## ') and not in_code and cur:
            blocks.append(cur)
            cur = []
        cur.append(l)
    if cur:
        blocks.append(cur)
    blocks = [p for b in blocks for p in split_block(b)]
    parts, cur, size = [], [], 0
    for b in blocks:
        bs = len(('\n'.join(b) + '\n').encode('utf-8'))
        if cur and size + bs > MAX_CHAPTER_BYTES - 100:
            parts.append(cur)
            cur, size = [], 0
        cur.extend(b)
        size += bs
    if cur:
        parts.append(cur)
    res = []
    for k, p in enumerate(parts):
        t = '%s (%d/%d)' % (title, k + 1, len(parts))
        if k > 0:
            p = ['# ' + t, ''] + p
        res.append((t, '\n'.join(p) + '\n'))
    return res


def chapters_from(lines):
    """Режет поток разметки на главы по заголовкам первого уровня."""
    chs, cur, title = [], [], None
    in_code = False
    for l in lines:
        if l.startswith('```'):
            in_code = not in_code
        if l.startswith('# ') and not in_code:
            if title is not None:
                chs.append((title, tidy(cur)))
            title, cur = l[2:].strip(), [l]
        elif title is not None:
            cur.append(l)
    if title is not None:
        chs.append((title, tidy(cur)))
    return chs


def write_book(path, title, about, sections):
    idx, blobs, off = [], [], 0
    for st, chs in sections:
        idx.append('S|' + norm(st))
        for ct, txt in chs:
            b = txt.encode('utf-8')
            idx.append('C|%d|%d|%s' % (off, len(b), norm(ct).replace('\n', ' ')))
            blobs.append(b)
            off += len(b)
    head = 'SPRAVBOOK 1\nT|%s\nA|%s\n%s\nEND\n' % (norm(title), norm(about), '\n'.join(idx))
    with open(path, 'wb') as f:
        f.write(head.encode('utf-8'))
        for b in blobs:
            f.write(b)
    return off


def check(path):
    data = open(path, 'rb').read()
    end = data.index(b'\nEND\n') + 5
    head = data[:end].decode('utf-8').split('\n')
    print(head[1])
    print(head[2])
    total = 0
    for l in head[3:]:
        if l.startswith('S|'):
            print('[%s]' % l[2:])
        elif l.startswith('C|'):
            _, o, ln, t = l.split('|', 3)
            o, ln = int(o), int(ln)
            chunk = data[end + o:end + o + ln].decode('utf-8')
            fences = chunk.count('\n```') + (1 if chunk.startswith('```') else 0)
            bad = sorted(set(c for c in chunk if not (ord(c) < 0x80 or 0xA0 <= ord(c) <= 0xFF
                                                      or 0x400 <= ord(c) <= 0x4FF)))
            print('  %-44s %6d bytes, fences %s%s' % (t[:44], ln, 'ok' if fences % 2 == 0 else 'ODD',
                                                     ', odd chars ' + ''.join(bad) if bad else ''))
            total += ln
    print('total content', total, 'bytes; file', len(data))


# ---------------------------------------------------------------- книги

def build_crypto101(src, out):
    order = [('Foreword', ['foreword']),
             ('Building blocks', ['exclusive-or', 'block-ciphers', 'stream-ciphers',
                                  'key-exchange', 'public-key-encryption', 'hash-functions',
                                  'message-authentication-codes', 'signature-algorithms',
                                  'key-derivation-functions', 'random-number-generators']),
             ('Complete cryptosystems', ['ssl-and-tls', 'openpgp-and-gpg',
                                         'off-the-record-messaging']),
             ('Appendices', ['appendices', 'glossary'])]
    sections = []
    for st, files in order:
        chs = []
        for f in files:
            text = open('%s/%s.rst' % (src, f), encoding='utf-8').read()
            lines = rst_to_markup(text)
            for t, body in chapters_from(lines):
                chs.extend(split_chapter(t, body))
        sections.append((st, chs))
    about = ('Laurens Van Houtven, 2013-2014. License CC BY-NC 4.0 '
             '(non-commercial use). crypto101.io')
    write_book(out, 'Crypto 101', about, sections)


def build_rtiow(src, out):
    text = open(src, encoding='utf-8').read()
    meta, lines = md_to_markup(text)
    chs = []
    intro = ['# About this book', ''] + ['- ' + m for m in meta if m] + [
        '', 'Source: raytracing.github.io. The project is released under CC0 1.0.',
        'Code listings are C++. Long lines are wrapped; indentation is halved.']
    chs.append(('About this book', '\n'.join(intro) + '\n'))
    for t, body in chapters_from(lines):
        chs.extend(split_chapter(t, body))
    write_book(out, 'Ray Tracing in One Weekend', 'Peter Shirley, Trevor David Black, '
               'Steve Hollasch. CC0 1.0', [('Ray Tracing in One Weekend', chs)])


BSD3_WEBGL = """Copyright 2021, GFXFundamentals. All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

- Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
- Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.
- Neither the name of GFXFundamentals. nor the names of his contributors may be used to endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."""


def chapters_of(title, body):
    title = re.sub(r' {2,}', ' ', norm(title)).strip()
    res = []
    for t, b in chapters_from(['# ' + title, ''] + body):
        res.extend(split_chapter(t, b))
    return res


def webgl_lesson(path):
    """Урок webgl2fundamentals (.md с заголовком Title:/Description:/TOC:) -> (название, разметка)."""
    text = open(path, encoding='utf-8').read().replace('\r', '')
    meta = {}
    lines = text.split('\n')
    k = 0
    while k < len(lines) and re.match(r'^[A-Za-z]+:\s', lines[k]):
        key, val = lines[k].split(':', 1)
        meta[key.strip()] = val.strip()
        k += 1
    body = '\n'.join(lines[k:])
    body = re.sub(r'\{\{#escapehtml\}\}(.*?)\{\{/escapehtml\}\}',
                  lambda m: html.escape(m.group(1), quote=False), body, flags=re.S)

    def mustache(m):
        kind, args = m.group(1), m.group(2)
        a = dict(re.findall(r'(\w+)="([^"]*)"', args))
        cap = a.get('caption', '').strip()
        if kind == 'example':
            name = re.sub(r'\.html.*$', '', a.get('url', '').split('/')[-1])
            return '[пример на сайте: %s]' % (cap or name)
        if kind == 'diagram':
            return '[диаграмма%s]' % (': ' + cap if cap else '')
        if kind == 'image':
            return '[рисунок%s]' % (': ' + cap if cap else '')
        return ''

    body = re.sub(r'\{\{\{(\w+)\s*([^}]*)\}\}\}', mustache, body)
    body = re.sub(r'\{\{[^{}]*\}\}', '', body)
    title = meta.get('Title', path)
    md = gfm_to_markup(body, fig='рисунок', html_kw={'fig': 'рисунок'}, repair=True)
    return title, md


def hanson(path):
    import json
    t = open(path, encoding='utf-8').read()
    t = re.sub(r'//[^\n]*', '', t)
    t = re.sub(r',(\s*[\]}])', r'\1', t)
    return json.loads(t)


def build_webgl2(repo, out):
    """repo: клон gfxfundamentals/webgl2-fundamentals. Русские уроки, при отсутствии английские."""
    import os
    lessons = repo + '/webgl/lessons'
    toc = hanson(repo + '/toc.hanson')
    info = open(lessons + '/ru/langinfo.hanson', encoding='utf-8').read()
    cats = dict(re.findall(r"'([\w-]+)':\s*\"([^\"]*)\"", info))
    groups = []
    for key, val in toc.items():
        if isinstance(val, dict):
            for k2, v2 in val.items():
                groups.append(('%s: %s' % (cats.get(key, key), cats.get(k2, k2)), v2))
        else:
            groups.append((cats.get(key, key), val))
    about = ['# О книге', '',
             'WebGL2 Fundamentals (webgl2fundamentals.org), русский перевод уроков. '
             'Исходники: github.com/gfxfundamentals/webgl2-fundamentals, папка webgl/lessons/ru.', '',
             'Интерактивные примеры, диаграммы и картинки на телефоне не показываются: '
             'вместо них стоят пометки [пример на сайте: ...], [диаграмма: ...], [рисунок: ...]. '
             'Отступы в коде с шагом 4 пробела уменьшены вдвое.', '',
             'Лицензия (файл LICENSE репозитория, BSD 3-Clause):', ''] + \
        [l for l in BSD3_WEBGL.split('\n')]
    sections = [('О книге', [('О книге', '\n'.join(about) + '\n')])]
    missing, english = [], []
    for name, files in groups:
        chs = []
        for f in files:
            p = lessons + '/ru/' + f
            if not os.path.exists(p):
                if f.startswith('webgl-qna'):
                    missing.append(f)
                    continue
                p = lessons + '/' + f
                english.append(f)
                if not os.path.exists(p):
                    missing.append(f)
                    continue
            title, body = webgl_lesson(p)
            chs.extend(chapters_of(title, body))
        if chs:
            sections.append((name, chs))
    write_book(out, 'WebGL2: основы', 'GFXFundamentals (Gregg Tavares и др.), перевод сообщества. '
               'BSD 3-Clause, github.com/gfxfundamentals/webgl2-fundamentals/blob/master/LICENSE',
               sections)
    print('skipped:', missing, 'english:', english)


def build_vulkan(repo, out):
    """repo: клон Overv/VulkanTutorial; английский текст из en/ по номерам файлов."""
    import os
    root = repo + '/en'
    entries = []
    for dp, dn, fn in os.walk(root):
        dn.sort()
        for f in fn:
            if f.endswith('.md'):
                entries.append(os.path.relpath(os.path.join(dp, f), root).replace(os.sep, '/'))
    entries.sort()

    def nice(part):
        return re.sub(r'^\d+_', '', part).replace('.md', '').replace('_', ' ')

    about = ['# About this book', '',
             'Vulkan Tutorial by Alexander Overvoorde (vulkan-tutorial.com), English text from '
             'github.com/Overv/VulkanTutorial, folder en/.', '',
             'License: the contents of the repository are licensed as CC BY-SA 4.0 '
             '(https://creativecommons.org/licenses/by-sa/4.0/) unless stated otherwise; '
             'the code listings in the code directory are CC0 1.0. This e-reader edition is an '
             'adaptation (format conversion; images replaced by [Figure: ...] notes, code indentation '
             'halved) and is shared under the same CC BY-SA 4.0 license.', '',
             'The full source code for each chapter is on the site (links in the original text).']
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    cur_sec, chs = None, []
    for e in entries:
        parts = e.split('/')
        if parts[-1].startswith('95_Privacy'):
            continue
        if len(parts) > 1:
            sec = nice(parts[0])
        elif parts[0] < '03':
            sec = 'Getting started'
        elif parts[0] < '90':
            sec = 'Further topics'
        else:
            sec = 'FAQ'
        if sec != cur_sec:
            if chs:
                sections.append((cur_sec, chs))
            cur_sec, chs = sec, []
        if len(parts) > 2:
            title = '%s: %s' % (nice(parts[-2]), nice(parts[-1]))
        else:
            title = nice(parts[-1])
        text = open(root + '/' + e, encoding='utf-8').read()
        body = gfm_to_markup(text, fig='Figure')
        chs.extend(chapters_of(title, body))
    if chs:
        sections.append((cur_sec, chs))
    write_book(out, 'Vulkan Tutorial', 'Alexander Overvoorde, CC BY-SA 4.0 (code CC0), '
               'github.com/Overv/VulkanTutorial', sections)


def mathml_text(el):
    """MathML (xml.etree) -> строка в духе tex()."""
    tag = el.tag.split('}')[-1]
    kids = list(el)

    def g(e):
        s = mathml_text(e)
        return s if len(s) <= 1 or re.match(r'^[\w.]+$', s) else '(' + s + ')'

    if tag in ('mi', 'mn', 'mo', 'mtext', 'ms'):
        return (el.text or '').strip()
    if tag in ('annotation', 'annotation-xml', 'mphantom'):
        return ''
    if tag == 'msup' and len(kids) == 2:
        return mathml_text(kids[0]) + '^' + g(kids[1])
    if tag == 'msub' and len(kids) == 2:
        return mathml_text(kids[0]) + '_' + g(kids[1])
    if tag == 'msubsup' and len(kids) == 3:
        return mathml_text(kids[0]) + '_' + g(kids[1]) + '^' + g(kids[2])
    if tag == 'mfrac' and len(kids) == 2:
        return g(kids[0]) + '/' + g(kids[1])
    if tag == 'msqrt':
        return 'sqrt(' + ''.join(mathml_text(k) for k in kids) + ')'
    if tag == 'mroot' and len(kids) == 2:
        return 'root' + g(kids[1]) + '(' + mathml_text(kids[0]) + ')'
    if tag in ('mover', 'munder', 'munderover') and kids:
        return mathml_text(kids[0])
    if tag == 'mtable':
        return '; '.join(mathml_text(k) for k in kids)
    if tag == 'mtr':
        return ' '.join(mathml_text(k) for k in kids)
    return ''.join(mathml_text(k) for k in kids)


def math_to_text(m):
    """re-замена для <math>...</math>: MathML -> экранированный плоский текст."""
    import xml.etree.ElementTree as ET
    src = m.group(0)
    try:
        # именованные сущности HTML XML-парсер не знает: раскрываем всё, кроме &amp; &lt; &gt;
        fixed = re.sub(r'&(?!amp;|lt;|gt;|#)(\w+);', lambda e: html.unescape(e.group(0)), src)
        s = mathml_text(ET.fromstring(fixed))
    except Exception:
        s = re.sub(r'<[^>]+>', ' ', src)
        s = html.unescape(s)
    s = re.sub(r'\s+', ' ', s).strip()
    return ' ' + html.escape(norm(s), quote=False) + ' '


WIKI_SKIP = ('mw-editsection', 'toc', 'linenos', 'messagebox', 'mbox-side', 'reference',
             'PrettyTextBox', 'notheme', 'mw-cite-backlink', 'noprint', 'navbox', 'catlinks',
             'mw-empty-elt', 'printfooter')


def build_wikibooks_gl(src, out):
    """src: папка с pages.tsv (раздел<TAB>страница) и raw/*.json (ответы API action=parse)."""
    import json
    rows = [l.split('\t') for l in open(src + '/pages.tsv', encoding='utf-8').read().split('\n')
            if l.strip()]
    about = ['# About this book', '',
             'OpenGL Programming, a Wikibook (en.wikibooks.org/wiki/OpenGL_Programming): the '
             'introduction, the "Modern OpenGL" arcs and the "Legacy OpenGL 1.x" part. '
             'Installation pages, drafts and external links are left out.', '',
             'Text: Creative Commons Attribution-ShareAlike 4.0 '
             '(https://creativecommons.org/licenses/by-sa/4.0/), as stated by the Wikibooks site. '
             'Authors: Wikibooks contributors; the list of authors of each page is in its history '
             'on en.wikibooks.org. This e-reader edition is an adaptation (format conversion, '
             'images replaced by [Figure] notes, formulas flattened to plain text) and is shared '
             'under the same CC BY-SA 4.0 license. Pages as fetched on 2026-11-25.']
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    cur, chs = None, []
    for sec, page in rows:
        f = src + '/raw/' + re.sub(r'[/:]', '__', page.replace('OpenGL_Programming/', '', 1)) + '.json'
        d = json.load(open(f, encoding='utf-8'))['parse']
        title = re.sub(r'<[^>]+>', '', html.unescape(d.get('displaytitle') or d['title']))
        title = title.replace('OpenGL Programming/', '').replace('_', ' ')
        t = re.sub(r'<math\b.*?</math>', math_to_text, d['text'], flags=re.S)
        body = html_to_markup(t, fig='Figure', skip_classes=WIKI_SKIP,
                              heads={'h1': '## ', 'h2': '## ', 'h3': '## '})
        body = [l for l in body if not re.match(r'^<\s*OpenGL Programming\s*$', l)
                and l.strip() != 'Contents']
        if sec != cur:
            if chs:
                sections.append((cur, chs))
            cur, chs = sec, []
        chs.extend(chapters_of(title, tidy(body)))
    if chs:
        sections.append((cur, chs))
    write_book(out, 'OpenGL Programming (Wikibooks)', 'Wikibooks contributors, CC BY-SA 4.0, '
               'en.wikibooks.org/wiki/OpenGL_Programming', sections)


# ---------------------------------------------------------------- Learn X in Y minutes (рус.)

LXY_NAMES = {
    'c++': 'C++', 'c': 'C', 'java': 'Java', 'javascript': 'JavaScript', 'typescript': 'TypeScript',
    'python': 'Python 3', 'pythonlegacy': 'Python 2', 'sql': 'SQL', 'bash': 'Bash', 'lua': 'Lua',
    'go': 'Go', 'rust': 'Rust', 'kotlin': 'Kotlin', 'haskell': 'Haskell', 'json': 'JSON', 'yaml': 'YAML',
    'xml': 'XML', 'html': 'HTML', 'css': 'CSS', 'markdown': 'Markdown', 'vim': 'Vim', 'tmux': 'tmux',
    'linker': 'Компоновщик (ld)', 'asymptotic-notation': 'Асимптотическая сложность',
    'dynamic-programming': 'Динамическое программирование', 'zfs': 'ZFS', 'qt': 'Qt', 'pyqt': 'PyQt',
    'php-composer': 'PHP Composer', 'objective-c': 'Objective-C', 'common-lisp': 'Common Lisp',
    'active-oberon': 'Active Oberon', 'bf': 'Brainfuck', 'paren': 'Paren', 'visualbasic': 'Visual Basic',
}
LXY_TOOLS = {'bash', 'vim', 'tmux', 'linker', 'zfs', 'markdown', 'json', 'yaml', 'xml', 'html', 'css',
             'php-composer', 'sql'}
LXY_THEORY = {'asymptotic-notation', 'dynamic-programming'}


def build_lxy(repo, out):
    """repo: клон adambard/learnxinyminutes-docs; русские статьи из ru/."""
    import os
    root = repo + '/ru'
    files = sorted(f for f in os.listdir(root) if f.endswith('.md'))
    secs = {'Языки программирования': [], 'Данные, разметка, инструменты': [], 'Алгоритмы': []}
    for f in files:
        key = f[:-3]
        text = open(root + '/' + f, encoding='utf-8').read()
        if text.startswith('---'):
            end = text.find('\n---', 3)
            text = text[end + 4:] if end > 0 else text
        name = LXY_NAMES.get(key, key[:1].upper() + key[1:])
        body = gfm_to_markup(text, fig='Рисунок')
        chs = chapters_of(name, body)
        sec = 'Алгоритмы' if key in LXY_THEORY else ('Данные, разметка, инструменты' if key in LXY_TOOLS
                                                    else 'Языки программирования')
        secs[sec].extend(chs)
    about = ['# Об этой книге', '',
             'Learn X in Y minutes - короткие шпаргалки по языкам и инструментам: всё главное в виде '
             'кода с комментариями. Русские переводы из репозитория github.com/adambard/learnxinyminutes-docs '
             '(папка ru), сайт learnxinyminutes.com.', '',
             'Авторы и переводчики указаны в исходных файлах. Лицензия: Creative Commons '
             'Attribution-ShareAlike 3.0 (CC BY-SA 3.0, https://creativecommons.org/licenses/by-sa/3.0/). '
             'Это издание для читалки Nokia 3109 - переработка формата (разметка, замена знаков, которых нет в '
             'шрифте телефона), распространяется на тех же условиях CC BY-SA 3.0.']
    sections = [('О книге', [('Об этой книге', '\n'.join(about) + '\n')])]
    for k in ('Языки программирования', 'Данные, разметка, инструменты', 'Алгоритмы'):
        if secs[k]:
            sections.append((k, secs[k]))
    write_book(out, 'Learn X in Y minutes (рус.)', 'learnxinyminutes.com, CC BY-SA 3.0', sections)


# ---------------------------------------------------------------- AsciiDoc (Pro Git)

def asc_inline(t):
    t = re.sub(r'\(\(\(.*?\)\)\)', '', t)                          # указатель
    t = re.sub(r'footnote:\[(.*?)\]', r' (прим.: \1)', t)
    t = re.sub(r'kbd:\[(.*?)\]', r'\1', t)
    t = re.sub(r'link:(\S+?)\[(.*?)\^?\]', lambda m: (m.group(2).rstrip('^') + ' (' + m.group(1) + ')')
               if m.group(2) else m.group(1), t)
    t = re.sub(r'(https?://[^\s\[]+)\[(.*?)\]', lambda m: (m.group(2).rstrip('^') + ' (' + m.group(1) + ')')
               if m.group(2).rstrip('^') else m.group(1), t)
    t = re.sub(r'<<([^,>]+),\s*([^>]+)>>', r'\2', t)
    t = re.sub(r'<<([^>]+)>>', 'см. раздел', t)
    t = re.sub(r'\{\w+\}', '', t)
    t = re.sub(r'`\+?(.*?)\+?`', r'\1', t)
    t = re.sub(r'\*\*([^*\n/]+?)\*\*', r'\1', t)                    # **жирный** (но не путь a/**/z)
    t = re.sub(r'(?<![\w*])\*([^*\n]+?)\*(?![\w*])', r'\1', t)
    t = re.sub(r'(?<![\w_])_([^_\n]+?)_(?![\w_])', r'\1', t)
    t = t.replace('--', '-')
    return t.strip()


def asc_expand(path, base, depth=0):
    """Подставить include::файл[] рекурсивно."""
    import os
    out = []
    for line in open(path, encoding='utf-8').read().split('\n'):
        m = re.match(r'include::(.+?)\[\]', line.strip())
        if m and depth < 5:
            inc = os.path.join(base, m.group(1))
            if os.path.exists(inc):
                out.extend(asc_expand(inc, base, depth + 1))
            continue
        out.append(line.rstrip('\r'))
    return out


def asc_to_markup(lines):
    out = []
    i, n = 0, len(lines)
    caption = None
    while i < n:
        l = lines[i]
        s = l.strip()
        i += 1
        if s.startswith('[[') or s.startswith('ifdef::') or s.startswith('ifndef::') or s.startswith('endif::') \
                or re.match(r'^:[\w-]+:', s) or s == "'" * 3 or s.startswith('//'):
            continue
        if s.startswith('['):
            # атрибуты блока: [source,...], [NOTE], [TIP] - смотрим следующий разделитель
            kind = s.strip('[]').split(',')[0].strip().upper()
            if kind in ('NOTE', 'TIP', 'WARNING', 'IMPORTANT', 'CAUTION') and i < n and lines[i].strip() == '====':
                j = i + 1
                block = []
                while j < n and lines[j].strip() != '====':
                    block.append(lines[j])
                    j += 1
                i = j + 1
                label = {'NOTE': 'Примечание', 'TIP': 'Совет', 'WARNING': 'Внимание', 'IMPORTANT': 'Важно',
                         'CAUTION': 'Осторожно'}[kind]
                inner = asc_to_markup(block)
                first = True
                for b in inner:
                    if b.startswith('```') or not b.strip():
                        out.append(b)
                        continue
                    out.append('> ' + (label + ': ' if first else '') + b.lstrip('#- >'))
                    first = False
                out.append('')
            continue
        if s in ('----', '....'):
            code = []
            while i < n and lines[i].strip() != s:
                code.append(lines[i].rstrip())
                i += 1
            i += 1
            out.append('```')
            out.extend(code)
            out.append('```')
            out.append('')
            continue
        if s == '|===':
            rows = []
            while i < n and lines[i].strip() != '|===':
                r = lines[i].strip()
                if r:
                    rows.extend(c.strip() for c in r.split('|')[1:])
                i += 1
            i += 1
            out.extend(['- ' + asc_inline(c) for c in rows if c])
            out.append('')
            continue
        if s == '====':                       # пример без подписи - просто содержимое
            continue
        if s.startswith('.') and len(s) > 1 and s[1] not in '. ':
            caption = asc_inline(s[1:])
            continue
        if s.startswith('image::'):
            m = re.search(r'\["?(.*?)"?\]', s)
            alt = caption or (m.group(1) if m else '')
            out.append('> Рисунок: ' + alt if alt else '> Рисунок')
            out.append('')
            caption = None
            continue
        caption = None
        m = re.match(r'^(=+)\s+(.*)$', s)
        if m:
            lvl = len(m.group(1))
            out.append(('# ' if lvl <= 2 else '## ') + asc_inline(m.group(2)))
            out.append('')
            continue
        m = re.match(r'^(\*+|\.+)\s+(.*)$', s)
        if m:
            out.append('- ' + asc_inline(m.group(2)))
            continue
        if s == '+':
            continue
        if not s:
            out.append('')
            continue
        out.append(asc_inline(s))
    return out


def build_progit_ru(repo, out):
    import os
    order = ['ch01-getting-started', 'ch02-git-basics-chapter', 'ch03-git-branching', 'ch04-git-on-the-server',
             'ch05-distributed-git', 'ch06-github', 'ch07-git-tools', 'ch08-customizing-git',
             'ch09-git-and-other-systems', 'ch10-git-internals', 'A-git-in-other-environments',
             'B-embedding-git-in-your-applications', 'C-git-commands']
    main, appx = [], []
    for name in order:
        lines = asc_expand(os.path.join(repo, name + '.asc'), repo)
        markup = tidy([norm(l) for l in asc_to_markup(lines)])
        chs = chapters_from(markup)
        for title, txt in chs:
            for ct, part in split_chapter(norm(title), txt):
                (appx if name[0] in 'ABC' else main).append((ct, part))
    about = ['# Об этой книге', '',
             'Скотт Чакон, Бен Страуб. Pro Git, второе издание. Русский перевод: github.com/progit/progit2-ru, '
             'сайт git-scm.com/book/ru.', '',
             'Лицензия: Creative Commons Attribution-NonCommercial-ShareAlike 3.0 '
             '(https://creativecommons.org/licenses/by-nc-sa/3.0/deed.ru). Это издание для читалки '
             'Nokia 3109 - переработка формата (рисунки заменены подписями, указатель убран), только для '
             'некоммерческого использования, на тех же условиях CC BY-NC-SA 3.0.']
    sections = [('О книге', [('Об этой книге', '\n'.join(about) + '\n')]), ('Главы', main), ('Приложения', appx)]
    write_book(out, 'Pro Git (рус.)', 'S. Chacon, B. Straub; перевод progit2-ru; CC BY-NC-SA 3.0', sections)


def build_bookofshaders_ru(repo, out):
    """repo: клон patriciogonzalezvivo/thebookofshaders. Главы 00..13 на русском + код .frag."""
    import os
    chap_names = {
        '00': '00. Введение',
        '01': '01. Что такое шейдер?',
        '02': '02. Hello World',
        '03': '03. Uniform-переменные',
        '04': '04. Запуск шейдера',
        '05': '05. Алгоритмическое рисование',
        '06': '06. Цвета',
        '07': '07. Фигуры',
        '08': '08. Матрицы',
        '09': '09. Паттерны',
        '10': '10. Случайность',
        '11': '11. Шум',
        '12': '12. Клеточный шум',
        '13': '13. Фрактальное броуновское движение',
    }
    about = [
        '# О книге', '',
        'The Book of Shaders - Патрисио Гонсалес Виво и Джен Лоу (thebookofshaders.com). '
        'Русский перевод сообщества, исходники: github.com/patriciogonzalezvivo/thebookofshaders.', '',
        'В это издание для читалки Nokia 3109c включены главы 00-13 на русском языке. '
        'Интерактивные вставки примеров заменены полным исходным кодом соответствующих .frag-шейдеров, '
        'а иллюстрации - подписями.', '',
        'Лицензия исходников: открытый репозиторий The Book of Shaders (некоммерческое/образовательное '
        'использование с указанием авторов, см. LICENSE в репозитории).',
    ]
    basics, drawing, gen = [], [], []
    for num in sorted(chap_names.keys()):
        cdir = os.path.join(repo, num)
        md_path = os.path.join(cdir, 'README-ru.md')
        if not os.path.exists(md_path):
            continue
        raw = open(md_path, encoding='utf-8').read()

        def repl_code(m):
            fn = m.group(1).strip()
            fp = os.path.join(cdir, fn)
            if os.path.exists(fp):
                code = open(fp, encoding='utf-8', errors='replace').read().strip()
                return '\n\n> Шейдер: ' + fn + '\n\n```glsl\n' + code + '\n```\n\n'
            return '\n\n> [Шейдер: ' + fn + ']\n\n'

        raw = re.sub(r'<div[^>]*class="codeAndCanvas"[^>]*data="([^"]+)"[^>]*>\s*</div>', repl_code, raw)
        raw = re.sub(r'<div[^>]*class="simpleFunction"[^>]*data="([^"]+)"[^>]*>\s*</div>',
                     lambda m: '\n\n```\n' + m.group(1) + '\n```\n\n', raw)
        raw = re.sub(r'<canvas[^>]*data-fragment-url="([^"]+)"[^>]*>\s*</canvas>', repl_code, raw)
        raw = re.sub(r'<canvas[^>]*>.*?</canvas>', '', raw, flags=re.S)
        raw = re.sub(r'<iframe[^>]*>.*?</iframe>', '> [интерактивный пример на сайте]', raw, flags=re.S)
        # Ссылки вокруг картинок [![alt](img)](url) -> ![alt](img)
        raw = re.sub(r'\[\s*!\[([^\]]*)\]\([^)]*\)\s*\]\([^)]*\)', r'![\1](img)', raw)
        body = gfm_to_markup(raw, fig='рисунок', html_kw={'fig': 'рисунок'}, repair=True)
        title = chap_names[num]
        parts = chapters_of(title, body)
        n = int(num)
        target = basics if n <= 4 else (drawing if n <= 9 else gen)
        target.extend(parts)

    sections = [
        ('О книге', [('О книге', '\n'.join(about) + '\n')]),
        ('Основы', basics),
        ('Алгоритмическое рисование', drawing),
        ('Генеративный дизайн', gen),
    ]
    write_book(out, 'The Book of Shaders (рус.)',
               'P. Gonzalez Vivo, J. Lowe; перевод сообщества (главы 00-13)', sections)


def clean_md_common(raw, math=False, base_dir=None):
    """Очистка Markdown-исходников (YAML frontmatter, LaTeX, mdBook includes, MkDocs admonitions)."""
    import os
    raw = raw.replace('\r\n', '\n').replace('\r', '\n')
    if raw.startswith('---\n'):
        end = raw.find('\n---\n', 4)
        if end > 0:
            raw = raw[end + 5:]
    # mdBook {{#include path[:anchor]}} / {{#playground ...}}
    if base_dir is not None:
        def repl_inc(m):
            spec = m.group(1).strip().split()[0]
            parts = spec.split(':')
            rel = parts[0]
            anchor = parts[1] if len(parts) > 1 else None
            fp = os.path.normpath(os.path.join(base_dir, rel))
            if not os.path.exists(fp):
                return ''
            txt = open(fp, encoding='utf-8', errors='replace').read().replace('\r', '')
            if anchor:
                am = re.search(r'ANCHOR:\s*' + re.escape(anchor) + r'\b[^\n]*\n(.*?)ANCHOR_END:\s*'
                               + re.escape(anchor) + r'\b', txt, flags=re.S)
                if am:
                    txt = am.group(1)
            # Убираем строки ANCHOR: / ANCHOR_END: и скрытые строки rustdoc "# "
            clean_lines = []
            for l in txt.split('\n'):
                if 'ANCHOR:' in l or 'ANCHOR_END:' in l:
                    continue
                if l == '#':
                    continue
                if l.startswith('# '):
                    continue
                clean_lines.append(l)
            return '\n'.join(clean_lines).strip()
        raw = re.sub(r'\{\{#(?:include|rustdoc_include|playground)\s+([^}]+)\}\}', repl_inc, raw)
        raw = re.sub(r'\{\{[^{}]*\}\}', '', raw)

    # Работаем построчно, не трогая содержимое заборов кода!
    lines = raw.split('\n')
    out = []
    in_code = False
    fence_ch = ''
    fence_n = 0
    i = 0
    n = len(lines)
    while i < n:
        l = lines[i]
        fm = re.match(r'^(\s*)(`{3,}|~{3,})(.*)$', l)
        if not in_code and fm:
            in_code = True
            fence_ch = fm.group(2)[0]
            fence_n = len(fm.group(2))
            # Убираем лишние mdBook-теги вроде ```rust,editable
            out.append(fm.group(1) + fm.group(2) + fm.group(3).split(',')[0].strip())
            i += 1
            continue
        if in_code:
            if re.match(r'^\s*' + re.escape(fence_ch) + '{%d,}\\s*$' % fence_n, l):
                in_code = False
                out.append(l)
                i += 1
                continue
            # Скрытые rustdoc-строки внутри ```rust
            if l == '#' or (l.startswith('# ') and base_dir is not None):
                i += 1
                continue
            out.append(l)
            i += 1
            continue

        # MkDocs admonitions: !!! note "Title" / ???+ tip "Title"
        am = re.match(r'^\s*(?:!!!|\?\?\?\+?)\s+(\w+)(?:\s+"([^"]*)")?\s*$', l)
        if am:
            title = am.group(2) or am.group(1).capitalize()
            out.append('')
            out.append('> ' + title + ':')
            i += 1
            while i < n and (lines[i].strip() == '' or lines[i].startswith('    ') or lines[i].startswith('\t')):
                sub = lines[i][4:] if lines[i].startswith('    ') else (lines[i][1:] if lines[i].startswith('\t') else '')
                out.append(sub)
                i += 1
            out.append('')
            continue

        # Многострочная формула $$ ... $$
        if math and l.strip() == '$$':
            eq = []
            i += 1
            while i < n and lines[i].strip() != '$$':
                eq.append(lines[i])
                i += 1
            i += 1
            eq_txt = tex(' '.join(eq))
            if eq_txt:
                out += ['', '```', eq_txt, '```', '']
            continue
        if math and l.strip().startswith('$$') and l.strip().endswith('$$') and len(l.strip()) > 4:
            eq_txt = tex(l.strip()[2:-2])
            if eq_txt:
                out += ['', '```', eq_txt, '```', '']
            i += 1
            continue

        # Убираем MkDocs attr_list {: .class #id} и {{#...}} и ссылки-обёртки вокруг картинок
        l = re.sub(r'\{[:#.][^{}\n]*\}', '', l)
        l = re.sub(r'\[\s*!\[([^\]]*)\]\([^)]*\)\s*\]\([^)]*\)', r'![\1](img)', l)
        l = re.sub(r'<!--.*?-->', '', l)
        if math:
            # Защищаем inline code перед обработкой $...$
            spans = []
            def keep_c(m):
                spans.append(m.group(0))
                return '\x01%d\x01' % (len(spans) - 1)
            l = re.sub(r'`+[^`]+`+', keep_c, l)
            l = re.sub(r'\$\$([^$]+)\$\$', lambda m: ' ' + tex(m.group(1)) + ' ', l)
            l = re.sub(r'(?<!\\)\$([^$\n]+?)(?<!\\)\$', lambda m: tex(m.group(1)), l)
            l = re.sub(r'\x01(\d+)\x01', lambda m: spans[int(m.group(1))], l)
        out.append(l)
        i += 1
    return '\n'.join(out)


def scrub_markup_lines(lines):
    """Финальная зачистка вне блоков кода: ноль хвостов HTML/Markdown/LaTeX для booklint."""
    out = []
    in_code = False
    for l in lines:
        if l.startswith('```'):
            in_code = not in_code
            out.append(l)
            continue
        if in_code:
            out.append(l)
            continue
        # Заголовки 3+ уровня -> ##
        if re.match(r'^#{3,}\s+', l):
            l = '## ' + l.lstrip('#').strip()
        # Остатки HTML/entities/md-разметки вне кода
        l = re.sub(r'</?[A-Za-z][A-Za-z0-9]*(?:\s[^<>]*)?>', '', l)
        l = html.unescape(l)
        l = re.sub(r'&[A-Za-z]+;|&#\d+;', ' ', l)
        l = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', l)
        l = re.sub(r'\]\([^)]*\)', '', l)
        l = l.replace('**', '').replace('`', '').replace('{{', '(').replace('}}', ')')
        l = re.sub(r'\\(frac|sum|int|cdot|mathbf|vec|begin|end|left|right)\b', r'\1', l)
        l = re.sub(r'[ ]{2,}', ' ', l)
        out.append(norm(l).rstrip())
    return tidy(out)


def build_art_of_cli_ru(repo, out):
    """repo: клон jlevy/the-art-of-command-line (README-ru.md, CC BY-SA 4.0)."""
    import os
    raw = open(os.path.join(repo, 'README-ru.md'), encoding='utf-8').read()
    raw = clean_md_common(raw, math=False)
    # Разделяем по заголовкам ## на главы
    parts = re.split(r'(?m)^##\s+', raw)
    chs = []
    about = [
        '# О книге', '',
        'The Art of Command Line (Искусство командной строки) - Joshua Levy и сообщество.',
        'Русский перевод из официального репозитория github.com/jlevy/the-art-of-command-line (README-ru.md).', '',
        'Лицензия: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0).',
    ]
    for p in parts[1:]:
        nl = p.find('\n')
        if nl < 0:
            continue
        title = gfm_inline(p[:nl].strip(), fig='рисунок')
        if not title or title.lower().startswith(('содержание', 'table of contents')):
            continue
        body = scrub_markup_lines(gfm_to_markup(p[nl + 1:], fig='рисунок', html_kw={'fig': 'рисунок'}))
        if body:
            chs.extend(chapters_of(title, body))
    sections = [
        ('О книге', [('О книге', '\n'.join(about) + '\n')]),
        ('Искусство командной строки', chs),
    ]
    write_book(out, 'The Art of Command Line (рус.)', 'J. Levy & contributors, CC BY-SA 4.0', sections)


def build_ctf_field_guide(repo, out):
    """repo: клон trailofbits/ctf (SUMMARY.md, CC BY-SA 4.0)."""
    import os
    summary = open(os.path.join(repo, 'SUMMARY.md'), encoding='utf-8').read()
    about = [
        '# About this book', '',
        'CTF Field Guide by Trail of Bits (github.com/trailofbits/ctf).',
        'Practical handbook on vulnerability discovery, binary and web exploitation, forensics, and toolkits.', '',
        'License: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0).',
    ]
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    cur_sec = 'Introduction'
    cur_chs = []
    for line in summary.splitlines():
        m = re.match(r'^(\s*)[*-]?\s*\[([^\]]+)\]\(([^)]+\.md)\)', line)
        if not m:
            continue
        ind, title, rel = len(m.group(1)), m.group(2).strip().replace('`', ''), m.group(3).strip()
        if rel.lower() == 'contrib.md':
            continue
        fp = os.path.join(repo, rel)
        if not os.path.exists(fp):
            continue
        if ind == 0 and line.lstrip().startswith(('*', '-')):
            if cur_chs:
                sections.append((cur_sec, cur_chs))
                cur_chs = []
            cur_sec = title
        raw = clean_md_common(open(fp, encoding='utf-8', errors='replace').read(), math=False)
        body = scrub_markup_lines(gfm_to_markup(raw, fig='Figure', html_kw={'fig': 'Figure'}))
        if body:
            cur_chs.extend(chapters_of(title, body))
    if cur_chs:
        sections.append((cur_sec, cur_chs))
    write_book(out, 'CTF Field Guide', 'Trail of Bits, CC BY-SA 4.0', sections)


def build_cp_algorithms(repo, out):
    """repo: клон cp-algorithms/cp-algorithms (src/navigation.md, CC BY-SA 4.0)."""
    import os
    src = os.path.join(repo, 'src')
    nav = open(os.path.join(src, 'navigation.md'), encoding='utf-8').read()
    about = [
        '# About this book', '',
        'CP-Algorithms (cp-algorithms.com) - community translation and expansion of e-maxx.ru/algo.',
        'Source: github.com/cp-algorithms/cp-algorithms.', '',
        'License: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0).',
        'LaTeX formulas are converted to plain-text notation for Nokia 3109c.',
    ]
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    cur_sec = None
    cur_chs = []
    seen = set()
    for line in nav.splitlines():
        m_top = re.match(r'^- ([^\[\n]+)$', line)
        if m_top:
            sec_name = m_top.group(1).strip()
            if cur_sec and cur_chs:
                sections.append((cur_sec, cur_chs))
            cur_sec = None if sec_name == 'Home' else sec_name
            cur_chs = []
            continue
        m_link = re.match(r'^\s+- \[([^\]]+)\]\(([^)]+\.md)\)', line)
        if m_link and cur_sec:
            title, rel = m_link.group(1).strip(), m_link.group(2).strip()
            if rel in seen:
                continue
            seen.add(rel)
            fp = os.path.join(src, rel)
            if not os.path.exists(fp):
                continue
            raw = clean_md_common(open(fp, encoding='utf-8', errors='replace').read(), math=True)
            body = scrub_markup_lines(gfm_to_markup(raw, fig='Figure', html_kw={'fig': 'Figure'}))
            if body:
                cur_chs.extend(chapters_of(title, body))
    if cur_sec and cur_chs:
        sections.append((cur_sec, cur_chs))
    write_book(out, 'CP-Algorithms', 'cp-algorithms.com (e-maxx.ru), CC BY-SA 4.0', sections)


def build_owasp_wstg(repo, out):
    """repo: клон OWASP/wstg (document/, CC BY-SA 4.0)."""
    import os
    doc = os.path.join(repo, 'document')
    about = [
        '# About this book', '',
        'OWASP Web Security Testing Guide (WSTG), source: github.com/OWASP/wstg.',
        'Comprehensive methodology for testing web application and API security.', '',
        'License: Creative Commons Attribution-ShareAlike 4.0 (CC BY-SA 4.0).',
    ]
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    for dname in sorted(os.listdir(doc)):
        dpath = os.path.join(doc, dname)
        if not os.path.isdir(dpath) or dname.startswith('.'):
            continue
        # Красивое имя раздела без префикса 05-
        sec_title = re.sub(r'^\d+[-_]', '', dname).replace('_', ' ').strip()
        chs = []
        for fn in sorted(os.listdir(dpath)):
            if not fn.endswith('.md'):
                continue
            fp = os.path.join(dpath, fn)
            raw = open(fp, encoding='utf-8', errors='replace').read()
            raw = clean_md_common(raw, math=False)
            # Берём первый # заголовок как название главы, иначе из имени файла
            hm = re.search(r'(?m)^#\s+(.+)$', raw)
            title = gfm_inline(hm.group(1).strip(), fig='Figure') if hm else fn[:-3].replace('_', ' ')
            if fn.lower() == 'readme.md' and len(raw.strip()) < 250:
                continue
            body = scrub_markup_lines(gfm_to_markup(raw, fig='Figure', html_kw={'fig': 'Figure'}))
            if body:
                chs.extend(chapters_of(title, body))
        if chs:
            sections.append((sec_title, chs))
    write_book(out, 'OWASP Web Security Testing Guide', 'OWASP Foundation, CC BY-SA 4.0', sections)


def build_comprehensive_rust(repo, out):
    """repo: клон google/comprehensive-rust (src/SUMMARY.md, CC BY 4.0 + Apache-2.0)."""
    import os
    src = os.path.join(repo, 'src')
    summary = open(os.path.join(src, 'SUMMARY.md'), encoding='utf-8').read()
    about = [
        '# About this book', '',
        'Comprehensive Rust by Google Android Team (github.com/google/comprehensive-rust).',
        'Multi-day Rust course covering fundamentals, memory safety, concurrency, bare-metal, and Android.', '',
        'License: text CC BY 4.0, code Apache-2.0.',
    ]
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    cur_sec = 'Introduction'
    cur_chs = []
    # Группируем мелкие подслайды одного топика в одну главу, чтобы не плодить 600 микространиц!
    cur_topic_title = None
    cur_topic_lines = []

    def flush_topic():
        nonlocal cur_topic_title, cur_topic_lines
        if cur_topic_title and cur_topic_lines:
            cur_chs.extend(chapters_of(cur_topic_title, scrub_markup_lines(cur_topic_lines)))
        cur_topic_title, cur_topic_lines = None, []

    for line in summary.splitlines():
        hm = re.match(r'^#\s+(.+)$', line.strip())
        if hm:
            flush_topic()
            if cur_chs:
                sections.append((cur_sec, cur_chs))
                cur_chs = []
            cur_sec = hm.group(1).strip()
            continue
        m = re.match(r'^(\s*)-\s+\[([^\]]+)\]\(([^)]+\.md)\)', line)
        if not m:
            continue
        ind, title, rel = len(m.group(1)), m.group(2).strip().replace('`', ''), m.group(3).strip()
        if any(skip in rel for skip in ('running-the-course', 'translations', 'exercises/')):
            continue
        fp = os.path.join(src, rel)
        if not os.path.exists(fp):
            continue
        raw = open(fp, encoding='utf-8', errors='replace').read()
        # Удаляем слайд-заметки преподавателя (<details>...</details>)
        raw = re.sub(r'<details\b[^>]*>.*?</details>', '', raw, flags=re.S | re.I)
        raw = clean_md_common(raw, math=False, base_dir=os.path.dirname(fp))
        body = gfm_to_markup(raw, fig='Figure', html_kw={'fig': 'Figure'})
        if ind == 0:
            flush_topic()
            cur_topic_title = title
            cur_topic_lines = list(body)
        else:
            if cur_topic_title is None:
                cur_topic_title = title
            cur_topic_lines.extend(['', '## ' + norm(title), ''] + body)
    flush_topic()
    if cur_chs:
        sections.append((cur_sec, cur_chs))
    write_book(out, 'Comprehensive Rust', 'Google Android Team, CC BY 4.0 / Apache-2.0', sections)


def build_bare_metal_stm32(repo, out):
    """repo: клон cpq/bare-metal-programming-guide (README.md, MIT License)."""
    import os
    raw = open(os.path.join(repo, 'README.md'), encoding='utf-8').read().replace('\r\n', '\n').replace('\r', '\n')
    # Убираем бейджи и строку переключения языков в начале README
    lines = []
    for l in raw.split('\n'):
        if l.startswith('[![') or l.startswith('English | ['):
            continue
        lines.append(l)
    raw = '\n'.join(lines)
    # Картинкам без alt подставляем понятную подпись из имени файла
    raw = re.sub(
        r'<img\b[^>]*?src="images/([^"/.]+)[^"]*"[^>]*>',
        lambda m: '\n\n> [Figure: %s]\n\n' % m.group(1).replace('-', ' ').replace('_', ' '),
        raw, flags=re.I,
    )
    raw = clean_md_common(raw, math=False)

    about = [
        '# About this book', '',
        'A Bare Metal Programming Guide (STM32 / ARM Cortex-M) by Sergey Lyubka (Cesanta Software).',
        'Source: github.com/cpq/bare-metal-programming-guide (README.md).', '',
        'Covers microcontroller memory maps, peripheral registers, vector table, startup code, linker scripts, '
        'Makefile automation, GPIO blinky, SysTick interrupts, UART, printf redirection, CMSIS, clocks, '
        'and embedded web server.', '',
        'License: MIT License (Copyright (c) 2022 Cesanta Software Limited).',
    ]

    # Разделяем по заголовкам ## (убирая промежуточный # Develop code in main.c)
    raw = re.sub(r'(?m)^#\s+Develop code in main\.c\s*$', '', raw)
    parts = re.split(r'(?m)^##\s+', raw)
    foundations, main_dev = [], []

    # Вводная часть до первого ##
    intro_body = re.sub(r'(?m)^#\s+.*$', '', parts[0], count=1)
    intro_lines = scrub_markup_lines(gfm_to_markup(intro_body, fig='Figure', html_kw={'fig': 'Figure'}))
    if intro_lines:
        foundations.extend(chapters_of('Overview & Supported Boards', intro_lines))

    in_main = False
    for p in parts[1:]:
        nl = p.find('\n')
        if nl < 0:
            continue
        title = gfm_inline(p[:nl].strip(), fig='Figure')
        if not title or title.lower() == 'about me':
            continue
        if title.lower().startswith('blinky led'):
            in_main = True
        body = scrub_markup_lines(gfm_to_markup(p[nl + 1:], fig='Figure', html_kw={'fig': 'Figure'}))
        if body:
            target = main_dev if in_main else foundations
            target.extend(chapters_of(title, body))

    sections = [
        ('About', [('About this book', '\n'.join(about) + '\n')]),
        ('Foundations & Minimal Firmware', foundations),
        ('Peripherals, Clocks & Networking', main_dev),
    ]
    write_book(out, 'Bare Metal Programming Guide (STM32)', 'Sergey Lyubka (Cesanta), MIT License', sections)


def _gpp_include_code(repo, basename, index):
    """Извлекает фрагмент C++ кода //^<index> ... //^<index> из code/cpp/<basename>.h."""
    import os
    fp = os.path.join(repo, 'code', 'cpp', basename + '.h')
    if not os.path.exists(fp):
        return ''
    lines = open(fp, encoding='utf-8', errors='replace').read().replace('\r\n', '\n').split('\n')
    inblock = False
    omitting = False
    omitting_name = False
    blockindent = 0
    out = []
    for line in lines:
        stripped = line.strip()
        if inblock:
            if stripped == '//^' + index:
                break
            elif stripped == '//^omit':
                omitting = not omitting
            elif stripped == '//^omit ' + index:
                omitting_name = not omitting_name
            elif stripped.startswith('//^'):
                continue
            elif not omitting and not omitting_name:
                if stripped == '':
                    out.append('')
                else:
                    out.append(line[blockindent:] if len(line) >= blockindent else stripped)
        else:
            if stripped == '//^' + index:
                inblock = True
                blockindent = len(line) - len(line.lstrip())
    while out and not out[0].strip():
        out.pop(0)
    while out and not out[-1].strip():
        out.pop()
    if not out:
        return ''
    return '\n```cpp\n' + '\n'.join(out) + '\n```\n'


def build_game_patterns(repo, out):
    """repo: клон munificent/game-programming-patterns (book/*.markdown + code/cpp/*.h)."""
    import os
    plan = [
        ('Introduction', ['introduction', 'architecture-performance-and-games']),
        ('Design Patterns Revisited', ['design-patterns-revisited', 'command', 'flyweight', 'observer',
                                       'prototype', 'singleton', 'state']),
        ('Sequencing Patterns', ['sequencing-patterns', 'double-buffer', 'game-loop', 'update-method']),
        ('Behavioral Patterns', ['behavioral-patterns', 'bytecode', 'subclass-sandbox', 'type-object']),
        ('Decoupling Patterns', ['decoupling-patterns', 'component', 'event-queue', 'service-locator']),
        ('Optimization Patterns', ['optimization-patterns', 'data-locality', 'dirty-flag', 'object-pool',
                                   'spatial-partition']),
    ]
    about = [
        '# About this book', '',
        'Game Programming Patterns by Robert Nystrom (gameprogrammingpatterns.com).',
        'Source: github.com/munificent/game-programming-patterns.', '',
        'A classic practical handbook on software architecture and optimization patterns for games: '
        'Command, Flyweight, Observer, Prototype, Singleton, State, Double Buffer, Game Loop, Update Method, '
        'Bytecode, Subclass Sandbox, Type Object, Component, Event Queue, Service Locator, Data Locality, '
        'Dirty Flag, Object Pool, and Spatial Partition.', '',
        'License: prose CC BY-NC-ND 4.0 (non-commercial, no derivatives); code examples MIT License.',
        'Format converted for Nokia 3109c e-reader (margin notes rendered as blockquotes, images as captions).',
    ]
    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]

    for sec_name, slugs in plan:
        chs = []
        for slug in slugs:
            fp = os.path.join(repo, 'book', slug + '.markdown')
            if not os.path.exists(fp):
                continue
            raw = open(fp, encoding='utf-8', errors='replace').read().replace('\r\n', '\n').replace('\r', '\n')
            title = slug.replace('-', ' ').title()
            pre = []
            for line in raw.split('\n'):
                st = line.lstrip()
                if st.startswith('^'):
                    cmd_name, _, args = st[1:].partition(' ')
                    args = args.strip()
                    if cmd_name == 'title':
                        title = html.unescape(args).replace('\u00ad', '').strip()
                    elif cmd_name == 'code':
                        pre.append(_gpp_include_code(repo, slug, args))
                    # ^section, ^outline пропускаем
                    continue
                pre.append(line)
            txt = '\n'.join(pre)

            # <aside ...>...</aside> -> цитата-примечание
            def repl_aside(m):
                inner = m.group(1).strip()
                inner = re.sub(r'</?(?:span|a|em|strong|code)\b[^>]*>', '', inner)
                qlines = []
                first = True
                for al in inner.split('\n'):
                    al = al.strip()
                    if not al:
                        continue
                    qlines.append('> ' + ('Note: ' if first else '') + al)
                    first = False
                return '\n\n' + '\n'.join(qlines) + '\n\n' if qlines else ''

            txt = re.sub(r'<aside\b[^>]*>(.*?)</aside>', repl_aside, txt, flags=re.S | re.I)
            txt = re.sub(r'<span\b[^>]*>(.*?)</span>', r'\1', txt, flags=re.S | re.I)
            txt = re.sub(r'<a\b[^>]*>(.*?)</a>', r'\1', txt, flags=re.S | re.I)
            txt = re.sub(r'<img\b[^>]*?alt="([^"]+)"[^>]*>', r'\n\n> [Figure: \1]\n\n', txt, flags=re.I)
            txt = re.sub(r'<img\b[^>]*>', '\n\n> [Figure]\n\n', txt, flags=re.I)
            txt = txt.replace('&shy;', '').replace('\u00ad', '')
            txt = txt.replace(' -- ', ' - ')

            txt = clean_md_common(txt, math=False)
            body = scrub_markup_lines(gfm_to_markup(txt, fig='Figure', html_kw={'fig': 'Figure'}))
            if body:
                chs.extend(chapters_of(title, body))
        if chs:
            sections.append((sec_name, chs))

    write_book(out, 'Game Programming Patterns', 'Robert Nystrom, CC BY-NC-ND 4.0 / code MIT', sections)


def _strip_balanced_beej(text):
    """Удаляет/раскрывает макросы Beej ([nh[..]], [is[..]], [i[..]], [fl*[text|url]]) и сноски ^[...]."""
    out = []
    i = 0
    n = len(text)
    while i < n:
        # Сноски Pandoc: ^[footnote text]
        if text[i] == '^' and i + 1 < n and text[i + 1] == '[':
            depth = 1
            j = i + 2
            while j < n and depth > 0:
                if text[j] == '[':
                    depth += 1
                elif text[j] == ']':
                    depth -= 1
                j += 1
            fn_txt = _strip_balanced_beej(text[i + 2:j - 1]).strip()
            if fn_txt:
                out.append(' (Note: ' + fn_txt + ')')
            i = j
            continue
        # Макросы Beej: [tag[...]]
        if text[i] == '[':
            m = re.match(r'\[([a-zA-Z0-9_-]+)\[', text[i:])
            if m:
                tag = m.group(1)
                j = i + len(m.group(0))
                depth = 2  # открыто две скобки: [tag[
                while j < n and depth > 0:
                    if text[j] == '[':
                        depth += 1
                    elif text[j] == ']':
                        depth -= 1
                    j += 1
                # Содержимое внутри [tag[ ... ]]
                inner = text[i + len(m.group(0)):j]
                if inner.endswith(']]'):
                    inner = inner[:-2]
                elif inner.endswith(']'):
                    inner = inner[:-1]
                # Например [i[Hello, world]()] -> целиком пропускаем
                if tag in ('nh', 'is', 'i'):
                    pass
                elif tag.startswith('fl'):
                    # [fl[visible text|target]] -> visible text
                    vis = inner.split('|', 1)[0]
                    out.append(_strip_balanced_beej(vis))
                else:
                    out.append(text[i:j])
                i = j
                continue
        out.append(text[i])
        i += 1
    return ''.join(out)


def clean_beej_md(raw):
    """Очистка исходников книг Beej (Pandoc Markdown + макросы bgbspd) с защитой блоков кода."""
    raw = raw.replace('\r\n', '\n').replace('\r', '\n')
    lines = raw.split('\n')
    chunks = []
    cur = []
    in_code = False
    fence_ch = ''
    fence_n = 0

    for l in lines:
        fm = re.match(r'^(\s*)(`{3,}|~{3,})(.*)$', l)
        if not in_code and fm:
            if cur:
                chunks.append((False, '\n'.join(cur)))
                cur = []
            in_code = True
            fence_ch = fm.group(2)[0]
            fence_n = len(fm.group(2))
            # ``` {.c .numberLines} -> ```c
            info = fm.group(3).strip()
            lm = re.search(r'\.([a-zA-Z0-9_+-]+)', info)
            lang = lm.group(1) if lm and lm.group(1) not in ('default', 'numberLines') else ''
            cur.append(fm.group(1) + '```' + lang)
            continue
        if in_code:
            if re.match(r'^\s*' + re.escape(fence_ch) + '{%d,}\\s*$' % fence_n, l):
                in_code = False
                cur.append('```')
                chunks.append((True, '\n'.join(cur)))
                cur = []
            else:
                cur.append(l)
            continue
        cur.append(l)
    if cur:
        chunks.append((in_code, '\n'.join(cur)))

    res = []
    for is_code, text in chunks:
        if is_code:
            res.append(text)
            continue
        # Многострочные HTML-комментарии вне кода
        text = re.sub(r'<!--.*?-->', '', text, flags=re.S)
        text = _strip_balanced_beej(text)
        # Pandoc атрибуты заголовков {#id .class} и ссылки с атрибутами
        text = re.sub(r'\s*\{[#.][^{}\n]*\}', '', text)
        # Эм-тире Pandoc (---) внутри текста (не трогая горизонтальные линии ^---$ и таблицы)
        out_lines = []
        for l in text.split('\n'):
            s = l.strip()
            if not re.match(r'^[-|: ]+$', s):
                l = re.sub(r'(?<=\S)---(?=\S)', ' - ', l)
                l = l.replace('---', ' - ')
                l = re.sub(r'(?<=^> )--(?=[A-Za-z])', '- ', l)
                l = l.replace(' -- ', ' - ')
            # Перенос строки в конце абзаца через обратный слеш в Pandoc
            if l.endswith('\\') and not l.endswith('\\\\'):
                l = l[:-1]
            out_lines.append(l)
        res.append('\n'.join(out_lines))
    return clean_md_common('\n'.join(res), math=False)


def _beej_chapter(fp):
    """Читает главу Beej .md -> (title, markup_lines)."""
    import os
    raw = open(fp, encoding='utf-8', errors='replace').read()
    cleaned = clean_beej_md(raw)
    hm = re.search(r'(?m)^#\s+(.+)$', cleaned)
    if hm:
        title = gfm_inline(hm.group(1).strip(), fig='Figure')
        cleaned = cleaned[:hm.start()] + cleaned[hm.end():]
    else:
        title = os.path.basename(fp)
    body = scrub_markup_lines(gfm_to_markup(cleaned, fig='Figure', html_kw={'fig': 'Figure'}))
    return title, body


def build_beej_net(repo, out):
    """repo: клон beejjorgensen/bgnet (src/bgnet_part_*.md, CC BY-NC-ND 3.0)."""
    import glob
    import os
    files = sorted(glob.glob(os.path.join(repo, 'src', 'bgnet_part_*.md')))
    about = [
        '# About this book', '',
        "Beej's Guide to Network Programming - Using Internet Sockets, by Brian \"Beej Jorgensen\" Hall.",
        'Source: github.com/beejjorgensen/bgnet (beej.us/guide/bgnet/).', '',
        'Covers BSD/POSIX sockets in C: IPv4/IPv6, structs, byte order, getaddrinfo, socket/bind/listen/accept, '
        'send/recv, poll/select, partial sends, serialization, broadcasting, and socket man pages.', '',
        'License: prose CC BY-NC-ND 3.0; C source code Public Domain.',
    ]
    core, adv, ref = [], [], []
    for fp in files:
        bn = os.path.basename(fp)
        m = re.search(r'part_(\d+)_', bn)
        num = int(m.group(1)) if m else 0
        title, body = _beej_chapter(fp)
        if not body:
            continue
        chs = chapters_of(title, body)
        if num <= 600:
            core.extend(chs)
        elif num <= 800:
            adv.extend(chs)
        else:
            ref.extend(chs)

    sections = [
        ('About', [('About this book', '\n'.join(about) + '\n')]),
        ('Socket Programming Guide', core),
        ('Advanced Techniques & FAQ', adv),
        ('Reference & Man Pages', ref),
    ]
    write_book(out, "Beej's Guide to Network Programming", 'Brian "Beej" Hall, CC BY-NC-ND 3.0 / code PD', sections)


def build_beej_c(repo, out):
    """repo: клон beejjorgensen/bgc (src/bgc_part_*.md, CC BY-NC-ND 3.0)."""
    import glob
    import os
    files = sorted(glob.glob(os.path.join(repo, 'src', 'bgc_part_*.md')))
    about = [
        '# About this book', '',
        "Beej's Guide to C Programming by Brian \"Beej Jorgensen\" Hall.",
        'Source: github.com/beejjorgensen/bgc (beej.us/guide/bgc/).', '',
        'Complete tutorial on modern C (C99/C11/C23): variables, functions, pointers, arrays, strings, '
        'structs, file I/O, malloc, preprocessor, bitwise ops, signals, VLAs, fixed-width integers, '
        'multithreading, and atomics.', '',
        'License: prose CC BY-NC-ND 3.0; C source code Public Domain.',
    ]
    basics, types_prep, adv = [], [], []
    for fp in files:
        bn = os.path.basename(fp)
        m = re.search(r'part_(\d+)_', bn)
        num = int(m.group(1)) if m else 0
        title, body = _beej_chapter(fp)
        if not body:
            continue
        chs = chapters_of(title, body)
        if num <= 900:
            basics.extend(chs)
        elif num <= 2000:
            types_prep.extend(chs)
        else:
            adv.extend(chs)

    sections = [
        ('About', [('About this book', '\n'.join(about) + '\n')]),
        ('C Fundamentals', basics),
        ('Types, Preprocessor & Structs', types_prep),
        ('Advanced & Modern C', adv),
    ]
    write_book(out, "Beej's Guide to C Programming", 'Brian "Beej" Hall, CC BY-NC-ND 3.0 / code PD', sections)


def build_embedded_book(repo, out):
    """repo: клон rust-embedded/book (src/SUMMARY.md, MIT/Apache-2.0 & CC BY-SA)."""
    import os
    src = os.path.join(repo, 'src')
    summary = open(os.path.join(src, 'SUMMARY.md'), encoding='utf-8').read()
    about = [
        '# About this book', '',
        'The Embedded Rust Book by the Rust Embedded Working Group (github.com/rust-embedded/book).', '',
        'Covers ARM Cortex-M bare-metal architecture, no_std, QEMU & hardware debugging, memory-mapped '
        'registers, exceptions, interrupts, peripheral ownership, typestate state machines, concurrency, '
        'HAL design patterns, C/Rust FFI interoperability, and code size/speed optimization.', '',
        'License: MIT / Apache-2.0 (text CC BY-SA / dual MIT-Apache).',
    ]

    # Группируем верхнеуровневые разделы SUMMARY.md в аккуратные логические разделы
    sec_map = {
        'Introduction': 'Introduction',
        'Getting started': 'Getting Started (Cortex-M)',
        'Peripherals': 'Peripherals & Static Guarantees',
        'Static Guarantees': 'Peripherals & Static Guarantees',
        'Portability': 'Core Embedded Concepts',
        'Concurrency': 'Core Embedded Concepts',
        'Collections': 'Core Embedded Concepts',
        'Design Patterns': 'HAL Design Patterns',
        'Tips for embedded C developers': 'C Interop, Optimization & Glossary',
        'Interoperability': 'C Interop, Optimization & Glossary',
        'Unsorted topics': 'C Interop, Optimization & Glossary',
        'Appendix': 'C Interop, Optimization & Glossary',
    }
    sec_order = [
        'Introduction',
        'Getting Started (Cortex-M)',
        'Peripherals & Static Guarantees',
        'Core Embedded Concepts',
        'HAL Design Patterns',
        'C Interop, Optimization & Glossary',
    ]
    sec_chs = {k: [] for k in sec_order}

    # Парсим SUMMARY.md и объединяем мелкие вложенные страницы (Installation/*, HALs/*)
    entries = []
    for line in summary.splitlines():
        m = re.match(r'^(\s*)(?:-\s+)?\[([^\]]+)\]\(([^)]+\.md)\)', line)
        if not m:
            continue
        ind = len(m.group(1))
        title = m.group(2).strip().replace('`', '')
        rel = m.group(3).strip().lstrip('./')
        entries.append((ind, title, rel))

    cur_top = 'Introduction'
    idx = 0
    while idx < len(entries):
        ind, title, rel = entries[idx]
        if ind == 0:
            cur_top = 'Appendix' if title.startswith('Appendix') else title
        target_sec = sec_map.get(cur_top, 'C Interop, Optimization & Glossary')
        fp = os.path.join(src, rel)
        idx += 1
        if not os.path.exists(fp):
            continue

        def load_md(path):
            raw = open(path, encoding='utf-8', errors='replace').read()
            raw = clean_md_common(raw, math=False)
            # Убираем первый H1 заголовок, чтобы не дублировать название главы
            raw = re.sub(r'(?m)^#\s+[^\n]+\n?', '', raw, count=1)
            return gfm_to_markup(raw, fig='Figure', html_kw={'fig': 'Figure'})

        body = load_md(fp)
        # Если у страницы есть глубоко вложенные подстраницы (ind >= 6, например Linux/MacOS/Windows или HAL checklist)
        merged_sub = []
        while idx < len(entries) and entries[idx][0] > ind and ind >= 2:
            _, stitle, srel = entries[idx]
            sfp = os.path.join(src, srel)
            if os.path.exists(sfp):
                sbody = load_md(sfp)
                if sbody:
                    merged_sub.extend(['', '## ' + norm(stitle), ''] + sbody)
            idx += 1
        full_body = scrub_markup_lines(body + merged_sub)
        # Пропускаем пустые заглушки вроде Design Patterns (98 байт) / Unsorted topics (18 байт)
        if len('\n'.join(full_body).strip()) < 120:
            continue
        sec_chs[target_sec].extend(chapters_of(title, full_body))

    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    for k in sec_order:
        if sec_chs[k]:
            sections.append((k, sec_chs[k]))
    write_book(out, 'The Embedded Rust Book', 'Rust Embedded Working Group, MIT / Apache-2.0', sections)


# ---------------------------------------------------------------- Reticulum Network Stack Manual

def _rns_format_doc(doc):
    """Форматирует Sphinx-docstring из RNS/*.py в чистую разметку ReadView."""
    if not doc:
        return []
    lines = []
    for l in doc.replace('\r', '').split('\n'):
        m = re.match(r'^(\s*):(param|type|returns?|rtype|raises?)(?:\s+([^:]+))?:\s*(.*)$', l)
        if m:
            kind, name, rest = m.group(2), (m.group(3) or '').strip(), m.group(4).strip()
            label = ('%s %s' % (kind, name)).strip()
            lines.append('- %s: %s' % (label, rest) if rest else '- %s:' % label)
        else:
            lines.append(l)
    return rst_to_markup('\n'.join(lines), label_admon=True)


def _rns_format_args(fn_node):
    """Форматирует аргументы функции из AST без self/cls."""
    import ast
    args = fn_node.args
    parts = []
    pos = list(args.posonlyargs) + list(args.args)
    if pos and pos[0].arg in ('self', 'cls'):
        pos = pos[1:]
    n_def = len(args.defaults)
    def_start = len(pos) - n_def
    for idx, a in enumerate(pos):
        s = a.arg
        if idx >= def_start:
            try:
                s += '=' + ast.unparse(args.defaults[idx - def_start])
            except Exception:
                s += '=...'
        parts.append(s)
    if args.vararg:
        parts.append('*' + args.vararg.arg)
    for kw, kd in zip(args.kwonlyargs, args.kw_defaults):
        s = kw.arg
        if kd is not None:
            try:
                s += '=' + ast.unparse(kd)
            except Exception:
                s += '=...'
        parts.append(s)
    if args.kwarg:
        parts.append('**' + args.kwarg.arg)
    return ', '.join(parts)


def _rns_api_chapters(repo):
    """Извлекает API Reference из RNS/*.py по списку классов из docs/source/reference.rst."""
    import ast
    import os
    rns_dir = os.path.join(repo, 'RNS')
    classes = {}
    if os.path.isdir(rns_dir):
        for fn in sorted(os.listdir(rns_dir)):
            if not fn.endswith('.py'):
                continue
            try:
                tree = ast.parse(open(os.path.join(rns_dir, fn), encoding='utf-8', errors='replace').read())
            except Exception:
                continue
            for node in tree.body:
                if isinstance(node, ast.ClassDef):
                    classes[node.name] = node

    groups = [
        ('API: Reticulum & Transport', [
            ('Reticulum', None),
            ('Transport', None),
        ]),
        ('API: Identity & Destination', [
            ('Identity', None),
            ('Destination', None),
        ]),
        ('API: Packet & Receipt', [
            ('Packet', None),
            ('PacketReceipt', None),
        ]),
        ('API: Link & RequestReceipt', [
            ('Link', None),
            ('RequestReceipt', None),
        ]),
        ('API: Resource', [
            ('Resource', None),
        ]),
        ('API: Channel & Buffer', [
            ('Channel', None),
            ('MessageBase', None),
            ('Buffer', None),
            ('RawChannelReader', ['__init__', 'add_ready_callback', 'remove_ready_callback']),
            ('RawChannelWriter', ['__init__']),
        ]),
    ]
    out_chs = []
    for title, specs in groups:
        body = []
        for cls_name, only_members in specs:
            node = classes.get(cls_name)
            if node is None:
                continue
            body += ['', '## RNS.' + cls_name, '']
            cdoc = ast.get_docstring(node)
            if cdoc:
                body.extend(_rns_format_doc(cdoc))
                body.append('')
            for item in node.body:
                if not isinstance(item, ast.FunctionDef):
                    continue
                if only_members is not None:
                    if item.name not in only_members:
                        continue
                else:
                    if item.name.startswith('_'):
                        continue
                mdoc = ast.get_docstring(item)
                if not mdoc and only_members is None:
                    continue
                sig = '%s.%s(%s)' % (cls_name, item.name, _rns_format_args(item))
                body += ['', '## ' + norm(sig), '']
                if mdoc:
                    body.extend(_rns_format_doc(mdoc))
                    body.append('')
        body = scrub_markup_lines(body)
        if body:
            out_chs.extend(chapters_of(title, body))
    return out_chs


def build_reticulum(repo, out):
    """repo: клон markqvist/Reticulum (docs/source/*.rst + Examples/*.py + RNS/*.py)."""
    import os
    src_dir = os.path.join(repo, 'docs', 'source')
    lic_path = os.path.join(src_dir, 'license.rst')
    lic_lines = []
    if os.path.exists(lic_path):
        lic_lines = scrub_markup_lines(rst_to_markup(
            open(lic_path, encoding='utf-8', errors='replace').read(),
            base_dir=src_dir, label_admon=True,
        ))
        # Убираем верхний # заголовок лицензии, чтобы встроить в About
        lic_lines = [l for l in lic_lines if not l.startswith('# ')]

    about = [
        '# About this book', '',
        'Reticulum Network Stack Manual by Mark Qvist (github.com/markqvist/Reticulum).', '',
        'Reticulum is a cryptography-based networking stack for building unstoppable local and wide-area '
        'mesh networks with readily available hardware over LoRa, packet radio, WiFi, Ethernet, serial, '
        'TCP/UDP, and I2P - with zero IP dependency and end-to-end encryption by default.', '',
        'Includes the complete manual, full Python code examples from Examples/, and RNS API Reference '
        'extracted from RNS/*.py. Images replaced by captions; code indentation halved.', '',
        '## Reticulum License', '',
    ] + lic_lines

    plan = [
        ('Introduction & Architecture', ['whatis', 'gettingstartedfast', 'zen', 'understanding']),
        ('Operations & Networking', ['using', 'hardware', 'interfaces', 'networks', 'protecting']),
        ('Ecosystem & Workflows', ['software', 'distributed', 'git']),
        ('Code Examples', ['examples']),
    ]

    sections = [('About', [('About this book', '\n'.join(tidy(about)) + '\n')])]
    for sec_name, files in plan:
        chs = []
        for fn in files:
            fp = os.path.join(src_dir, fn + '.rst')
            if not os.path.exists(fp):
                continue
            raw = open(fp, encoding='utf-8', errors='replace').read()
            raw_lines = rst_to_markup(raw, base_dir=src_dir, label_admon=True)
            parsed = chapters_from(raw_lines)
            if not parsed:
                body = scrub_markup_lines(raw_lines)
                if body:
                    chs.extend(chapters_of(fn.replace('_', ' ').title(), body))
            else:
                for title, cbody in parsed:
                    # Убираем дублирующий # заголовок внутри тела перед scrub + chapters_of
                    inner = cbody[1:] if cbody and cbody[0].startswith('# ') else cbody
                    inner = scrub_markup_lines(inner)
                    if inner:
                        chs.extend(chapters_of(title, inner))
        if chs:
            sections.append((sec_name, chs))

    api_chs = _rns_api_chapters(repo)
    if api_chs:
        sections.append(('API Reference', api_chs))

    write_book(out, 'Reticulum Network Stack Manual',
               'Mark Qvist, Reticulum License (github.com/markqvist/Reticulum)', sections)


# ---------------------------------------------------------------- Meshtastic Official Docs

def _strip_balanced_jsx_tag(text, tag_names):
    """Удаляет открывающие/самозакрывающиеся JSX-теги с балансом фигурных скобок {...}."""
    out = []
    i = 0
    n = len(text)
    pat = re.compile(r'<(' + '|'.join(tag_names) + r')(?=[\s/>])')
    while i < n:
        if text[i] == '<':
            m = pat.match(text, i)
            if m:
                j = m.end()
                brace = 0
                quote = None
                while j < n:
                    ch = text[j]
                    if quote:
                        if ch == '\\' and j + 1 < n:
                            j += 2
                            continue
                        if ch == quote:
                            quote = None
                        j += 1
                        continue
                    if ch in ('"', "'", '`'):
                        quote = ch
                    elif ch == '{':
                        brace += 1
                    elif ch == '}' and brace > 0:
                        brace -= 1
                    elif ch == '>' and brace == 0:
                        j += 1
                        break
                    j += 1
                tag_src = text[i:j]
                tname = m.group(1)
                if tname == 'TabItem':
                    lm = re.search(r'\blabel\s*=\s*"([^"]+)"', tag_src)
                    if lm:
                        # Проверяем, нет ли сразу заголовка внутри TabItem
                        rest = text[j:].lstrip()
                        if not rest.startswith('#'):
                            out.append('\n\n### ' + lm.group(1).strip() + '\n\n')
                elif tname == 'Admonition':
                    tm = re.search(r'\btitle\s*=\s*"([^"]+)"', tag_src)
                    km = re.search(r'\btype\s*=\s*"([^"]+)"', tag_src)
                    lbl = (tm.group(1) if tm else (km.group(1).capitalize() if km else 'Note'))
                    out.append('\n\n> ' + lbl + ':\n\n')
                elif tname == 'ThemedImage':
                    am = re.search(r'\balt\s*=\s*"([^"]+)"', tag_src)
                    if am and am.group(1).strip():
                        out.append('\n\n> [Figure: ' + am.group(1).strip() + ']\n\n')
                i = j
                continue
        out.append(text[i])
        i += 1
    return ''.join(out)


def _expand_meshtastic_faq(raw):
    """Разворачивает export const Faq = { ... } и <FaqAccordion rows={Faq.key} /> в Markdown."""
    m_start = re.search(r'^export\s+const\s+Faq\s*=\s*\{', raw, re.M)
    if not m_start:
        return raw
    end_idx = raw.find('\n};\n', m_start.start())
    if end_idx < 0:
        return raw
    block = raw[m_start.end():end_idx]
    rest = raw[:m_start.start()] + raw[end_idx + 4:]

    # Разбираем секции Faq: key: [ { title: "...", content: `...` }, ... ]
    groups = {}
    cur_key = None
    for gm in re.finditer(r'^\s{2}(\w+)\s*:\s*\[(.*?)^\s{2}\],?', block, re.M | re.S):
        cur_key = gm.group(1)
        items = []
        body = gm.group(2)
        for im in re.finditer(
            r'title\s*:\s*(?:"((?:[^"\\]|\\.)*)"|`([^`]*)`)\s*,\s*content\s*:\s*(?:"((?:[^"\\]|\\.)*)"|`([^`]*)`)',
            body, re.S,
        ):
            q = (im.group(1) if im.group(1) is not None else im.group(2) or '').strip()
            a = (im.group(3) if im.group(3) is not None else im.group(4) or '').strip()
            q = re.sub(r'\s+', ' ', q.replace('\\"', '"').replace('\\n', ' '))
            a = a.replace('\\"', '"').replace('\\n', '\n')
            if q and a:
                items.append('### %s\n\n%s' % (q, a))
        groups[cur_key] = '\n\n'.join(items)

    def repl_acc(m):
        return '\n\n' + groups.get(m.group(1), '') + '\n\n'

    return re.sub(r'<FaqAccordion\s+rows=\{Faq\.(\w+)\}\s*/?>', repl_acc, rest)


def clean_mdx_meshtastic(raw, docs_root):
    """Очистка Docusaurus MDX для Meshtastic с защитой блоков кода."""
    import os
    raw = raw.replace('\r\n', '\n').replace('\r', '\n')
    title = None
    if raw.startswith('---\n'):
        end = raw.find('\n---\n', 4)
        if end > 0:
            fm = raw[4:end]
            tm = re.search(r'^title:\s*(.+)$', fm, re.M)
            if tm:
                title = tm.group(1).strip().strip('"\'')
            raw = raw[end + 5:]

    if 'export const Faq' in raw:
        raw = _expand_meshtastic_faq(raw)

    # Подставляем переиспользуемые MDX-блоки из docs/blocks/
    blocks_map = {
        'LoRaRegions': '_lora-regions.mdx',
        'PositionPrecisionBits': '_position-precision-bits.mdx',
        'PositionPrecision': '_position-precision.mdx',
        'QRCode': '_qr-code.mdx',
    }
    for comp, bfile in blocks_map.items():
        if '<' + comp in raw:
            bfp = os.path.join(docs_root, 'blocks', bfile)
            if os.path.exists(bfp):
                btxt = open(bfp, encoding='utf-8', errors='replace').read().replace('\r\n', '\n')
                raw = re.sub(r'<' + comp + r'\s*/?>', '\n\n' + btxt + '\n\n', raw)

    # Построчно обрабатываем :::admonitions и защищаем заборы кода
    lines = raw.split('\n')
    chunks = []
    cur = []
    in_code = False
    fence_ch = ''
    fence_n = 0
    admon_depth = 0
    admon_label = ''
    admon_first = True

    for l in lines:
        fm = re.match(r'^(\s*)(`{3,}|~{3,})(.*)$', l)
        if not in_code and fm:
            # Однострочный блок вида ```pip3 install ...``` не открывает многострочный забор!
            if fm.group(2)[0] == '`' and '`' in fm.group(3):
                m_one = re.match(r'^\s*(`{3,})(.+?)\1\s*$', l)
                if m_one:
                    if cur:
                        chunks.append((False, '\n'.join(cur)))
                        cur = []
                    chunks.append((True, '```\n' + m_one.group(2).strip() + '\n```'))
                    continue
            else:
                if cur:
                    chunks.append((False, '\n'.join(cur)))
                    cur = []
                in_code = True
                fence_ch = fm.group(2)[0]
                fence_n = len(fm.group(2))
                lang = fm.group(3).strip().split()[0] if fm.group(3).strip() else ''
                cur.append('```' + lang)
                continue
        if in_code:
            if re.match(r'^\s*' + re.escape(fence_ch) + '{%d,}\\s*$' % fence_n, l):
                in_code = False
                cur.append('```')
                chunks.append((True, '\n'.join(cur)))
                cur = []
            else:
                cur.append(l)
            continue

        # Docusaurus admonitions (включая вложенные ::::info ... :::caution ... ::: ... ::::)
        am = re.match(r'^\s*:{3,}(note|info|tip|caution|warning|danger|important)\b(?:\[([^\]]*)\])?(.*)$', l, re.I)
        if am:
            admon_depth += 1
            custom = (am.group(2) or am.group(3) or '').strip()
            admon_label = custom if custom else am.group(1).capitalize()
            admon_first = True
            cur.append('')
            continue
        if admon_depth > 0 and re.match(r'^\s*:{3,}\s*$', l):
            admon_depth -= 1
            cur.append('')
            continue

        # Убираем MDX import-строки (вне кода)
        if re.match(r'^\s*import\s+.+\s+from\s+["\'][^"\']+["\']\s*;?\s*$', l):
            continue

        if admon_depth > 0:
            s = l.strip()
            if not s:
                cur.append('')
            elif admon_first and not s.startswith(('<', ':::')):
                cur.append('> %s: %s' % (admon_label, s))
                admon_first = False
            else:
                cur.append('> ' + s if not s.startswith('<') else l)
            continue

        cur.append(l)

    if cur:
        chunks.append((in_code, '\n'.join(cur)))

    jsx_tags = [
        'Tabs', 'TabItem', 'ReactPlayer', 'DeviceSection', 'DeviceImage',
        'ThemedImage', 'Icon', 'LinkBudgetChart', 'MeshTopology',
        'FrequencyCalculator', 'FaqStructuredData', 'FaqAccordion',
        'Admonition', 'Link', 'div', 'iframe', 'video', 'source',
    ]
    closing_pat = re.compile(r'</(?:' + '|'.join(jsx_tags) + r')\s*>')

    res = []
    for is_code, text in chunks:
        if is_code:
            res.append(text)
            continue
        # JSX-комментарии {/* ... */}
        text = re.sub(r'\{/\*.*?\*/\}', '', text, flags=re.S)
        text = _strip_balanced_jsx_tag(text, jsx_tags)
        text = closing_pat.sub('', text)
        # Плейсхолдеры вида <REGION>, <USB_PORT>, <BUSID> вне кода -> [REGION]
        text = re.sub(r'<([A-Z][A-Z0-9_]{2,})>', r'[\1]', text)
        text = re.sub(r'<(ShortName)>', r'[\1]', text)
        # Убираем Docusaurus-анкоры заголовков {#id}
        text = re.sub(r'\s*\{#[A-Za-z0-9_-]+\}\s*$', '', text, flags=re.M)
        res.append(text)

    cleaned = clean_md_common('\n'.join(res), math=False)
    return title, cleaned


def build_meshtastic(repo, out):
    """repo: клон meshtastic/meshtastic (docs/, GPLv3)."""
    import os
    docs = os.path.join(repo, 'docs')
    about = [
        '# About this book', '',
        'Meshtastic Official Documentation (meshtastic.org, github.com/meshtastic/meshtastic).', '',
        'Covers LoRa mesh networking fundamentals, managed flooding & next-hop routing algorithm, '
        'radio presets and regional bands, AES-256-CTR & X25519/AES-CCM encryption, radio/channel/device '
        'configuration, core modules (MQTT, Traceroute, Telemetry, Store & Forward, Serial), LoRa antennas '
        'and VNA testing, supported ESP32/nRF52/RP2040/STM32 hardware, firmware flashing, Client/Module/HTTP '
        'APIs, Protobufs, and Python CLI.', '',
        'License: GNU General Public License v3.0 (GPLv3), Meshtastic contributors. '
        'Converted from Docusaurus MDX for Nokia 3109c e-reader.',
    ]

    plan = [
        ('Overview & Routing', [
            ('about/introduction.mdx', 'Introduction'),
            ('about/overview/index.mdx', 'Meshtastic Overview'),
            ('about/overview/mesh-alg.mdx', 'Mesh Broadcast Algorithm'),
            ('about/overview/radio-settings.mdx', 'Radio Settings & LoRa Presets'),
            ('about/overview/range-test.mdx', 'Range Tests'),
            ('getting-started/index.mdx', 'Getting Started'),
            ('getting-started/initial-config.mdx', 'Initial Configuration'),
            ('getting-started/joining-your-local-mesh.mdx', 'Joining Your Local Mesh'),
            ('about/faq.mdx', 'Frequently Asked Questions'),
        ]),
        ('Encryption & Security', [
            ('about/overview/encryption/index.mdx', 'Meshtastic Encryption'),
            ('about/overview/encryption/limitations.mdx', 'Encryption Limitations'),
            ('about/overview/encryption/comments.mdx', 'Encryption Design Comments'),
            ('development/reference/encryption-technical.mdx', 'Security Implementation (Technical)'),
            ('configuration/radio/security.mdx', 'Security Configuration'),
        ]),
        ('Radio & Channel Config', [
            ('configuration/region-by-country.mdx', 'LoRa Region by Country'),
            ('configuration/tips.mdx', 'Configuration Tips'),
            ('configuration/remote-admin.mdx', 'Remote Node Administration'),
            ('configuration/radio/index.mdx', 'Radio Configuration Overview'),
            ('configuration/radio/lora.mdx', 'LoRa Configuration'),
            ('configuration/radio/channels.mdx', 'Channel Configuration'),
            ('configuration/radio/device.mdx', 'Device Roles & Configuration'),
            ('configuration/radio/position.mdx', 'Position & GPS Configuration'),
            ('configuration/radio/power.mdx', 'Power & Solar Configuration'),
            ('configuration/radio/network.mdx', 'Network (WiFi / Ethernet)'),
            ('configuration/radio/bluetooth.mdx', 'Bluetooth Settings'),
            ('configuration/radio/display.mdx', 'Display Configuration'),
            ('configuration/radio/user.mdx', 'User Configuration'),
        ]),
        ('Core Modules', [
            ('configuration/module/index.mdx', 'Module Configuration Overview'),
            ('configuration/module/mqtt.mdx', 'MQTT Module'),
            ('configuration/module/traceroute.mdx', 'Traceroute Module'),
            ('configuration/module/neighbor-info.mdx', 'Neighbor Info Module'),
            ('configuration/module/store-and-forward-module.mdx', 'Store & Forward Module'),
            ('configuration/module/telemetry.mdx', 'Telemetry Module'),
            ('configuration/module/range-test.mdx', 'Range Test Module'),
            ('configuration/module/serial.mdx', 'Serial Module'),
            ('configuration/module/external-notification.mdx', 'External Notification Module'),
            ('configuration/module/canned-message.mdx', 'Canned Message Module'),
        ]),
        ('Hardware, Antennas & Flashing', [
            ('hardware/devices/index.mdx', 'Supported Hardware (ESP32/nRF52/STM32)'),
            ('hardware/antennas/index.mdx', 'LoRa Antennas Overview'),
            ('hardware/antennas/lora-antennas.mdx', 'LoRa Antenna Selection'),
            ('hardware/antennas/testing.mdx', 'Antenna Testing & VNA'),
            ('hardware/antennas/resources.mdx', 'LoRa Antenna Resources'),
            ('hardware/devices/rak-wireless/wisblock/index.mdx', 'RAK WisBlock (nRF52/ESP32)'),
            ('hardware/devices/rak-wireless/wisblock/core-modules.mdx', 'RAK WisBlock Core Modules'),
            ('hardware/devices/heltec-automation/lora32/index.mdx', 'Heltec LoRa 32 (ESP32)'),
            ('hardware/devices/lilygo/tbeam/index.mdx', 'LILYGO T-Beam (ESP32)'),
            ('hardware/devices/lilygo/techo/index.mdx', 'LILYGO T-Echo (nRF52)'),
            ('hardware/devices/seeed-studio/wio-series/wio-sx1262.mdx', 'Seeed Wio-SX1262'),
            ('getting-started/flashing-firmware/esp32/index.mdx', 'Flashing ESP32 Firmware'),
            ('getting-started/flashing-firmware/esp32/cli-script.mdx', 'ESP32 CLI Flashing'),
            ('getting-started/flashing-firmware/nrf52/index.mdx', 'Flashing nRF52 & RP2040'),
            ('getting-started/flashing-firmware/nrf52/entering-bootloader-mode.mdx', 'nRF52 Bootloader Mode'),
            ('getting-started/flashing-firmware/stm32/index.mdx', 'Flashing STM32 Devices'),
            ('getting-started/flashing-firmware/stm32/flashing-over-uart.mdx', 'STM32 Flashing over UART'),
        ]),
        ('Protocol, API & CLI', [
            ('development/device/client-api.mdx', 'Client API (Serial/TCP/BLE)'),
            ('development/device/http-api.mdx', 'HTTP API'),
            ('development/device/module-api.mdx', 'Module API'),
            ('development/device/error-codes.mdx', 'Critical Error Codes'),
            ('development/reference/protobufs.mdx', 'Protobufs Reference'),
            ('development/reference/gps-audit.mdx', 'Understanding GNSS Modules'),
            ('development/firmware/port-numbers.mdx', 'Meshtastic Port Numbers'),
            ('development/firmware/building.mdx', 'Building Firmware'),
            ('development/firmware/integration-paths.mdx', 'Integration Paths'),
            ('development/firmware/nrf52-guide.mdx', 'nRF52 Development Guide'),
            ('software/python-cli/index.mdx', 'Python CLI Overview'),
            ('software/python-cli/usage.mdx', 'Python CLI Usage'),
        ]),
    ]

    sections = [('About', [('About this book', '\n'.join(about) + '\n')])]
    for sec_name, entries in plan:
        chs = []
        for rel, fallback_title in entries:
            fp = os.path.join(docs, rel)
            if not os.path.exists(fp):
                continue
            raw = open(fp, encoding='utf-8', errors='replace').read()
            fm_title, cleaned = clean_mdx_meshtastic(raw, docs)
            # Убираем первый H1 заголовок, если есть
            cleaned = re.sub(r'(?m)^#\s+[^\n]+\n?', '', cleaned, count=1)
            body = scrub_markup_lines(gfm_to_markup(cleaned, fig='Figure', html_kw={'fig': 'Figure'}))
            if len('\n'.join(body).strip()) < 120:
                continue
            title = fallback_title or fm_title or os.path.basename(rel)
            chs.extend(chapters_of(title, body))
        if chs:
            sections.append((sec_name, chs))

    write_book(out, 'Meshtastic Official Docs', 'Meshtastic contributors, GPLv3 (meshtastic.org)', sections)


if __name__ == '__main__':
    cmd = sys.argv[1]
    if cmd == 'crypto101':
        build_crypto101(sys.argv[2], sys.argv[3])
    elif cmd == 'rtiow':
        build_rtiow(sys.argv[2], sys.argv[3])
    elif cmd == 'webgl2':
        build_webgl2(sys.argv[2], sys.argv[3])
    elif cmd == 'vulkan':
        build_vulkan(sys.argv[2], sys.argv[3])
    elif cmd == 'wikibooks-gl':
        build_wikibooks_gl(sys.argv[2], sys.argv[3])
    elif cmd == 'lxy':
        build_lxy(sys.argv[2], sys.argv[3])
    elif cmd == 'progit-ru':
        build_progit_ru(sys.argv[2], sys.argv[3])
    elif cmd == 'bookofshaders-ru':
        build_bookofshaders_ru(sys.argv[2], sys.argv[3])
    elif cmd == 'art-of-cli-ru':
        build_art_of_cli_ru(sys.argv[2], sys.argv[3])
    elif cmd == 'ctf-field-guide':
        build_ctf_field_guide(sys.argv[2], sys.argv[3])
    elif cmd == 'cp-algorithms':
        build_cp_algorithms(sys.argv[2], sys.argv[3])
    elif cmd == 'owasp-wstg':
        build_owasp_wstg(sys.argv[2], sys.argv[3])
    elif cmd == 'comprehensive-rust':
        build_comprehensive_rust(sys.argv[2], sys.argv[3])
    elif cmd == 'bare-metal-stm32':
        build_bare_metal_stm32(sys.argv[2], sys.argv[3])
    elif cmd == 'game-patterns':
        build_game_patterns(sys.argv[2], sys.argv[3])
    elif cmd == 'beej-net':
        build_beej_net(sys.argv[2], sys.argv[3])
    elif cmd == 'beej-c':
        build_beej_c(sys.argv[2], sys.argv[3])
    elif cmd == 'embedded-book':
        build_embedded_book(sys.argv[2], sys.argv[3])
    elif cmd == 'reticulum':
        build_reticulum(sys.argv[2], sys.argv[3])
    elif cmd == 'meshtastic':
        build_meshtastic(sys.argv[2], sys.argv[3])
    elif cmd == 'check':
        check(sys.argv[2])
