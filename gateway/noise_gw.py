#!/usr/bin/env python3
"""Шлюз для Nokia 3109: Noise_IK_25519_ChaChaPoly_SHA256 поверх TCP.

Телефон (инициатор) знает открытый ключ шлюза. Шлюз пускает только ключи из clients.txt;
чужим не отвечает ничего и закрывает соединение. После рукопожатия - команды:
  PING            -> PONG и время шлюза
  GET <url>       -> страница по HTTPS, превращённая в простой текст (до MAX_TEXT байт)

Кадры: 2 байта длины (big-endian) + сообщение Noise.
Запуск:
  noise_gw.py init               создать ключ шлюза в ~/.nokia_gw/server.key, показать открытый
  noise_gw.py selftest <vector>  проверить реализацию по вектору cacophony (файл ключ значение)
  noise_gw.py serve [порт]       слушать (по умолчанию 22022)
  noise_gw.py enroll             одноразовый код на 10 минут для регистрации нового телефона

Регистрация: телефон с неизвестным ключом присылает в первом сообщении «ENROLL <код>».
Код верный и не истёк - ключ телефона дописывается в clients.txt, код сгорает.
После 5 неверных попыток код тоже сгорает.
"""
import asyncio
import io
import hashlib
import hmac
import html.parser
import os
import re
import struct
import sys
import time
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey, X25519PublicKey
from cryptography.hazmat.primitives.ciphers.aead import ChaCha20Poly1305
from cryptography.hazmat.primitives import serialization

NAME = b'Noise_IK_25519_ChaChaPoly_SHA256'
HOME = os.environ.get('NOKIA_GW_HOME') or os.path.expanduser('~/.nokia_gw')
MAX_TEXT = 24000
PROLOGUE = b'nokia3109-gw-1'


def pub_of(priv):
    return X25519PrivateKey.from_private_bytes(priv).public_key().public_bytes(
        serialization.Encoding.Raw, serialization.PublicFormat.Raw)


def dh(priv, pub):
    out = X25519PrivateKey.from_private_bytes(priv).exchange(X25519PublicKey.from_public_bytes(pub))
    if out == bytes(32):
        raise ValueError('bad public key')
    return out


def hkdf(ck, ikm):
    temp = hmac.new(ck, ikm, hashlib.sha256).digest()
    o1 = hmac.new(temp, b'\x01', hashlib.sha256).digest()
    o2 = hmac.new(temp, o1 + b'\x02', hashlib.sha256).digest()
    return o1, o2


class Cs:
    def __init__(self, k=None):
        self.k = k
        self.n = 0

    def _nonce(self):
        return b'\x00' * 4 + struct.pack('<Q', self.n)

    def enc(self, ad, pt):
        if self.k is None:
            return pt
        ct = ChaCha20Poly1305(self.k).encrypt(self._nonce(), pt, ad)
        self.n += 1
        return ct

    def dec(self, ad, ct):
        if self.k is None:
            return ct
        pt = ChaCha20Poly1305(self.k).decrypt(self._nonce(), ct, ad)   # бросит InvalidTag
        self.n += 1
        return pt


class Responder:
    """Ответчик Noise IK (шлюз)."""

    def __init__(self, s_priv, prologue):
        self.s = s_priv
        self.s_pub = pub_of(s_priv)
        self.h = NAME + bytes(32 - len(NAME))
        self.ck = self.h
        self.cs = Cs()
        self.mix_hash(prologue)
        self.mix_hash(self.s_pub)            # <- s

    def mix_hash(self, d):
        self.h = hashlib.sha256(self.h + d).digest()

    def mix_key(self, ikm):
        self.ck, k = hkdf(self.ck, ikm)
        self.cs = Cs(k)

    def eh(self, pt):
        ct = self.cs.enc(self.h, pt)
        self.mix_hash(ct)
        return ct

    def dh_(self, ct):
        pt = self.cs.dec(self.h, ct)
        self.mix_hash(ct)
        return pt

    def read1(self, msg):
        if len(msg) < 96:
            raise ValueError('short')
        self.re = msg[:32]
        self.mix_hash(self.re)
        self.mix_key(dh(self.s, self.re))            # es
        self.rs = self.dh_(msg[32:80])               # s
        self.mix_key(dh(self.s, self.rs))            # ss
        return self.dh_(msg[80:])

    def write2(self, payload, e_priv):
        e_pub = pub_of(e_priv)
        self.mix_hash(e_pub)
        self.mix_key(dh(e_priv, self.re))            # ee
        self.mix_key(dh(e_priv, self.rs))            # se
        ct = self.eh(payload)
        k1, k2 = hkdf(self.ck, b'')
        self.recv, self.send = Cs(k1), Cs(k2)        # k1: инициатор -> ответчик
        return e_pub + ct


class Initiator:
    """Инициатор - для самопроверки по вектору и для теста с ПК."""

    def __init__(self, s_priv, rs_pub, prologue):
        self.s = s_priv
        self.rs = rs_pub
        self.h = NAME + bytes(32 - len(NAME))
        self.ck = self.h
        self.cs = Cs()
        self.mix_hash(prologue)
        self.mix_hash(rs_pub)

    mix_hash = Responder.mix_hash
    mix_key = Responder.mix_key
    eh = Responder.eh
    dh_ = Responder.dh_

    def write1(self, payload, e_priv):
        self.e = e_priv
        e_pub = pub_of(e_priv)
        self.mix_hash(e_pub)
        self.mix_key(dh(e_priv, self.rs))            # es
        enc_s = self.eh(pub_of(self.s))              # s
        self.mix_key(dh(self.s, self.rs))            # ss
        return e_pub + enc_s + self.eh(payload)

    def read2(self, msg):
        re = msg[:32]
        self.mix_hash(re)
        self.mix_key(dh(self.e, re))                 # ee
        self.mix_key(dh(self.s, re))                 # se
        p = self.dh_(msg[32:])
        k1, k2 = hkdf(self.ck, b'')
        self.send, self.recv = Cs(k1), Cs(k2)
        return p


def selftest(path):
    v = dict(line.rstrip('\n').split(' ', 1) for line in open(path))
    b = bytes.fromhex
    ok = 0
    ini = Initiator(b(v['init_static']), pub_of(b(v['resp_static'])), b(v['init_prologue']))
    res = Responder(b(v['resp_static']), b(v['resp_prologue']))
    m1 = ini.write1(b(v['msg0_payload']), b(v['init_ephemeral']))
    assert m1.hex() == v['msg0_ciphertext'], 'msg1'
    assert res.read1(m1).hex() == v['msg0_payload']
    m2 = res.write2(b(v['msg1_payload']), b(v['resp_ephemeral']))
    assert m2.hex() == v['msg1_ciphertext'], 'msg2'
    assert ini.read2(m2).hex() == v['msg1_payload']
    assert ini.h.hex() == v['handshake_hash'] == res.h.hex()
    ok += 5
    for i in range(2, 6):
        a, c = (ini, res) if i % 2 == 0 else (res, ini)
        ct = a.send.enc(b'', b(v['msg%d_payload' % i]))
        assert ct.hex() == v['msg%d_ciphertext' % i], 'transport %d' % i
        assert c.recv.dec(b'', ct).hex() == v['msg%d_payload' % i]
        ok += 1
    print('PYTHON NOISE OK (%d checks)' % ok)


# ---------------------------------------------------------------- HTML -> текст

class TextOut(html.parser.HTMLParser):
    SKIP = {'script', 'style', 'noscript', 'svg', 'head', 'nav', 'footer', 'form', 'iframe', 'header', 'aside'}
    BLOCK = {'p', 'div', 'br', 'li', 'tr', 'h1', 'h2', 'h3', 'h4', 'section', 'article', 'pre', 'table'}

    def __init__(self, base=''):
        super().__init__(convert_charrefs=True)
        self.out, self.skip, self.title, self.in_title = [], 0, '', False
        self.base, self.links, self.href, self.atext = base, [], None, ''

    def handle_starttag(self, tag, attrs):
        if tag in self.SKIP:
            self.skip += 1
        if tag == 'title':
            self.in_title = True
        if tag in self.BLOCK:
            self.out.append('\n')
        if tag == 'li':
            self.out.append('- ')
        if tag in ('h1', 'h2', 'h3'):
            self.out.append('# ')
        if tag == 'a' and not self.skip:
            href = dict(attrs).get('href') or ''
            if href and not href.startswith(('#', 'javascript:', 'mailto:')):
                self.href = urllib.parse.urljoin(self.base, href)
                self.atext = ''

    def handle_endtag(self, tag):
        if tag == 'a' and self.href:
            if self.atext.strip() and self.href.startswith(('http://', 'https://')) and len(self.links) < 500:
                self.links.append(self.href)
                self.out.append('[%d]' % len(self.links))
            self.href = None
        if tag in self.SKIP and self.skip:
            self.skip -= 1
        if tag == 'title':
            self.in_title = False
        if tag in self.BLOCK:
            self.out.append('\n')

    def handle_data(self, data):
        if self.in_title:
            self.title += data
        elif not self.skip:
            self.out.append(data)
            if self.href:
                self.atext += data

    def text(self):
        lines = [' '.join(l.split()) for l in ''.join(self.out).split('\n')]
        lines = [l for l in lines if l not in ('-', '#', '- -')]
        res, blank = [], False
        for l in lines:
            if l:
                res.append(l)
                blank = False
            elif not blank:
                res.append('')
                blank = True
        return '\n'.join(res).strip()


# ---------------------------------------------------------------- выход в интернет: напрямую или через SOCKS5

PROXY_CONF = os.path.join(HOME, 'proxy.conf')
# proxy.conf (необязательный), по строке:
#   proxy socks5://127.0.0.1:1080   - прокси (например, socks-proxy: VPN только для шлюза)
#   only  example.org               - если есть строки only: через прокси ТОЛЬКО эти сайты (и поддомены)
#   direct ya.ru                    - эти сайты всегда напрямую
# api.telegram.org идёт через прокси всегда, когда он задан.
NET = {'proxy': None, 'only': [], 'direct': [], 'stamp': None}


def net_conf():
    """Перечитать proxy.conf, если он изменился (без перезапуска шлюза)."""
    try:
        st = os.stat(PROXY_CONF).st_mtime
    except OSError:
        st = None
    if st == NET['stamp']:
        return NET
    NET.update(proxy=None, only=[], direct=[], stamp=st)
    if st is not None:
        for line in open(PROXY_CONF, encoding='utf-8'):
            w = line.split('#')[0].split()
            if len(w) == 2 and w[0] == 'proxy':
                m = re.match(r'socks5h?://([^:/]+):(\d+)', w[1])
                if m:
                    NET['proxy'] = (m.group(1), int(m.group(2)))
            elif len(w) == 2 and w[0] in ('only', 'direct'):
                NET[w[0]].append(w[1].lower().lstrip('.'))
    return NET


def _match(host, names):
    return any(host == n or host.endswith('.' + n) for n in names)


def via_proxy(host):
    c = net_conf()
    host = (host or '').lower()
    if not c['proxy'] or _match(host, c['direct']):
        return False
    if host in ('127.0.0.1', 'localhost', '::1'):
        return False
    if host == 'api.telegram.org' or host.endswith('.socks-proxy'):
        return True
    return _match(host, c['only']) if c['only'] else True


def socks_connect(phost, pport, host, port, timeout):
    """SOCKS5 без пароля, имя сайта передаётся прокси (DNS тоже идёт через него)."""
    import socket
    s = socket.create_connection((phost, pport), timeout)
    try:
        s.sendall(b'\x05\x01\x00')
        if _recv(s, 2) != b'\x05\x00':
            raise OSError('SOCKS5: прокси не принял подключение без пароля')
        h = host.encode('idna')
        s.sendall(b'\x05\x01\x00\x03' + bytes([len(h)]) + h + port.to_bytes(2, 'big'))
        r = _recv(s, 4)
        if r[1] != 0:
            raise OSError('SOCKS5: прокси не смог подключиться (код %d)' % r[1])
        n = {1: 4, 4: 16}.get(r[3]) or _recv(s, 1)[0]
        _recv(s, n + 2)                      # адрес и порт, которые выбрал прокси
        return s
    except Exception:
        s.close()
        raise


def _recv(s, n):
    b = b''
    while len(b) < n:
        part = s.recv(n - len(b))
        if not part:
            raise OSError('SOCKS5: прокси закрыл соединение')
        b += part
    return b


def _opener():
    import http.client
    import ssl

    class SocksHTTP(http.client.HTTPConnection):
        def connect(self):
            self.sock = socks_connect(NET['proxy'][0], NET['proxy'][1], self.host, self.port, self.timeout)

    class SocksHTTPS(http.client.HTTPSConnection):
        def connect(self):
            raw = socks_connect(NET['proxy'][0], NET['proxy'][1], self.host, self.port, self.timeout)
            self.sock = self._context.wrap_socket(raw, server_hostname=self.host)

    class H(urllib.request.HTTPHandler):
        def http_open(self, req):
            return self.do_open(SocksHTTP, req)

    class HS(urllib.request.HTTPSHandler):
        def https_open(self, req):
            return self.do_open(SocksHTTPS, req, context=ssl.create_default_context())

    return urllib.request.build_opener(H, HS)


def net_open(req, timeout):
    """urlopen, но через SOCKS5, если так велит proxy.conf. Решение - по сайту из адреса."""
    url = req.full_url if hasattr(req, 'full_url') else req
    host = urllib.parse.urlsplit(url).hostname
    if via_proxy(host):
        return _opener().open(req, timeout=timeout)
    return urllib.request.urlopen(req, timeout=timeout)


CACHE = {}          # url -> (время, [страницы], [ссылки], [картинки])
IMG_W, IMG_H = 120, 160     # картинка влезает в ширину экрана телефона (128) и в высоту
MAX_IMGS = 40
PAGE = 6000


