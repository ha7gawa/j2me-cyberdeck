#!/bin/bash
# Компилирует порт Janino только с библиотеками телефона (CLDC 1.1 + MIDP 2.0)
# и группирует ошибки. Использование: bash check.sh [N строк сводки]
cd "$(dirname "$0")"
J="${JAVA_HOME:+$JAVA_HOME/bin}"
T=./tools
find src compat -name "*.java" > build/files.txt
rm -rf build/classes && mkdir -p build/classes
"$J/java" -cp $T/ecj-3.7.2.jar org.eclipse.jdt.internal.compiler.batch.Main \
  -source 1.3 -target 1.3 -nowarn -encoding ISO-8859-1 -proceedOnError \
  -bootclasspath "$T/cldcapi11-2.0.4.jar;$T/midpapi20-2.0.4.jar" \
  -d build/classes @build/files.txt > build/ecj.log 2>&1
tail -1 build/ecj.log
PYTHONIOENCODING=utf-8 python -I - "${1:-40}" <<'PY'
import re, sys, collections
s = open('build/ecj.log', encoding='utf-8', errors='replace').read()
msgs = collections.Counter()
for b in s.split('----------'):
    lines = [l for l in b.strip().splitlines() if l.strip()]
    if not lines or 'ERROR' not in lines[0]:
        continue
    m = re.sub(r'\(.*?\)', '(..)', lines[-1].strip())
    msgs[m] += 1
for m, c in msgs.most_common(int(sys.argv[1])):
    print('%5d %s' % (c, m))
PY
