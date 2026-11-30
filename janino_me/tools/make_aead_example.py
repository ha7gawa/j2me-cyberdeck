"""Собирает пример AEAD.java для JME Javac из классов справочника:
ChaCha20, Poly1305, ChaChaPoly (без package, не public) + публичный класс с main.

  python -I make_aead_example.py <src/sprav> <examples>
"""
import os
import re
import sys

MAIN = '''
// Пример: шифрование с проверкой подлинности ChaCha20-Poly1305 (RFC 8439).
public class AEAD {
  static String hex(byte[] b, int off, int n) {
    StringBuffer sb = new StringBuffer();
    for (int i = 0; i < n; i++) {
      int v = b[off + i] & 0xFF;
      sb.append("0123456789abcdef".charAt(v >> 4));
      sb.append("0123456789abcdef".charAt(v & 15));
    }
    return sb.toString();
  }

  public static void main(String[] args) throws Exception {
    byte[] key = new byte[32];
    for (int i = 0; i < 32; i++) key[i] = (byte) i;
    byte[] nonce = {7, 0, 0, 0, 0x40, 0x41, 0x42, 0x43,
                    0x44, 0x45, 0x46, 0x47};
    byte[] aad = "Nokia 3109".getBytes("UTF-8");
    byte[] pt = "Привет, справочник!".getBytes("UTF-8");
    byte[] sealed = ChaChaPoly.seal(key, nonce, aad, pt);
    String tag = hex(sealed, sealed.length - 16, 16);
    System.out.println("тег: " + tag);
    System.out.println(tag.equals("077284aad55e1c3112f74191a5a644f4")
      ? "совпадает с эталоном" : "ОШИБКА");
    byte[] back = ChaChaPoly.open(key, nonce, aad, sealed);
    System.out.println("расшифровано: " + new String(back, "UTF-8"));
    sealed[3] ^= 1;
    System.out.println(ChaChaPoly.open(key, nonce, aad, sealed) == null
      ? "подделка отвергнута" : "ПОДДЕЛКА ПРОШЛА");
  }
}
'''

src, dst = sys.argv[1], sys.argv[2]
parts = []
for name in ('ChaCha20', 'Poly1305', 'ChaChaPoly'):
    s = open(os.path.join(src, name + '.java'), encoding='utf-8').read()
    s = re.sub(r'^package sprav;\s*', '', s, flags=re.M)
    s = s.replace('public final class ' + name, 'final class ' + name)
    parts.append(s.strip() + '\n')
text = '// Код из глав справочника «ChaCha20 и Poly1305» и «Poly1305 и AEAD: код».\n' \
       + MAIN.lstrip() + '\n' + '\n'.join(parts)
open(os.path.join(dst, 'AEAD.java'), 'w', encoding='utf-8', newline='\n').write(text)
print('AEAD.java', len(text), 'chars')
