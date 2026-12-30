#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run -q --platform jvm repro.scala 2>&1 | grep -E '(Reference|OK|BUG|INCONCLUSIVE)'
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run -q repro.scala 2>&1)
echo "$out" | grep -E '(Reference|OK|BUG|INCONCLUSIVE)'
if echo "$out" | grep -q '^BUG:'; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q '^OK:'; then echo "RESULT: NOT REPRODUCED"
else echo "$out" | tail -20; echo "RESULT: INCONCLUSIVE (WeakReference control not enqueued, or unexpected output)"; fi
