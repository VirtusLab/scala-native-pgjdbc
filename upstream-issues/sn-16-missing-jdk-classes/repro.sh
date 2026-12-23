#!/usr/bin/env bash
# Lists exactly which references in repro.scala are missing on Scala Native 0.5.13.
# The linker does not report every missing symbol in one run (a missing type is blamed on one line only,
# and some missing virtual methods, e.g. Runtime.maxMemory(), link silently and throw UndefinedBehaviorError
# when called), so every line the combined link did not blame is linked and executed on its own.
set -u
cd "$(dirname "$0")"
# linkcheck FILE: links FILE (whose references are one per `ref("label")(...)` line) on Scala Native,
# then links (and runs) on its own every line the combined link did not blame, because the linker
# reports a missing type only once and lets some missing virtual methods link (they throw
# UndefinedBehaviorError at run time). Prints MISSING/present per line; sets LC_MISSING, LC_PRESENT, LC_UNKNOWN.
strip() { sed $'s/\x1b\\[[0-9;]*m//g'; }
blame() {
  awk -v F="$1" '
    /^\[error\] Unknown/ { sym=$0; sub(/^\[error\] /,"",sym); sub(/, referenced from:.*/,"",sym); next }
    /^\[/ { sym="" }
    sym!="" && match($0, F ":[0-9]+") { print substr($0,RSTART+length(F)+1,RLENGTH-length(F)-1) "\t" sym }'
}
linkcheck() {
  local F="$1" dir base work n d label syms how
  dir=$(dirname "$F"); base=$(basename "$F")
  work=$(mktemp -d "${TMPDIR:-/tmp}/linkcheck.XXXXXX")
  scala-cli --power package --server=false "$F" -o "$work/all.out" -f 2>&1 | strip > "$work/all.log"
  grep -E '^\[error\] Found [0-9]+ unreachable' "$work/all.log" || echo "(combined program linked without errors)"
  blame "$base" < "$work/all.log" | sort -n -u > "$work/pairs.tsv"
  grep -n '^[[:space:]]*ref("' "$F" | cut -d: -f1 > "$work/reflines"
  local unreported; unreported=$(cut -f1 "$work/pairs.tsv" | sort -u | comm -13 - <(sort -u "$work/reflines"))
  echo "lines not blamed by the combined link: $(echo $unreported | wc -w | tr -d ' ') (each is linked and run on its own)"
  for n in $unreported; do
    d="$work/line$n"; mkdir -p "$d"
    { grep -E '^(//> using|import |def )' "$F"
      echo '@main def run(args: String*): Unit ='
      echo '  if args.nonEmpty then'
      sed -n "${n}p" "$F"
      echo '  println("OK")'; } > "$d/one.scala"
  done
  for n in $unreported; do echo "$work/line$n"; done | xargs -P "${PAR:-4}" -n 1 sh -c \
    'scala-cli --power package --server=false "$1/one.scala" -o "$1/one.out" -f 2>&1 | sed $'"'"'s/\x1b\[[0-9;]*m//g'"'"' >"$1/log"; [ -x "$1/one.out" ] && "$1/one.out" run >"$1/run.log" 2>&1 </dev/null' _
  LC_MISSING=0; LC_PRESENT=0; LC_UNKNOWN=0
  for n in $(cat "$work/reflines"); do
    label=$(sed -n "${n}p" "$F" | sed -E 's/^[[:space:]]*ref\("([^"]*)".*/\1/')
    syms=$(awk -F'\t' -v n="$n" '$1==n {print $2}' "$work/pairs.tsv" | paste -sd';' -); how="combined link"
    if [ -z "$syms" ] && [ -d "$work/line$n" ]; then
      d="$work/line$n"
      syms=$(blame one.scala < "$d/log" | cut -f2 | sort -u | paste -sd';' -); how="single-line link"
      if [ -z "$syms" ] && [ ! -x "$d/one.out" ]; then
        LC_UNKNOWN=$((LC_UNKNOWN+1)); echo "UNKNOWN  $label   (build failed without a linker error: $d/log)"; continue
      fi
      if [ -z "$syms" ] && grep -q UndefinedBehaviorError "$d/run.log" 2>/dev/null; then
        syms="links without error, but calling it throws scala.scalanative.runtime.UndefinedBehaviorError"; how="single-line link+run"
      fi
    fi
    if [ -n "$syms" ]; then LC_MISSING=$((LC_MISSING+1)); echo "MISSING  $label   [$how] $syms"
    else LC_PRESENT=$((LC_PRESENT+1)); echo "present  $label"; fi
  done
  echo "references: $((LC_MISSING+LC_PRESENT+LC_UNKNOWN)), missing on Native: $LC_MISSING, present: $LC_PRESENT, unknown: $LC_UNKNOWN (work dir: $work)"
}

echo "== JVM: compiles and links (references not executed) =="
scala-cli run --server=false --platform jvm repro.scala 2>&1 | grep -E '^(OK|BUG)' || echo "(JVM run failed)"
echo "== Scala Native 0.5.13: nativeLink =="
linkcheck repro.scala
if [ "$LC_UNKNOWN" -gt 0 ]; then echo "RESULT: INCONCLUSIVE ($LC_UNKNOWN references could not be checked)"
elif [ "$LC_MISSING" -gt 0 ]; then echo "RESULT: REPRODUCED"
else echo "RESULT: NOT REPRODUCED"; fi