def paginate(text):
    pages, cur, size, fence = [], [], 0, False
    for para in text.split('\n'):
        if para.strip() == '```':
            fence = not fence
        b = len(para.encode('utf-8')) + 1
        if cur and size + b > PAGE:
            inside = fence if para.strip() != '```' else not fence
            if inside:
                cur.append('```')                          # закрыть код на этой странице
            pages.append('\n'.join(cur))
            cur, size = (['```'] if inside else []), 0
        while b > PAGE:                                   # огромный абзац - режем по символам
            part = para[:PAGE // 2]
            pages.append(part)
            para = para[PAGE // 2:]
            b = len(para.encode('utf-8')) + 1
        cur.append(para)
        size += b
    if cur:
        pages.append('\n'.join(cur))
    return pages or ['']


def fetch_pages(url):
    if not url.startswith(('http://', 'https://')):
        url = 'https://' + url
    url = urllib.parse.quote(url, safe=":/?#[]@!$&'()*+,;=%~")      # русские буквы в адресе
    hit = CACHE.get(url)
    if hit and time.time() - hit[0] < 600:
        return url, hit[1], hit[2], True
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Nokia3109 gateway)'})
    with net_open(req, timeout=20) as r:
        raw = r.read(3_000_000)
        charset = r.headers.get_content_charset() or 'utf-8'
        final = r.geturl()
    body = raw.decode(charset, errors='replace')
    links, imgs, forms = [], [], []
    if '<html' in body[:3000].lower() or '<!doctype' in body[:300].lower():
        p = MarkOut(final)
        p.feed(body)
        t = p.text()
        title = ' '.join(p.title.split())
        text = ('# ' + title + '\n\n' if title and not t.startswith('# ') else '') + t
        links = p.links
        imgs = p.imgs
        forms = p.forms
    else:
        text = body
    pages = paginate(text)
    if len(CACHE) > 50:
        CACHE.clear()
    CACHE[url] = (time.time(), pages, links, imgs, forms)
    return url, pages, links, False


def form_reply(url, k, text):
    """FORM k url текст: отправить k-ю форму страницы (GET) и вернуть первую страницу ответа."""
    if not url.startswith(('http://', 'https://')):
        url = 'https://' + url
    key = urllib.parse.quote(url, safe=":/?#[]@!$&'()*+,;=%~")
    if key not in CACHE:
        fetch_pages(url)
    forms = CACHE[key][4]
    if not 1 <= k <= len(forms):
        return ('ERR нет формы %d (на странице %d)' % (k, len(forms))).encode('utf-8')
    f = forms[k - 1]
    q = urllib.parse.urlencode(f['hidden'] + [(f['field'], text)])
    act = f['action'].split('#')[0]
    return page_reply(act + ('&' if '?' in act else '?') + q, 1)


def page_imgs(url):
    """Картинки страницы (по тому же ключу кэша, что и fetch_pages)."""
    if not url.startswith(('http://', 'https://')):
        url = 'https://' + url
    key = urllib.parse.quote(url, safe=":/?#[]@!$&'()*+,;=%~")
    if key not in CACHE:
        fetch_pages(url)
    return CACHE[key][3]


def img_reply(url, k):
    """IMG k url: k-я картинка страницы, уменьшенная до IMG_W x IMG_H, в JPEG (телефон их понимает)."""
    from PIL import Image
    imgs = page_imgs(url)
    if not 1 <= k <= len(imgs):
        return ('ERR нет картинки %d (на странице %d)' % (k, len(imgs))).encode('utf-8')
    src = imgs[k - 1]
    req = urllib.request.Request(src, headers={'User-Agent': 'Mozilla/5.0 (Nokia3109 gateway)'})
    with net_open(req, timeout=20) as r:
        raw = r.read(4_000_000)
    im = Image.open(io.BytesIO(raw))
    im.draft('RGB', (IMG_W * 2, IMG_H * 2))           # большой JPEG - декодировать сразу уменьшенным
    if im.mode in ('RGBA', 'LA', 'P'):
        im = im.convert('RGBA')
        bg = Image.new('RGB', im.size, (255, 255, 255))   # прозрачное - на белом
        bg.paste(im, mask=im.split()[3])
        im = bg
    else:
        im = im.convert('RGB')
    im.thumbnail((IMG_W, IMG_H), Image.LANCZOS)
    data, kind = small_image(im)
    return ('200 %dx%d %s\n' % (im.size[0], im.size[1], kind)).encode() + data


PNG_COLORS = (4, 8, 16, 32)
PNG_MIN_EXACT = 0.85       # доля точек, почти не изменившихся при палитре (ошибка канала <= 12)
PNG_MAX_ERR = 5.0          # и средняя ошибка цвета (0..255 на канал)


def small_image(im):
    """Самый лёгкий вид картинки для телефона.

    Рисунки, схемы, логотипы, комиксы - мало цветов: PNG с палитрой на 4..32 цвета без
    размытия (дизеринга). Отличить рисунок от фото помогает не средняя ошибка, а её характер:
    у рисунка почти все точки совпадают точно (фон, линии), ошибаются только полутона на краях;
    у фото немного ошибаются почти все точки.

    Фото - JPEG качества 85 без прореживания цвета (4:4:4). Экран телефона 65K (5-6-5): при
    качестве 55 квадратики и зерно сжатия на нём хорошо видны («сжато и шумно»), а 85 почти не
    отличить от точной картинки в 65K цветах, которая в PNG весит в 3-5 раз больше.
    Огрублять цвета до 5-6-5 перед JPEG бесполезно: размер тот же, JPEG хранит не пиксели.
    """
    from PIL import ImageChops, ImageStat, Image
    out = io.BytesIO()
    im.save(out, 'JPEG', quality=85, optimize=True, subsampling=0)
    best, kind = out.getvalue(), 'jpeg'
    for n in PNG_COLORS:
        q = im.quantize(colors=n, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
        pal = q.getpalette()[:n * 3]
        # цвета палитры сразу в 5-6-5: телефон покажет ровно их, ничего не урезая
        q.putpalette([(v & (0xFC if i % 3 == 1 else 0xF8)) | (v >> (6 if i % 3 == 1 else 5))
                      for i, v in enumerate(pal)])
        diff = ImageChops.difference(im, q.convert('RGB'))
        err = sum(ImageStat.Stat(diff).mean) / 3
        px = diff.getdata()
        exact = sum(1 for p in px if max(p) <= 12) / float(len(px))
        if exact >= PNG_MIN_EXACT and err <= PNG_MAX_ERR:
            o = io.BytesIO()
            q.save(o, 'PNG', optimize=True)
            if len(o.getvalue()) < len(best):
                best, kind = o.getvalue(), 'png%d' % n
            break                        # меньше цветов с допустимой ошибкой - уже найдено
    return best, kind


def page_reply(url, n):
    url, pages, links, cached = fetch_pages(url)
    n = max(1, min(n, len(pages)))
    head = '200 %s\nстр. %d из %d%s\n' % (url, n, len(pages), ' (кэш)' if cached else '')
    return (head + pages[n - 1]).encode('utf-8')


class MarkOut(html.parser.HTMLParser):
    """HTML -> разметка читалки справочника: # ## - > ``` и абзацы. Ссылки нумеруются [k]."""
    SKIP_TAGS = {'script', 'style', 'noscript', 'svg', 'head', 'nav', 'footer', 'iframe',
                 'header', 'aside', 'button', 'select', 'template', 'sup'}
    # служебные блоки: точные имена классов или их начала (только целые слова класса)
    SKIP_EXACT = {'navbox', 'noprint', 'metadata', 'reflist', 'references', 'mw-references-wrap', 'catlinks',
                  'printfooter', 'toc', 'mw-indicators', 'navigation-not-searchable', 'ambox', 'hatnote',
                  'mw-editsection', 'mw-jump-link', 'sidebar', 'vertical-navbox', 'mbox-small'}
    SKIP_PREFIX = ('vector-menu', 'vector-header', 'vector-page-toolbar', 'vector-toc', 'vector-sticky',
                   'vector-column-start', 'mw-portlet', 'navbox')
    VOID = {'br', 'img', 'hr', 'input', 'meta', 'link', 'wbr', 'source', 'area', 'col', 'base'}
    BLOCK = {'p', 'div', 'section', 'article', 'tr', 'table', 'ul', 'ol', 'dl', 'dd', 'dt',
             'figure', 'figcaption', 'main', 'center', 'caption'}

    def __init__(self, base=''):
        super().__init__(convert_charrefs=True)
        self.base, self.links, self.title = base, [], ''
        self.stack = []                  # (тег, пропуск?)
        self.skip = 0
        self.in_title = False
        self.lines = []
        self.cur = []
        self.prefix = ''
        self.quote = 0
        self.pre = 0
        self.pre_buf = []
        self.href = None
        self.atext = ''
        self.cell = 0
        self.imgs = []
        self.tables = []                 # стек таблиц: строки ячеек собираются, выводятся в конце
        self.forms = []                  # формы GET с одним полем текста (поиск)
        self.form = None

    # ---------- таблицы ----------

    def end_cell(self):
        t = self.tables[-1]
        if t['cell'] is not None:
            txt = ' '.join(''.join(t['cell']).split())
            if t['row'] is None:
                t['row'] = []
            t['row'].append((txt, t['th']))
            t['cell'] = None
            self.cur = []

    def end_row(self):
        t = self.tables[-1]
        if t['row']:
            t['rows'].append(t['row'])
        t['row'] = None

    @staticmethod
    def table_lines(t):
        rows = [r for r in t['rows'] if any(c[0] for c in r)][:200]
        if not rows:
            return []
        longest = max(len(c[0]) for r in rows for c in r)
        if t['nested'] or longest > 250:
            # таблица для вёрстки страницы - просто абзацы
            out = []
            for r in rows:
                for c in r:
                    if c[0]:
                        out += [c[0], '']
            return out
        head = None
        if len(rows) > 1 and all(c[1] for c in rows[0]) and len(rows[0]) > 1:
            head = [c[0] for c in rows[0]]
            rows = rows[1:]
        out = []
        for r in rows:
            # ячейки из одних значков (·, |, »)  - не нужны
            vals = [c[0] if any(ch.isalnum() for ch in c[0]) else '' for c in r]
            if head is None:
                vals = [v for v in vals if v]
            if len(vals) == 2 and head is None:
                out.append('- ' + (vals[0] + ': ' + vals[1] if vals[0] and vals[1] else vals[0] or vals[1]))
            elif head:
                parts = []
                for i, v in enumerate(vals):
                    if v:
                        h = head[i] if i < len(head) else ''
                        parts.append(h + ': ' + v if h and h != v else v)
                out.append('- ' + '; '.join(parts))
            else:
                out.append('- ' + ' | '.join(v for v in vals if v))
        return out + ['']

    def flush(self):
        if self.tables:
            if self.cur and self.tables[-1]['cell'] is not None:
                self.cur.append(' ')          # абзац внутри ячейки - просто пробел
            return
        text = ' '.join(''.join(self.cur).split())
        self.cur = []
        if text:
            pre = '> ' if self.quote and not self.prefix else self.prefix
            if pre.startswith('#') and len(text) > 120:
                pre = ''
            self.lines.append(pre + text)
            if pre != '- ':
                self.lines.append('')
        self.prefix = ''
        self.cell = 0

    def form_tag(self, tag, a):
        """Формы видны даже в пропускаемой шапке сайта: поиск обычно там."""
        if tag == 'form':
            method = (a.get('method') or 'get').lower()
            self.form = {'action': urllib.parse.urljoin(self.base, a.get('action') or self.base),
                         'get': method == 'get', 'field': None, 'label': '', 'hidden': [], 'texts': 0,
                         'secret': False}
        elif tag == 'input' and self.form is not None:
            typ = (a.get('type') or 'text').lower()
            name = a.get('name')
            if typ == 'password':
                self.form['secret'] = True           # вход и пароли - не трогаем
            if typ in ('text', 'search', 'email') and name:
                self.form['texts'] += 1
            if typ in ('text', 'search') and name and self.form['field'] is None:
                self.form['field'] = name
                self.form['label'] = ' '.join((a.get('placeholder') or a.get('aria-label') or a.get('title')
                                               or '').split())[:60]
            elif typ == 'hidden' and name:
                self.form['hidden'].append((name, a.get('value') or ''))

    def end_form(self):
        f, self.form = self.form, None
        # GET-форма или POST-форма поиска (одно поле, без пароля) - отправляется как GET
        if f and f['field'] and not f['secret'] and (f['get'] or f['texts'] == 1) and len(self.forms) < 9:
            self.forms.append(f)
            if not self.tables:
                self.flush()
            self.lines.append('> Форма [ф%d]: %s - меню страницы, «Форма (поиск)»'
                              % (len(self.forms), f['label'] or 'поиск'))
            self.lines.append('')

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag in ('form', 'input'):
            self.form_tag(tag, a)
        cls = a.get('class') or ''
        words = cls.split()
        skipping = tag not in ('html', 'body') and (
            tag in self.SKIP_TAGS
            or any(w in self.SKIP_EXACT or w.startswith(self.SKIP_PREFIX) for w in words)
            or a.get('role') in ('navigation', 'note') or a.get('aria-hidden') == 'true')
        if tag not in self.VOID:
            self.stack.append((tag, skipping))
            if skipping:
                self.skip += 1
        if tag == 'title':
            self.in_title = True
        if self.skip:
            return
        if tag == 'pre':
            self.flush()
            self.pre += 1
            self.pre_buf = []
        elif tag in ('h1', 'h2'):
            self.flush()
            self.prefix = '# '
        elif tag in ('h3', 'h4', 'h5', 'h6'):
            self.flush()
            self.prefix = '## '
        elif tag == 'li':
            self.flush()
            self.prefix = '- '
        elif tag == 'blockquote':
            self.flush()
            self.quote += 1
        elif tag == 'table':
            self.flush()
            if self.tables:
                self.tables[-1]['nested'] = True
            self.tables.append({'rows': [], 'row': None, 'cell': None, 'th': False, 'nested': False,
                                'outer': self.cur})
            self.cur = []
        elif tag == 'tr' and self.tables:
            self.end_cell()
            self.end_row()
            self.tables[-1]['row'] = []
        elif tag in ('td', 'th') and self.tables:
            self.end_cell()
            t = self.tables[-1]
            t['cell'] = []
            t['th'] = tag == 'th'
            self.cur = t['cell']
        elif tag == 'br':
            if self.pre:
                self.pre_buf.append('\n')
            else:
                self.flush()
        elif tag == 'img':
            alt = ' '.join((a.get('alt') or '').split())
            src = a.get('src') or a.get('data-src') or ''
            if not src and a.get('srcset'):
                src = a.get('srcset').split(',')[0].split()[0]
            try:
                w = int(''.join(ch for ch in (a.get('width') or '0') if ch.isdigit()) or 0)
                h = int(''.join(ch for ch in (a.get('height') or '0') if ch.isdigit()) or 0)
            except ValueError:
                w = h = 0
            small = (0 < w < 40) or (0 < h < 40)              # значки и смайлики - пропустить
            low = src.lower().split('?')[0]
            if src and not small and not src.startswith('data:') and not low.endswith('.svg') \
                    and len(self.imgs) < MAX_IMGS and not self.pre:
                self.imgs.append(urllib.parse.urljoin(self.base, src))
                self.flush()
                self.lines.append('!img %d %s' % (len(self.imgs), alt[:80]))
                self.lines.append('')
            elif alt and not small:
                self.cur.append(' [рисунок: %s] ' % alt)
        elif tag in self.BLOCK:
            self.flush()
        if tag == 'a':
            href = a.get('href') or ''
            if href and not href.startswith(('#', 'javascript:', 'mailto:')):
                self.href = urllib.parse.urljoin(self.base, href)
                self.atext = ''

    def handle_endtag(self, tag):
        if tag == 'form':
            self.end_form()
        if tag == 'title':
            self.in_title = False
        if tag in self.VOID:
            return
        # снять со стека до парного тега (HTML бывает неаккуратным)
        idx = len(self.stack) - 1
        while idx >= 0 and self.stack[idx][0] != tag:
            idx -= 1
        if idx < 0:
            return
        was_skip = self.skip > 0
        while len(self.stack) > idx:
            t, sk = self.stack.pop()
            if sk:
                self.skip -= 1
        if was_skip and self.skip:
            return
        if tag == 'a' and self.href:
            if self.atext.strip() and self.href.startswith(('http://', 'https://')) and len(self.links) < 500:
                self.links.append(self.href)
                self.cur.append('[%d]' % len(self.links))
            self.href = None
        elif tag == 'pre' and self.pre:
            self.pre -= 1
            code = ''.join(self.pre_buf).strip('\n')
            if code.strip():
                self.lines.append('```')
                self.lines.extend(code.replace('\t', '  ').split('\n'))
                self.lines.append('```')
                self.lines.append('')
        elif tag == 'blockquote':
            self.flush()
            self.quote = max(0, self.quote - 1)
        elif tag in ('td', 'th') and self.tables:
            self.end_cell()
        elif tag == 'tr' and self.tables:
            self.end_cell()
            self.end_row()
        elif tag == 'table' and self.tables:
            self.end_cell()
            self.end_row()
            t = self.tables.pop()
            lines = self.table_lines(t)
            if self.tables:
                # вложенная таблица - её текст уходит в ячейку внешней
                parent = self.tables[-1]
                if parent['cell'] is not None:
                    parent['cell'].append(' ' + ' '.join(l.lstrip('- ') for l in lines if l) + ' ')
                    self.cur = parent['cell']
                else:
                    self.cur = []
            else:
                self.cur = []
                self.lines.extend(lines)
        elif tag in ('h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'li') or tag in self.BLOCK:
            self.flush()

    def handle_data(self, data):
        if self.in_title:
            self.title += data
            return
        if self.skip:
            return
        if self.pre:
            self.pre_buf.append(data)
            return
        self.cur.append(data)
        if self.href:
            self.atext += data

    def text(self):
        self.flush()
        out, blank = [], True
        for l in self.lines:
            if l == '':
                if not blank:
                    out.append('')
                blank = True
            else:
                out.append(l)
                blank = False
        return '\n'.join(out).strip()


def fetch(url):
    if not url.startswith(('http://', 'https://')):
        url = 'https://' + url
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 (Nokia3109 gateway)'})
    with net_open(req, timeout=20) as r:
        raw = r.read(2_000_000)
        ctype = r.headers.get_content_charset() or 'utf-8'
        status = r.status
    body = raw.decode(ctype, errors='replace')
    if '<html' in body[:2000].lower() or '<!doctype' in body[:200].lower():
        p = TextOut()
        p.feed(body)
        text = (p.title.strip() + '\n\n' if p.title.strip() else '') + p.text()
    else:
        text = body
    data = text.encode('utf-8')[:MAX_TEXT]
    return ('%d %s\n' % (status, url)).encode() + data



# ---------------------------------------------------------------- Telegram через бота

TG_HUB_CONF = os.path.join(HOME, 'tg_hub.conf')  # опционально: «URL СЕКРЕТ» (общий бот-хаб на VPS)
TG_CONF = os.path.join(HOME, 'tg_bot.conf')     # одна строка: токен от @BotFather (только на Pi)
TG_STORE = os.path.join(HOME, 'tg_bot.json')    # последние сообщения чатов
TG_KEEP = 200                                    # сколько сообщений хранить на чат
TG_HOLD = 20                                     # сколько сообщений чужого держать в «Чужих»
TG_MAX_STRANGERS = 30


def tg_clean(t):
    """Знаки, которых нет в шрифте телефона (смайлы вне BMP), - звёздочкой."""
    return ''.join(ch if ord(ch) <= 0xFFFF and not 0xD800 <= ord(ch) <= 0xDFFF else '*' for ch in t)


def tg_name(u):
    if not u:
        return '?'
    n = ' '.join(x for x in (u.get('first_name'), u.get('last_name')) if x)
    return n or u.get('title') or u.get('username') or str(u.get('id', '?'))


def tg_text(m):
    """Текст сообщения или подпись вида [фото], [голосовое 0:12]."""
    t = m.get('text') or m.get('caption') or ''
    kind = None
    if 'photo' in m:
        kind = 'фото'
    elif 'sticker' in m:
        kind = 'стикер ' + (m['sticker'].get('emoji') or '')
    elif 'voice' in m:
        d = m['voice'].get('duration', 0)
        kind = 'голосовое %d:%02d' % (d // 60, d % 60)
    elif 'video' in m or 'video_note' in m:
        kind = 'видео'
    elif 'document' in m:
        kind = 'файл ' + (m['document'].get('file_name') or '')
    elif 'location' in m:
        kind = 'место %.4f, %.4f' % (m['location']['latitude'], m['location']['longitude'])
    elif 'contact' in m:
        kind = 'контакт ' + (m['contact'].get('first_name') or '')
    elif 'poll' in m:
        kind = 'опрос: ' + m['poll'].get('question', '')
    elif not t:
        kind = 'служебное'
    if 'forward_origin' in m or 'forward_from' in m or 'forward_sender_name' in m:
        t = '(переслано) ' + t
    return tg_clean(('[%s] ' % kind.strip() if kind else '') + t).strip()


def tg_media(m):
    """Что можно показать, послушать или скачать на телефон:
    [вид, file_id, секунды, имя_файла, размер_байт] или None.
    """
    if m.get('photo'):
        sizes = m['photo']
        # самый маленький, который ещё не меньше экрана; иначе самый большой
        good = [x for x in sizes if max(x.get('width', 0), x.get('height', 0)) >= 160]
        x = min(good, key=lambda x: x.get('file_size', 0) or x['width']) if good else sizes[-1]
        best = sizes[-1]
        return ['photo', x['file_id'], 0, 'photo.jpg', best.get('file_size', 0), best['file_id']]
    st = m.get('sticker')
    if st and not st.get('is_animated') and not st.get('is_video'):
        return ['sticker', st['file_id'], 0, 'sticker.webp', st.get('file_size', 0)]
    doc = m.get('document')
    if doc:
        fname = tg_clean(doc.get('file_name') or 'file.bin')
        fsize = doc.get('file_size', 0)
        if (doc.get('mime_type') or '').startswith('image/'):
            return ['image', doc['file_id'], 0, fname, fsize]
        return ['doc', doc['file_id'], 0, fname, fsize]
    if m.get('voice'):
        v = m['voice']
        return ['voice', v['file_id'], v.get('duration', 0), 'voice.ogg', v.get('file_size', 0)]
    if m.get('audio'):
        a = m['audio']
        fname = tg_clean(a.get('file_name') or 'audio.mp3')
        return ['audio', a['file_id'], a.get('duration', 0), fname, a.get('file_size', 0)]
    if m.get('video_note'):
        vn = m['video_note']
        return ['vnote', vn['file_id'], vn.get('duration', 0), 'circle.mp4', vn.get('file_size', 0)]
    if m.get('video'):
        vd = m['video']
        fname = tg_clean(vd.get('file_name') or 'video.mp4')
        return ['video', vd['file_id'], vd.get('duration', 0), fname, vd.get('file_size', 0)]
    return None


TG_VIDEO_MAX = 60            # видео длиннее минуты не перекодируем: трафик
TG_UPLOADS = {}              # номер загрузки -> [время, [куски]] - файлы и голосовые приходят частями
TG_UPLOAD_MAX = 4_000_000    # до 4 МБ на загрузку с телефона
TG_DL_CACHE = {}             # (cid, mid, mode) -> [время, safe_name, bytes] - кэш для поблочного скачивания
TG_FILE_MAX = 5_000_000      # до 5 МБ на скачивание на карту памяти телефона


TG_AUDIO_MAX = 300           # длиннее 5 минут голосовые не перекодируем


def tg_safe_name(name, default='file.bin'):
    """Безопасное имя файла для FAT16/FAT32 на карте памяти Nokia 3109c."""
    name = (name or '').strip().replace('\\', '_').replace('/', '_')
    name = re.sub(r'[:*?"<>|\r\n\t|]', '_', name)
    name = re.sub(r'\s+', '_', name)
    name = name.strip('._ ')
    if not name:
        return default
    if len(name) > 48:
        stem, dot, ext = name.rpartition('.')
        if dot and 1 <= len(ext) <= 8:
            name = stem[:47 - len(ext)] + '.' + ext
        else:
            name = name[:48]
    return name


class TgBot:
    """Бот-мост: шлюз получает сообщения бота (getUpdates) и отвечает от его имени (sendMessage)."""

    def __init__(self, token, store_path=TG_STORE, api=None, hub=None):
        import threading
        self.token = token
        self.path = store_path
        self.hub = hub             # (base_url, secret) если бот вынесен в tg_hub на VPS
        self.lock = threading.Lock()
        self.chats = {}            # разрешённые: id (str) -> {'title', 'msgs': [[date, кто, текст, моё]], 'unread'}
        self.strangers = {}        # «Чужие»: id -> {'title', 'msgs'}; бот им не отвечает, телефон их не видит в чатах
        self.deny = {}             # «Не пускать»: id -> имя; их сообщения выбрасываются
        self.offset = 0
        self.me = ''
        self._api = api            # для тестов: подмена вызова Bot API
        if not self.hub:
            self.load()

    def _hub_req(self, path, data=None, ctype=None, timeout=60):
        base, secret = self.hub
        url = base.rstrip('/') + path
        headers = {'Authorization': 'Bearer ' + secret}
        if ctype:
            headers['Content-Type'] = ctype
        req = urllib.request.Request(url, data=data, headers=headers)
        with net_open(req, timeout=timeout) as r:
            return r.read(25_000_000)

    def sync(self):
        if not self.hub:
            return
        import json
        raw = self._hub_req('/state', timeout=20)
        d = json.loads(raw.decode('utf-8'))
        with self.lock:
            self.chats = d.get('chats', {})
            self.strangers = d.get('strangers', {})
            self.deny = d.get('deny', {})
            self.me = d.get('me', '') or self.me

    def _hub_mut(self, payload):
        import json
        body = json.dumps(payload, ensure_ascii=False).encode('utf-8')
        raw = self._hub_req('/mut', data=body, ctype='application/json; charset=utf-8', timeout=20)
        return json.loads(raw.decode('utf-8'))

    def api(self, method, **params):
        if self._api:
            return self._api(method, params)
        import json
        data = urllib.parse.urlencode(params).encode()
        if self.hub:
            raw = self._hub_req('/api/' + method, data=data,
                                ctype='application/x-www-form-urlencoded',
                                timeout=int(params.get('timeout', 0)) + 30)
            res = json.loads(raw.decode('utf-8'))
            if not res.get('ok'):
                raise RuntimeError(res.get('error', 'ошибка хаба'))
            return res['result']
        url = 'https://api.telegram.org/bot%s/%s' % (self.token, method)
        req = urllib.request.Request(url, data=data)
        with net_open(req, timeout=int(params.get('timeout', 0)) + 20) as r:
            res = json.loads(r.read().decode('utf-8'))
        if not res.get('ok'):
            raise RuntimeError(res.get('description', 'ошибка Bot API'))
        return res['result']

    def load(self):
        import json
        try:
            with open(self.path, encoding='utf-8') as f:
                d = json.load(f)
            self.chats, self.offset = d.get('chats', {}), d.get('offset', 0)
            self.strangers, self.deny = d.get('strangers', {}), d.get('deny', {})
        except (OSError, ValueError):
            pass

    def save(self):
        import json
        tmp = self.path + '.tmp'
        fd = os.open(tmp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, 'w', encoding='utf-8') as f:
            json.dump({'chats': self.chats, 'offset': self.offset, 'strangers': self.strangers,
                       'deny': self.deny}, f, ensure_ascii=False)
        os.replace(tmp, self.path)

    def add(self, upd):
        """Одно обновление getUpdates -> сообщение в своём чате."""
        m = upd.get('message') or upd.get('channel_post') or upd.get('edited_message')
        self.offset = max(self.offset, upd.get('update_id', 0) + 1)
        if not m:
            return
        chat = m['chat']
        cid = str(chat['id'])
        title = tg_clean(chat.get('title') or tg_name(chat))
        who = tg_clean(tg_name(m.get('from') or chat))
        # [дата, кто, текст, моё, номер сообщения, вложение]
        item = [m.get('date', int(time.time())), who, tg_text(m), 0, m.get('message_id', 0), tg_media(m)]
        with self.lock:
            if cid in self.deny:
                return                               # «не пускать» - выбросить молча
            if cid not in self.chats:
                # чужой: в карантин, без ответа; самые старые чужие вытесняются
                st = self.strangers.setdefault(cid, {'title': title, 'msgs': []})
                st['title'] = title
                st['msgs'].append(item)
                del st['msgs'][:-TG_HOLD]
                while len(self.strangers) > TG_MAX_STRANGERS:
                    old = min(self.strangers, key=lambda k: self.strangers[k]['msgs'][-1][0])
                    del self.strangers[old]
                return
            c = self.chats[cid]
            c['title'] = title
            c['msgs'].append(item)
            del c['msgs'][:-TG_KEEP]
            c['unread'] += 1

    def poll_once(self, wait=50):
        ups = self.api('getUpdates', offset=self.offset, timeout=wait,
                       allowed_updates='["message","channel_post","edited_message"]')
        for u in ups:
            self.add(u)
        if ups:
            with self.lock:
                self.save()
        return len(ups)

    def poll_forever(self):
        while True:
            try:
                if not self.me:
                    self.me = self.api('getMe').get('username', '')
                    log('telegram bot @%s' % self.me)
                self.poll_once()
            except Exception as e:
                log('telegram poll', type(e).__name__, str(e)[:120])
                time.sleep(15)

    # ---------- команды телефона ----------

    def chats_reply(self):
        self.sync()
        with self.lock:
            items = sorted(self.chats.items(), key=lambda kv: -(kv[1]['msgs'][-1][0] if kv[1]['msgs'] else 0))
            lines = ['OK @%s' % self.me]
            if self.strangers:
                lines.append('!|%d|Чужие|кто-то незнакомый написал боту' % len(self.strangers))
            for cid, c in items[:60]:
                last = c['msgs'][-1][2] if c['msgs'] else ''
                lines.append('%s|%d|%s|%s' % (cid, c['unread'], c['title'].replace('|', '/'),
                                              last.replace('|', '/').replace('\n', ' ')[:60]))
        return '\n'.join(lines).encode('utf-8')

    def read_reply(self, cid, n=40):
        """Переписка в разметке читалки, новые сверху. Строки текста с пробелом в начале -
        чтобы «# », «- », «```» в сообщении не стали разметкой."""
        self.sync()
        need_mark = False
        with self.lock:
            c = self.chats.get(cid)
            if c is None:
                return ('ERR нет чата %s' % cid).encode('utf-8')
            need_mark = bool(c.get('unread'))
            c['unread'] = 0
            out = ['200 tg:%s' % cid, '# ' + c['title'], '']
            for rec in reversed(c['msgs'][-n:]):
                date, who, text, mine = rec[:4]
                media = rec[5] if len(rec) > 5 else None
                out.append('## %s, %s' % ('Я' if mine else who, time.strftime('%d.%m %H:%M', time.localtime(date))))
                if media and media[0] in ('photo', 'sticker', 'image'):
                    out.append('!img m%d %s' % (rec[4], media[0]))      # картинку телефон попросит сам
                    out.append('')
                if media and media[0] in ('voice', 'audio'):
                    text += ' - послушать/скачать: меню, «Файлы и медиа»'
                if media and media[0] in ('vnote', 'video'):
                    text += ' - посмотреть/скачать: меню, «Файлы и медиа»'
                if media and media[0] == 'doc':
                    text += ' - скачать: меню, «Файлы и медиа»'
                for line in (text or ' ').split('\n'):
                    out.append(' ' + line)
                out.append('')
            if not self.hub:
                self.save()
        if self.hub and need_mark:
            try:
                self._hub_mut({'op': 'mark_read', 'cid': cid})
            except Exception as e:
                log('tg hub mark_read', e)
        return '\n'.join(out).encode('utf-8')

    def strangers_reply(self):
        self.sync()
        with self.lock:
            lines = ['OK']
            for cid, st in sorted(self.strangers.items(), key=lambda kv: -kv[1]['msgs'][-1][0]):
                last = st['msgs'][-1]
                lines.append('%s|%d|%s|%s: %s' % (cid, len(st['msgs']), st['title'].replace('|', '/'),
                                                 last[1].replace('|', '/'),
                                                 last[2].replace('|', '/').replace('\n', ' ')[:60]))
        return '\n'.join(lines).encode('utf-8')

    def allow(self, cid):
        """Разрешить: чужой становится обычным чатом, его сообщения из карантина - в переписку."""
        if self.hub:
            self.sync()
            if cid not in self.strangers and cid not in self.chats:
                return ('ERR нет такого среди чужих: %s' % cid).encode('utf-8')
            res = self._hub_mut({'op': 'allow', 'cid': cid})
            if not res.get('ok'):
                return ('ERR ' + str(res.get('error', 'ошибка хаба'))).encode('utf-8')
            self.sync()
            return b'OK'
        with self.lock:
            st = self.strangers.pop(cid, None)
            self.deny.pop(cid, None)
            if st is None and cid not in self.chats:
                return ('ERR нет такого среди чужих: %s' % cid).encode('utf-8')
            if st is not None:
                self.chats[cid] = {'title': st['title'], 'msgs': st['msgs'], 'unread': len(st['msgs'])}
            self.save()
        return b'OK'

    def block(self, cid):
        """Не пускать: убрать отовсюду, дальше его сообщения выбрасываются."""
        if self.hub:
            self._hub_mut({'op': 'block', 'cid': cid})
            self.sync()
            return b'OK'
        with self.lock:
            st = self.strangers.pop(cid, None) or self.chats.pop(cid, None)
            self.deny[cid] = st['title'] if st else cid
            self.save()
        return b'OK'

    # ---------- вложения ----------

    def _find(self, cid, mid):
        def _lookup():
            c = self.chats.get(cid)
            if c is None:
                return None
            for rec in c['msgs']:
                if len(rec) > 5 and rec[4] == mid and rec[5]:
                    return rec
            return None
        rec = _lookup()
        if rec is None and self.hub:
            self.sync()
            rec = _lookup()
        return rec

    def download(self, file_id):
        """Файл из Telegram (бот может скачивать до 20 МБ)."""
        if self.hub and not self._api:
            return self._hub_req('/file/' + urllib.parse.quote(file_id, safe=''), timeout=90)
        f = self.api('getFile', file_id=file_id)
        if self._api:
            return self._api('download', {'path': f['file_path']})
        url = 'https://api.telegram.org/file/bot%s/%s' % (self.token, f['file_path'])
        with net_open(urllib.request.Request(url), timeout=60) as r:
            return r.read(20_000_000)

    def img_reply(self, cid, mid):
        """TG IMG: картинка сообщения, ужатая под экран (как картинки страниц)."""
        from PIL import Image
        rec = self._find(cid, mid)
        if rec is None or rec[5][0] not in ('photo', 'sticker', 'image'):
            return 'ERR нет картинки'.encode('utf-8')
        raw = self.download(rec[5][1])
        im = Image.open(io.BytesIO(raw))
        im.draft('RGB', (IMG_W * 2, IMG_H * 2))
        if im.mode in ('RGBA', 'LA', 'P'):
            im = im.convert('RGBA')
            bg = Image.new('RGB', im.size, (255, 255, 255))
            bg.paste(im, mask=im.split()[3])
            im = bg
        else:
            im = im.convert('RGB')
        im.thumbnail((IMG_W, IMG_H), Image.LANCZOS)
        data, kind = small_image(im)
        return ('200 %dx%d %s\n' % (im.size[0], im.size[1], kind)).encode() + data

    def voices_reply(self, cid):
        """TG VOICES: «номер|кто|время|секунды|вид», новые сверху."""
        self.sync()
        with self.lock:
            c = self.chats.get(cid)
            if c is None:
                return ('ERR нет чата %s' % cid).encode('utf-8')
            lines = ['OK']
            for rec in reversed(c['msgs']):
                if len(rec) > 5 and rec[5] and rec[5][0] in ('voice', 'audio', 'vnote', 'video'):
                    lines.append('%d|%s|%s|%d|%s' % (rec[4], rec[1].replace('|', '/'),
                                                     time.strftime('%d.%m %H:%M', time.localtime(rec[0])),
                                                     rec[5][2], rec[5][0]))
        return '\n'.join(lines).encode('utf-8')

    def audio_reply(self, cid, mid, fmt):
        """TG AUDIO: голосовое (Opus) -> формат, который играет телефон: mp3 8 кбит/с или wav 8 кГц."""
        import subprocess
        rec = self._find(cid, mid)
        if rec is None or rec[5][0] not in ('voice', 'audio'):
            return 'ERR нет голосового'.encode('utf-8')
        if rec[5][2] > TG_AUDIO_MAX:
            return ('ERR длиннее %d с - не перекодирую' % TG_AUDIO_MAX).encode('utf-8')
        raw = self.download(rec[5][1])
        if fmt == 'wav':
            args, ctype = ['-ac', '1', '-ar', '8000', '-acodec', 'pcm_u8', '-f', 'wav'], 'audio/x-wav'
        else:
            args, ctype = ['-ac', '1', '-ar', '8000', '-b:a', '8k', '-f', 'mp3'], 'audio/mpeg'
        p = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', 'pipe:0'] + args + ['pipe:1'],
                           input=raw, capture_output=True, timeout=120)
        if p.returncode != 0 or not p.stdout:
            return ('ERR ffmpeg: ' + p.stderr.decode('utf-8', 'replace')[-150:]).encode('utf-8')
        return ('200 %s %d\n' % (ctype, rec[5][2])).encode() + p.stdout

    def video_reply(self, cid, mid):
        """TG VIDEO: кружок или видео -> 3GP: MPEG-4 до 128x128, 8 кадров/с, звук AAC 8 кГц моно."""
        import subprocess
        import tempfile
        rec = self._find(cid, mid)
        if rec is None or rec[5][0] not in ('vnote', 'video'):
            return 'ERR нет видео'.encode('utf-8')
        if rec[5][2] > TG_VIDEO_MAX:
            return ('ERR видео длиннее %d с - не перекодирую (трафик)' % TG_VIDEO_MAX).encode('utf-8')
        raw = self.download(rec[5][1])
        # MP4/3GP не читаются и не пишутся через трубу (оглавление moov бывает в конце) - временные файлы
        fd, src = tempfile.mkstemp(suffix='.mp4')
        os.write(fd, raw)
        os.close(fd)
        fd, out = tempfile.mkstemp(suffix='.3gp')
        os.close(fd)
        try:
            p = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', src, '-t', str(TG_VIDEO_MAX),
                                '-vf', 'scale=128:128:force_original_aspect_ratio=decrease,'
                                       'scale=trunc(iw/2)*2:trunc(ih/2)*2,fps=8',
                                '-c:v', 'mpeg4', '-b:v', '32k', '-maxrate', '40k', '-bufsize', '80k',
                                '-c:a', 'aac', '-ac', '1', '-ar', '8000', '-b:a', '12k', '-f', '3gp', '-y', out],
                               capture_output=True, timeout=180)
            if p.returncode != 0:
                return ('ERR ffmpeg: ' + p.stderr.decode('utf-8', 'replace')[-150:]).encode('utf-8')
            data = open(out, 'rb').read()
        finally:
            os.remove(out)
            os.remove(src)
        return ('200 video/3gpp %d\n' % rec[5][2]).encode() + data

    def files_reply(self, cid):
        """TG FILES: «mid|вид|размер|секунды|кто|время|имя», новые сверху (все файлы и медиа)."""
        self.sync()
        with self.lock:
            c = self.chats.get(cid)
            if c is None:
                return ('ERR нет чата %s' % cid).encode('utf-8')
            lines = ['OK']
            for rec in reversed(c['msgs']):
                if len(rec) > 5 and rec[5]:
                    m = rec[5]
                    kind = m[0]
                    secs = m[2] if len(m) > 2 else 0
                    default_nm = {'photo': 'photo.jpg', 'sticker': 'sticker.webp', 'image': 'image.jpg',
                                  'voice': 'voice.ogg', 'audio': 'audio.mp3', 'vnote': 'circle.mp4',
                                  'video': 'video.mp4'}.get(kind, 'file.bin')
                    fname = m[3] if len(m) > 3 and m[3] else default_nm
                    fsize = m[4] if len(m) > 4 else 0
                    lines.append('%d|%s|%d|%d|%s|%s|%s' % (
                        rec[4], kind, fsize, secs,
                        rec[1].replace('|', '/'),
                        time.strftime('%d.%m %H:%M', time.localtime(rec[0])),
                        fname.replace('|', '/').replace('\n', ' ')[:60],
                    ))
        return '\n'.join(lines).encode('utf-8')

    def _prepare_file(self, cid, mid, mode):
        """Подготовить байты файла для поблочного скачивания на карту (с кэшем 10 мин)."""
        now = time.time()
        for k in [k for k, v in TG_DL_CACHE.items() if now - v[0] > 600]:
            del TG_DL_CACHE[k]
        key = (cid, mid, mode)
        if key in TG_DL_CACHE:
            TG_DL_CACHE[key][0] = now
            return TG_DL_CACHE[key][1], TG_DL_CACHE[key][2]
        rec = self._find(cid, mid)
        if rec is None:
            raise ValueError('файл не найден в чате')
        m = rec[5]
        kind = m[0]
        fid = m[5] if (mode == 'raw' and kind == 'photo' and len(m) > 5 and m[5]) else m[1]
        default_nm = {'photo': 'photo_%d.jpg' % mid, 'sticker': 'sticker_%d.jpg' % mid,
                      'image': 'img_%d.jpg' % mid, 'voice': 'voice_%d.ogg' % mid,
                      'audio': 'audio_%d.mp3' % mid, 'vnote': 'circle_%d.mp4' % mid,
                      'video': 'video_%d.mp4' % mid}.get(kind, 'file_%d.bin' % mid)
        orig_name = m[3] if len(m) > 3 and m[3] else default_nm

        if mode == 'jpg' and kind in ('photo', 'sticker', 'image'):
            from PIL import Image
            raw = self.download(fid)
            im = Image.open(io.BytesIO(raw))
            if im.mode in ('RGBA', 'LA', 'P'):
                im = im.convert('RGBA')
                bg = Image.new('RGB', im.size, (255, 255, 255))
                bg.paste(im, mask=im.split()[3])
                im = bg
            else:
                im = im.convert('RGB')
            im.thumbnail((320, 320), Image.LANCZOS)
            buf = io.BytesIO()
            im.save(buf, format='JPEG', quality=75, optimize=True)
            data = buf.getvalue()
            stem = orig_name.rsplit('.', 1)[0]
            out_name = tg_safe_name(stem + '.jpg', 'photo_%d.jpg' % mid)
        elif mode == '3gp' and kind in ('vnote', 'video'):
            res = self.video_reply(cid, mid)
            if not res.startswith(b'200 '):
                raise ValueError(res.decode('utf-8', 'replace'))
            data = res.split(b'\n', 1)[1]
            stem = orig_name.rsplit('.', 1)[0]
            out_name = tg_safe_name(stem + '.3gp', 'video_%d.3gp' % mid)
        elif mode == 'mp3' and kind in ('voice', 'audio'):
            res = self.audio_reply(cid, mid, 'mp3')
            if not res.startswith(b'200 '):
                raise ValueError(res.decode('utf-8', 'replace'))
            data = res.split(b'\n', 1)[1]
            stem = orig_name.rsplit('.', 1)[0]
            out_name = tg_safe_name(stem + '.mp3', 'voice_%d.mp3' % mid)
        else:
            data = self.download(fid)
            out_name = tg_safe_name(orig_name, default_nm)

        if len(data) > TG_FILE_MAX:
            raise ValueError('файл слишком большой (%d КБ > лимит %d КБ)' % (len(data) // 1024, TG_FILE_MAX // 1024))
        while len(TG_DL_CACHE) >= 8:
            old = min(TG_DL_CACHE, key=lambda k: TG_DL_CACHE[k][0])
            del TG_DL_CACHE[old]
        TG_DL_CACHE[key] = [now, out_name, data]
        return out_name, data

    def file_get_reply(self, cid, mid, mode, offset, length):
        """TG FGET: кусок файла для потоковой записи на карту памяти: «200 total name\n» + chunk."""
        try:
            out_name, data = self._prepare_file(cid, mid, mode)
        except Exception as e:
            return ('ERR ' + str(e)[:200]).encode('utf-8')
        offset = max(0, offset)
        length = max(1, min(32000, length))
        chunk = data[offset:offset + length]
        return ('200 %d %s\n' % (len(data), out_name)).encode('utf-8') + chunk

    def send_file(self, cid, uid, mode, filename):
        """TG SENDFILE: загруженный частями файл -> sendDocument / sendPhoto / sendVoice."""
        import mimetypes
        import subprocess
        if self.hub and cid not in self.chats:
            self.sync()
        if cid not in self.chats:
            return 'ERR чат не разрешён'.encode('utf-8')
        up = TG_UPLOADS.pop(uid, None)
        if not up:
            return 'ERR файл не дошёл до шлюза'.encode('utf-8')
        raw = b''.join(up[1])
        if not raw:
            return 'ERR пустой файл'.encode('utf-8')
        fname = tg_safe_name(filename, 'file.bin')
        if mode == 'voice':
            p = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', 'pipe:0', '-ac', '1', '-ar', '48000',
                                '-c:a', 'libopus', '-b:a', '24k', '-f', 'ogg', 'pipe:1'],
                               input=raw, capture_output=True, timeout=120)
            if p.returncode != 0 or not p.stdout:
                return ('ERR ffmpeg: ' + p.stderr.decode('utf-8', 'replace')[-150:]).encode('utf-8')
            res = self.api_file('sendVoice', {'chat_id': cid}, 'voice', 'voice.ogg', p.stdout, 'audio/ogg')
            v = (res or {}).get('voice') or {}
            fid, secs = v.get('file_id'), v.get('duration', 0)
            label = '[голосовое %s]' % fname
            media = ['voice', fid, secs, fname, len(p.stdout)] if fid else None
        elif mode == 'photo':
            mime = mimetypes.guess_type(fname)[0] or 'image/jpeg'
            res = self.api_file('sendPhoto', {'chat_id': cid}, 'photo', fname, raw, mime)
            ps = (res or {}).get('photo') or []
            fid = ps[-1].get('file_id') if ps else None
            label = '[фото %s]' % fname
            media = ['photo', fid, 0, fname, len(raw), fid] if fid else None
        else:
            mime = mimetypes.guess_type(fname)[0] or 'application/octet-stream'
            res = self.api_file('sendDocument', {'chat_id': cid}, 'document', fname, raw, mime)
            d = (res or {}).get('document') or {}
            fid = d.get('file_id')
            label = '[файл %s (%d КБ)]' % (fname, (len(raw) + 1023) // 1024)
            media = ['doc', fid, 0, fname, len(raw)] if fid else None
        item = [int(time.time()), 'Я', tg_clean(label), 1, (res or {}).get('message_id', 0), media]
        with self.lock:
            c = self.chats[cid]
            c['msgs'].append(item)
            del c['msgs'][:-TG_KEEP]
            if not self.hub:
                self.save()
        if self.hub:
            self._hub_mut({'op': 'append', 'cid': cid, 'item': item})
        return b'OK'

    def send_voice(self, cid, uid, secs):
        """TG VOICE: собранная запись с телефона (AMR/WAV/3GP) -> OGG Opus -> sendVoice."""
        import subprocess
        if self.hub and cid not in self.chats:
            self.sync()
        if cid not in self.chats:
            return 'ERR чат не разрешён'.encode('utf-8')
        up = TG_UPLOADS.pop(uid, None)
        if not up:
            return 'ERR запись не дошла до шлюза'.encode('utf-8')
        raw = b''.join(up[1])
        p = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', 'pipe:0', '-ac', '1', '-ar', '48000',
                            '-c:a', 'libopus', '-b:a', '24k', '-f', 'ogg', 'pipe:1'],
                           input=raw, capture_output=True, timeout=120)
        if p.returncode != 0 or not p.stdout:
            return ('ERR ffmpeg: ' + p.stderr.decode('utf-8', 'replace')[-150:]).encode('utf-8')
        res = self.api_file('sendVoice', {'chat_id': cid, 'duration': str(secs)}, 'voice', 'voice.ogg',
                            p.stdout, 'audio/ogg')
        fid = (res or {}).get('voice', {}).get('file_id')
        item = [int(time.time()), 'Я', '[голосовое %d:%02d]' % (secs // 60, secs % 60), 1,
                (res or {}).get('message_id', 0), ['voice', fid, secs] if fid else None]
        with self.lock:
            c = self.chats[cid]
            c['msgs'].append(item)
            del c['msgs'][:-TG_KEEP]
            if not self.hub:
                self.save()
        if self.hub:
            self._hub_mut({'op': 'append', 'cid': cid, 'item': item})
        return b'OK'

    def api_file(self, method, fields, field, fname, data, mime):
        """Вызов Bot API с файлом (multipart/form-data)."""
        if self._api:
            d = dict(fields)
            d[field] = data
            return self._api(method, d)
        import json
        b = '----nokia' + os.urandom(8).hex()
        body = b''
        for k, v in fields.items():
            body += ('--%s\r\nContent-Disposition: form-data; name="%s"\r\n\r\n%s\r\n' % (b, k, v)).encode()
        body += ('--%s\r\nContent-Disposition: form-data; name="%s"; filename="%s"\r\nContent-Type: %s\r\n\r\n'
                 % (b, field, fname, mime)).encode() + data + ('\r\n--%s--\r\n' % b).encode()
        if self.hub:
            raw = self._hub_req('/api_file/' + method, data=body,
                                ctype='multipart/form-data; boundary=' + b, timeout=90)
            res = json.loads(raw.decode('utf-8'))
            if not res.get('ok'):
                raise RuntimeError(res.get('error', 'ошибка хаба'))
            return res['result']
        req = urllib.request.Request('https://api.telegram.org/bot%s/%s' % (self.token, method), data=body,
                                     headers={'Content-Type': 'multipart/form-data; boundary=' + b})
        with net_open(req, timeout=60) as r:
            res = json.loads(r.read().decode('utf-8'))
        if not res.get('ok'):
            raise RuntimeError(res.get('description', 'ошибка Bot API'))
        return res['result']

    def send_reply(self, cid, text):
        if self.hub and cid not in self.chats:
            self.sync()
        if cid not in self.chats:
            return 'ERR чат не разрешён - отправлять можно только разрешённым'.encode('utf-8')
        res = self.api('sendMessage', chat_id=cid, text=text)
        item = [int(time.time()), 'Я', tg_clean(text), 1, (res or {}).get('message_id', 0), None]
        with self.lock:
            c = self.chats.setdefault(cid, {'title': cid, 'msgs': [], 'unread': 0})
            c['msgs'].append(item)
            del c['msgs'][:-TG_KEEP]
            if not self.hub:
                self.save()
        if self.hub:
            self._hub_mut({'op': 'append', 'cid': cid, 'item': item})
        return b'OK'


TG = None


def tg_start():
    """Запустить бота: через общий хаб (tg_hub.conf) или локально (tg_bot.conf)."""
    global TG
    import threading
    try:
        parts = open(TG_HUB_CONF, encoding='utf-8').read().strip().split()
        if len(parts) >= 2:
            TG = TgBot('', hub=(parts[0], parts[1]))
            log('telegram hub', parts[0])
            try:
                TG.sync()
                if TG.me:
                    log('telegram hub bot @%s' % TG.me)
            except Exception as e:
                log('telegram hub initial sync', e)
            return
    except OSError:
        pass
    try:
        token = open(TG_CONF).read().strip().split()[0]
    except (OSError, IndexError):
        return
    TG = TgBot(token)
    threading.Thread(target=TG.poll_forever, daemon=True).start()


TG_HELP = ('ERR бот не настроен. В Telegram: @BotFather -> /newbot -> получить токен. '
           'На Pi: echo ТОКЕН > ~/.nokia_gw/tg_bot.conf; chmod 600 ~/.nokia_gw/tg_bot.conf; '
           'перезапустить шлюз. Потом написать боту в Telegram или добавить его в группу.')


def tg_command(cmd):
    if TG is None:
        return TG_HELP.encode('utf-8')
    parts = cmd.split(' ', 3)
    if parts[1] == 'CHATS':
        return TG.chats_reply()
    if parts[1] == 'READ' and len(parts) >= 3:
        return TG.read_reply(parts[2])
    if parts[1] == 'SEND' and len(parts) == 4 and parts[3].strip():
        return TG.send_reply(parts[2], parts[3])
    if parts[1] == 'IMG' and len(parts) >= 3:
        cid, mid = parts[2], parts[3] if len(parts) > 3 else ''
        return TG.img_reply(cid, int(mid))
    if parts[1] == 'VOICES' and len(parts) >= 3:
        return TG.voices_reply(parts[2])
    if parts[1] == 'AUDIO' and len(parts) >= 4:
        w = parts[3].split()
        return TG.audio_reply(parts[2], int(w[0]), w[1] if len(w) > 1 else 'mp3')
    if parts[1] == 'VIDEO' and len(parts) >= 4:
        return TG.video_reply(parts[2], int(parts[3].split()[0]))
    if parts[1] == 'VOICE' and len(parts) >= 4:
        w = parts[3].split()
        return TG.send_voice(parts[2], w[0], int(w[1]) if len(w) > 1 else 0)
    if parts[1] == 'FILES' and len(parts) >= 3:
        return TG.files_reply(parts[2])
    if parts[1] == 'FGET' and len(parts) >= 4:
        w = parts[3].split()
        if len(w) < 4:
            return b'ERR TG FGET cid mid mode offset len'
        return TG.file_get_reply(parts[2], int(w[0]), w[1], int(w[2]), int(w[3]))
    if parts[1] == 'SENDFILE' and len(parts) >= 4:
        w = parts[3].split(' ', 2)
        if len(w) < 3:
            return b'ERR TG SENDFILE cid uid mode filename'
        return TG.send_file(parts[2], w[0], w[1], w[2])
    if parts[1] == 'STRANGERS':
        return TG.strangers_reply()
    if parts[1] == 'ALLOW' and len(parts) >= 3:
        return TG.allow(parts[2])
    if parts[1] == 'BLOCK' and len(parts) >= 3:
        return TG.block(parts[2])
    return b'ERR TG: CHATS | READ id | SEND id text | STRANGERS | ALLOW id | BLOCK id'


def ssh_key_save(raw):
    """Только сохранить в файл: в authorized_keys человек добавляет сам (шлюз не раздаёт доступ)."""
    import base64
    parts = raw.decode('ascii', 'replace').split()
    try:
        blob = base64.b64decode(parts[1], validate=True)
    except Exception:
        blob = b''
    if len(parts) < 2 or parts[0] != 'ssh-ed25519' or blob[:15] != b'\x00\x00\x00\x0bssh-ed25519' \
            or len(blob) != 51:
        return 'ERR это не открытый ключ ssh-ed25519'.encode('utf-8')
    name = re.sub(r'[^A-Za-z0-9._@-]', '', parts[2] if len(parts) > 2 else '')[:40] or 'nokia'
    path = os.path.join(HOME, 'phone_ssh.pub')
    with open(path, 'w') as f:
        f.write('ssh-ed25519 %s %s\n' % (parts[1], name))
    log('ssh key saved', name)
    return ('OK ключ сохранён на Pi в %s\n\nЧтобы пускать телефон по SSH, выполни на Pi:\n'
            'cat %s >> ~/.ssh/authorized_keys' % (path, path)).encode('utf-8')


# ---------------------------------------------------------------- Antigravity / AI CLI чат

AGY_CONF = os.path.join(HOME, 'agy.conf')
AGY_STATE = os.path.join(HOME, 'agy_chats.json')
AGY_KEEP = 500
AGY_PAGE_BYTES = 16000
AGY_LOCK = None


def _agy_lock():
    global AGY_LOCK
    if AGY_LOCK is None:
        import threading
        AGY_LOCK = threading.Lock()
    return AGY_LOCK


def agy_conf():
    """Читает ~/.nokia_gw/agy.conf (или по умолчанию mode=mock для безопасного теста идеи).
    Формат строк:
      mode mock | cli | http
      cmd  agy -p {prompt}
      url  http://127.0.0.1:8765/chat
      proxy socks5h://127.0.0.1:1080   # прокси + удалённый DNS через CZ (socks-proxy); по умолч. из proxy.conf
      timeout 90
    """
    cfg = {'mode': os.environ.get('AGY_MODE', 'mock'), 'cmd': 'agy -p {prompt}',
           'url': 'http://127.0.0.1:8765/chat', 'proxy': '', 'timeout': 90,
           'stt_model': 'base', 'stt_lang': 'ru'}
    p = os.path.join(HOME, 'agy.conf')
    if os.path.exists(p):
        try:
            for line in open(p, encoding='utf-8'):
                s = line.split('#', 1)[0].strip()
                if not s:
                    continue
                k, _, v = s.partition(' ')
                k, v = k.strip().lower(), v.strip()
                if k in ('mode', 'cmd', 'url', 'proxy', 'stt_model', 'stt_lang') and v:
                    cfg[k] = v
                elif k == 'timeout' and v.isdigit():
                    cfg['timeout'] = max(10, min(300, int(v)))
        except OSError:
            pass
    # Если отдельный proxy не задан в agy.conf, подхватываем socks-proxy из ~/.nokia_gw/proxy.conf как socks5h://
    if not cfg['proxy']:
        nc = net_conf()
        if nc.get('proxy'):
            cfg['proxy'] = 'socks5h://%s:%d' % (nc['proxy'][0], nc['proxy'][1])
    return cfg


def agy_load():
    import json
    p = os.path.join(HOME, 'agy_chats.json')
    if os.path.exists(p):
        try:
            data = json.load(open(p, encoding='utf-8'))
            if isinstance(data, dict) and 'chats' in data:
                return data
        except Exception:
            pass
    return {'next': 2, 'chats': {'1': {'title': 'Основной чат', 'msgs': [
        [int(time.time()), 'Antigravity',
         'Привет! Это шлюз Antigravity для Nokia 3109c.\n'
         'Сейчас работает тестовый mock-режим (чтобы проверить идею без реального CLI).\n'
         'Напиши вопрос или команду /help, /status, /diag.']
    ]}}}


def agy_save(data):
    import json
    os.makedirs(HOME, mode=0o700, exist_ok=True)
    p = os.path.join(HOME, 'agy_chats.json')
    tmp = p + '.tmp'
    with open(tmp, 'w', encoding='utf-8') as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
    os.replace(tmp, p)


_AGY_REPL = {
    '\u2018': "'", '\u2019': "'", '\u201a': "'", '\u201b': "'",
    '\u201c': '"', '\u201d': '"', '\u201e': '"',
    '\u2013': '-', '\u2014': ' - ', '\u2212': '-', '\u2010': '-', '\u2011': '-',
    '\u2026': '...', '\u00a0': ' ', '\u2009': ' ', '\u200b': '', '\u202f': ' ', '\ufeff': '',
    '\u00d7': 'x', '\u2192': '->', '\u2190': '<-', '\u21d2': '=>', '\u2194': '<->',
    '\u2260': '!=', '\u2264': '<=', '\u2265': '>=', '\u2248': '~', '\u2261': '==',
    '\u2295': ' xor ', '\u221e': 'inf', '\u2022': '-', '\u25e6': '-', '\u25aa': '-',
    '\u00b7': '*', '\u2208': ' in ', '\u221a': 'sqrt', '\u2211': 'sum', '\u220f': 'prod',
    '\u2032': "'", '\u00b0': ' deg', '\u00bd': '1/2', '\u00bc': '1/4', '\u00be': '3/4',
    '\u2713': 'v', '\u2714': 'v', '\u2705': '[OK]', '\u2717': 'x', '\u274c': '[X]',
    '\u26a0': '[!]', '\u2500': '-', '\u2502': '|',
    'α': 'alpha', 'β': 'beta', 'γ': 'gamma', 'δ': 'delta', 'ε': 'eps',
    'θ': 'theta', 'λ': 'lambda', 'μ': 'mu', 'π': 'pi', 'ρ': 'rho', 'σ': 'sigma',
    'τ': 'tau', 'φ': 'phi', 'ω': 'omega', 'Δ': 'Delta', 'Σ': 'Sigma', 'Ω': 'Omega',
    'Θ': 'Theta', 'Π': 'Pi', 'Φ': 'Phi',
}


def _agy_norm_chars(s):
    """Заменяет символы вне шрифта Nokia 3109c (эмодзи, спецмаркеры, греч.) без квадратиков."""
    out = []
    for ch in s:
        if ch in _AGY_REPL:
            out.append(_AGY_REPL[ch])
        elif ch == '\t':
            out.append('  ')
        elif ord(ch) < 0x80 or 0xA0 <= ord(ch) <= 0xFF or 0x400 <= ord(ch) <= 0x4FF:
            out.append(ch)
        elif ord(ch) >= 0x1F000 or 0x2600 <= ord(ch) <= 0x27BF:
            # Эмодзи и пиктограммы - опускаем, чтобы не рисовались квадратики
            continue
        else:
            import unicodedata
            d = unicodedata.normalize('NFKD', ch)
            d = ''.join(c for c in d if ord(c) < 0x80)
            if d:
                out.append(d)
    return ''.join(out)


def _agy_tex(s):
    """Упрощённый LaTeX -> читаемый текст для 128x160."""
    s = s.strip()
    s = s.replace('\\\\', ' ; ').replace('\\,', ' ').replace('\\;', ' ').replace('\\ ', ' ')
    for _ in range(4):
        s2 = re.sub(r'\\frac\{([^{}]*)\}\{([^{}]*)\}', r'(\1)/(\2)', s)
        s2 = re.sub(r'\\sqrt\{([^{}]*)\}', r'sqrt(\1)', s2)
        s2 = re.sub(r'\\(?:text|mathrm|mathbf|mathit|mathcal|mathbb|operatorname|textbf|textit)\{([^{}]*)\}', r'\1', s2)
        s2 = re.sub(r'\^\{([^{}]*)\}', lambda m: '^' + (m.group(1) if len(m.group(1)) <= 1 else '(' + m.group(1) + ')'), s2)
        s2 = re.sub(r'_\{([^{}]*)\}', lambda m: '_' + (m.group(1) if len(m.group(1)) <= 1 else '(' + m.group(1) + ')'), s2)
        if s2 == s:
            break
        s = s2
    words = {
        'cdot': '*', 'times': 'x', 'le': '<=', 'leq': '<=', 'ge': '>=', 'geq': '>=',
        'ne': '!=', 'neq': '!=', 'approx': '~', 'to': '->', 'rightarrow': '->',
        'leftarrow': '<-', 'Rightarrow': '=>', 'infty': 'inf', 'pm': '+-',
        'log': 'log', 'ln': 'ln', 'sin': 'sin', 'cos': 'cos', 'tan': 'tan',
        'min': 'min', 'max': 'max', 'sum': 'sum ', 'prod': 'prod ', 'in': ' in ',
        'oplus': ' xor ', 'bmod': ' mod ', 'pmod': ' mod ', 'left': '', 'right': '',
        'ldots': '...', 'cdots': '...', 'alpha': 'alpha', 'beta': 'beta', 'gamma': 'gamma',
        'delta': 'delta', 'epsilon': 'eps', 'theta': 'theta', 'lambda': 'lambda', 'pi': 'pi',
        'sigma': 'sigma', 'omega': 'omega', 'Omega': 'Omega', 'Theta': 'Theta', 'Delta': 'Delta',
    }
    s = re.sub(r'\\([A-Za-z]+)', lambda m: words.get(m.group(1), m.group(1)), s)
    s = s.replace('{', '').replace('}', '')
    return re.sub(r'[ ]{2,}', ' ', _agy_norm_chars(s)).strip()


def _agy_inline(s):
    """Очистка встроенного Markdown (жирный, курсив, код, ссылки, формулы) для ReadView."""
    codes = []

    def keep(m):
        codes.append(m.group(2).strip() or m.group(2))
        return '\x00%d\x00' % (len(codes) - 1)

    s = re.sub(r'(`+)(.+?)\1', keep, s)
    # Формулы $...$ и $$...$$
    s = re.sub(r'\$\$([^$]+)\$\$', lambda m: ' ' + _agy_tex(m.group(1)) + ' ', s)
    s = re.sub(r'(?<!\\)\$([^$\n]+?)(?<!\\)\$', lambda m: _agy_tex(m.group(1)), s)
    # Картинки и ссылки
    s = re.sub(r'!\[([^\]]*)\]\([^)]*\)', lambda m: ('[рисунок: ' + m.group(1) + ']') if m.group(1).strip() else '', s)
    s = re.sub(r'\[([^\]]+)\]\((?:[^()]|\([^)]*\))*\)', r'\1', s)
    # HTML-теги (<br>, <b>, <code>, <a>)
    s = re.sub(r'<br\s*/?>', ' ', s, flags=re.I)
    s = re.sub(r'</?(?:b|strong|i|em|code|span|a|p|div|sub|sup)\b[^>]*>', '', s, flags=re.I)
    # Жирный / курсив / зачёркнутый (многопроходно для вложенных ***...***)
    s = re.sub(r'\*\*\*(?!\s)(.+?)(?<!\s)\*\*\*', r'\1', s)
    s = re.sub(r'\*\*(?!\s)(.+?)(?<!\s)\*\*', r'\1', s)
    s = re.sub(r'(?<![\w\\])__(?!\s)(.+?)(?<!\s)__(?!\w)', r'\1', s)
    s = re.sub(r'(?<![\w*\\])\*(?!\s)([^*\n]+?)(?<!\s)\*(?![\w*])', r'\1', s)
    s = re.sub(r'(?<![\w\\])_(?!\s)([^_\n]+?)(?<!\s)_(?!\w)', r'\1', s)
    s = re.sub(r'~~(?!\s)(.+?)(?<!\s)~~', r'\1', s)
    # Остаточные одиночные маркеры ** (если перенос строки разорвал пару)
    s = s.replace('**', '')
    # Экранирование Markdown \* \_ \# \` \[ \]
    s = re.sub(r'\\([\\`*_{}\[\]()#+\-.!|])', r'\1', s)
    # Возвращаем inline-код
    s = re.sub(r'\x00(\d+)\x00', lambda m: codes[int(m.group(1))], s)
    s = _agy_norm_chars(s)
    return re.sub(r'[ ]{2,}', ' ', s).strip()


def _agy_format_table(rows):
    """Таблица Markdown -> компактный !diag table (если <= 3 узких колонок) или аккуратный список."""
    if not rows:
        return []
    ncols = max(len(r) for r in rows)
    max_cell = max((len(c) for r in rows for c in r), default=0)
    if 2 <= ncols <= 3 and len(rows) <= 10 and max_cell <= 18:
        out = ['!diag table Таблица']
        for r in rows:
            cells = [c.replace('|', '/') for c in (r + [''] * ncols)[:ncols]]
            out.append('|'.join(cells))
        out.append('!end')
        return out
    # Широкая таблица -> читаемые пункты списка «Заголовок: значение»
    hdr = rows[0]
    out = []
    for r in rows[1:]:
        parts = []
        for idx, cell in enumerate(r):
            if not cell:
                continue
            h = hdr[idx] if idx < len(hdr) and hdr[idx] else ''
            parts.append((h + ': ' + cell) if (h and idx > 0) else cell)
        if parts:
            out.append('- ' + '; '.join(parts))
    return out


def agy_clean_md(text, max_len=0):
    """Полная конвертация Markdown/LaTeX/таблиц/эмодзи ответа ИИ в чистый формат ReadView."""
    text = re.sub(r'\x1b\[[0-9;?]*[A-Za-z]', '', text or '')
    text = text.replace('\r\n', '\n').replace('\r', '\n').strip()
    if not text:
        return '(пустой ответ)'

    lines = text.split('\n')
    out = []
    i, n = 0, len(lines)
    in_code = False
    fence_ch = '`'
    fence_n = 3
    in_diag = False
    tbl_sep = re.compile(r'^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$')

    while i < n:
        raw = lines[i]
        s = raw.strip()

        # Внутри !diag ... !end оставляем как есть
        if in_diag:
            out.append(_agy_norm_chars(raw.rstrip()))
            if s == '!end':
                in_diag = False
            i += 1
            continue
        if not in_code and s.startswith('!diag '):
            in_diag = True
            out.append(_agy_norm_chars(s))
            i += 1
            continue

        # Блоки кода ``` / ~~~
        fm = re.match(r'^(\s*)(`{3,}|~{3,})', raw)
        if not in_code and fm:
            in_code = True
            fence_ch = fm.group(2)[0]
            fence_n = len(fm.group(2))
            out.append('```')
            i += 1
            continue
        if in_code:
            if re.match(r'^\s*' + re.escape(fence_ch) + '{%d,}\\s*$' % fence_n, raw):
                in_code = False
                out.append('```')
            else:
                # Сокращаем отступы вдвое, чтобы код влезал в 128px экран
                lead = len(raw) - len(raw.lstrip(' '))
                out.append(' ' * (lead // 2) + _agy_norm_chars(raw.strip(' ').rstrip()))
            i += 1
            continue

        # Многострочные формулы $$ ... $$
        if s == '$$':
            eq = []
            i += 1
            while i < n and lines[i].strip() != '$$':
                eq.append(lines[i])
                i += 1
            i += 1
            eq_txt = _agy_tex(' '.join(eq))
            if eq_txt:
                out += ['', '```', eq_txt, '```', '']
            continue

        if not s:
            if out and out[-1] != '':
                out.append('')
            i += 1
            continue

        # Горизонтальные разделители --- / *** / ___
        if re.match(r'^([-*_])(\s*\1){2,}$', s):
            if out and out[-1] != '':
                out.append('')
            i += 1
            continue

        # Заголовки любого уровня (# .. ######) -> ### (чтобы не путать с шапкой ## Antigravity, HH:MM)
        hm = re.match(r'^#{1,6}\s+(.*?)\s*#*\s*$', s)
        if hm:
            t = _agy_inline(hm.group(1))
            if t:
                if out and out[-1] != '':
                    out.append('')
                out.append('### ' + t)
            i += 1
            continue

        # Markdown-таблицы
        if '|' in s and i + 1 < n and tbl_sep.match(lines[i + 1]):
            trows = []
            raw_rows = [s]
            i += 2
            while i < n and '|' in lines[i] and lines[i].strip():
                raw_rows.append(lines[i].strip())
                i += 1
            for rr in raw_rows:
                rr = rr.strip()
                if rr.startswith('|'):
                    rr = rr[1:]
                if rr.endswith('|') and not rr.endswith('\\|'):
                    rr = rr[:-1]
                trows.append([_agy_inline(c.replace('\\|', '|')) for c in re.split(r'(?<!\\)\|', rr)])
            if out and out[-1] != '':
                out.append('')
            out.extend(_agy_format_table(trows))
            out.append('')
            continue

        # Цитаты > ...
        if s.startswith('>'):
            qt = _agy_inline(re.sub(r'^>+\s*', '', s))
            if qt:
                out.append('> ' + qt)
            i += 1
            continue

        # Маркированные и нумерованные списки (*, +, -, •, 1., 2))
        lm = re.match(r'^(\s*)(?:[-*+\u2022\u25e6\u25aa]|(\d{1,3}[.)]))\s+(.*)$', raw)
        if lm:
            num = lm.group(2) or ''
            body = lm.group(3)
            # Чекбоксы [x] / [ ]
            body = re.sub(r'^\[[xX]\]\s+', '[v] ', body)
            body = re.sub(r'^\[ \]\s+', '[ ] ', body)
            body = _agy_inline(body)
            if body:
                out.append('- ' + (num + ' ' if num else '') + body)
            i += 1
            continue

        # Обычная строка текста
        clean = _agy_inline(s)
        if clean:
            out.append(clean)
        i += 1

    # Гарантируем закрытый забор кода (иначе ReadView пометит остаток чата как код)
    if in_code:
        out.append('```')
    while out and out[-1] == '':
        out.pop()
    res = '\n'.join(out).strip()
    if max_len and len(res) > max_len:
        res = res[:max_len].rstrip()
        if sum(1 for ln in res.split('\n') if ln.strip() == '```') % 2 == 1:
            res += '\n```'
        res += '\n\n[ответ обрезан]'
    return res or '(пустой ответ)'


def agy_mock_reply(prompt, history):
    """Интерактивный mock-ответчик, имитирующий Antigravity CLI на стороне шлюза."""
    low = prompt.strip().lower()
    turns = sum(1 for m in history if m[1] == 'Я')
    if low in ('/help', 'помощь', 'help'):
        return ('Команды mock-бэкенда Antigravity:\n'
                '- /status — режим шлюза и число сообщений\n'
                '- /diag — прислать векторную диаграмму прямо в чат\n'
                '- /code — пример короткого кода Java/C\n'
                '- любой вопрос — осмысленный тестовый ответ с учётом контекста.')
    if low.startswith('/status'):
        return ('Статус Antigravity Gateway:\n'
                '- Бэкенд: mock (эмуляция agy CLI)\n'
                '- Канал: Noise_IK_25519_ChaChaPoly + zlib\n'
                '- Сообщений от тебя в этом чате: %d\n'
                '- Для боевого CLI создай ~/.nokia_gw/agy.conf с «mode cli» или «mode http».' % turns)
    if low.startswith('/diag'):
        return ('Вот как проходит твой запрос до Antigravity:\n\n'
                '!diag flow Цепочка Nokia -> Antigravity\n'
                'Nokia 3109c (NokiaChat)\n'
                'Noise IK + zlib (TCP 22022)\n'
                'Шлюз noise_gw.py (Pi / ПК)\n'
                'agy CLI / mock-бэкенд\n'
                '!end\n\n'
                'Векторные схемы работают прямо внутри ответов чата!')
    if low.startswith('/code'):
        return ('Пример целочисленного lerp для J2ME (без float):\n\n'
                '```\nint lerp(int a, int b, int t8) {\n'
                '    return a + (((b - a) * t8) >> 8);\n'
                '}\n```\n\n'
                'Без деления и без выделения памяти.')
    if any(k in low for k in ('нейро', 'матем', 'производ', 'интеграл', 'ai', 'llm')):
        return ('[mock Antigravity] Хорошая тема! Коротко по запросу «%s»:\n'
                '- Производная показывает мгновенную скорость изменения.\n'
                '- В нейросетях градиент по правилу цепочки подсказывает, как сдвинуть веса.\n'
                'Полный разбор со схемами теперь есть в Справочнике -> «Математика и нейросети».' % prompt[:60])
    if any(k in low for k in ('привет', 'hello', 'hi', 'здрав')):
        return ('Привет! Связь через зашифрованный шлюз работает отлично.\n'
                'Это mock-агент Antigravity (ход #%d). Можешь спросить про код, '
                'попробовать /diag или переключить agy.conf на настоящий agy CLI.' % turns)
    return ('[mock Antigravity | ход #%d]\n'
            'Принял запрос (%d симв.): «%s».\n\n'
            'Канал Nokia -> Noise IK -> шлюз -> CLI-обёртка проверен. '
            'Когда подключишь реальный `agy` CLI (в agy.conf: mode cli / mode http), '
            'сюда пойдёт живой ответ агента.' % (turns, len(prompt), prompt[:120]))


def agy_ask_backend(prompt, history, cfg, conv=None):
    """Вызов выбранного бэкенда: mock, cli (subprocess) или http (JSON POST на ПК).
    Возвращает (сырой текст ответа без обрезки, id разговора agy или None),
    чтобы .md/.spb экспорт сохранял весь Markdown, а следующий SEND продолжал тот же разговор."""
    mode = cfg['mode']
    if mode == 'mock':
        return agy_mock_reply(prompt, history), None
    if _agy_is_agy(cfg):
        return agy_ask_agy(prompt, history, cfg, conv)
    if mode == 'cli':
        import shlex
        import subprocess
        # Собираем контекст последних 10 реплик (до 1200 симв. каждая, суммарно до 10 000 симв.)
        ctx_parts = []
        budget = 10000
        for m in reversed(history[-10:]):
            piece = '%s: %s' % (m[1], m[2][:1200])
            if ctx_parts and len(piece) > budget:
                break
            ctx_parts.append(piece)
            budget -= len(piece)
        ctx_parts.reverse()
        ctx = '\n\n'.join(ctx_parts)
        full_prompt = (ctx + '\n\nЯ: ' + prompt).strip() if ctx else prompt
        env = dict(os.environ)
        if cfg.get('proxy'):
            # socks5h:// отправляет и трафик, и DNS-запросы через удалённый сервер (socks-proxy / CZ)
            px = cfg['proxy']
            env['ALL_PROXY'] = px
            env['all_proxy'] = px
            env['HTTPS_PROXY'] = px
            env['https_proxy'] = px
            env['HTTP_PROXY'] = px
            env['http_proxy'] = px
        tpl = cfg['cmd']
        if '{prompt}' in tpl:
            argv = [a.replace('{prompt}', full_prompt) for a in shlex.split(tpl)]
            res = subprocess.run(argv, capture_output=True, text=True, timeout=cfg['timeout'], env=env)
        else:
            argv = shlex.split(tpl)
            res = subprocess.run(argv, input=full_prompt, capture_output=True, text=True, timeout=cfg['timeout'], env=env)
        out = re.sub(r'\x1b\[[0-9;?]*[A-Za-z]', '', (res.stdout or '')).strip()
        if not out and res.stderr:
            out = 'CLI stderr: ' + res.stderr.strip()[:500]
        return out or '(пустой ответ)', None
    if mode == 'http':
        import json
        payload = json.dumps({
            'prompt': prompt,
            'history': [{'role': 'user' if m[1] == 'Я' else 'assistant', 'text': m[2]} for m in history[-12:]]
        }).encode('utf-8')
        req = urllib.request.Request(cfg['url'], data=payload,
                                     headers={'Content-Type': 'application/json'})
        with urllib.request.urlopen(req, timeout=cfg['timeout']) as r:
            body = json.loads(r.read().decode('utf-8'))
        raw = body.get('reply') or body.get('text') or str(body)
        return re.sub(r'\x1b\[[0-9;?]*[A-Za-z]', '', raw).strip() or '(пустой ответ)', None
    return 'ERR неизвестный режим agy.conf: ' + mode, None


def _agy_is_agy(cfg):
    # shortcut: узнаём agy CLI по имени в cmd (agy.conf: cmd ...run_agy_cz.sh -p {prompt}); для другого CLI - старый путь
    return cfg['mode'] == 'cli' and 'agy' in cfg['cmd'] and '{prompt}' in cfg['cmd']


def _agy_context_prompt(prompt, history):
    """Последние 10 реплик (до 1200 симв. каждая, суммарно до 10 000) + вопрос - для первого хода разговора."""
    ctx_parts = []
    budget = 10000
    for m in reversed(history[-10:]):
        piece = '%s: %s' % (m[1], m[2][:1200])
        if ctx_parts and len(piece) > budget:
            break
        ctx_parts.append(piece)
        budget -= len(piece)
    ctx_parts.reverse()
    ctx = '\n\n'.join(ctx_parts)
    return (ctx + '\n\nЯ: ' + prompt).strip() if ctx else prompt


def agy_ask_agy(prompt, history, cfg, conv=None):
    """agy CLI с сохранением разговора: первый ход создаёт разговор (история чата идёт в промпт),
    дальше --conversation <id> и только новый вопрос - agy сам помнит контекст."""
    import json
    import shlex
    import subprocess
    env = dict(os.environ)
    if cfg.get('proxy'):
        for k in ('ALL_PROXY', 'all_proxy', 'HTTPS_PROXY', 'https_proxy', 'HTTP_PROXY', 'http_proxy'):
            env[k] = cfg['proxy']

    def run(text, cid):
        argv = [a.replace('{prompt}', text) for a in shlex.split(cfg['cmd'])] + ['--output-format', 'json']
        if cid:
            argv += ['--conversation', cid]
        res = subprocess.run(argv, capture_output=True, text=True, timeout=cfg['timeout'], env=env)
        try:
            return json.loads(res.stdout.strip().splitlines()[-1]), res
        except (ValueError, IndexError):
            return None, res

    body, res = run(prompt if conv else _agy_context_prompt(prompt, history), conv)
    if conv and body and body.get('status') != 'SUCCESS' and 'not found' in (body.get('error') or ''):
        # разговор удалён в agy (conversations clean) - начинаем новый с историей чата
        conv = None
        body, res = run(_agy_context_prompt(prompt, history), None)
    if body is None:
        out = re.sub(r'\x1b\[[0-9;?]*[A-Za-z]', '', (res.stdout or '')).strip()
        if not out and res.stderr:
            out = 'CLI stderr: ' + res.stderr.strip()[:500]
        return out or '(пустой ответ)', conv
    if body.get('status') != 'SUCCESS':
        return 'Ошибка agy: ' + (body.get('error') or body.get('status') or '?')[:500], conv
    return (body.get('response') or '').strip() or '(пустой ответ)', body.get('conversation_id') or conv


def agy_transcribe(raw_audio, cfg):
    """Офлайн-расшифровка голосового промпта (AMR/WAV/MP3 -> WAV 16кГц моно -> faster-whisper)."""
    import subprocess
    import tempfile
    fd_in, src = tempfile.mkstemp(prefix='agy_in_', suffix='.amr')
    os.write(fd_in, raw_audio)
    os.close(fd_in)
    fd_wav, wav = tempfile.mkstemp(prefix='agy_wav_', suffix='.wav')
    os.close(fd_wav)
    try:
        p = subprocess.run(
            ['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', src,
             '-ac', '1', '-ar', '16000', '-c:a', 'pcm_s16le', '-y', wav],
            capture_output=True, timeout=60,
        )
        if p.returncode != 0 or os.path.getsize(wav) < 100:
            raise RuntimeError('ffmpeg: ' + p.stderr.decode('utf-8', 'replace')[-150:])
        base_dir = os.path.dirname(os.path.abspath(__file__))
        venv_py = os.path.join(base_dir, 'stt_venv', 'bin', 'python')
        stt_script = os.path.join(base_dir, 'stt', 'stt_whisper.py')
        if os.path.exists(venv_py) and os.path.exists(stt_script):
            r = subprocess.run(
                [venv_py, stt_script, wav, cfg.get('stt_model', 'base'), cfg.get('stt_lang', 'ru')],
                capture_output=True, text=True, timeout=90,
            )
            if r.returncode != 0:
                raise RuntimeError('whisper: ' + (r.stderr or '').strip()[-200:])
            txt = (r.stdout or '').strip()
            if not txt:
                raise RuntimeError('речь не распознана (пустая запись или тишина)')
            return txt
        raise RuntimeError('STT не установлен (нет ~/nokia_gw/stt_venv)')
    finally:
        for fp in (src, wav):
            try:
                os.remove(fp)
            except OSError:
                pass


def _agy_split_chunks(text, max_bytes):
    """Безопасно делит длинный текст в разметке ReadView на части <= max_bytes (UTF-8),
    не разрывая !diag..!end и аккуратно закрывая/открывая блоки кода ```."""
    if len(text.encode('utf-8')) <= max_bytes:
        return [text]
    lines = text.split('\n')
    parts = []
    cur = []
    cur_b = 0
    in_code = False
    in_diag = False
    for ln in lines:
        s = ln.strip()
        lb = len((ln + '\n').encode('utf-8'))
        if cur and not in_diag and cur_b + lb > max_bytes:
            if in_code:
                cur.append('```')
            parts.append('\n'.join(cur).strip())
            cur = ['```'] if in_code else []
            cur_b = 4 if in_code else 0
        cur.append(ln)
        cur_b += lb
        if not in_code and s.startswith('!diag '):
            in_diag = True
        elif in_diag and s == '!end':
            in_diag = False
        elif not in_diag and s == '```':
            in_code = not in_code
    if cur:
        if in_code:
            cur.append('```')
        parts.append('\n'.join(cur).strip())
    return [p for p in parts if p] or [text]


def _agy_safe_slug(title, prefix):
    """Короткое безопасное латинское/кириллическое имя файла для Nokia S40."""
    t = re.sub(r'[\\/:*?"<>|\r\n\t]+', '_', (title or '').strip())
    t = re.sub(r'\s+', '_', t).strip('._')
    if len(t) > 28:
        t = t[:28].rstrip('._')
    return (prefix + '_' + t) if t else prefix


def agy_format_chat(cid, c, page=1):
    """Постраничная выдача ВСЕЙ истории диалога (новые сверху) без риска OOM на Nokia 3109c."""
    blocks = []
    for ts, who, text in reversed(c['msgs']):
        tstr = time.strftime('%d.%m %H:%M', time.localtime(ts))
        body = agy_clean_md(text, max_len=0) if who != 'Я' else _agy_norm_chars(text)
        hdr = '## %s, %s' % (who, tstr)
        chunks = _agy_split_chunks(body, AGY_PAGE_BYTES - 1500)
        if len(chunks) == 1:
            blocks.append(hdr + '\n' + chunks[0])
        else:
            for idx, ch in enumerate(chunks, 1):
                blocks.append('%s (ч.%d/%d)\n%s' % (hdr, idx, len(chunks), ch))
    pages = []
    cur = []
    cur_b = 0
    for blk in blocks:
        bb = len((blk + '\n\n').encode('utf-8'))
        if cur and cur_b + bb > AGY_PAGE_BYTES:
            pages.append('\n\n'.join(cur))
            cur = []
            cur_b = 0
        cur.append(blk)
        cur_b += bb
    if cur:
        pages.append('\n\n'.join(cur))
    if not pages:
        pages = ['(диалог пуст)']
    total = len(pages)
    page = max(1, min(total, int(page)))
    head = '200 %d/%d %s' % (page, total, c['title'])
    return (head + '\n' + pages[page - 1] + '\n').encode('utf-8')


def agy_build_md(cid, c):
    """Полный экспорт диалога в чистый Markdown (хронологически) для переноса в другую сессию."""
    out = [
        '# ' + c['title'],
        '<!-- Экспорт диалога Antigravity (NokiaChat) от %s, сообщений: %d -->' % (
            time.strftime('%Y-%m-%d %H:%M'), len(c['msgs'])),
        '',
    ]
    for ts, who, text in c['msgs']:
        tstr = time.strftime('%Y-%m-%d %H:%M', time.localtime(ts))
        out.append('## %s (%s)' % (who, tstr))
        out.append('')
        out.append((text or '').rstrip())
        out.append('')
    fname = _agy_safe_slug(c['title'], 'agy_' + str(cid)) + '.md'
    return fname, '\n'.join(out).encode('utf-8')


def agy_build_spb(cid, c):
    """Сборка всего диалога в нативную книгу Справочника (SPRAVBOOK 1, .spb) по главам."""
    msgs = c['msgs']
    # Группируем хронологически: каждая пара «вопрос Я + ответ(ы) Antigravity» = глава
    raw_chapters = []
    i = 0
    q_num = 0
    while i < len(msgs):
        ts, who, text = msgs[i]
        if who == 'Я':
            q_num += 1
            tstr = time.strftime('%d.%m %H:%M', time.localtime(ts))
            q_clean = _agy_norm_chars(text).strip()
            q_title = re.sub(r'\s+', ' ', q_clean).strip()
            if len(q_title) > 40:
                q_title = q_title[:37].rstrip() + '...'
            ch_title = '%d. %s' % (q_num, q_title or ('Вопрос ' + tstr))
            parts = ['# ' + ch_title, '', '## Я (%s)' % tstr, q_clean]
            i += 1
            while i < len(msgs) and msgs[i][1] != 'Я':
                ts2, who2, txt2 = msgs[i]
                tstr2 = time.strftime('%d.%m %H:%M', time.localtime(ts2))
                parts.extend(['', '## %s (%s)' % (who2, tstr2), agy_clean_md(txt2, max_len=0)])
                i += 1
            raw_chapters.append((ch_title, '\n'.join(parts).strip()))
        else:
            tstr = time.strftime('%d.%m %H:%M', time.localtime(ts))
            ch_title = '%s (%s)' % (who, tstr)
            body = '# %s\n\n%s' % (ch_title, agy_clean_md(text, max_len=0))
            raw_chapters.append((ch_title, body))
            i += 1

    # Делим слишком длинные главы на части <= 22 КБ (оптимально для ОЗУ Nokia 3109c)
    chapters = []
    for title, body in raw_chapters:
        title_s = _agy_norm_chars(title).replace('|', '/').replace('\n', ' ').strip() or 'Глава'
        chunks = _agy_split_chunks(body, 22000)
        if len(chunks) == 1:
            chapters.append((title_s, chunks[0] + '\n'))
        else:
            for idx, ch in enumerate(chunks, 1):
                sub_t = '%s (ч.%d/%d)' % (title_s, idx, len(chunks))
                chapters.append((sub_t, ch + '\n'))

    if not chapters:
        chapters = [('Пустой диалог', '# Пустой диалог\n\nСообщений пока нет.\n')]

    book_title = _agy_norm_chars(c['title']).replace('|', '/').replace('\n', ' ').strip() or ('Диалог #' + str(cid))
    about = 'Antigravity, %s (%d сообщ.)' % (time.strftime('%Y-%m-%d'), len(msgs))
    hdr = ['SPRAVBOOK 1', 'T|' + book_title, 'A|' + about, 'S|Диалог']
    body_chunks = []
    off = 0
    for ch_title, ch_text in chapters:
        b = ch_text.encode('utf-8')
        hdr.append('C|%d|%d|%s' % (off, len(b), ch_title))
        body_chunks.append(b)
        off += len(b)
    hdr.append('END')
    data = ('\n'.join(hdr) + '\n').encode('utf-8') + b''.join(body_chunks)
    fname = _agy_safe_slug(c['title'], 'agy_' + str(cid)) + '.spb'
    return fname, data


_AGY_EXT = {
    'python': 'py', 'py': 'py', 'java': 'java', 'c': 'c', 'cpp': 'cpp', 'c++': 'cpp',
    'h': 'h', 'sh': 'sh', 'bash': 'sh', 'js': 'js', 'javascript': 'js', 'ts': 'ts',
    'rust': 'rs', 'rs': 'rs', 'go': 'go', 'sql': 'sql', 'html': 'html', 'css': 'css',
    'json': 'json', 'xml': 'xml', 'yaml': 'yml', 'yml': 'yml', 'md': 'md', 'asm': 'asm',
}


def agy_extract_codes(c):
    """Извлекает блоки кода ```lang ... ``` из истории чата (новые сверху)."""
    found = []
    for ts, who, text in reversed(c['msgs']):
        if who == 'Я':
            continue
        blocks = list(re.finditer(r'```([A-Za-z0-9_+#.-]*)\s*\n(.*?)```', text or '', flags=re.S))
        for m in reversed(blocks):
            lang = (m.group(1) or '').strip().lower()
            code = m.group(2).replace('\r\n', '\n').rstrip() + '\n'
            if not code.strip():
                continue
            ext = _AGY_EXT.get(lang, 'txt')
            idx = len(found) + 1
            fname = 'code_%d.%s' % (idx, ext)
            first_ln = next((ln.strip() for ln in code.splitlines() if ln.strip()), '(код)')[:36]
            found.append((idx, lang or 'txt', fname, first_ln, code.encode('utf-8')))
    return found


def agy_import_md(raw_bytes, fname):
    """Импортирует .md/.txt файл: разбирает наш формат «## Я / ## Antigravity» или создаёт стартовый контекст."""
    txt = raw_bytes[:524288].decode('utf-8', 'replace').replace('\r\n', '\n').strip()
    now = int(time.time())
    title = re.sub(r'\.(md|txt)$', '', fname, flags=re.I).strip()[:32] or 'Импорт'
    # Пробуем вытащить заголовок # ...
    tm = re.match(r'^#\s+(.+)$', txt.splitlines()[0].strip()) if txt else None
    if tm:
        title = tm.group(1).strip()[:32]
    # Пробуем разобрать экспортированные реплики ## Я (...) / ## Antigravity (...)
    sec_re = re.compile(r'^##\s+(Я|Antigravity|User|Assistant)(?:\s*\([^)]*\))?\s*$', re.M)
    matches = list(sec_re.finditer(txt))
    msgs = []
    if matches:
        for idx, m in enumerate(matches):
            who = 'Я' if m.group(1) in ('Я', 'User') else 'Antigravity'
            start = m.end()
            end = matches[idx + 1].start() if idx + 1 < len(matches) else len(txt)
            body = txt[start:end].strip()
            if body:
                msgs.append([now, who, body])
    if not msgs:
        msgs = [
            [now, 'Я', '[импорт %s]\n%s' % (fname, txt)],
            [now, 'Antigravity', 'Контекст из «%s» загружен (%d симв.). Задавай вопрос по этому материалу.' % (fname, len(txt))],
        ]
    return title, msgs


def agy_command(cmd):
    cfg = agy_conf()
    parts = cmd.split(' ', 3)
    sub = parts[1] if len(parts) > 1 else ''
    with _agy_lock():
        data = agy_load()
        chats = data['chats']
        if sub == 'STATUS':
            return ('OK mode=%s chats=%d timeout=%ds keep=%d' % (cfg['mode'], len(chats), cfg['timeout'], AGY_KEEP)).encode('utf-8')
        if sub == 'CHATS':
            out = ['OK (%s)' % cfg['mode']]
            for cid, c in sorted(chats.items(), key=lambda kv: int(kv[0]) if kv[0].isdigit() else 0):
                last = c['msgs'][-1][2].replace('\n', ' ')[:45] if c['msgs'] else '(пусто)'
                out.append('%s|%d|%s|%s' % (cid, len(c['msgs']), c['title'], last))
            return '\n'.join(out).encode('utf-8')
        if sub == 'NEW':
            nid = str(data.get('next', len(chats) + 1))
            data['next'] = int(nid) + 1
            title = cmd.split(' ', 2)[2].strip()[:32] if len(parts) >= 3 and cmd.split(' ', 2)[2].strip() else ('Диалог #' + nid)
            chats[nid] = {'title': title, 'msgs': [[int(time.time()), 'Antigravity',
                          'Новый диалог «%s» (%s). Напиши сообщение.' % (title, cfg['mode'])]]}
            agy_save(data)
            return ('OK %s %s' % (nid, title)).encode('utf-8')
        if sub == 'READ' and len(parts) >= 3:
            w = cmd.split()
            cid = w[2].strip()
            page = int(w[3]) if len(w) >= 4 and w[3].isdigit() else 1
            if cid not in chats:
                return b'ERR chat not found'
            return agy_format_chat(cid, chats[cid], page)
        if sub == 'CODES' and len(parts) >= 3:
            cid = parts[2].strip()
            if cid not in chats:
                return b'ERR chat not found'
            codes = agy_extract_codes(chats[cid])
            out = ['OK']
            for idx, lang, fn, prev, cb in codes[:30]:
                out.append('%d|%d|%s|%s' % (idx, len(cb), fn, prev.replace('|', '/')))
            return '\n'.join(out).encode('utf-8')
        if sub == 'FGET' and len(parts) >= 4:
            # AGY FGET <id> <spb|md|code:N> <offset> <size>
            w = cmd.split()
            if len(w) < 6:
                return b'ERR AGY FGET id fmt off size'
            cid, fmt = w[2], w[3].lower()
            off, sz = max(0, int(w[4])), max(1024, min(65536, int(w[5])))
            if cid not in chats:
                return b'ERR chat not found'
            if fmt == 'spb':
                fname, blob = agy_build_spb(cid, chats[cid])
            elif fmt == 'md':
                fname, blob = agy_build_md(cid, chats[cid])
            elif fmt.startswith('code:'):
                cidx = int(fmt.split(':', 1)[1]) if fmt.split(':', 1)[1].isdigit() else 0
                codes = agy_extract_codes(chats[cid])
                hit = next((x for x in codes if x[0] == cidx), None)
                if not hit:
                    return b'ERR code block not found'
                fname, blob = hit[2], hit[4]
            else:
                return b'ERR unknown format (spb|md|code:N)'
            chunk = blob[off:off + sz]
            return ('200 %d %s\n' % (len(blob), fname)).encode('utf-8') + chunk
        if sub == 'IMPORT' and len(parts) >= 3:
            # AGY IMPORT <uid> <fname>
            w = cmd.split(' ', 3)
            uid = w[2].strip()
            fname = w[3].strip() if len(w) >= 4 else 'import.md'
            up = TG_UPLOADS.pop(uid, None)
            if not up:
                return 'ERR файл не дошёл до шлюза'.encode('utf-8')
            raw_file = b''.join(up[1])
            if not raw_file:
                return 'ERR пустой файл'.encode('utf-8')
            title, msgs = agy_import_md(raw_file, tg_safe_name(fname, 'import.md'))
            nid = str(data.get('next', len(chats) + 1))
            data['next'] = int(nid) + 1
            chats[nid] = {'title': title, 'msgs': msgs}
            agy_save(data)
            return ('OK %s %s' % (nid, title)).encode('utf-8')
        if sub == 'CLEAR' and len(parts) >= 3:
            cid = parts[2].strip()
            if cid not in chats:
                return b'ERR chat not found'
            chats[cid]['msgs'] = [[int(time.time()), 'Antigravity', 'История очищена. Можно начинать заново.']]
            chats[cid].pop('agy_conv', None)  # следующий SEND начнёт новый разговор в agy
            agy_save(data)
            return agy_format_chat(cid, chats[cid], 1)
        if sub == 'SEND' and len(parts) >= 4 and parts[3].strip():
            cid = parts[2].strip()
            prompt = parts[3].strip()
            c = chats.setdefault(cid, {'title': 'Диалог #' + cid, 'msgs': []})
            c['msgs'].append([int(time.time()), 'Я', prompt])
            hist = list(c['msgs'])
            agy_save(data)
        elif sub == 'VOICE' and len(parts) >= 4:
            cid = parts[2].strip()
            w = parts[3].split()
            uid = w[0]
            secs = int(w[1]) if len(w) > 1 and w[1].isdigit() else 0
            up = TG_UPLOADS.pop(uid, None)
            if not up:
                return 'ERR запись не дошла до шлюза'.encode('utf-8')
            raw_audio = b''.join(up[1])
            if not raw_audio:
                return 'ERR пустая запись'.encode('utf-8')
            c = chats.setdefault(cid, {'title': 'Диалог #' + cid, 'msgs': []})
            hist = list(c['msgs'])
            prompt = None
        elif sub == 'FILE' and len(parts) >= 4:
            cid = parts[2].strip()
            w = parts[3].split(' ', 1)
            uid = w[0]
            fname = w[1].strip() if len(w) > 1 else 'file.txt'
            up = TG_UPLOADS.pop(uid, None)
            if not up:
                return 'ERR файл не дошёл до шлюза'.encode('utf-8')
            raw_file = b''.join(up[1])
            if not raw_file:
                return 'ERR пустой файл'.encode('utf-8')
            txt = raw_file[:24000].decode('utf-8', 'replace').strip()
            prompt = 'Файл «%s»:\n```\n%s\n```' % (tg_safe_name(fname, 'file.txt'), txt)
            c = chats.setdefault(cid, {'title': 'Диалог #' + cid, 'msgs': []})
            c['msgs'].append([int(time.time()), 'Я', '[файл %s] %s' % (fname, txt[:200])])
            hist = list(c['msgs'])
            agy_save(data)
        else:
            return b'ERR AGY: STATUS | CHATS | NEW | READ id [p] | SEND | VOICE | FILE | FGET | CODES | IMPORT | CLEAR'
    voice_file = None
    if sub == 'VOICE' and _agy_is_agy(cfg):
        # agy сам слушает запись (понимает AMR/WAV/OGG/MP3): без ffmpeg и Whisper, расшифровку вернёт первой строкой
        import tempfile
        ext = ('.wav' if raw_audio[:4] == b'RIFF' else '.ogg' if raw_audio[:4] == b'OggS'
               else '.mp3' if raw_audio[:3] == b'ID3' else '.amr')
        fd, voice_file = tempfile.mkstemp(prefix='agy_voice_', suffix=ext)
        os.write(fd, raw_audio)
        os.close(fd)
        prompt = ('Голосовое сообщение пользователя - аудиофайл %s. Прослушай его. Первой строкой выведи '
                  '«Расшифровка: <дословно, что сказано>», затем с новой строки ответь на это сообщение '
                  'как на обычный вопрос в нашем диалоге.' % voice_file)
    # Для VOICE без agy: расшифровываем речь офлайн (Whisper) вне блокировки, записываем текст в историю
    elif sub == 'VOICE':
        try:
            transcript = agy_transcribe(raw_audio, cfg)
        except Exception as e:
            return ('ERR расшифровка голоса: ' + str(e)[:220]).encode('utf-8')
        label = '[голос %d:%02d] %s' % (secs // 60, secs % 60, transcript) if secs > 0 else '[голос] ' + transcript
        with _agy_lock():
            data = agy_load()
            c = data['chats'].setdefault(cid, {'title': 'Диалог #' + cid, 'msgs': []})
            c['msgs'].append([int(time.time()), 'Я', label])
            hist = list(c['msgs'])
            agy_save(data)
        prompt = transcript
    # Вызов бэкенда вне блокировки (чтобы долгий CLI-ответ не тормозил другие запросы)
    with _agy_lock():
        conv = agy_load()['chats'].get(cid, {}).get('agy_conv')
    try:
        reply, new_conv = agy_ask_backend(prompt, hist, cfg, conv)
    except Exception as e:
        reply, new_conv = 'Ошибка бэкенда (%s): %s' % (cfg['mode'], str(e)[:300]), conv
    finally:
        if voice_file:
            try:
                os.remove(voice_file)
            except OSError:
                pass
    if voice_file:
        head, _, rest = reply.partition('\n')
        head = head.replace('*', '').strip()
        transcript = ''
        if head.lower().startswith('расшифровка:'):
            transcript = head.split(':', 1)[1].strip().strip('«»"')
            reply = rest.strip() or '(пустой ответ)'
        transcript = transcript or '(расшифровка не получена)'
        label = '[голос %d:%02d] %s' % (secs // 60, secs % 60, transcript) if secs > 0 else '[голос] ' + transcript
    with _agy_lock():
        data = agy_load()
        c = data['chats'].setdefault(cid, {'title': 'Диалог #' + cid, 'msgs': []})
        if new_conv:
            c['agy_conv'] = new_conv
        if voice_file:
            c['msgs'].append([int(time.time()), 'Я', label])
        c['msgs'].append([int(time.time()), 'Antigravity', reply])
        del c['msgs'][:-AGY_KEEP]
        agy_save(data)
        return agy_format_chat(cid, c, 1)


def handle_command(cmd):
    if cmd.startswith(b'Z '):
        import zlib
        return zlib.compress(handle_command(cmd[2:]), 6)
    if cmd == b'PING':
        return b'PONG ' + time.strftime('%Y-%m-%d %H:%M:%S %z').encode()
    if cmd.startswith(b'SSHKEY '):                    # SSHKEY ssh-ed25519 AAAA... имя - открытый ключ SSH телефона
        return ssh_key_save(cmd[7:])
    if cmd.startswith(b'PAGE '):                      # PAGE <n> <url>
        try:
            parts = cmd.decode('utf-8').split(' ', 2)
            return page_reply(parts[2].strip(), int(parts[1]))
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'LINK '):                      # LINK <k> <url> - открыть k-ю ссылку страницы
        try:
            parts = cmd.decode('utf-8').split(' ', 2)
            url, pages, links, _ = fetch_pages(parts[2].strip())
            k = int(parts[1])
            if not 1 <= k <= len(links):
                return ('ERR нет ссылки %d (на странице %d ссылок)' % (k, len(links))).encode('utf-8')
            return page_reply(links[k - 1], 1)
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'TG UP '):                     # TG UP <номер> <часть>\n<байты> - кусок записи
        head, _, data = cmd.partition(b'\n')
        w = head.decode('ascii', 'replace').split()
        now = time.time()
        for k in [k for k, v in TG_UPLOADS.items() if now - v[0] > 600]:
            del TG_UPLOADS[k]                         # брошенные загрузки старше 10 минут
        up = TG_UPLOADS.setdefault(w[2], [now, []])
        if len(w) < 4 or int(w[3]) != len(up[1]):
            return 'ERR кусок не по порядку'.encode('utf-8')
        if sum(len(x) for x in up[1]) + len(data) > TG_UPLOAD_MAX:
            del TG_UPLOADS[w[2]]
            return 'ERR запись слишком большая'.encode('utf-8')
        up[1].append(data)
        return b'OK'
    if cmd.startswith(b'AGY '):                       # Чат с Antigravity (mock / CLI / HTTP)
        try:
            return agy_command(cmd.decode('utf-8'))
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'TG '):                        # Telegram через бота
        try:
            return tg_command(cmd.decode('utf-8'))
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'FORM '):                      # FORM <k> <url> <текст>
        try:
            parts = cmd.decode('utf-8').split(' ', 3)
            return form_reply(parts[2].strip(), int(parts[1]), parts[3] if len(parts) > 3 else '')
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'IMG '):                       # IMG <k> <url> - k-я картинка страницы
        try:
            parts = cmd.decode('utf-8').split(' ', 2)
            return img_reply(parts[2].strip(), int(parts[1]))
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    if cmd.startswith(b'GET '):
        try:
            return fetch(cmd[4:].decode('utf-8').strip())
        except Exception as e:
            return ('ERR ' + type(e).__name__ + ': ' + str(e)[:200]).encode('utf-8')
    return b'ERR unknown command'


