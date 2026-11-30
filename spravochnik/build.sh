#!/usr/bin/env bash
# Build Spravochnik (MIDP-2.0 / CLDC-1.1): offline CS & engineering encyclopedia + .spb book reader.
set -euo pipefail
cd "$(dirname "$0")"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
T="${TOOLS_DIR:-../tools}"
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
LIBS="$T/cldcapi11-2.0.4.jar${SEP}$T/nokiaui-stub.jar${SEP}$T/midpapi20-2.0.4.jar${SEP}$T/microemu-jsr-75-2.0.4.jar${SEP}$T/microemu-jsr-120-2.0.4.jar${SEP}$T/m3g-stub.jar"
OUT=build/app
VERSION=0.55.0
VENDOR="j2me-cyberdeck"

rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/pv" dist
find src -name '*.java' > "$OUT/sources.txt"
"$JAVA" -cp "$T/ecj-3.7.2.jar" org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -encoding UTF-8 -nowarn -inlineJSR -g:none \
  -bootclasspath "$LIBS" -d "$OUT/classes" @"$OUT/sources.txt"
R="$(pwd -W 2>/dev/null || pwd)"
TR="$(cd "$T" && (pwd -W 2>/dev/null || pwd))"
cat > "$OUT/proguard.pro" <<PRO
-injars $R/$OUT/classes
-outjars $R/$OUT/pv
-libraryjars $TR/cldcapi11-2.0.4.jar${SEP}$TR/nokiaui-stub.jar${SEP}$TR/midpapi20-2.0.4.jar${SEP}$TR/microemu-jsr-75-2.0.4.jar${SEP}$TR/microemu-jsr-120-2.0.4.jar${SEP}$TR/m3g-stub.jar
-microedition
-dontshrink
-dontoptimize
-dontobfuscate
-dontnote
PRO
"$JAVA" -jar "$T/proguard-base-6.2.2.jar" @"$OUT/proguard.pro" > "$OUT/proguard.log"
if grep -qiE "error|exception" "$OUT/proguard.log"; then cat "$OUT/proguard.log"; exit 1; fi

package() {
  local jar="$1" title="$2" stage="$3"
  cp -r "$OUT/pv/." "$stage/"
  cat > "$stage.mf" <<MF
MIDlet-1: $title,,sprav.Main
MIDlet-Name: $title
MIDlet-Vendor: $VENDOR
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MF
  rm -f "dist/$jar.jar"
  if command -v 7z >/dev/null 2>&1; then
    mkdir -p "$stage/META-INF"
    { echo "Manifest-Version: 1.0"; cat "$stage.mf"; echo ""; } | sed 's/$/\r/' > "$stage/META-INF/MANIFEST.MF"
    (cd "$stage" && 7z a -tzip -mm=Deflate -mx=9 -mfb=258 -mpass=15 "$R/dist/$jar.jar" . >/dev/null)
  else
    (cd "$stage" && "$JAR" cfm "$R/dist/$jar.jar" "$R/$stage.mf" .)
  fi
  local size
  size=$(stat -c%s "dist/$jar.jar" 2>/dev/null || wc -c < "dist/$jar.jar")
  { cat "$stage.mf"; echo "MIDlet-Jar-URL: $jar.jar"; echo "MIDlet-Jar-Size: $size"; } > "dist/$jar.jad"
  echo "built dist/$jar.jar ($size bytes) - $title"
}

S="$OUT/stage_main"
mkdir -p "$S/book"
PY="$(command -v python3 || command -v python)"
"$PY" tools/pack_book.py book "$S/book"
package Spravochnik Spravochnik "$S"
