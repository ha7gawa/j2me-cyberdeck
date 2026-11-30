#!/usr/bin/env bash
# Build CarLab (MIDP-2.0 / CLDC-1.1): 2D/3D OBB rigid-body vehicle physics laboratory.
set -euo pipefail
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
T="${TOOLS_DIR:-../tools}"
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
LIBS="$T/cldcapi11-2.0.4.jar${SEP}$T/nokiaui-stub.jar${SEP}$T/midpapi20-2.0.4.jar${SEP}$T/microemu-jsr-75-2.0.4.jar"
OUT=build
VERSION=0.2.0

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/pv" "$OUT/stage" dist
find src -name '*.java' > "$OUT/sources.txt"
"$JAVA" -cp "$T/ecj-3.7.2.jar" org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR \
  -bootclasspath "$LIBS" -d "$OUT/classes" @"$OUT/sources.txt"
R="$(pwd -W 2>/dev/null || pwd)"
TR="$(cd "$T" && (pwd -W 2>/dev/null || pwd))"
cat > "$OUT/proguard.pro" <<PRO
-injars $R/$OUT/classes
-outjars $R/$OUT/pv
-libraryjars $TR/cldcapi11-2.0.4.jar${SEP}$TR/nokiaui-stub.jar${SEP}$TR/midpapi20-2.0.4.jar${SEP}$TR/microemu-jsr-75-2.0.4.jar
-microedition
-dontshrink
-dontoptimize
-dontobfuscate
-dontnote
PRO
"$JAVA" -jar "$T/proguard-base-6.2.2.jar" @"$OUT/proguard.pro" > "$OUT/proguard.log"
if grep -qiE "error|exception" "$OUT/proguard.log"; then cat "$OUT/proguard.log"; exit 1; fi
cp -r "$OUT/pv/." "$OUT/stage/"
cat > "$OUT/MANIFEST.MF" <<MF
MIDlet-1: CarLab,,carlab.Main
MIDlet-Name: CarLab
MIDlet-Vendor: j2me-cyberdeck
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MF
rm -f dist/CarLab.jar
(cd "$OUT/stage" && "$JAR" cfm "$R/dist/CarLab.jar" "$R/$OUT/MANIFEST.MF" .)
size=$(stat -c%s dist/CarLab.jar 2>/dev/null || wc -c < dist/CarLab.jar)
{ cat "$OUT/MANIFEST.MF"; echo "MIDlet-Jar-URL: CarLab.jar"; echo "MIDlet-Jar-Size: $size"; } > dist/CarLab.jad
echo "built dist/CarLab.jar ($size bytes)"
