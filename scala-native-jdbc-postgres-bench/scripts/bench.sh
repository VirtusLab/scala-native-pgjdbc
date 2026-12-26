#!/usr/bin/env bash
# Runs the JVM-vs-Native benchmarks (docs/BENCHMARK.md) and writes a comparison report.
#
#   scripts/bench.sh [--suite all|e2e|cpu] [--groups "Spin Loopback Select1 ..."] [--gc "immix commix ..."]
#                    [-- <JMH options>]
#
# Suites: e2e = end to end against the benchmark server (docs/BENCHMARK.md 3.C, phases 1 and 3), cpu = client-CPU
# microbenchmarks without a server (3.A); the canaries run first in every suite. Default: all.
# JMH options default per suite: e2e "-wi 5 -w 1s -i 5 -r 1s -f 3"; cpu "-wi 4 -w 1s -i 5 -r 1s -f 2" (pure
# computation is steady after a few seconds of JIT, and the cpu suite has ~50 benchmark/parameter combinations).
# Options given after -- apply to every group. --gc names the Native garbage collectors (immix, commix, boehm,
# none; default immix): one Native binary per GC, each run after the JVM in every group, so the GCs share the
# session's drift and its JVM results. Output: target/bench-results/<timestamp>/ for a single GC, or
# target/bench-results/<timestamp>-<gc>/ per GC (one JSON per platform and group, report.md and dashboard.html;
# with several GCs each folder holds the same JVM results); target/bench-results/dashboard.html covers every
# session.
#
# Method: benchmarks run outside sbt (the harness forks fresh processes), the JVM is Temurin 21 (not GraalVM,
# see docs/BENCHMARK.md), and the platforms alternate group by group (JVM, Native, JVM, Native ...) so drift
# (thermal, server caches) affects both alike. The calibration canaries run first.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
# Temurin 21: sdkman's on macOS; on Linux sdkman's, or else coursier's (`cs java --jvm temurin:21`)
if [ -z "${BENCH_JAVA:-}" ]; then
  BENCH_JAVA="$HOME/.sdkman/candidates/java/21.0.5-tem/bin/java"
  if [ ! -x "$BENCH_JAVA" ] && command -v cs >/dev/null; then
    BENCH_JAVA="$(cs java-home --jvm temurin:21 2>/dev/null)/bin/java"
  fi
fi
JAVA="$BENCH_JAVA"
CALIB_GROUPS="Spin Loopback"
E2E_GROUPS="Connect Select1 PointPrepared Rows100 LargeResult LargeResultNoDecode BatchInsert BatchInsertSeq"
# phase 3 (docs/BENCHMARK.md 3.C)
E2E_GROUPS="$E2E_GROUPS ConnectAuth PooledCheckout IsValid ProtocolMode QueryTimeout CancelLatency PointByType Echo Scan ColumnType ZonedColumn Getters ScanMillion FetchSize WideRow ScrollUpdate InsertSingle Batch Returning UpdateDelete Copy Txn Xa LargeObjects Callable Metadata Notify SslQuery Concurrent1 Concurrent4 Concurrent8 Concurrent16"
CPU_GROUPS="Utf8 Decode Encode Bytea SqlParse Auth"
# libpq-only groups (no JDBC counterpart): run on Native only
NATIVE_ONLY=" LargeResultNoDecode BatchInsertSeq "
SUITE=all
GCS="immix"
BENCH_GROUPS=""
E2E_OPTS=(-wi 5 -w 1s -i 5 -r 1s -f 3)
CPU_OPTS=(-wi 4 -w 1s -i 5 -r 1s -f 2)

while [ $# -gt 0 ]; do
  case "$1" in
    --suite) SUITE="$2"; shift 2 ;;
    --groups) BENCH_GROUPS="$2"; shift 2 ;;
    --gc) GCS="$2"; shift 2 ;;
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
if [ "$(uname -s)" = Darwin ]; then
  POWER="$(pmset -g batt 2>/dev/null | sed -n "s/.*Now drawing from '\(.*\)'.*/\1/p")"
else
  # Linux: a machine without a battery is on AC; a laptop is on AC when a mains supply is online
  POWER="AC Power"
  if grep -qx Battery /sys/class/power_supply/*/type 2>/dev/null; then
    grep -qx 1 /sys/class/power_supply/{AC,ADP,ACAD}*/online 2>/dev/null || POWER="Battery Power"
  fi
fi
POWER="${POWER:-unknown}"
if pmset -g 2>/dev/null | grep -qE 'lowpowermode +1'; then POWER="$POWER, Low Power Mode on"; fi
case "$POWER" in
  "AC Power") ;;
  *) echo "WARNING: power source is '$POWER', not AC: this session's results are preliminary" >&2 ;;
esac

