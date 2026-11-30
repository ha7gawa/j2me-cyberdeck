#!/usr/bin/env bash
# Download third-party J2ME build tools from Maven Central and compile local API stubs.
# Run once before building any MIDlet:  ./tools/fetch_deps.sh
set -euo pipefail
cd "$(dirname "$0")"

JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"

fetch() {
  local name="$1" url="$2"
  if [ -f "$name" ]; then
    echo "exists: $name"
    return
  fi
  echo "downloading $name..."
  curl -fsSL -o "$name" "$url"
}

fetch ecj-3.7.2.jar \
  "https://repo1.maven.org/maven2/org/eclipse/jdt/core/compiler/ecj/3.7.2/ecj-3.7.2.jar"
fetch proguard-base-6.2.2.jar \
  "https://repo1.maven.org/maven2/net/sf/proguard/proguard-base/6.2.2/proguard-base-6.2.2.jar"
fetch cldcapi11-2.0.4.jar \
  "https://repo1.maven.org/maven2/org/microemu/cldcapi11/2.0.4/cldcapi11-2.0.4.jar"
fetch midpapi20-2.0.4.jar \
  "https://repo1.maven.org/maven2/org/microemu/midpapi20/2.0.4/midpapi20-2.0.4.jar"
fetch microemu-jsr-75-2.0.4.jar \
  "https://repo1.maven.org/maven2/org/microemu/microemu-jsr-75/2.0.4/microemu-jsr-75-2.0.4.jar"
fetch microemu-jsr-120-2.0.4.jar \
  "https://repo1.maven.org/maven2/org/microemu/microemu-jsr-120/2.0.4/microemu-jsr-120-2.0.4.jar"

# Compile minimal compile-time stubs (Nokia UI, MMAPI, M3G) from local sources
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac
BASE_CP="cldcapi11-2.0.4.jar${SEP}midpapi20-2.0.4.jar"

build_stub() {
  local dir="$1" out="$2"
  if [ -d "$dir" ]; then
    rm -rf "_tmp_$dir" && mkdir -p "_tmp_$dir"
    find "$dir" -name '*.java' > "_tmp_$dir.list"
    "$JAVA" -cp ecj-3.7.2.jar org.eclipse.jdt.internal.compiler.batch.Main \
      -source 1.3 -target 1.3 -encoding UTF-8 -nowarn \
      -bootclasspath "$BASE_CP" -d "_tmp_$dir" @"_tmp_$dir.list"
    (cd "_tmp_$dir" && "$JAR" cf "../$out" .)
    rm -rf "_tmp_$dir" "_tmp_$dir.list"
    echo "built stub: $out"
  fi
}

build_stub nokiaui-stub nokiaui-stub.jar
build_stub mmapi-stub mmapi-stub.jar
build_stub m3gstub m3g-stub.jar
echo "All build dependencies are ready in $(pwd)."
