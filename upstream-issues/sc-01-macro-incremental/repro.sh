#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
M=src/main/scala/Macro.scala
sed -i '' 's/Expr([0-9]*)/Expr(1)/' $M
echo "== clean build, impl returns 1 =="
o1=$(sbtn "clean; run" 2>&1); echo "$o1" | grep -E 'compiling|VALUE|\[error\]'
sed -i '' 's/Expr(1)/Expr(2)/' $M
echo "== impl changed to return 2; incremental build =="
o2=$(sbtn "run" 2>&1); echo "$o2" | grep -E 'compiling|VALUE|\[error\]'
echo "== clean build, impl returns 2 =="
o3=$(sbtn "clean; run" 2>&1); echo "$o3" | grep -E 'compiling|VALUE|\[error\]'
sed -i '' 's/Expr(2)/Expr(1)/' $M
sbtn shutdown >/dev/null 2>&1
if ! echo "$o1" | grep -q 'VALUE: 1' || ! echo "$o3" | grep -q 'VALUE: 2'; then echo "RESULT: INCONCLUSIVE (clean builds wrong)"
elif echo "$o2" | grep -q 'VALUE: 1'; then echo "BUG: call site kept the stale macro expansion"; echo "RESULT: REPRODUCED"
elif echo "$o2" | grep -q 'VALUE: 2'; then echo "OK: call site recompiled"; echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
