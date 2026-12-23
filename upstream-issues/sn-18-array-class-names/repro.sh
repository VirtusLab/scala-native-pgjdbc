#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run --platform jvm repro.scala 2>&1 | grep -E 'OK:|BUG:'
echo "== Scala Native 0.5.13 =="
out=$(scala-cli run repro.scala 2>&1)
echo "$out" | grep -E 'OK:|BUG:|error'
if echo "$out" | grep -q 'BUG:'; then echo "RESULT: REPRODUCED"
elif [ "$(echo "$out" | grep -c 'OK:')" -eq 7 ]; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
