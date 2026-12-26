#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
strip() { sed $'s/\x1b\\[[0-9;]*m//g'; }
TO=""; for t in timeout gtimeout; do command -v $t >/dev/null && TO="$t 120" && break; done
bin="${TMPDIR:-/tmp}/sn10-properties.$$"

echo "== 1+2. JVM =="
scala-cli run --server=false --platform jvm repro.scala 2>&1 | grep -E '^(OK|BUG|calling)'
echo "== 1+2. Scala Native 0.5.14 =="
scala-cli --power package --server=false repro.scala -o "$bin" -f >/dev/null 2>&1 || { echo "RESULT: INCONCLUSIVE (native build failed)"; exit 0; }
out=$($TO "$bin" 2>&1); rc=$?
echo "$out" | head -8
echo "(native exit status: $rc)"
if ! echo "$out" | grep -q 'returned "d"'; then
  echo "BUG: the native process died (exit $rc$(echo "$out" | grep -q 'Unhandled signal' && echo ', "Unhandled signal" from the stack-overflow handler')) instead of returning \"d\""
fi

echo "== 3. defaults field assignment: JVM =="
scala-cli run --server=false --platform jvm defaults-field/repro.scala 2>&1 | grep -E '^(OK|BUG)'
echo "== 3. defaults field assignment: Scala Native nativeLink =="
link=$(scala-cli --power package --server=false defaults-field/repro.scala -o "$bin.d" -f 2>&1 | strip)
echo "$link" | grep -A1 -E '^\[error\] Unknown' || echo "linked fine"

bug=0
echo "$out" | grep -q '^BUG' && bug=1
echo "$out" | grep -q 'returned "d"' || bug=1   # crashed (or wrong value) instead of returning "d"
echo "$link" | grep -q '^\[error\] Unknown field java.util.Properties' && bug=1
rm "$bin" "$bin.d" 2>/dev/null
if [ $rc -eq 124 ]; then echo "RESULT: INCONCLUSIVE (native run timed out)"
elif [ $bug -eq 1 ]; then echo "RESULT: REPRODUCED"
else echo "RESULT: NOT REPRODUCED"; fi
