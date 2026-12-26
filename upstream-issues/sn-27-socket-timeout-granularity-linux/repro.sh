#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
hz=$( (zcat /proc/config.gz 2>/dev/null || cat "/boot/config-$(uname -r)" 2>/dev/null) | grep -m1 '^CONFIG_HZ=' )
echo "== uname: $(uname -sm) ${hz:+($hz)} =="
echo "== JVM =="
scala-cli run -q --platform jvm repro.scala 2>&1 | grep -E '^(OK|BUG):'
echo "== Scala Native 0.5.14 =="
out=$(scala-cli run -q repro.scala 2>&1)
echo "$out" | grep -E '^(OK|BUG):'
if echo "$out" | grep -q '^BUG:'; then echo "RESULT: REPRODUCED"
elif [ "$(echo "$out" | grep -c '^OK:')" = 2 ]; then
  if [ "$(uname -s)" = Linux ]; then echo "RESULT: NOT REPRODUCED (a kernel with CONFIG_HZ=1000 hides most of it)"
  else echo "RESULT: NOT REPRODUCED (expected off Linux: only Linux rounds SO_RCVTIMEO to kernel ticks)"; fi
else echo "$out" | tail -20; echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
