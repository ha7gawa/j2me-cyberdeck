/* AES-128/192/256, один блок. Код из главы «AES» справочника.
 * Проверка: gcc -std=c99 -Wall -Wextra -pedantic aes.c && ./a.out
 */
#include <stdint.h>
#include <stdio.h>
#include <string.h>

/* --- начало кода из главы --- */
static uint8_t sbox[256];

static uint8_t gmul(uint8_t a, uint8_t b) {
  uint8_t p = 0;
  while (b) {
    if (b & 1) p ^= a;
    a = (uint8_t)((a << 1) ^ ((a & 0x80) ? 0x1b : 0));
    b >>= 1;
  }
  return p;
}

#define ROTL8(v, n) \
  ((uint8_t)(((v) << (n)) | ((v) >> (8 - (n)))))

static void aes_init(void) {
  int x, i;
  for (x = 0; x < 256; x++) {
    uint8_t r = 1, y = (uint8_t)x, b;
    for (i = 0; i < 8; i++) {    /* r = x^254 */
      if (254 >> i & 1) r = gmul(r, y);
      y = gmul(y, y);
    }
    b = x ? r : 0;
    sbox[x] = (uint8_t)(b ^ ROTL8(b, 1) ^ ROTL8(b, 2)
               ^ ROTL8(b, 3) ^ ROTL8(b, 4) ^ 0x63);
  }
}

/* w: 16*(nr+1) байт; nk = 4, 6, 8 */
static int aes_expand(const uint8_t *key, int nk,
                      uint8_t *w) {
  int nr = nk + 6, i, j;
  uint8_t t[4], f, rcon = 1;
  memcpy(w, key, 4 * nk);
  for (i = nk; i < 4 * (nr + 1); i++) {
    memcpy(t, w + 4 * (i - 1), 4);
    if (i % nk == 0) {
      f = t[0]; t[0] = t[1]; t[1] = t[2];
      t[2] = t[3]; t[3] = f;
      for (j = 0; j < 4; j++) t[j] = sbox[t[j]];
      t[0] ^= rcon;
      rcon = gmul(rcon, 2);
    } else if (nk > 6 && i % nk == 4) {
      for (j = 0; j < 4; j++) t[j] = sbox[t[j]];
    }
    for (j = 0; j < 4; j++)
      w[4 * i + j] = w[4 * (i - nk) + j] ^ t[j];
  }
  return nr;
}

static void aes_encrypt(const uint8_t *w, int nr,
                        const uint8_t in[16],
                        uint8_t out[16]) {
  uint8_t s[16], t[16];
  int r, c, i;
  for (i = 0; i < 16; i++) s[i] = in[i] ^ w[i];
  for (r = 1; r <= nr; r++) {
    /* SubBytes + ShiftRows за один проход */
    for (c = 0; c < 4; c++)
      for (i = 0; i < 4; i++)
        t[4 * c + i] = sbox[s[4 * ((c + i) % 4) + i]];
    if (r != nr) {               /* MixColumns */
      for (c = 0; c < 4; c++) {
        uint8_t *a = t + 4 * c;
        uint8_t a0 = a[0], a1 = a[1],
                a2 = a[2], a3 = a[3];
        a[0] = gmul(a0,2) ^ gmul(a1,3) ^ a2 ^ a3;
        a[1] = a0 ^ gmul(a1,2) ^ gmul(a2,3) ^ a3;
        a[2] = a0 ^ a1 ^ gmul(a2,2) ^ gmul(a3,3);
        a[3] = gmul(a0,3) ^ a1 ^ a2 ^ gmul(a3,2);
      }
    }
    for (i = 0; i < 16; i++)
      s[i] = t[i] ^ w[16 * r + i];
  }
  memcpy(out, s, 16);
}
/* --- конец кода из главы --- */

static void unhex(const char *h, uint8_t *b) {
  size_t i, n = strlen(h) / 2;
  for (i = 0; i < n; i++) {
    unsigned v;
    sscanf(h + 2 * i, "%2x", &v);
    b[i] = (uint8_t)v;
  }
}

int main(int argc, char **argv) {
  static const char *keys[3] = {
    "000102030405060708090a0b0c0d0e0f",
    "000102030405060708090a0b0c0d0e0f1011121314151617",
    "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"};
  static const char *exp[3] = {
    "69c4e0d86a7b0430d8cdb78070b4c55a",
    "dda97ca4864cdfe06eaf70a0ec0d7191",
    "8ea2b7ca516745bfeafc49904b496089"};
  uint8_t key[32], pt[16], ct[16], want[16], w[240];
  int k, ok = 1;
  aes_init();
  if (sbox[0] != 0x63 || sbox[0x53] != 0xed) ok = 0;
  if (argc == 3) {   /* режим: aes key pt -> ct (для сверки) */
    int nk = (int)strlen(argv[1]) / 8, i;
    unhex(argv[1], key);
    unhex(argv[2], pt);
    aes_encrypt(w, aes_expand(key, nk, w), pt, ct);
    for (i = 0; i < 16; i++) printf("%02x", ct[i]);
    printf("\n");
    return 0;
  }
  unhex("00112233445566778899aabbccddeeff", pt);
  for (k = 0; k < 3; k++) {
    int nk = (int)strlen(keys[k]) / 8;
    unhex(keys[k], key);
    unhex(exp[k], want);
    aes_encrypt(w, aes_expand(key, nk, w), pt, ct);
    printf("C AES-%d: %s\n", nk * 32,
           memcmp(ct, want, 16) ? "FAIL" : "OK");
    if (memcmp(ct, want, 16)) ok = 0;
  }
  printf(ok ? "C ALL OK\n" : "C FAILED\n");
  return ok ? 0 : 1;
}
