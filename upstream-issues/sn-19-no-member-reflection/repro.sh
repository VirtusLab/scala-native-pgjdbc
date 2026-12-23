#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== JVM =="
scala-cli run --platform jvm repro.scala 2>&1 | grep -E 'OK:|BUG:|Exception'
echo "== Scala Native 0.5.13 =="
out=$(scala-cli run repro.scala 2>&1)
echo "$out" | grep -E 'OK:|unreachable|Unknown'
n=$(echo "$out" | grep -cE 'Unknown .*(getDeclaredField|getConstructor|Proxy)')
# 3 = getDeclaredField, getConstructor, Proxy. AtomicReferenceFieldUpdater links since 0.5.13 (#5037).
if [ "$n" -ge 3 ]; then echo "RESULT: REPRODUCED"
elif echo "$out" | grep -q 'OK: AtomicReferenceFieldUpdater'; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (only $n of 3 expected link errors)"; fi