"$JAVA" -version 2>&1 | grep -q Temurin || { echo "BENCH_JAVA is not Temurin: $JAVA" >&2; exit 1; }
# an sbt server this script starts runs on the same JDK (a running one is shut down after the build, below)
export JAVA_HOME="$(cd "$(dirname "$JAVA")/.." && pwd)"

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
# a fresh sbt server, on the JDK chosen above (a running one may be on another JDK)
sbtn shutdown >/dev/null 2>&1 || true
STAMP="$(date +%Y%m%d-%H%M%S)"
set -- $GCS
NGC=$#
# on a server that has just started, a stray "[" can precede the path: match from the first slash
JVM_CP="$(sbtn "export scala-native-jdbc-postgres-benchJVM/Runtime/fullClasspath" 2>/dev/null | grep -oE '/.*classes:.*' | tail -1 | tr -d '\r')"
[ -n "$JVM_CP" ] || { echo "JVM classpath not found" >&2; exit 1; }
for gc in $GCS; do
  case "$gc" in immix|commix|boehm|none) ;; *) echo "unknown GC: $gc" >&2; exit 2 ;; esac
  if [ "$NGC" -eq 1 ]; then out="$HERE/target/bench-results/$STAMP"; else out="$HERE/target/bench-results/$STAMP-$gc"; fi
  mkdir -p "$out"
  # the GC is set for this link only: `set` lasts until the reload after the loop
  bin="$(sbtn "set LocalProject(\"scala-native-jdbc-postgres-benchNative\") / nativeConfig ~= (_.withGC(scala.scalanative.build.GC.$gc)); show scala-native-jdbc-postgres-benchNative/nativeLink" 2>/dev/null | sed -n 's|^\[info\] \(/.*/scala-native-jdbc-postgres-bench\)$|\1|p' | tail -1)"
  [ -x "$bin" ] || { sbtn shutdown >/dev/null 2>&1; echo "native binary not found for GC $gc: $bin" >&2; exit 1; }
  # every GC links to the same path: keep a copy per GC
  cp "$bin" "$out/scala-native-jdbc-postgres-bench"
  {
    echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "commit: $(git -C "$ROOT" rev-parse --short HEAD)$(git -C "$ROOT" diff --quiet || echo ' (dirty)')"
    if [ "$(uname -s)" = Darwin ]; then
      echo "machine: $(sysctl -n machdep.cpu.brand_string 2>/dev/null || uname -m), $(sysctl -n hw.ncpu 2>/dev/null) cpus, $(sw_vers -productName 2>/dev/null) $(sw_vers -productVersion 2>/dev/null)"
    else
      echo "machine: $(sed -n 's/^model name[[:space:]]*: //p' /proc/cpuinfo | head -1), $(nproc) cpus, $(. /etc/os-release && echo "$PRETTY_NAME") (Linux $(uname -r))"
      # frequency scaling: results are comparable only between sessions with the same governor and boost setting
      echo "cpu governor: $(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null || echo unknown)"
      echo "cpu boost: $(cat /sys/devices/system/cpu/cpufreq/boost 2>/dev/null || echo unknown)"
    fi
    echo "load average: $(uptime | sed 's/.*load averages*: //')"
    echo "jvm: $("$JAVA" -version 2>&1 | sed -n 2p)"
    echo "power: $POWER"
    echo "native: $(basename "$bin")"
    echo "native gc: $gc"
    echo "scala native: $(sed -n 's/.*"sbt-scala-native" % "\([^"]*\)".*/\1/p' "$ROOT/project/plugins.sbt")"
    echo "scala: $(sed -n 's/^ThisBuild \/ scalaVersion := "\(.*\)"/\1/p' "$ROOT/build.sbt")"
    echo "server: $("$HERE/scripts/pg.sh" psql -tAc 'select version()')"
    echo "jmh options: ${E2E_OPTS[*]} (cpu: ${CPU_OPTS[*]})"
    echo "groups: $BENCH_GROUPS"
  } > "$out/env.txt"
  cat "$out/env.txt"
done
# no idle sbt server during the measurements (this also drops the `set` above)
sbtn shutdown >/dev/null 2>&1 || true
outdir() { if [ "$NGC" -eq 1 ]; then echo "$HERE/target/bench-results/$STAMP"; else echo "$HERE/target/bench-results/$STAMP-$1"; fi; }
OUT1="$(outdir "${GCS%% *}")"

for g in $BENCH_GROUPS; do
  # '\.' + name + '\.' : exact class names (Select1 must not match Select10); libpq classes share the names
  pattern="\\.${g}\\."
  if [[ " $CPU_GROUPS " == *" $g "* ]]; then JMH_OPTS=("${CPU_OPTS[@]}"); else JMH_OPTS=("${E2E_OPTS[@]}"); fi
  if [[ "$NATIVE_ONLY" != *" $g "* ]]; then
  echo "== $g: JVM"
  "$JAVA" -cp "$JVM_CP" bench.Main "$pattern" "${JMH_OPTS[@]}" -rf json -rff "$OUT1/jvm-$g.json" > "$OUT1/jvm-$g.log" 2>&1 \
    || { echo "JVM run of $g failed, see $OUT1/jvm-$g.log" >&2; exit 1; }
  fi
  for gc in $GCS; do
    out="$(outdir "$gc")"
    if [ "$out" != "$OUT1" ] && [ -f "$OUT1/jvm-$g.json" ]; then cp "$OUT1/jvm-$g.json" "$OUT1/jvm-$g.log" "$out/"; fi
    echo "== $g: Native ($gc)"
    "$out/scala-native-jdbc-postgres-bench" "$pattern" "${JMH_OPTS[@]}" -rf json -rff "$out/native-$g.json" > "$out/native-$g.log" 2>&1 \
      || { echo "Native ($gc) run of $g failed, see $out/native-$g.log" >&2; exit 1; }
  done
done

for gc in $GCS; do
  out="$(outdir "$gc")"
  scala-cli run "$HERE/scripts/report.scala" -- "$out" > "$out/report.md"
  # charts: this session alone, and every session so far (with the Native/JVM trend)
  scala-cli run "$HERE/scripts/dashboard.scala" -- "$out/dashboard.html" "$out"
done
scala-cli run "$HERE/scripts/dashboard.scala" -- "$HERE/target/bench-results/dashboard.html" "$HERE/target/bench-results"
for gc in $GCS; do cat "$(outdir "$gc")/report.md"; done
