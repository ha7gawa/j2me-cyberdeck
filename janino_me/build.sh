#!/usr/bin/env bash
# Build JmeJavac (MIDP-2.0 / CLDC-1.1): on-device Java compiler (Janino port),
# visual block builder, code editor, and bytecode VM runner.
set -euo pipefail
cd "$(dirname "$0")"
VERSION=0.7.7
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
PY="$(command -v python3 || command -v python)"
T_DIR="${TOOLS_DIR:-../tools}"
T="$(cd "$T_DIR" && (pwd -W 2>/dev/null || pwd))"
R="$(pwd -W 2>/dev/null || pwd)"
B="$R/build"
SEP=":"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";" ;; esac

mkdir -p build gen/vm dist

# 1. Generate JME VM bridge from API stubs and compile
"$PY" -I tools/gen_bridge.py gen "$T/cldcapi11-2.0.4.jar" "$T/midpapi20-2.0.4.jar" > /dev/null
find src compat midlet vm gen -name "*.java" > build/files_all.txt
rm -rf build/mclasses && mkdir -p build/mclasses
"$JAVA" -cp "$T/ecj-3.7.2.jar" org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.1 -nowarn -encoding UTF-8 -inlineJSR \
  -bootclasspath "$T/cldcapi11-2.0.4.jar${SEP}$T/midpapi20-2.0.4.jar${SEP}$T/microemu-jsr-75-2.0.4.jar" \
  -d build/mclasses @build/files_all.txt

# 2. Bundle API class stubs (.clazz), VM bridge, examples, snippets, and Janino license
rm -rf build/api_src build/res && mkdir -p build/api_src build/res/api
(cd build/api_src && for j in cldcapi11-2.0.4 midpapi20-2.0.4 microemu-jsr-75-2.0.4; do
   "$JAR" xf "$T/$j.jar"; done)
(cd build/api_src && find . -name "*.class" | while read -r f; do
   mkdir -p "../res/api/$(dirname "$f")"; cp "$f" "../res/api/${f%.class}.clazz"; done)
cp LICENSE-janino.txt build/res/
mkdir -p build/res/vm && cp gen/vm/bridge.bin gen/vm/types.txt build/res/vm/
mkdir -p build/res/examples && cp examples/*.java build/res/examples/ && cp examples/*.blk build/res/examples/
cp snippets/snippets.txt build/res/

# 3. Package raw JAR
rm -rf build/stage && mkdir -p build/stage
cp -r build/mclasses/* build/stage/
cp -r build/res/* build/stage/
cat > build/MANIFEST.MF <<EOF
Manifest-Version: 1.0
MIDlet-1: JME Javac,,jmec.ui.JavacMidlet
MIDlet-Name: JME Javac
MIDlet-Vendor: j2me-cyberdeck
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
EOF
rm -f build/raw.jar
(cd build/stage && "$JAR" cfm ../raw.jar ../MANIFEST.MF .)

# 4. ProGuard shrink, obfuscate, and CLDC preverify
cat > build/midlet.pro <<EOF
-injars $B/raw.jar
-outjars $R/dist/JmeJavac.jar
-libraryjars $T/cldcapi11-2.0.4.jar
-libraryjars $T/midpapi20-2.0.4.jar
-libraryjars $T/microemu-jsr-75-2.0.4.jar
-microedition
-keep public class jmec.ui.JavacMidlet
-keep public class jmec.JmeCompiler { public *; }
-keep public class jmec.JmeCompiler\$Output { public *; }
-keep public class jmec.ProjectBuilder { public *; }
-keep public class jmec.ProjectBuilder\$Result { public *; }
-keep public class jmevm.Vm { public *; }
-keep public interface jmevm.VmHost { *; }
-dontoptimize
-dontnote
-dontwarn
-adaptresourcefilenames
EOF
"$JAVA" -jar "$T/proguard-base-6.2.2.jar" @build/midlet.pro > build/proguard.log 2>&1 || { tail -20 build/proguard.log; exit 1; }
SIZE=$(stat -c %s dist/JmeJavac.jar 2>/dev/null || wc -c < dist/JmeJavac.jar)
cat > dist/JmeJavac.jad <<EOF
MIDlet-1: JME Javac,,jmec.ui.JavacMidlet
MIDlet-Jar-Size: $SIZE
MIDlet-Jar-URL: JmeJavac.jar
MIDlet-Name: JME Javac
MIDlet-Vendor: j2me-cyberdeck
MIDlet-Version: $VERSION
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
EOF
echo "built dist/JmeJavac.jar ($SIZE bytes)"
