#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
sbtn "jvm/Test/compile; nat/Test/nativeLink" >/dev/null 2>&1   # warm up so the outputs below are only the test runs
echo "== sbtn jvm/test =="
jvm_out=$(sbtn "jvm/test" 2>&1); echo "$jvm_out" | grep -E 'MARKER|PrintingSuite|prints|Passed'
echo "== sbtn nat/test (Scala Native 0.5.13) =="
nat_out=$(sbtn "nat/test" 2>&1); echo "$nat_out" | grep -E 'MARKER|PrintingSuite|prints|Passed'
sbtn shutdown >/dev/null 2>&1
jvm_m=$(echo "$jvm_out" | grep -c MARKER); nat_m=$(echo "$nat_out" | grep -c MARKER)
echo "marker lines seen by sbtn: jvm=$jvm_m native=$nat_m"
if ! echo "$nat_out" | grep -q 'Passed'; then echo "RESULT: INCONCLUSIVE (native test did not run)"
elif [ "$jvm_m" -ge 1 ] && [ "$nat_m" -eq 0 ]; then echo "RESULT: REPRODUCED"
elif [ "$nat_m" -ge 2 ]; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (jvm=$jvm_m native=$nat_m marker lines)"; fi
