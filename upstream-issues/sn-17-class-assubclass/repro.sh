#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run --platform jvm repro.scala 2>&1 | tail -3
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run repro.scala 2>&1)
echo "$out" | grep -E 'unreachable|Unknown|OK:' | head -10
if echo "$out" | grep -q 'OK:'; then echo "RESULT: NOT REPRODUCED"
elif echo "$out" | grep -q 'Unknown method java.lang.Class.asSubclass'; then echo "RESULT: REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
