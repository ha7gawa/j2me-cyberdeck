/* Кузнечик и Магма на C. Код из глав справочника.
 * Проверка: gcc -std=c99 -Wall -Wextra -pedantic gost.c && ./a.out
 */
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* ---------- Кузнечик: начало кода из главы ---------- */
static const uint8_t kuz_pi[256] = {
  0xfc,0xee,0xdd,0x11,0xcf,0x6e,0x31,0x16,0xfb,0xc4,0xfa,0xda,0x23,0xc5,0x04,0x4d,
  0xe9,0x77,0xf0,0xdb,0x93,0x2e,0x99,0xba,0x17,0x36,0xf1,0xbb,0x14,0xcd,0x5f,0xc1,
  0xf9,0x18,0x65,0x5a,0xe2,0x5c,0xef,0x21,0x81,0x1c,0x3c,0x42,0x8b,0x01,0x8e,0x4f,
  0x05,0x84,0x02,0xae,0xe3,0x6a,0x8f,0xa0,0x06,0x0b,0xed,0x98,0x7f,0xd4,0xd3,0x1f,
  0xeb,0x34,0x2c,0x51,0xea,0xc8,0x48,0xab,0xf2,0x2a,0x68,0xa2,0xfd,0x3a,0xce,0xcc,
  0xb5,0x70,0x0e,0x56,0x08,0x0c,0x76,0x12,0xbf,0x72,0x13,0x47,0x9c,0xb7,0x5d,0x87,
  0x15,0xa1,0x96,0x29,0x10,0x7b,0x9a,0xc7,0xf3,0x91,0x78,0x6f,0x9d,0x9e,0xb2,0xb1,
  0x32,0x75,0x19,0x3d,0xff,0x35,0x8a,0x7e,0x6d,0x54,0xc6,0x80,0xc3,0xbd,0x0d,0x57,
  0xdf,0xf5,0x24,0xa9,0x3e,0xa8,0x43,0xc9,0xd7,0x79,0xd6,0xf6,0x7c,0x22,0xb9,0x03,
  0xe0,0x0f,0xec,0xde,0x7a,0x94,0xb0,0xbc,0xdc,0xe8,0x28,0x50,0x4e,0x33,0x0a,0x4a,
  0xa7,0x97,0x60,0x73,0x1e,0x00,0x62,0x44,0x1a,0xb8,0x38,0x82,0x64,0x9f,0x26,0x41,
  0xad,0x45,0x46,0x92,0x27,0x5e,0x55,0x2f,0x8c,0xa3,0xa5,0x7d,0x69,0xd5,0x95,0x3b,
  0x07,0x58,0xb3,0x40,0x86,0xac,0x1d,0xf7,0x30,0x37,0x6b,0xe4,0x88,0xd9,0xe7,0x89,
  0xe1,0x1b,0x83,0x49,0x4c,0x3f,0xf8,0xfe,0x8d,0x53,0xaa,0x90,0xca,0xd8,0x85,0x61,
  0x20,0x71,0x67,0xa4,0x2d,0x2b,0x09,0x5b,0xcb,0x9b,0x25,0xd0,0xbe,0xe5,0x6c,0x52,
  0x59,0xa6,0x74,0xd2,0xe6,0xf4,0xb4,0xc0,0xd1,0x66,0xaf,0xc2,0x39,0x4b,0x63,0xb6
};

static const uint8_t kuz_lc[16] = {
  148, 32, 133, 16, 194, 192, 1, 251,
  1, 192, 194, 16, 133, 32, 148, 1
};

/* умножение по модулю x^8+x^7+x^6+x+1 */
static uint8_t kmul(uint8_t a, uint8_t b) {
  uint8_t p = 0;
  while (b) {
    if (b & 1) p ^= a;
    a = (uint8_t)((a << 1)
      ^ ((a & 0x80) ? 0xc3 : 0));
    b >>= 1;
  }
  return p;
}

/* L = 16 шагов R */
static void kuz_l(uint8_t a[16]) {
  int n, i;
  for (n = 0; n < 16; n++) {
    uint8_t x = 0;
    for (i = 0; i < 16; i++)
      x ^= kmul(a[i], kuz_lc[i]);
    memmove(a + 1, a, 15);
    a[0] = x;
  }
}

/* LSX[k](a) */
static void kuz_lsx(uint8_t a[16],
                   const uint8_t k[16]) {
  int i;
  for (i = 0; i < 16; i++)
    a[i] = kuz_pi[a[i] ^ k[i]];
  kuz_l(a);
}

static void kuz_expand(const uint8_t key[32],
                       uint8_t rk[10][16]) {
  uint8_t a1[16], a0[16], t[16], c[16];
  int i, j;
  memcpy(a1, key, 16);
  memcpy(a0, key + 16, 16);
  memcpy(rk[0], a1, 16);
  memcpy(rk[1], a0, 16);
  for (i = 1; i <= 32; i++) {
    memset(c, 0, 16);
    c[15] = (uint8_t)i;
    kuz_l(c);
    memcpy(t, a1, 16);
    kuz_lsx(t, c);
    for (j = 0; j < 16; j++) t[j] ^= a0[j];
    memcpy(a0, a1, 16);
    memcpy(a1, t, 16);
    if (i % 8 == 0) {
      memcpy(rk[i / 4], a1, 16);
      memcpy(rk[i / 4 + 1], a0, 16);
    }
  }
}

