#!/usr/bin/env bash
# Быстрая сводная проверка всех 8 игр на ПК: компиляция под CLDC 1.1 + 24 эталонных проверки (все CRC-32).
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")"
J="${JAVA_HOME:+$JAVA_HOME/bin}"
T=./tools
OUT=build/master_check
rm -rf "$OUT" && mkdir -p "$OUT/cldc" "$OUT/cls"
find src -name "*.java" > "$OUT/src.txt"
"$J/java" -cp $T/ecj-3.7.2.jar org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR \
  -bootclasspath "$T/cldcapi11-2.0.4.jar;$T/nokiaui-stub.jar;$T/midpapi20-2.0.4.jar;$T/microemu-jsr-75-2.0.4.jar;$T/m3g-stub.jar" \
  -d "$OUT/cldc" @"$OUT/src.txt"
echo "CLDC compile ALL 8 games OK"
"$J/javac" --release 8 -encoding UTF-8 -nowarn -cp "$OUT/cldc;$T/midpapi20-2.0.4.jar;$T/cldcapi11-2.0.4.jar" \
  -d "$OUT/cls" tools/shim/javax/microedition/lcdui/*.java test/games/MasterIntegrityTest.java
"$J/java" -Dfile.encoding=UTF-8 -cp "$OUT/cls;$OUT/cldc;$T/midpapi20-2.0.4.jar" games.MasterIntegrityTest
