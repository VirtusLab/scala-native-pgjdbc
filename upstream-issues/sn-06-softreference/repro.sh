#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM (-Xmx256m) =="
scala-cli run -q --platform jvm --java-opt -Xmx256m repro.scala 2>&1 | grep -E '^(allocated|OK|BUG|INCONCLUSIVE)' | tail -4
echo "== Scala Native 0.5.13 (GC_MAXIMUM_HEAP_SIZE=256m) =="
out=$(GC_MAXIMUM_HEAP_SIZE=256m scala-cli run -q repro.scala 2>&1)
echo "$out" | grep -E '^(allocated|OK|BUG|INCONCLUSIVE)|Out of heap space' | tail -4
last=$(echo "$out" | grep '^allocated' | tail -1)
if echo "$out" | grep -q '^BUG:'; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q 'Out of heap space' && echo "$last" | grep -q 'cleared: false'; then
  echo "(process aborted out of memory; last check before that: soft referent not cleared)"
  echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q '^OK:'; then echo "RESULT: NOT REPRODUCED"
else echo "$out" | tail -20; echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
