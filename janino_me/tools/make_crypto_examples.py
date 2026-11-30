"""Делает примеры для JME Javac из классов справочника (AES, Кузнечик, Магма).

  python -I make_crypto_examples.py <src/sprav> <examples>

Берёт класс целиком, убирает package, делает публичным и дописывает main
с тестовыми векторами из стандартов.
"""
import os
import re
import sys

HELPERS = '''
  static String hex(byte[] b) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < b.length; i++) {
      int v = b[i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  static byte[] unhex(String s) {
    byte[] b = new byte[s.length() / 2];
    for (int i = 0; i < b.length; i++)
      b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return b;
  }

  static void check(String what, String got, String want) {
    System.out.println(what + ": " + (got.equals(want) ? "OK" : "ОШИБКА " + got));
  }
'''

MAINS = {
    'Streebog': '''
  public static void main(String[] args) {
    // пример 1 из RFC 6986: 63 цифры; хеши в порядке байтов памяти
    byte[] m = new byte[63];
    for (int i = 0; i < 63; i++) m[i] = (byte) ('0' + i % 10);
    System.out.println("Стрибог, RFC 6986:");
    check("256 бит", hex(hash(256, m, 0, 63)),
      "9d151eefd8590b89daa6ba6cb74af9275dd051026bb149a452fd84e5e57b5500");
    check("512 бит", hex(hash(512, m, 0, 63)),
      "1b54d01a4af5b9d5cc3d86d68d285462b19abc2475222f35c085122be4ba1ffa"
      + "00ad30f8767b3a82384c6574f024c311e2a481332b08ef7f41797891c1646f48");
    long t0 = System.currentTimeMillis();
    hash(256, new byte[128], 0, 128);
    System.out.println("128 байт: " + (System.currentTimeMillis() - t0) + " мс");
  }
''',
    'Sha256': '''
  public static void main(String[] args) throws Exception {
    System.out.println("SHA-256 и HMAC:");
    check("SHA-256(\\"\\")", hex(hash(new byte[0], 0, 0)),
      "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    byte[] abc = "abc".getBytes("UTF-8");
    check("SHA-256(\\"abc\\")", hex(hash(abc, 0, 3)),
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    byte[] key = new byte[20];
    for (int i = 0; i < 20; i++) key[i] = 0x0b;
    byte[] hi = "Hi There".getBytes("UTF-8");
    check("HMAC RFC 4231 #1", hex(hmac(key, hi, 0, hi.length)),
      "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7");
    byte[] big = new byte[1024];
    long t0 = System.currentTimeMillis();
    hash(big, 0, big.length);
    System.out.println("1 КБ: " + (System.currentTimeMillis() - t0) + " мс");
  }
''',
    'AES': '''
  public static void main(String[] args) {
    String pt = "00112233445566778899aabbccddeeff";
    String[] keys = {
      "000102030405060708090a0b0c0d0e0f",
      "000102030405060708090a0b0c0d0e0f1011121314151617",
      "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"};
    String[] cts = {
      "69c4e0d86a7b0430d8cdb78070b4c55a",
      "dda97ca4864cdfe06eaf70a0ec0d7191",
      "8ea2b7ca516745bfeafc49904b496089"};
    System.out.println("AES, FIPS-197:");
    for (int k = 0; k < 3; k++) {
      byte[] w = expand(unhex(keys[k]));
      byte[] ct = new byte[16];
      byte[] back = new byte[16];
      encrypt(w, unhex(pt), ct);
      decrypt(w, ct, back);
      check("AES-" + keys[k].length() * 4 + " шифр", hex(ct), cts[k]);
      check("AES-" + keys[k].length() * 4 + " расшифровка", hex(back), pt);
    }
    byte[] w = expand(unhex(keys[0]));
    byte[] blk = new byte[16];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 16; i++) encrypt(w, blk, blk);
    System.out.println("256 байт AES-128: " + (System.currentTimeMillis() - t0) + " мс");
  }
''',
    'Kuznechik': '''
  public static void main(String[] args) {
    String key = "8899aabbccddeeff0011223344556677fedcba98765432100123456789abcdef";
    String pt = "1122334455667700ffeeddccbbaa9988";
    System.out.println("Кузнечик, RFC 7801:");
    byte[][] k = expand(unhex(key));
    check("K_10", hex(k[9]), "72e9dd7416bcf45b755dbaa88e4a4043");
    byte[] ct = new byte[16];
    byte[] back = new byte[16];
    encrypt(k, unhex(pt), ct);
    decrypt(k, ct, back);
    check("шифр", hex(ct), "7f679d90bebc24305a468d42b9d4edcd");
    check("расшифровка", hex(back), pt);
    byte[] blk = new byte[16];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 4; i++) encrypt(k, blk, blk);
    System.out.println("64 байта: " + (System.currentTimeMillis() - t0) + " мс");
  }
''',
    'Magma': '''
  public static void main(String[] args) {
    String key = "ffeeddccbbaa99887766554433221100f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff";
    System.out.println("Магма, RFC 8891:");
    check("t(fdb97531)", Integer.toHexString(t(0xfdb97531)), "2a196f34");
    check("g[87654321](fedcba98)", Integer.toHexString(g(0x87654321, 0xfedcba98)), "fdcbc20c");
    int[] k = expand(unhex(key));
    byte[] ct = new byte[8];
    byte[] back = new byte[8];
    encrypt(k, unhex("fedcba9876543210"), ct);
    decrypt(k, ct, back);
    check("шифр", hex(ct), "4ee901e5c2d8ca3d");
    check("расшифровка", hex(back), "fedcba9876543210");
    byte[] blk = new byte[8];
    long t0 = System.currentTimeMillis();
    for (int i = 0; i < 32; i++) encrypt(k, blk, blk);
    System.out.println("256 байт: " + (System.currentTimeMillis() - t0) + " мс");
  }
''',
}

src, dst = sys.argv[1], sys.argv[2]
for name, main in MAINS.items():
    s = open(os.path.join(src, name + '.java'), encoding='utf-8').read()
    s = re.sub(r'^package sprav;\s*', '', s, flags=re.M)
    s = s.replace('public final class ' + name, 'public class ' + name)
    s = s.replace('final class ' + name, 'public class ' + name)
    head = '// Код из главы справочника. Проверка по тест-векторам стандарта.\n'
    i = s.rstrip().rfind('}')
    s = head + s[:i] + HELPERS + main + '}\n'
    open(os.path.join(dst, name + '.java'), 'w', encoding='utf-8', newline='\n').write(s)
    print('example', name, len(s), 'chars')
