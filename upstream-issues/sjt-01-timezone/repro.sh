#!/usr/bin/env bash
# Runs repro.scala on the JVM and on Scala Native with TZ=Europe/Warsaw, then builds and runs
# link-check.scala (DST members of TimeZone) on Scala Native.
set -u
cd "$(dirname "$0")"
export TZ=Europe/Warsaw

echo "== JVM: repro.scala"
scala-cli run repro.scala --platform jvm -q 2>&1 | grep -v '^\[' 
echo "== JVM: link-check.scala"
scala-cli run link-check.scala --platform jvm -q 2>&1 | grep -v '^\['

echo "== Scala Native: repro.scala"
native=$(scala-cli run repro.scala -q 2>&1 | grep -v '^\[info\]')
echo "$native" | grep -E '^(OK|BUG|TZ=|getTimeZone)'

echo "== Scala Native: link-check.scala (link warnings, then run)"
scala-cli clean . >/dev/null 2>&1   # force a fresh link so the linker diagnostics are printed
link=$(scala-cli run link-check.scala 2>&1)
echo "$link" | grep -E "can't call|UndefinedBehaviorError|^offset=" | sort -u

bugs=0
echo "$native" | grep -q '^BUG' && bugs=1
for m in getOffsetj inDaylightTime useDaylightTime getDSTSavings; do
  if echo "$link" | grep -q "can't call D[0-9]*$m"; then echo "BUG: TimeZone member missing on Native: $m"; bugs=1; fi
done
if [ $bugs = 1 ]; then echo "RESULT: REPRODUCED"
elif echo "$native" | grep -q '^OK' && echo "$link" | grep -q '^offset=7200000'; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
