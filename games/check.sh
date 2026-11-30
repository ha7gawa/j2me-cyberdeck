#!/usr/bin/env bash
# Проверка одной игры без телефона.
#   bash check.sh <пакет> <пустая папка для результатов>      например: bash check.sh rogue /c/.../out1
# 1) компиляция общего кода + games.<пакет> компилятором ECJ под CLDC 1.1/MIDP 2.0 (как для телефона);
# 2) тесты test/games/<пакет>/*.java на обычной Java с подменой экрана tools/shim
#    (Canvas/Graphics/Font/Image на Java2D, 128x160, цвета RGB565, без сглаживания).
#    Класс с main и именем *Test запускается с аргументом <папка>/png - туда тесты кладут снимки.
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")"
PKG="$1"
OUT="$2"
J="${JAVA_HOME:+$JAVA_HOME/bin}"
T=./tools
mkdir -p "$OUT/cldc" "$OUT/cls" "$OUT/png"
{ ls src/games/*.java | grep -v GameSelfTests; find src/games/racecore "src/games/$PKG" -name "*.java" | sort -u; } > "$OUT/src.txt"
"$J/java" -cp $T/ecj-3.7.2.jar org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR \
  -bootclasspath "$T/cldcapi11-2.0.4.jar;$T/nokiaui-stub.jar;$T/midpapi20-2.0.4.jar;$T/microemu-jsr-75-2.0.4.jar;$T/m3g-stub.jar" -d "$OUT/cldc" @"$OUT/src.txt"
echo "CLDC compile OK"
TESTS=$(find "test/games/$PKG" -name '*.java' 2>/dev/null || true)
if [ -z "$TESTS" ]; then echo "no tests"; exit 0; fi
"$J/javac" --release 8 -encoding UTF-8 -nowarn -cp "$OUT/cldc;$T/midpapi20-2.0.4.jar;$T/cldcapi11-2.0.4.jar" \
  -d "$OUT/cls" tools/shim/javax/microedition/lcdui/*.java $TESTS
for f in $TESTS; do
  c=$(basename "$f" .java)
  case "$c" in *Test)
    echo "=== $c"
    "$J/java" -Dfile.encoding=UTF-8 -cp "$OUT/cls;$OUT/cldc;$T/midpapi20-2.0.4.jar" "games.$PKG.$c" "$OUT/png"
  esac
done
