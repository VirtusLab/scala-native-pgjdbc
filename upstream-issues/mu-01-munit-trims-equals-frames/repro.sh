#!/usr/bin/env bash
# Runs ReproSuite on the JVM (default trimming, then -F) and on Scala Native.
set -u
cd "$(dirname "$0")"
strip() { sed 's/\x1b\[[0-9;]*m//g' | grep -v -E '^\[info\]|^Compil|^Check|^Download'; }

echo "== JVM, default (stack traces trimmed)"
jvm=$(scala-cli test repro.test.scala --platform jvm 2>&1 | strip); echo "$jvm"
echo "== JVM, -F (no trimming), first frames"
jvmF=$(scala-cli test repro.test.scala --platform jvm -- -F 2>&1 | strip); echo "$jvmF" | grep -A4 'X ReproSuite.equals'
echo "== Scala Native, default"
nat=$(scala-cli test repro.test.scala 2>&1 | strip); echo "$nat"

bugs=0
if ! echo "$jvm" | grep -q 'at Weird.equals' && echo "$jvmF" | grep -q 'at Weird.equals'; then
  echo "BUG: JVM report lacks Weird.equals/checkInvariant frames unless -F is given"; bugs=1
fi
echo "$nat" | grep -q '^BUG: trimming' && { echo "BUG: same trimming on Scala Native"; bugs=1; }
if [ $bugs = 1 ]; then echo "RESULT: REPRODUCED"
elif echo "$jvm" | grep -q 'at Weird.equals'; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
