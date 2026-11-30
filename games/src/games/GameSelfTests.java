package games;

/**
 * Самопроверка игр: отпечатки (CRC-32) миров и симуляций с фиксированным зерном. Эталоны
 * посчитаны тем же кодом на ПК: если телефон считает иначе - где-то расходится арифметика.
 */
public final class GameSelfTests implements SelfTestSource {

    public GameSelfTests() {
    }

    public void addTo(SelfTest t) {
        add(t);
    }

    static final String FACTORY = "4102313b/775 9e4994b8/775";
    /** Карты девяти модификаторов и 3200 тиков колонии (заказ, рынок, наука, буря, жилы). */
    static final String FACTORY_ECO = "d9cd31cc/20736 c6622fcb/1069";
    /** Энергосеть (день/ночь, солнце, батарея, ТЭЦ, ЛЭП) и программируемый контроллер. */
    static final String FACTORY_PWR = "90/10 100% 8e696bc4/880";
    /** Пиксели всех картинок изометрии и три кадра 3D своим растеризатором (только целые числа). */
    static final String FACTORY_ISO = "e34a090a/100128";
    static final String FACTORY_3D = "15b5be11/59392 12425b58/59392 62f4db98/59392";
    static final String VOXEL = "e6566b78/55296";
    static final String VOXEL_EDIT = "23,10,25 9f929403/55296 a3772810/558";
    static final String VOXEL_3D = "c7310bc/18432 808bc707/18432 5cb81071/18432 30aa125e/18432";
    /** Весь «Поход» по сценарию: шаг/шагов, сумка, мир, сохранение. */
    static final String VOXEL_QUEST = "8/719 957b0ac1/32 911e1d0b/55296 7cb305d8/624";
    /** Живой мир: песок, вода, росток, ночь с лампами, жители в кадре: мир, свет, кадр. */
    static final String VOXEL_LIFE = "656e97dc/55296 aab9414f/13824 fd46df0/18432";
    static final String BLOCKS = "43265078/16384";
    static final String ROGUE = "108db33/2679 be8e5b4e/2679";
    static final String RPG = "c62fd02b/78 7aca1f94/748";
    /** Ралли: три заезда физики (2 автопилотом, 1 заданными нажатиями с OBB) и три кадра 3D. */
    static final String RALLY = "99da0b4c/1860 9f897553/1860 ae1d9905/1860 a199e38d/1240";
    static final String RALLY_3D = "97e7d9f3/81920 c907dad8/81920 6e72c44a/81920";
    /** Неонград: заезды (кольцо, дрифт с OBB, драг, спринт), три ночных кадра 3D, карьера и тюнинг. */
    static final String NEON = "17acfe49/64 691d5a0a/13 a5b58cbe/14 f169d8a9/39";
    static final String NEON_3D = "1169f951/81920 a5c4a4b0/81920 214bab11/81920";
    static final String NEON_CAREER = "bf272228/34 ced38240/168";
    /** Лучина: бой (поединки + Звонарь), маршрут по миру с гибелью и уровнем, три кадра 3D. */
    static final String LUCHINA_COMBAT = "a96bd47f/23808 4f797878/23808 ffa49a77/1488 1776";
    static final String LUCHINA_WORLD = "6299e010/78864 1468 53";
    static final String LUCHINA_3D = "b8ecc555/81920 c6a460db/81920 94def0ef/81920";

