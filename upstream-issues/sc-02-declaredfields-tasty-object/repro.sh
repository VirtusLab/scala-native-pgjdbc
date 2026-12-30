#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
echo "== Scala 3.10.1 =="
o1=$(sbtn 'set ThisBuild / scalaVersion := "3.10.1"; clean; app/run' 2>&1); echo "$o1" | grep -E 'OK:|BUG:|\[error\]'
echo "== Scala 3.3.4 =="
o2=$(sbtn 'set ThisBuild / scalaVersion := "3.3.4"; clean; app/run' 2>&1); echo "$o2" | grep -E 'OK:|BUG:|\[error\]'
sbtn shutdown >/dev/null 2>&1
if echo "$o1" | grep -q 'BUG: lib.Consts'; then echo "RESULT: REPRODUCED"
elif echo "$o1" | grep -q 'OK: lib.Consts'; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
