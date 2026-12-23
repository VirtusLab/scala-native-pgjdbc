#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM: repro.scala / repro-override.scala =="
scala-cli run --platform jvm repro.scala 2>&1 | grep -E 'OK:|BUG:'
scala-cli run --platform jvm repro-override.scala 2>&1 | grep -E 'OK:|BUG:'
echo "== Scala Native 0.5.13: compile repro.scala (succeeds: scalac checks against the JDK) =="
scala-cli compile repro.scala >/dev/null 2>&1 && echo "compile: OK" || echo "compile: FAILED"
echo "== Scala Native 0.5.13: run repro.scala (link) =="
out=$(scala-cli run repro.scala 2>&1)
echo "$out" | grep -E 'OK:|unreachable|Unknown'
echo "== Scala Native 0.5.13: run repro-override.scala =="
out2=$(scala-cli run repro-override.scala 2>&1)
echo "$out2" | grep -E 'OK:|BUG:|unreachable|Unknown'
if echo "$out" | grep -q 'Unknown method java.util.Date.getYear' && echo "$out2" | grep -q 'BUG:'; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q 'OK: Date.getYear'; then echo "RESULT: NOT REPRODUCED"
# Since 0.5.13 (#5371) the override variant fails to link too: the hijacked dispatch is gone.
elif echo "$out2" | grep -q 'Unknown method java.util.Date.getYear'; then
  echo "(the override variant no longer links: a JDK-only member is now a link error in both variants)"
  echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
