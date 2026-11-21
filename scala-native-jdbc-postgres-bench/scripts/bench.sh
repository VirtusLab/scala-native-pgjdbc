#!/usr/bin/env bash
# Runs the JVM-vs-Native benchmarks (docs/BENCHMARK.md) and writes a comparison report.
#
#   scripts/bench.sh [--groups "Spin Loopback Select1 ..."] [-- <JMH options>]
#
# Defaults: every group, JMH options "-wi 5 -w 1s -i 5 -r 1s -f 3". Output: target/bench-results/<timestamp>/
# (one JSON per platform and group, plus report.md).
#
# Method: benchmarks run outside sbt (the harness forks fresh processes), the JVM is Temurin 21 (not GraalVM,
# see docs/BENCHMARK.md), and the platforms alternate group by group (JVM, Native, JVM, Native ...) so drift
# (thermal, server caches) affects both alike. The calibration canaries run first.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
JAVA="${BENCH_JAVA:-$HOME/.sdkman/candidates/java/21.0.5-tem/bin/java}"
BENCH_GROUPS_DEFAULT="Spin Loopback Connect Select1 PointPrepared Rows100 LargeResult LargeResultNoDecode BatchInsert BatchInsertSeq"
# libpq-only groups (no JDBC counterpart): run on Native only
NATIVE_ONLY=" LargeResultNoDecode BatchInsertSeq "
BENCH_GROUPS="$BENCH_GROUPS_DEFAULT"
JMH_OPTS=(-wi 5 -w 1s -i 5 -r 1s -f 3)

while [ $# -gt 0 ]; do
  case "$1" in
    --groups) BENCH_GROUPS="$2"; shift 2 ;;
    --) shift; JMH_OPTS=("$@"); break ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done

"$JAVA" -version 2>&1 | grep -q Temurin || { echo "BENCH_JAVA is not Temurin: $JAVA" >&2; exit 1; }

# The harness library is unpublished: publish the pinned submodule locally once.
IVY="$HOME/.ivy2/local/io.github.wojciechmazur/scala-benchmark_native0.5_3/0.1.0-SNAPSHOT"
if [ ! -d "$IVY" ]; then
  (cd "$ROOT/vendor/scala-benchmark" && sbtn "interface/publishLocal; interfaceNative/publishLocal; \
    runtime/publishLocal; runtimeNative/publishLocal; scalaBenchmark/publishLocal; scalaBenchmarkNative/publishLocal" \
    && sbtn shutdown)
fi

"$HERE/scripts/pg.sh" start

cd "$ROOT"
echo "building..."
NATIVE_BIN="$(sbtn "show scala-native-jdbc-postgres-benchNative/nativeLink" 2>/dev/null | sed -n 's|^\[info\] \(/.*/scala-native-jdbc-postgres-bench\)$|\1|p' | tail -1)"
JVM_CP="$(sbtn "export scala-native-jdbc-postgres-benchJVM/Runtime/fullClasspath" 2>/dev/null | grep -E '^/.*classes' | tail -1 | tr -d '\r')"
[ -x "$NATIVE_BIN" ] || { echo "native binary not found: $NATIVE_BIN" >&2; exit 1; }
[ -n "$JVM_CP" ] || { echo "JVM classpath not found" >&2; exit 1; }

OUT="$HERE/target/bench-results/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "commit: $(git -C "$ROOT" rev-parse --short HEAD)$(git -C "$ROOT" diff --quiet || echo ' (dirty)')"
  echo "machine: $(sysctl -n machdep.cpu.brand_string 2>/dev/null || uname -m), $(sysctl -n hw.ncpu 2>/dev/null) cpus, $(sw_vers -productName 2>/dev/null) $(sw_vers -productVersion 2>/dev/null)"
  echo "jvm: $("$JAVA" -version 2>&1 | sed -n 2p)"
  echo "native: $(basename "$NATIVE_BIN")"
  echo "server: $("$HERE/scripts/pg.sh" psql -tAc 'select version()')"
  echo "jmh options: ${JMH_OPTS[*]}"
} > "$OUT/env.txt"
cat "$OUT/env.txt"

for g in $BENCH_GROUPS; do
  # '\.' + name + '\.' : exact class names (Select1 must not match Select10); libpq classes share the names
  pattern="\\.${g}\\."
  if [[ "$NATIVE_ONLY" != *" $g "* ]]; then
  echo "== $g: JVM"
  "$JAVA" -cp "$JVM_CP" bench.Main "$pattern" "${JMH_OPTS[@]}" -rf json -rff "$OUT/jvm-$g.json" > "$OUT/jvm-$g.log" 2>&1 \
    || { echo "JVM run of $g failed, see $OUT/jvm-$g.log" >&2; exit 1; }
  fi
  echo "== $g: Native"
  "$NATIVE_BIN" "$pattern" "${JMH_OPTS[@]}" -rf json -rff "$OUT/native-$g.json" > "$OUT/native-$g.log" 2>&1 \
    || { echo "Native run of $g failed, see $OUT/native-$g.log" >&2; exit 1; }
done

scala-cli run "$HERE/scripts/report.scala" -- "$OUT" > "$OUT/report.md"
cat "$OUT/report.md"
