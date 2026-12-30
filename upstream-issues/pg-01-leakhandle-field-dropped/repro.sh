#!/usr/bin/env bash
# 1. JVM: javap the compiled owners (PrivateOwner has no leakHandle field) and run the GC check.
# 2. Scala Native: run the same GC check.
set -u
cd "$(dirname "$0")"

cp=$(scala-cli compile repro.scala --platform jvm --print-class-path 2>/dev/null)
classes=${cp%%:*}
echo "== javap -p (Scala 3.10.1 output)"
javap -p -cp "$classes" PrivateOwner PublicOwner
fields=$(javap -p -cp "$classes" PrivateOwner | grep -c 'leakHandle;' || true)

echo "== JVM run"
scala-cli run repro.scala --platform jvm -q 2>&1 | grep -v '^\['
echo "== Scala Native run"
nat=$(scala-cli run repro.scala -q 2>&1 | grep -v '^\[')
echo "$nat"

[ "$fields" = 0 ] && echo "BUG: scalac dropped the private leakHandle field of PrivateOwner"
if [ "$fields" = 0 ] && echo "$nat" | grep -q '^BUG: PrivateOwner' && echo "$nat" | grep -q '^OK: PublicOwner'; then
  echo "RESULT: REPRODUCED"
elif [ "$fields" != 0 ] && echo "$nat" | grep -q '^OK: PrivateOwner'; then
  echo "RESULT: NOT REPRODUCED"
else
  echo "RESULT: INCONCLUSIVE (field dropped=$([ "$fields" = 0 ] && echo yes || echo no); Native GC did not clear the handle as expected)"
fi
