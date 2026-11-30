package sprav;

/**
 * Тестовые значения для «Инструментов» (сгенерировано tools/gen_asym_vectors.py).
 * RSA: учебный ключ 2048 бит, создан OpenSSL; подпись RSA_SIG сделана командой
 * openssl dgst -sha256 -sign. ЭТОТ КЛЮЧ ОПУБЛИКОВАН - только для проверки кода.
 * DH: закрытые ключи a, b и ожидаемый общий секрет посчитаны pow() в Python.
 */
final class AsymVectors {
    private AsymVectors() {
    }

    static final String RSA_N =
        "d21cbe6f224249c5552d3ff411d837d6a95640609eac0543f4a5067a5b02f944"
        + "aefd9d68389c24ec4bd7257a56a0f9e9a1757cb64188849ee494fe6672584f02"
        + "911181901fa79c327b3157b1994fe344c8289792108d4d04763c16917a94b409"
        + "500ad910d1190cb2953e13d1903b7a0691ae08b4bb6a2d396905dfb5b3d53a54"
        + "5d1abc56f78d5c4ded69dc3708a4f750ae769a48eb6e796af302a6c5f2f61675"
        + "164e797207e954376aeab0d822eeb542c103513d610357e61aa9c705255a78ec"
        + "0acd70b39d48849db9a077b198e38c8eb922f5166b54ae3942e879735781c207"
        + "497de8989dabd0c8d0ba4c28d3b24827b3caeab6b6e5a493c0e982d9de1080e5";
    static final String RSA_D =
        "046f29dc805d7d9279439d1bcf3c333be16ccd44cff14009ff684094a57943e4"
        + "771629ba2a73aec100b124963d7997a304e8668b48efc622571f3a406dd72577"
        + "b94ca461a6faf845d276c16bbaffac837f98b482fd896f795e8838b54f134354"
        + "39c8ec0606bbac80d3eee3c12f5c5d2d021d760b6000c6f0f5218db430e2e606"
        + "e6fa3cc4a34e506e81f15fd36b7d43b54a4cb23d37b78f49a08829159c036155"
        + "1428e5b033a2a570830712cbee0386a24a338a4d59baa15bcd4027751e07d77e"
        + "5327ad7448170ebc596865272eecb29517fa0e29bccd28932c07552702c52f6b"
        + "980fd1bf0b678929364752690ecc5cc7a37344bf12fd33c5272e51f504d651a3";
    static final String RSA_E = "010001";
    static final String RSA_MSG = "d0a1d0bfd180d0b0d0b2d0bed187d0bdd0b8d0ba204e6f6b696120333130393a"
        + "20d183d187d0b5d0b1d0bdd0b0d18f20d0bfd0bed0b4d0bfd0b8d181d18c";
    static final String RSA_SIG =
        "84746a3164e9633c951463aea7d20f04f86547aabcf3d9aafbeccef7facb193d"
        + "5b4ab248a3cf8f47338cf3a1203123672fcb10ea384e474a600bb3e1d482a7a7"
        + "ad59cf3a5457a626817577b223997e6b3f792927794ab1266d996e178f5f2750"
        + "60feeb50f3c31d720600728ca4cf88ebe0e14ea034ac7fd835ecf90049fb9767"
        + "b6901cd38cc8e17507e0c5549e9628587a75b965f77e6d44cb542bb9f6013157"
        + "587bddf8416a45cd4cd70826bb3c096b0c517c1b0f66540f1636beec0428a1d3"
        + "40175c93d3a83092b7641fcf82c2c5221572f07a4ce4679f967b6cdffc21eec3"
        + "78bbd89ff7c9afcbe2683e3671eca54fe16dfff75685cb1fa06f7b02aede3ec5";

    static final String DH_A = "b7ff4441926fa76ba85a6c236e3713a13ba39173ca065f37275ecb2ed0099b61";
    static final String DH_B = "e2644f827c867c6caeebd058962973ebb8c6e3cc60a26b0b6211fbc2930c83a9";
    static final String DH_SHARED =
        "b350011c3455b7840e757995804bdb23b63a6224223b978b88223d63cba50e61"
        + "8420d76e04c88b884821627b96a2699b4890c669cc739ad26e121bd049d77a02"
        + "1470b1e17eed5dbffa7e6fdc38a457812b65caf616de26ac581de17512b3d738"
        + "4adb86bb5ba091163f57b7aaffa00f965ee8c37f267821b4c0c2c2b225a4a4d2"
        + "7b382a60a0f7a4478996825ab6b3bc15ed2ded9c1f7a07c53da7355c537b4e61"
        + "ed316ba9404694001eee7dbfc6cac86e4352c55caff85f7b407b9f660487b4c6"
        + "6d4f4b9a96ec253437f7acb8577256b612e2a63b1e76d84001b6f302da4fba1e"
        + "620953f39a11046dba32ebf9f44bc668b8222a1e0a50cbf52a8b71ecf0151c94";
}
