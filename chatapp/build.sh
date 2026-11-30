#!/usr/bin/env bash
# Build NokiaChat (MIDP-2.0 / CLDC-1.1): Telegram + AI chat client over Noise IK.
set -euo pipefail
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
T="${TOOLS_DIR:-../tools}"
S=../spravochnik/src/sprav
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
LIBS="$T/cldcapi11-2.0.4.jar${SEP}$T/nokiaui-stub.jar${SEP}$T/midpapi20-2.0.4.jar${SEP}$T/mmapi-stub.jar${SEP}$T/microemu-jsr-75-2.0.4.jar"
OUT=build
VERSION=0.8.2

SHARED="Light SelfTest SelfTests SpeedTests Book Diagram TgMedia ReaderHost ReadView Store Hex ChaCha20 Poly1305 ChaChaPoly Sha256 Drbg X25519 NoiseIK GwClient GwPipe GwUi Inflate EntropyCanvas ResultLog"

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/pv" "$OUT/stage" dist
: > "$OUT/sources.txt"
for c in $SHARED; do echo "$S/$c.java" >> "$OUT/sources.txt"; done
find src -name '*.java' >> "$OUT/sources.txt"
"$JAVA" -cp "$T/ecj-3.7.2.jar" org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR \
  -bootclasspath "$LIBS" -d "$OUT/classes" @"$OUT/sources.txt"
R="$(pwd -W 2>/dev/null || pwd)"
TR="$(cd "$T" && (pwd -W 2>/dev/null || pwd))"
cat > "$OUT/proguard.pro" <<PRO
-injars $R/$OUT/classes
-outjars $R/$OUT/pv
-libraryjars $TR/cldcapi11-2.0.4.jar${SEP}$TR/nokiaui-stub.jar${SEP}$TR/midpapi20-2.0.4.jar${SEP}$TR/mmapi-stub.jar${SEP}$TR/microemu-jsr-75-2.0.4.jar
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
MIDlet-1: NokiaChat,,sprav.ChatMain
MIDlet-Name: NokiaChat
MIDlet-Vendor: j2me-cyberdeck
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MF
rm -f dist/NokiaChat.jar
(cd "$OUT/stage" && "$JAR" cfm "$R/dist/NokiaChat.jar" "$R/$OUT/MANIFEST.MF" .)
size=$(stat -c%s dist/NokiaChat.jar 2>/dev/null || wc -c < dist/NokiaChat.jar)
{ cat "$OUT/MANIFEST.MF"; echo "MIDlet-Jar-URL: NokiaChat.jar"; echo "MIDlet-Jar-Size: $size"; } > dist/NokiaChat.jad
echo "built dist/NokiaChat.jar ($size bytes)"
