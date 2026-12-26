#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run --platform jvm repro.scala 2>&1 | grep -E 'OK:|BUG:'
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run repro.scala 2>&1)
echo "$out" | grep -E 'OK:|BUG:|\[error\]|\[warn\]'
if echo "$out" | grep -q 'BUG: .*UndefinedBehaviorError'; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q 'Unknown method'; then echo "RESULT: NOT REPRODUCED"
# 0.5.14 has both methods, so there is no missing member left to test: the program links and runs.
elif [ "$(echo "$out" | grep -c 'OK:')" -eq 3 ]; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
