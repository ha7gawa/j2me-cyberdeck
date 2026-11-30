#!/usr/bin/env python3
"""
Упаковщик глав Справочника для Nokia 3109c (C1 + BPE45):
- 0x00..0x7F: ASCII.
- 0x80..0xD1: 82 символа кириллицы и типографики (C1).
- 0xD2..0xFE: 45 динамических словарных токенов (жадный BPE по корпусу глав),
  таблица расширений сохраняется в начале pack.idx строками «D|<токен>».
- 0xFF hi lo: любой иной BMP-символ Unicode (без потерь).
- Главы склеиваются в сбалансированные бандлы s0.b..sK.b (~280 КБ каждый)
  для максимальной отдачи общего словаря Deflate при быстром skip() на телефоне.
- Проверяет побайтовый round-trip всех глав при каждой сборке.
"""
import collections
import os
import sys

C1 = (
    "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
    "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
    "«»—–…×№°±≈≤≥≠→←↔"
)
CLEN = len(C1)
assert CLEN == 82
DICT_BASE = 0x80 + CLEN  # 0xD2
MAX_TOKENS = 0xFF - DICT_BASE  # 45 tokens: 0xD2..0xFE
MAX_BUNDLE = 300000  # ~280-300 КБ сырых данных в бандле (~10-15 мс skip на 3109c)
CMAP = {ch: 0x80 + i for i, ch in enumerate(C1)}


def encode_c1(txt: str) -> bytes:
    if txt.startswith("\ufeff"):
        txt = txt[1:]
    out = bytearray()
    for ch in txt:
        o = ord(ch)
        if o < 0x80:
            out.append(o)
        elif ch in CMAP:
            out.append(CMAP[ch])
        else:
            if o > 0xFFFF:
                out.append(ord("?"))
            else:
                out.append(0xFF)
                out.append((o >> 8) & 0xFF)
                out.append(o & 0xFF)
    return bytes(out)


def train_and_apply_bpe(chunks: list[bytes]) -> tuple[list[bytes], list[str]]:
    """Жадный BPE на MAX_TOKENS токенов в диапазоне 0xD2..0xFE (не трогая 0xFF-тройки)."""
    # Представление байтов -> раскрытый Unicode-текст для каждого кода 0..254
    code_str = {}
    for b in range(0x80):
        code_str[b] = chr(b)
    for i, ch in enumerate(C1):
        code_str[0x80 + i] = ch

    cur = list(chunks)
    dict_strs = []

    for t in range(MAX_TOKENS):
        cnt = collections.Counter()
        for buf in cur:
            i = 0
            n = len(buf)
            while i < n - 1:
                b0 = buf[i]
                if b0 == 0xFF:
                    i += 3
                    continue
                b1 = buf[i + 1]
                if b1 == 0xFF:
                    i += 1
                    continue
                cnt[(b0, b1)] += 1
                i += 1
        if not cnt:
            break
        (b0, b1), freq = cnt.most_common(1)[0]
        if freq < 16:
            break
        code = DICT_BASE + t
        expanded = code_str[b0] + code_str[b1]
        # Ограничим длину токена (чтобы расширение оставалось компактным)
        if len(expanded) > 16:
            break
        code_str[code] = expanded
        dict_strs.append(expanded)

        nxt = []
        for buf in cur:
            out = bytearray()
            i = 0
            n = len(buf)
            while i < n:
                if buf[i] == 0xFF:
                    out.extend(buf[i : i + 3])
                    i += 3
                elif i < n - 1 and buf[i] == b0 and buf[i + 1] == b1:
                    out.append(code)
                    i += 2
                else:
                    out.append(buf[i])
                    i += 1
            nxt.append(bytes(out))
        cur = nxt

    return cur, dict_strs


def decode_c2(data: bytes, dict_strs: list[str]) -> str:
    """Точно зеркалит Book.decodeC1(byte[], String[]) на Java."""
    out = []
    i = 0
    n = len(data)
    while i < n:
        b = data[i]
        i += 1
        if b < 0x80:
            out.append(chr(b))
        elif b == 0xFF and i + 1 < n:
            hi = data[i]
            lo = data[i + 1]
            i += 2
            out.append(chr((hi << 8) | lo))
        else:
            idx = b - 0x80
            if 0 <= idx < CLEN:
                out.append(C1[idx])
            else:
                ti = idx - CLEN
                out.append(dict_strs[ti] if 0 <= ti < len(dict_strs) else "?")
    return "".join(out)


def esc_dict(s: str) -> str:
    return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")


def main():
    if len(sys.argv) != 3:
        print("usage: pack_book.py <book_dir> <out_book_dir>")
        sys.exit(1)
    book_dir, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    idx_path = os.path.join(book_dir, "index.txt")
    lines = open(idx_path, "r", encoding="utf-8").read().splitlines()

    entries = []  # ('sec', name) | ('ch', fn, title, raw_txt, c1_bytes)
    total_raw = 0
    total_c1 = 0
    c1_list = []

    for line in lines:
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        if s.startswith("="):
            entries.append(("sec", s))
            continue
        if "|" in s:
            fn, title = s.split("|", 1)
            fn = fn.strip()
            title = title.strip()
            p = os.path.join(book_dir, fn + ".txt")
            raw_txt = open(p, "r", encoding="utf-8").read()
            if raw_txt.startswith("\ufeff"):
                raw_txt = raw_txt[1:]
            enc1 = encode_c1(raw_txt)
            total_raw += len(raw_txt.encode("utf-8"))
            total_c1 += len(enc1)
            entries.append(("ch", fn, title, raw_txt, len(c1_list)))
            c1_list.append(enc1)

    bpe_list, dict_strs = train_and_apply_bpe(c1_list)

    # Round-trip self-check всех глав
    total_c2 = 0
    for ent in entries:
        if ent[0] == "ch":
            _, fn, _, raw_txt, ci = ent
            enc2 = bpe_list[ci]
            total_c2 += len(enc2)
            dec = decode_c2(enc2, dict_strs)
            if dec != raw_txt:
                raise RuntimeError(f"C2 round-trip mismatch in {fn}.txt")

    # Группируем в сбалансированные бандлы до MAX_BUNDLE байт
    bundles = [bytearray()]
    pack_lines = [f"D|{esc_dict(tok)}" for tok in dict_strs]

    for ent in entries:
        if ent[0] == "sec":
            pack_lines.append(ent[1])
        else:
            _, fn, title, _, ci = ent
            enc2 = bpe_list[ci]
            if len(bundles[-1]) > 0 and len(bundles[-1]) + len(enc2) > MAX_BUNDLE:
                bundles.append(bytearray())
            b_idx = len(bundles) - 1
            off = len(bundles[b_idx])
            bundles[b_idx].extend(enc2)
            pack_lines.append(f"{fn}|{b_idx}|{off}|{len(enc2)}|{title}")

    for i, buf in enumerate(bundles):
        with open(os.path.join(out_dir, f"s{i}.b"), "wb") as f:
            f.write(buf)
    with open(os.path.join(out_dir, "pack.idx"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(pack_lines) + "\n")

    print(
        f"pack_book: {len(c1_list)} chapters in {len(bundles)} bundles, "
        f"UTF-8 {total_raw} B -> C1 {total_c1} B -> C2({len(dict_strs)} tok) {total_c2} B "
        f"({total_c2 * 100 // total_raw}%)"
    )


if __name__ == "__main__":
    main()
