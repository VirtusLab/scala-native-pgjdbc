#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run --server=false --platform jvm repro.scala 2>&1 | grep -E '^(OK|BUG)'
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run --server=false repro.scala 2>&1); rc=$?
echo "$out" | grep -E '^(OK|BUG)'
if echo "$out" | grep -q '^BUG'; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q '^OK' && [ $rc -eq 0 ]; then echo "RESULT: NOT REPRODUCED"
else echo "$out" | tail -20; echo "RESULT: INCONCLUSIVE (native run failed, exit $rc)"; fi
