/* Poly1305 на C с частями по 26 бит. Код из главы «Poly1305: код».
 * Проверка: gcc -std=c99 -Wall -Wextra -pedantic poly1305.c
 *           ./a.out vectors.txt   (файл от ref.py, строки "poly key msg tag")
 */
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* --- начало кода из главы --- */
static uint32_t ld32(const uint8_t *p) {
  return (uint32_t)p[0] | (uint32_t)p[1] << 8
       | (uint32_t)p[2] << 16 | (uint32_t)p[3] << 24;
}

static void st32(uint8_t *p, uint32_t v) {
  p[0] = (uint8_t)v; p[1] = (uint8_t)(v >> 8);
  p[2] = (uint8_t)(v >> 16); p[3] = (uint8_t)(v >> 24);
}

void poly1305(uint8_t tag[16], const uint8_t *m,
              size_t len, const uint8_t key[32]) {
  const uint32_t M = 0x3ffffff;
  uint32_t r0, r1, r2, r3, r4, s1, s2, s3, s4;
  uint32_t h0 = 0, h1 = 0, h2 = 0, h3 = 0, h4 = 0;
  uint32_t g0, g1, g2, g3, g4, c, mask;
  uint64_t d0, d1, d2, d3, d4, f;
  uint8_t last[16];

  r0 = ld32(key) & 0x3ffffff;
  r1 = (ld32(key + 3) >> 2) & 0x3ffff03;
  r2 = (ld32(key + 6) >> 4) & 0x3ffc0ff;
  r3 = (ld32(key + 9) >> 6) & 0x3f03fff;
  r4 = (ld32(key + 12) >> 8) & 0x00fffff;
  s1 = r1 * 5; s2 = r2 * 5; s3 = r3 * 5; s4 = r4 * 5;

  while (len > 0) {
    const uint8_t *b = m;
    uint32_t hibit = 1u << 24;
    if (len < 16) {            /* последний неполный блок */
      memset(last, 0, 16);
      memcpy(last, m, len);
      last[len] = 1;
      b = last;
      hibit = 0;
    }
    h0 += ld32(b) & M;
    h1 += (ld32(b + 3) >> 2) & M;
    h2 += (ld32(b + 6) >> 4) & M;
    h3 += (ld32(b + 9) >> 6) & M;
    h4 += (ld32(b + 12) >> 8) | hibit;

    d0 = (uint64_t)h0*r0 + (uint64_t)h1*s4 + (uint64_t)h2*s3
       + (uint64_t)h3*s2 + (uint64_t)h4*s1;
    d1 = (uint64_t)h0*r1 + (uint64_t)h1*r0 + (uint64_t)h2*s4
       + (uint64_t)h3*s3 + (uint64_t)h4*s2;
    d2 = (uint64_t)h0*r2 + (uint64_t)h1*r1 + (uint64_t)h2*r0
       + (uint64_t)h3*s4 + (uint64_t)h4*s3;
    d3 = (uint64_t)h0*r3 + (uint64_t)h1*r2 + (uint64_t)h2*r1
       + (uint64_t)h3*r0 + (uint64_t)h4*s4;
    d4 = (uint64_t)h0*r4 + (uint64_t)h1*r3 + (uint64_t)h2*r2
       + (uint64_t)h3*r1 + (uint64_t)h4*r0;

    c = (uint32_t)(d0 >> 26); h0 = (uint32_t)d0 & M;
    d1 += c; c = (uint32_t)(d1 >> 26); h1 = (uint32_t)d1 & M;
    d2 += c; c = (uint32_t)(d2 >> 26); h2 = (uint32_t)d2 & M;
    d3 += c; c = (uint32_t)(d3 >> 26); h3 = (uint32_t)d3 & M;
    d4 += c; c = (uint32_t)(d4 >> 26); h4 = (uint32_t)d4 & M;
    h0 += c * 5; c = h0 >> 26; h0 &= M; h1 += c;

    if (len < 16) break;
    m += 16; len -= 16;
  }

  c = h1 >> 26; h1 &= M; h2 += c;
  c = h2 >> 26; h2 &= M; h3 += c;
  c = h3 >> 26; h3 &= M; h4 += c;
  c = h4 >> 26; h4 &= M; h0 += c * 5;
  c = h0 >> 26; h0 &= M; h1 += c;

  g0 = h0 + 5; c = g0 >> 26; g0 &= M;
  g1 = h1 + c; c = g1 >> 26; g1 &= M;
  g2 = h2 + c; c = g2 >> 26; g2 &= M;
  g3 = h3 + c; c = g3 >> 26; g3 &= M;
  g4 = h4 + c - (1u << 26);
  mask = (g4 >> 31) - 1;       /* все единицы, если h >= p */
  h0 = (h0 & ~mask) | (g0 & mask);
  h1 = (h1 & ~mask) | (g1 & mask);
  h2 = (h2 & ~mask) | (g2 & mask);
  h3 = (h3 & ~mask) | (g3 & mask);
  h4 = (h4 & ~mask) | (g4 & mask);

  h0 = h0 | (h1 << 26);
  h1 = (h1 >> 6) | (h2 << 20);
  h2 = (h2 >> 12) | (h3 << 14);
  h3 = (h3 >> 18) | (h4 << 8);

  f = (uint64_t)h0 + ld32(key + 16);
  st32(tag, (uint32_t)f);
  f = (uint64_t)h1 + ld32(key + 20) + (f >> 32);
  st32(tag + 4, (uint32_t)f);
  f = (uint64_t)h2 + ld32(key + 24) + (f >> 32);
  st32(tag + 8, (uint32_t)f);
  f = (uint64_t)h3 + ld32(key + 28) + (f >> 32);
  st32(tag + 12, (uint32_t)f);
}
/* --- конец кода из главы --- */

static size_t unhex(const char *h, uint8_t *b) {
  size_t i, n;
  if (h[0] == '-') return 0;
  n = strlen(h) / 2;
  for (i = 0; i < n; i++) {
    unsigned v;
    sscanf(h + 2 * i, "%2x", &v);
    b[i] = (uint8_t)v;
  }
  return n;
}

int main(int argc, char **argv) {
  static char line[8192], kind[8], k[80], ms[4096], t[40];
  static uint8_t key[32], msg[2048], want[16], got[16];
  int n = 0, bad = 0;
  FILE *fp;
  if (argc < 2 || !(fp = fopen(argv[1], "r"))) return 2;
  while (fgets(line, sizeof line, fp)) {
    size_t len;
    if (sscanf(line, "%7s %79s %4095s %39s", kind, k, ms, t) != 4) continue;
    if (strcmp(kind, "poly")) continue;
    unhex(k, key);
    len = unhex(ms, msg);
    unhex(t, want);
    poly1305(got, msg, len, key);
    if (memcmp(got, want, 16)) bad++;
    n++;
  }
  fclose(fp);
  printf("C poly1305: %d vectors, mismatches %d\n", n, bad);
  return bad ? 1 : 0;
}
