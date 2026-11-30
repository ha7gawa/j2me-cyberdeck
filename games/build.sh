#!/usr/bin/env bash
# Build Games (MIDP-2.0 / CLDC-1.1): 10 zero-float, zero-asset J2ME games in a single <1 MB JAR.
set -euo pipefail
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
T="${TOOLS_DIR:-../tools}"
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
LIBS="$T/cldcapi11-2.0.4.jar${SEP}$T/nokiaui-stub.jar${SEP}$T/midpapi20-2.0.4.jar${SEP}$T/microemu-jsr-75-2.0.4.jar${SEP}$T/m3g-stub.jar"
VERSION=0.10.1
OUT=build/run_$(date +%Y%m%d_%H%M%S)_$$
mkdir -p "$OUT/classes" "$OUT/pv" "$OUT/stage" dist
find src -name '*.java' > "$OUT/sources.txt"
"$JAVA" -cp "$T/ecj-3.7.2.jar" org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR \
  -bootclasspath "$LIBS" -d "$OUT/classes" @"$OUT/sources.txt"
R="$(pwd -W 2>/dev/null || pwd)"
TR="$(cd "$T" && (pwd -W 2>/dev/null || pwd))"
cat > "$OUT/proguard.pro" <<PRO
-injars $R/$OUT/classes
-outjars $R/$OUT/pv
-libraryjars $TR/cldcapi11-2.0.4.jar${SEP}$TR/nokiaui-stub.jar${SEP}$TR/midpapi20-2.0.4.jar${SEP}$TR/microemu-jsr-75-2.0.4.jar${SEP}$TR/m3g-stub.jar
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
MIDlet-1: Games,,games.Main
MIDlet-Name: Games
MIDlet-Vendor: j2me-cyberdeck
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MF
rm -f dist/Games.jar
(cd "$OUT/stage" && "$JAR" cfm "$R/dist/Games.jar" "$R/$OUT/MANIFEST.MF" .)
size=$(stat -c%s dist/Games.jar 2>/dev/null || wc -c < dist/Games.jar)
{ cat "$OUT/MANIFEST.MF"; echo "MIDlet-Jar-URL: Games.jar"; echo "MIDlet-Jar-Size: $size"; } > dist/Games.jad
echo "built dist/Games.jar ($size bytes)"
