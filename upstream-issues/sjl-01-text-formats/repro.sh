#!/usr/bin/env bash
# Runs repro.scala on the JVM and Scala Native, then each link-*.scala on the JVM and links it on Scala Native.
set -u
cd "$(dirname "$0")"
bugs=0

echo "== JVM: repro.scala"
scala-cli run repro.scala --platform jvm -q 2>&1 | grep -v '^\['
echo "== Scala Native: repro.scala"
out=$(scala-cli run repro.scala -q 2>&1 | grep -v '^\[')
echo "$out"
echo "$out" | grep -q '^BUG' && bugs=1
echo "$out" | grep -q '^OK' || echo "$out" | grep -q '^BUG' || { echo "RESULT: INCONCLUSIVE (repro.scala did not run on Native)"; exit 0; }

check() { # file, expected linker message (regex)
  echo "== $1: JVM output"
  scala-cli run "$1" --platform jvm -q 2>&1 | grep -v '^\[' | tail -1
  echo "== $1: Scala Native link"
  local link; link=$(scala-cli run "$1" 2>&1)
  echo "$link" | grep -E 'unreachable symbols|Unknown (method|static method|type)' | sort -u
  if echo "$link" | grep -qE "$2"; then echo "BUG: $1 does not link on Native"; bugs=1
  else echo "OK: $1 linked (expected message '$2' not found)"; fi
}
check link-clone.scala            'Unknown method java\.text\.Format\.clone'
check link-dateformat.scala       'Unknown method java\.text\.SimpleDateFormat\.(parse|setLenient|setTimeZone)'
check link-simpledateformat.scala 'Unknown (static )?method java\.util\.Date\.(getYear|UTC)'

if [ $bugs = 1 ]; then echo "RESULT: REPRODUCED"; else echo "RESULT: NOT REPRODUCED"; fi
