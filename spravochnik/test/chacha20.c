#include <stdint.h>
#include <stdio.h>
#include <string.h>

#define ROTL32(v, n) (((v) << (n)) | ((v) >> (32 - (n))))

#define QR(a, b, c, d)                 \
  a += b; d ^= a; d = ROTL32(d, 16);   \
  c += d; b ^= c; b = ROTL32(b, 12);   \
  a += b; d ^= a; d = ROTL32(d, 8);    \
  c += d; b ^= c; b = ROTL32(b, 7);

static uint32_t load32_le(const uint8_t *p) {
  return (uint32_t)p[0]
       | ((uint32_t)p[1] << 8)
       | ((uint32_t)p[2] << 16)
       | ((uint32_t)p[3] << 24);
}

static void store32_le(uint8_t *p, uint32_t v) {
  p[0] = (uint8_t)v;
  p[1] = (uint8_t)(v >> 8);
  p[2] = (uint8_t)(v >> 16);
  p[3] = (uint8_t)(v >> 24);
}

void chacha20_block(const uint8_t key[32],
                    uint32_t counter,
                    const uint8_t nonce[12],
                    uint8_t out[64]) {
  uint32_t s[16], x[16];
  int i;
  s[0] = 0x61707865; s[1] = 0x3320646e;
  s[2] = 0x79622d32; s[3] = 0x6b206574;
  for (i = 0; i < 8; i++)
    s[4 + i] = load32_le(key + 4 * i);
  s[12] = counter;
  s[13] = load32_le(nonce);
  s[14] = load32_le(nonce + 4);
  s[15] = load32_le(nonce + 8);
  memcpy(x, s, sizeof x);
  for (i = 0; i < 10; i++) {
    QR(x[0], x[4], x[8],  x[12])
    QR(x[1], x[5], x[9],  x[13])
    QR(x[2], x[6], x[10], x[14])
    QR(x[3], x[7], x[11], x[15])
    QR(x[0], x[5], x[10], x[15])
    QR(x[1], x[6], x[11], x[12])
    QR(x[2], x[7], x[8],  x[13])
    QR(x[3], x[4], x[9],  x[14])
  }
  for (i = 0; i < 16; i++)
    store32_le(out + 4 * i, x[i] + s[i]);
}

void chacha20_xor(const uint8_t key[32],
                  uint32_t counter,
                  const uint8_t nonce[12],
                  uint8_t *data, size_t len) {
  uint8_t ks[64];
  size_t i, n;
  while (len > 0) {
    chacha20_block(key, counter++, nonce, ks);
    n = len < 64 ? len : 64;
    for (i = 0; i < n; i++)
      data[i] ^= ks[i];
    data += n;
    len -= n;
  }
}

int main(void) {
  uint8_t key[32], buf[1000], out[64];
  const uint8_t nonce[12] = {0, 0, 0, 9, 0, 0, 0, 0x4a, 0, 0, 0, 0};
  int i;
  for (i = 0; i < 32; i++) key[i] = (uint8_t)i;
  chacha20_block(key, 1, nonce, out);
  printf("block ");
  for (i = 0; i < 64; i++) printf("%02x", out[i]);
  memset(buf, 0, sizeof buf);
  chacha20_xor(key, 1, nonce, buf, sizeof buf);
  printf("\nstream ");
  for (i = 0; i < (int)sizeof buf; i++) printf("%02x", buf[i]);
  printf("\n");
  return 0;
}