static void kuz_encrypt(uint8_t rk[10][16],
                        const uint8_t in[16],
                        uint8_t out[16]) {
  uint8_t a[16];
  int i, r;
  memcpy(a, in, 16);
  for (r = 0; r < 9; r++)
    kuz_lsx(a, rk[r]);
  for (i = 0; i < 16; i++)
    out[i] = a[i] ^ rk[9][i];
}
/* ---------- Кузнечик: конец кода из главы ---------- */

/* ---------- Магма: начало кода из главы ---------- */
static const uint8_t magma_pi[8][16] = {
  {12,4,6,2,10,5,11,9,14,8,13,7,0,3,15,1},
  {6,8,2,3,9,10,5,12,1,14,4,7,11,13,0,15},
  {11,3,5,8,2,15,10,13,14,1,7,4,12,9,6,0},
  {12,8,2,1,13,4,15,6,7,0,10,5,3,14,9,11},
  {7,15,5,10,8,1,6,13,0,9,3,14,11,4,2,12},
  {5,13,15,6,9,2,12,10,11,7,8,1,4,3,14,0},
  {8,14,2,5,6,9,1,12,15,4,11,0,13,10,3,7},
  {1,7,14,13,0,5,8,3,4,15,10,6,9,12,11,2}
};

static uint32_t magma_g(uint32_t k,
                        uint32_t a) {
  uint32_t x = a + k, r = 0;
  int i;
  for (i = 0; i < 8; i++)
    r |= (uint32_t)magma_pi[i]
           [(x >> (4 * i)) & 15] << (4 * i);
  return (r << 11) | (r >> 21);
}

static uint32_t load32_be(const uint8_t *b) {
  return (uint32_t)b[0] << 24
       | (uint32_t)b[1] << 16
       | (uint32_t)b[2] << 8 | b[3];
}

static void store32_be(uint8_t *b,
                       uint32_t v) {
  b[0] = (uint8_t)(v >> 24);
  b[1] = (uint8_t)(v >> 16);
  b[2] = (uint8_t)(v >> 8);
  b[3] = (uint8_t)v;
}

/* dec = 0: шифрование, 1: расшифровка */
static void magma_block(
    const uint8_t key[32], int dec,
    const uint8_t in[8], uint8_t out[8]) {
  uint32_t k[8], a1, a0, t;
  int i, j;
  for (i = 0; i < 8; i++)
    k[i] = load32_be(key + 4 * i);
  a1 = load32_be(in);
  a0 = load32_be(in + 4);
  for (i = 0; i < 32; i++) {
    /* номер ключа раунда */
    j = i < 24 ? i % 8 : 31 - i;
    if (dec) j = i < 8 ? i : 7 - i % 8;
    t = a1 ^ magma_g(k[j], a0);
    if (i < 31) { a1 = a0; a0 = t; }
    else a1 = t;
  }
  store32_be(out, a1);
  store32_be(out + 4, a0);
}
/* ---------- Магма: конец кода из главы ---------- */

static void unhex(const char *h, uint8_t *b) {
  size_t i, n = strlen(h) / 2;
  for (i = 0; i < n; i++) {
    unsigned v;
    sscanf(h + 2 * i, "%2x", &v);
    b[i] = (uint8_t)v;
  }
}

static int check(const char *what, const uint8_t *got,
                 const char *want_hex, size_t n) {
  uint8_t want[32];
  unhex(want_hex, want);
  printf("%s %s\n", memcmp(got, want, n) ? "FAIL" : "OK  ", what);
  return memcmp(got, want, n) == 0;
}

int main(void) {
  uint8_t key[32], rk[10][16], pt[16], ct[16];
  int ok = 1;
  unhex("8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef", key);
  kuz_expand(key, rk);
  ok &= check("C Kuz K_10", rk[9], "72e9dd7416bcf45b755dbaa88e4a4043", 16);
  unhex("1122334455667700ffeeddccbbaa9988", pt);
  kuz_encrypt(rk, pt, ct);
  ok &= check("C Kuz encrypt", ct, "7f679d90bebc24305a468d42b9d4edcd", 16);
  unhex("ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff", key);
  unhex("fedcba9876543210", pt);
  magma_block(key, 0, pt, ct);
  ok &= check("C Magma encrypt", ct, "4ee901e5c2d8ca3d", 8);
  magma_block(key, 1, ct, pt);
  ok &= check("C Magma decrypt", pt, "fedcba9876543210", 8);
  printf(ok ? "C GOST ALL OK\n" : "C GOST FAILED\n");
  return ok ? 0 : 1;
}
