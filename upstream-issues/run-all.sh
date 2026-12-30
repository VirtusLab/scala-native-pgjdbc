#!/usr/bin/env bash
# Runs every reproducer in this directory and prints a summary table.
# Usage: ./run-all.sh [id-prefix ...]   e.g. ./run-all.sh sn-01 sjt
# Each <id>/repro.sh ends with "RESULT: REPRODUCED | NOT REPRODUCED | INCONCLUSIVE (...)".
# Needs scala-cli (and sbtn for the sbt-based ones: sn-20, sn-21, sc-01, sc-02). Full log in run-all.log.
set -u
cd "$(dirname "$0")"
log=run-all.log
: > "$log"
results=()
for dir in */; do
  id=${dir%/}
  [ -x "$id/repro.sh" ] || continue
  if [ $# -gt 0 ]; then
    match=0; for p in "$@"; do case "$id" in "$p"*) match=1;; esac; done
    [ $match -eq 1 ] || continue
  fi
  echo "=== $id" | tee -a "$log"
  out=$("./$id/repro.sh" 2>&1); echo "$out" >> "$log"
  res=$(printf '%s\n' "$out" | grep '^RESULT:' | tail -1)
  [ -n "$res" ] || res="RESULT: NO RESULT LINE (see $log)"
  echo "    $res"
  results+=("$(printf '%-48s %s' "$id" "${res#RESULT: }")")
done
echo
echo "Summary:"
printf '%s\n' "${results[@]}"
