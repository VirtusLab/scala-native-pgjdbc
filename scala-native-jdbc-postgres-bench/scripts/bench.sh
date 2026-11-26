#!/usr/bin/env bash
# Runs the JVM-vs-Native benchmarks (docs/BENCHMARK.md) and writes a comparison report.
#
#   scripts/bench.sh [--suite all|e2e|cpu] [--groups "Spin Loopback Select1 ..."] [-- <JMH options>]
#
# Suites: e2e = end to end against the benchmark server (docs/BENCHMARK.md 3.C, phases 1 and 3), cpu = client-CPU
# microbenchmarks without a server (3.A); the canaries run first in every suite. Default: all.
# JMH options default per suite: e2e "-wi 5 -w 1s -i 5 -r 1s -f 3"; cpu "-wi 4 -w 1s -i 5 -r 1s -f 2" (pure
# computation is steady after a few seconds of JIT, and the cpu suite has ~50 benchmark/parameter combinations).
# Options given after -- apply to every group. Output: target/bench-results/<timestamp>/
# (one JSON per platform and group, report.md and dashboard.html); target/bench-results/dashboard.html covers
# every session.
#
# Method: benchmarks run outside sbt (the harness forks fresh processes), the JVM is Temurin 21 (not GraalVM,
# see docs/BENCHMARK.md), and the platforms alternate group by group (JVM, Native, JVM, Native ...) so drift
# (thermal, server caches) affects both alike. The calibration canaries run first.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
JAVA="${BENCH_JAVA:-$HOME/.sdkman/candidates/java/21.0.5-tem/bin/java}"
CALIB_GROUPS="Spin Loopback"
E2E_GROUPS="Connect Select1 PointPrepared Rows100 LargeResult LargeResultNoDecode BatchInsert BatchInsertSeq"
# phase 3 (docs/BENCHMARK.md 3.C)
E2E_GROUPS="$E2E_GROUPS ConnectAuth PooledCheckout IsValid ProtocolMode QueryTimeout CancelLatency PointByType Echo Scan ColumnType Getters ScanMillion FetchSize WideRow ScrollUpdate InsertSingle Batch Returning UpdateDelete Copy Txn Xa LargeObjects Callable Metadata Notify SslQuery Concurrent1 Concurrent4 Concurrent8 Concurrent16"
CPU_GROUPS="Utf8 Decode Encode Bytea SqlParse Auth"
# libpq-only groups (no JDBC counterpart): run on Native only
NATIVE_ONLY=" LargeResultNoDecode BatchInsertSeq "
SUITE=all
BENCH_GROUPS=""
E2E_OPTS=(-wi 5 -w 1s -i 5 -r 1s -f 3)
CPU_OPTS=(-wi 4 -w 1s -i 5 -r 1s -f 2)

while [ $# -gt 0 ]; do
  case "$1" in
    --suite) SUITE="$2"; shift 2 ;;
    --groups) BENCH_GROUPS="$2"; shift 2 ;;
    --) shift; E2E_OPTS=("$@"); CPU_OPTS=("$@"); break ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done
if [ -z "$BENCH_GROUPS" ]; then
  case "$SUITE" in
    all) BENCH_GROUPS="$CALIB_GROUPS $E2E_GROUPS $CPU_GROUPS" ;;
    e2e) BENCH_GROUPS="$CALIB_GROUPS $E2E_GROUPS" ;;
    cpu) BENCH_GROUPS="$CALIB_GROUPS $CPU_GROUPS" ;;
    *) echo "unknown suite: $SUITE" >&2; exit 2 ;;
  esac
fi

# Power source: on battery macOS changes CPU scheduling and frequency policy, which need not hit both platforms
# alike. Such sessions are recorded as preliminary (env.txt, report, dashboard); headline numbers need AC power.
POWER="$(pmset -g batt 2>/dev/null | sed -n "s/.*Now drawing from '\(.*\)'.*/\1/p")"
POWER="${POWER:-unknown}"
if pmset -g 2>/dev/null | grep -qE 'lowpowermode +1'; then POWER="$POWER, Low Power Mode on"; fi
case "$POWER" in
  "AC Power") ;;
  *) echo "WARNING: power source is '$POWER', not AC: this session's results are preliminary" >&2 ;;
esac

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
  echo "power: $POWER"
  echo "native: $(basename "$NATIVE_BIN")"
  echo "scala native: $(sed -n 's/.*"sbt-scala-native" % "\([^"]*\)".*/\1/p' "$ROOT/project/plugins.sbt")"
  echo "scala: $(sed -n 's/^ThisBuild \/ scalaVersion := "\(.*\)"/\1/p' "$ROOT/build.sbt")"
  echo "server: $("$HERE/scripts/pg.sh" psql -tAc 'select version()')"
  echo "jmh options: ${E2E_OPTS[*]} (cpu: ${CPU_OPTS[*]})"
  echo "groups: $BENCH_GROUPS"
} > "$OUT/env.txt"
cat "$OUT/env.txt"

for g in $BENCH_GROUPS; do
  # '\.' + name + '\.' : exact class names (Select1 must not match Select10); libpq classes share the names
  pattern="\\.${g}\\."
  if [[ " $CPU_GROUPS " == *" $g "* ]]; then JMH_OPTS=("${CPU_OPTS[@]}"); else JMH_OPTS=("${E2E_OPTS[@]}"); fi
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
# charts: this session alone, and every session so far (with the Native/JVM trend)
scala-cli run "$HERE/scripts/dashboard.scala" -- "$OUT/dashboard.html" "$OUT"
scala-cli run "$HERE/scripts/dashboard.scala" -- "$HERE/target/bench-results/dashboard.html" "$HERE/target/bench-results"
cat "$OUT/report.md"