# ---------------------------------------------------------------- сервер

def load_key():
    return open(os.path.join(HOME, 'server.key'), 'rb').read()


def load_clients():
    path = os.path.join(HOME, 'clients.txt')
    if not os.path.exists(path):
        return set()
    return {bytes.fromhex(l.split()[0]) for l in open(path) if l.strip() and not l.startswith('#')}


def enroll_check(code_attempt, client_pub):
    """True - ключ зарегистрирован. Код одноразовый, живёт 10 минут, 5 попыток."""
    path = os.path.join(HOME, 'enroll.txt')
    if not os.path.exists(path):
        return False
    code, expires, tries = open(path).read().split()
    expires, tries = float(expires), int(tries)
    if time.time() > expires or tries >= 5:
        os.remove(path)
        return False
    if not hmac.compare_digest(code.encode(), code_attempt.strip()):
        with open(path, 'w') as f:
            f.write('%s %s %d' % (code, expires, tries + 1))
        return False
    os.remove(path)
    with open(os.path.join(HOME, 'clients.txt'), 'a') as f:
        f.write('%s phone %s\n' % (client_pub.hex(), time.strftime('%F %T')))
    return True


def log(*a):
    print(time.strftime('%F %T'), *a, flush=True)


# ---------- труба TCP (SSH с телефона) ----------
# «TCP host port» - шлюз соединяется с host:port и дальше просто пересылает байты в обе стороны.
# Шифрование SSH идёт от телефона до самого сервера: шлюз видит только шифр.
# Куда можно - только из списка ~/.nokia_gw/tcp_allow.conf (строки «host:port» или «host:*»);
# без файла - только сам Pi (127.0.0.1:22). Иначе украденный ключ телефона открыл бы всю сеть.
TCP_ALLOW_DEFAULT = ['127.0.0.1:22']
TCP_IDLE = 3600            # тишина в трубе дольше часа - закрыть