    static void add(SelfTest t) {
        t.add("Цех: карта и 400 тиков", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.factory.SelfCheck.fingerprint(), FACTORY);
                return null;
            }
        });
        t.add("Цех: карты, заказы, наука", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.factory.SelfCheck.economy(), FACTORY_ECO);
                return null;
            }
        });
        t.add("Цех: энергосеть и контроллер", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.factory.SelfCheck.power(), FACTORY_PWR);
                return null;
            }
        });
        t.add("Цех: картинки изометрии", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.factory.SelfCheck.iso(), FACTORY_ISO);
                return null;
            }
        });
        t.add("Цех: кадры 3D", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.factory.SelfCheck.view3d(), FACTORY_3D);
                return null;
            }
        });
        // скорость: проверки всегда OK, в подробностях - мс на кадр на этом телефоне
        t.add("Цех: скорость изометрии", new SelfTest.Case() {
            public String run() throws Exception {
                return games.factory.SelfCheck.speedIso(20);
            }
        });
        t.add("Цех: скорость 3D (свой)", new SelfTest.Case() {
            public String run() throws Exception {
                return games.factory.SelfCheck.speed3d(20);
            }
        });
        t.add("Цех: 3D через M3G", new SelfTest.Case() {
            public String run() throws Exception {
                return games.factory.SelfCheck.m3g(20);
            }
        });
        t.add("Твердь: остров 48x48x24", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.voxel.SelfCheck.fingerprint(), VOXEL);
                return null;
            }
        });
        t.add("Твердь: ломать и ставить лучом", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.voxel.SelfCheck.edit(), VOXEL_EDIT);
                return null;
            }
        });
        t.add("Твердь: кадры 3D", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.voxel.SelfCheck.render(), VOXEL_3D);
                return null;
            }
        });
        t.add("Твердь: «Поход» по сценарию", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.voxel.SelfCheck.quest(), VOXEL_QUEST);
                return null;
            }
        });
        t.add("Твердь: живой мир и лампы", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.voxel.SelfCheck.life(), VOXEL_LIFE);
                return null;
            }
        });
        t.add("Твердь: скорость 3D", new SelfTest.Case() {
            public String run() throws Exception {
                return games.voxel.SelfCheck.speed(20);
            }
        });
        t.add("Недра: мир 256x64", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.blocks.SelfCheck.fingerprint(), BLOCKS);
                return null;
            }
        });
        t.add("Подземелье: поход и 60 шагов", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.rogue.SelfCheck.fingerprint(), ROGUE);
                return null;
            }
        });
        t.add("Сказ: сохранение отряда", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.rpg.SelfCheck.fingerprint(), RPG);
                return null;
            }
        });
        t.add("Недра: скорость", new SelfTest.Case() {
            public String run() throws Exception {
                return games.blocks.SelfCheck.speed(20);
            }
        });
        t.add("Подземелье: скорость", new SelfTest.Case() {
            public String run() throws Exception {
                return games.rogue.SelfCheck.speed(20);
            }
        });
        t.add("Сказ: скорость", new SelfTest.Case() {
            public String run() throws Exception {
                return games.rpg.SelfCheck.speed(20);
            }
        });
        t.add("Ралли: физика, 3 привода", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.rally.SelfCheck.fingerprint(), RALLY);
                return null;
            }
        });
        t.add("Ралли: кадры 3D", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.rally.SelfCheck.view3d(), RALLY_3D);
                return null;
            }
        });
        t.add("Ралли: скорость", new SelfTest.Case() {
            public String run() throws Exception {
                return games.rally.SelfCheck.speed(20);
            }
        });
        t.add("Ралли: пресеты физики", new SelfTest.Case() {
            public String run() throws Exception {
                return games.rally.SelfCheck.presets();
            }
        });
        t.add("Неонград: заезды, соперники, дрифт, драг", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.neon.SelfCheck.race(), NEON);
                return null;
            }
        });
        t.add("Неонград: ночные кадры 3D", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.neon.SelfCheck.view3d(), NEON_3D);
                return null;
            }
        });
        t.add("Неонград: карьера и тюнинг", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.neon.SelfCheck.career(), NEON_CAREER);
                return null;
            }
        });
        t.add("Неонград: скорость", new SelfTest.Case() {
            public String run() throws Exception {
                return games.neon.SelfCheck.speed(20);
            }
        });
        t.add("Лучина: бой и боссы", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.luchina.SelfCheck.combat(), LUCHINA_COMBAT);
                return null;
            }
        });
        t.add("Лучина: мир и смерть", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.luchina.SelfCheck.world(), LUCHINA_WORLD);
                return null;
            }
        });
        t.add("Лучина: кадры 3D", new SelfTest.Case() {
            public String run() throws Exception {
                SelfTest.eq("отпечаток", games.luchina.SelfCheck.render(), LUCHINA_3D);
                return null;
            }
        });
        t.add("Лучина: Башня Пепла (1..9)", new SelfTest.Case() {
            public String run() throws Exception {
                return games.luchina.SelfCheck.tower();
            }
        });
        t.add("Лучина: скорость (плавный 2D)", new SelfTest.Case() {
            public String run() throws Exception {
                return games.luchina.SelfCheck.speed(20);
            }
        });
        t.add("Лучина: скорость (пиксель)", new SelfTest.Case() {
            public String run() throws Exception {
                return games.luchina.SelfCheck.speedPixel(20);
            }
        });
        t.add("Орбита: космос, орбита, 3D, бой", new SelfTest.Case() {
            public String run() throws Exception {
                return games.orbit.SelfCheck.run();
            }
        });
        t.add("Схема: 14 уровней, КЗ, DFF", new SelfTest.Case() {
            public String run() throws Exception {
                return games.circuit.SelfCheck.run();
            }
        });
        t.add("Память: смена тяжёлых 3D-игр", new SelfTest.Case() {
            public String run() throws Exception {
                Runtime rt = Runtime.getRuntime();
                System.gc();
                long f0 = rt.freeMemory() / 1024;
                long minF = f0;
                games.rally.SelfCheck.speed(2);
                minF = Math.min(minF, rt.freeMemory() / 1024);
                System.gc();
                games.neon.SelfCheck.speed(2);
                minF = Math.min(minF, rt.freeMemory() / 1024);
                System.gc();
                games.luchina.SelfCheck.speed(2);
                minF = Math.min(minF, rt.freeMemory() / 1024);
                System.gc();
                games.factory.SelfCheck.speed3d(2);
                minF = Math.min(minF, rt.freeMemory() / 1024);
                System.gc();
                games.voxel.SelfCheck.speed(2);
                minF = Math.min(minF, rt.freeMemory() / 1024);
                System.gc();
                long fEnd = rt.freeMemory() / 1024;
                return "старт " + f0 + " -> мин " + minF + " -> после GC " + fEnd + " КБ";
            }
        });
    }
}
