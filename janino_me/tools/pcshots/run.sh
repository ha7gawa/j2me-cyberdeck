#!/bin/bash
# Снимки настоящих холстов конструктора на ПК: подмена lcdui (Canvas/Graphics/Font на Java2D,
# без сглаживания, цвета RGB565). Сначала bash build.sh. Использование: bash tools/pcshots/run.sh <пустая папка>
set -e
cd "$(dirname "$0")/../.."
J="/c/Program Files/Microsoft/jdk-11-hotspot/bin"
T=./tools
OUT="$1"; mkdir -p "$OUT/cls" "$OUT/png"
"$J/javac" --release 8 -encoding UTF-8 -nowarn -cp "build/mclasses;$T/midpapi20-2.0.4.jar;$T/cldcapi11-2.0.4.jar" \
  -d "$OUT/cls" tools/pcshots/shim/javax/microedition/lcdui/*.java tools/pcshots/jmec/ui/ShotTest.java test/jmec/ui/ExprTest.java test/jmec/ui/BlocksTest.java
"$J/java" -cp "$OUT/cls;build/mclasses;$T/midpapi20-2.0.4.jar" jmec.ui.ShotTest examples "$OUT/png"
"$J/java" -cp "$OUT/cls;build/mclasses;build/res;$T/midpapi20-2.0.4.jar" jmec.ui.ExprTest examples | tail -1