def tcp_rules():
    try:
        with open(os.path.join(HOME, 'tcp_allow.conf'), encoding='utf-8') as f:
            rules = []
            for line in f:
                line = line.split('#', 1)[0].strip()
                if line:
                    rules.append(line)
            return rules
    except FileNotFoundError:
        return list(TCP_ALLOW_DEFAULT)


def tcp_allowed(host, port):
    for r in tcp_rules():
        h, _, p = r.rpartition(':')
        if h.lower() == host.lower() and (p == '*' or p == str(port)):
            return True
    return False


async def tunnel(reader, writer, res, cmd, want_size, peer):
    def reply(b):
        if want_size:
            writer.write(frame(res.send.enc(b'', b'#%d' % len(b))))
        writer.write(frame(res.send.enc(b'', b)))
        writer.write(frame(res.send.enc(b'', b'')))

    try:
        parts = cmd.decode('utf-8').split()
        host, port = parts[1], int(parts[2])
    except Exception:
        reply(b'ERR TCP host port')
        await writer.drain()
        return
    if not tcp_allowed(host, port):
        log('tcp refused', host, port, peer)
        reply(('ERR %s:%d нет в списке ~/.nokia_gw/tcp_allow.conf (разрешено: %s)'
               % (host, port, ', '.join(tcp_rules()) or 'ничего')).encode('utf-8'))
        await writer.drain()
        return
    try:
        tr, tw = await asyncio.wait_for(asyncio.open_connection(host, port), 15)
    except Exception as e:
        reply(('ERR %s:%d: %s %s' % (host, port, type(e).__name__, e))[:300].encode('utf-8'))
        await writer.drain()
        return
    reply(b'OK')
    await writer.drain()
    log('tcp open', host, port, peer)
    stats = [0, 0]

    async def up():                                  # телефон -> сервер
        while True:
            ct = await asyncio.wait_for(read_frame(reader), TCP_IDLE)
            data = res.recv.dec(b'', ct)
            if not data:
                return                               # телефон закрыл трубу
            stats[0] += len(data)
            tw.write(data)
            await tw.drain()

    async def down():                                # сервер -> телефон
        while True:
            data = await asyncio.wait_for(tr.read(4000), TCP_IDLE)
            if not data:
                writer.write(frame(res.send.enc(b'', b'')))   # сервер закрыл - пустой кадр
                await writer.drain()
                return
            stats[1] += len(data)
            writer.write(frame(res.send.enc(b'', data)))
            await writer.drain()

    tasks = [asyncio.ensure_future(up()), asyncio.ensure_future(down())]
    try:
        await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
    finally:
        for t in tasks:
            t.cancel()
        for t in tasks:
            try:
                await t
            except BaseException:
                pass
        tw.close()
        log('tcp close', host, port, 'up', stats[0], 'down', stats[1])


