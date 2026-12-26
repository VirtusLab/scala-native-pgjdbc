#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run -q --platform jvm repro.scala 2>&1 | grep -E '^(A\)|B\)|OK|BUG|INCONCLUSIVE)'
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run -q repro.scala 2>&1)
echo "$out" | grep -E '^(A\)|B\)|OK|BUG|INCONCLUSIVE)'
if echo "$out" | grep -q '^BUG:'; then echo "RESULT: REPRODUCED"
elif [ "$(echo "$out" | grep -c '^OK:')" = 2 ]; then echo "RESULT: NOT REPRODUCED"
else echo "$out" | tail -20; echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