async def read_frame(r):
    n = struct.unpack('>H', await r.readexactly(2))[0]
    return await r.readexactly(n)


def frame(b):
    return struct.pack('>H', len(b)) + b


async def session(reader, writer):
    peer = writer.get_extra_info('peername')
    try:
        msg1 = await asyncio.wait_for(read_frame(reader), 30)
        res = Responder(load_key(), PROLOGUE)
        try:
            payload = res.read1(msg1)
        except Exception:
            log('reject (bad handshake)', peer)
            return                                   # молча закрываем
        status = b'OK'
        if res.rs not in load_clients():
            if payload.startswith(b'ENROLL ') and enroll_check(payload[7:], res.rs):
                log('enrolled', res.rs.hex()[:16], peer)
                status = b'ENROLLED'
            else:
                log('reject (unknown key %s)' % res.rs.hex()[:16], peer)
                return
        writer.write(frame(res.write2(status, os.urandom(32))))
        await writer.drain()
        log('session', peer, res.rs.hex()[:16])
        sent = 0
        while sent < 10_000_000:
            ct = await asyncio.wait_for(read_frame(reader), 300)
            cmd = res.recv.dec(b'', ct)
            # «P » - телефон хочет знать размер ответа заранее (полоса загрузки)
            want_size = cmd.startswith(b'P ')
            if want_size:
                cmd = cmd[2:]
            if cmd.startswith(b'TCP '):
                await tunnel(reader, writer, res, cmd, want_size, peer)
                return                               # соединение было трубой - дальше команд нет
            t0 = time.time()
            # скачивание идёт в отдельном потоке: медленный сайт не задерживает другие соединения
            reply = await asyncio.to_thread(handle_command, cmd)
            log('cmd', cmd[:80], '->', len(reply), 'bytes', '%.1fs' % (time.time() - t0))
            # ответ кусками по 4000 байт, последний кадр - пустой (конец ответа);
            # по просьбе «P » первым идёт кадр «#<байт>»
            if want_size:
                writer.write(frame(res.send.enc(b'', b'#%d' % len(reply))))
            for i in range(0, len(reply), 4000):
                writer.write(frame(res.send.enc(b'', reply[i:i + 4000])))
            writer.write(frame(res.send.enc(b'', b'')))
            await writer.drain()
            sent += len(reply)
    except (asyncio.IncompleteReadError, asyncio.TimeoutError, ConnectionError):
        pass
    except Exception as e:
        log('error', peer, type(e).__name__, e)
    finally:
        writer.close()


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else ''
    if cmd == 'init':
        os.makedirs(HOME, mode=0o700, exist_ok=True)
        p = os.path.join(HOME, 'server.key')
        if not os.path.exists(p):
            fd = os.open(p, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            os.write(fd, os.urandom(32))
            os.close(fd)
        print('server public key:', pub_of(load_key()).hex())
    elif cmd == 'enroll':
        os.makedirs(HOME, mode=0o700, exist_ok=True)
        code = '%08d' % (int.from_bytes(os.urandom(8), 'big') % 100_000_000)
        path = os.path.join(HOME, 'enroll.txt')
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        os.write(fd, ('%s %f 0' % (code, time.time() + 600)).encode())
        os.close(fd)
        print('код регистрации (10 минут, одноразовый):', code)
    elif cmd == 'selftest':
        selftest(sys.argv[2])
    elif cmd == 'serve':
        port = int(sys.argv[2]) if len(sys.argv) > 2 else 22022
        log('listen', port, 'server key', pub_of(load_key()).hex()[:16], 'clients', len(load_clients()))
        tg_start()

        async def run():
            srv = await asyncio.start_server(session, '0.0.0.0', port)
            async with srv:
                await srv.serve_forever()
        asyncio.run(run())
    else:
        print(__doc__)


if __name__ == '__main__':
    main()
