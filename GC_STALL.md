# GC safepoint stall in a Scala Native benchmark fork

**Status:** observed once, not reproduced (2026-11-21). Recorded for a possible report to Scala Native or
scala-benchmark.

## Summary

During the client-CPU benchmark run, one Native benchmark fork aborted: a GC waited 60 s for one thread to reach a
safepoint, then the runtime aborted the process (exit code 134, SIGABRT). The stuck thread was in state `Managed`,
so it was running managed (Scala) code, not blocked in a native call. The benchmark was a plain
`String.getBytes(UTF_8)` loop. No driver code, I/O or locks were involved.

The same benchmark ran in 3 more invocations (6 more forks), then a full rerun session, without a stall.

## Environment

| | |
|---|---|
| Machine | Apple M1 Pro, 10 CPUs, macOS 27.2.1, on battery power (Low Power Mode off) |
| Scala / Scala Native | 3.3.9 / 0.5.12 |
| Native build | `Mode.releaseFull`, `withMultithreading(true)`, default GC (Immix), OpenSSL linked (unused here) |
| Harness | scala-benchmark 0.1.0-SNAPSHOT (`vendor/scala-benchmark`, commit 39bf1ae), JMH API 1.37 |
| Harness options | `-wi 4 -w 1s -i 5 -r 1s -f 2` (average time, 2 forks, 4 × 1 s warmup, 5 × 1 s measurement) |
| Binary | `scala-native-jdbc-postgres-bench` (`scala-native-jdbc-postgres-benchNative/nativeLink`) |
| Session | `scala-native-jdbc-postgres-bench/target/bench-results/20261121-171052/` (`bench.sh --suite cpu`), code at a9a5916 |

## What ran

The 15th of 16 combinations of `bench.cpu.Utf8`: `jdkEncode` with `size=1024, text=ascii`. The 14 earlier
combinations in the same invocation completed normally: `decode`, `encode`, `jdkDecode` for all four parameter
pairs, then `jdkEncode` for 16 bytes. The process that stalled is a fork, a fresh child process the harness starts
for each benchmark/parameter pair. The fork runs the measurement loop on one thread and the harness's control
logic alongside it. On Native, scala-benchmark signals the end of an iteration through a `@volatile` flag.

Benchmark source (`scala-native-jdbc-postgres-bench/shared/src/main/scala/bench/cpu/Values.scala`; the other three
methods of the class are omitted):

```scala
import scala.benchmark.*
import org.postgresql.core.Encoding
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.TimeUnit

@State(Scope.Thread)
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.NANOSECONDS)
class Utf8 {
  @Param(Array("ascii", "cjk")) var text: String = ""
  @Param(Array("16", "1024")) var size: Int = 0

  var str: String = ""
  var bytes: Array[Byte] = Array.emptyByteArray
  val encoding: Encoding = Encoding.getDatabaseEncoding("UTF8")

  @Setup(Level.Trial) def prepare(): Unit = {
    // "ascii": "The quick brown fox jumps over the lazy dog. 0123456789 " repeated and cut to 1024 UTF-8 bytes
    str = Inputs.text(text, size)
    bytes = str.getBytes(UTF_8)
    Inputs.check("decode", decode() == str, decode())
    Inputs.check("encode", java.util.Arrays.equals(encode(), bytes), encode().length)
  }

  @Benchmark def jdkEncode(): Array[Byte] = str.getBytes(UTF_8)   // the benchmark whose fork stalled
}
```

Each call allocates a 1 KiB `Array[Byte]` (about 2.2 µs per call on Native), so collections are frequent during
the measurement.

## Log

From `native-Utf8.log` of the session. The first warning comes 10 s into the wait, so the stall began at about
17:23:39 local time. Every message names the same thread, `id=8597017344`.

```
# Running bench.cpu.Utf8.jdkEncode [avgt; size=1024, text=ascii]
[17:23:49.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (10.0s elapsed)
[17:23:49.525] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:23:49.525] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:23:49.525] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:23:59.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (20.0s elapsed)
[17:23:59.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:23:59.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:23:59.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:24:09.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (30.0s elapsed)
[17:24:09.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:24:09.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:24:09.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:24:19.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (40.0s elapsed)
[17:24:19.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:24:19.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:24:19.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:24:29.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (50.0s elapsed)
[17:24:29.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:24:29.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:24:29.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:24:39.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (60.0s elapsed)
[17:24:39.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[17:24:39.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16fa2c000, state=Managed, alive=yes
[17:24:39.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Warning] Possible causes:
  - Thread blocked in native code without @blocking annotation
  - Thread crashed without cleanup
  - Infinite loop in native code
  - Deadlock with resource held by waiting thread
[17:24:39.524] [scala-native-jdbc-postgres-bench:19832] [ScalaNative GC|Error] FATAL: Timeout after 60.0s waiting for 1 thread(s)
Threads did not reach safepoint which blocks the GC.
This is likely caused by:
  - Native/extern call missing @blocking annotation
  - Thread stuck in infinite loop in native code
Set SCALANATIVE_GC_SYNC_TIMEOUT_MS=0 to disable timeout
Current timeout: 60000 ms
# FAILED bench.cpu.Utf8.jdkEncode: requirement failed: Benchmark fork exited with 134
# Running bench.cpu.Utf8.jdkEncode [avgt; size=1024, text=cjk]
```

## Reproduction attempts

The same benchmark and options, on the same binary, three times in a row:

```
scala-native-jdbc-postgres-bench 'Utf8.jdkEncode' -p size=1024 -p text=ascii -wi 4 -w 1s -i 5 -r 1s -f 2
```

All three completed (6 forks): 2252.87 ± 26.46, 2264.13 ± 13.61 and 2274.49 ± 10.71 ns/op. No stall has been seen
in any other benchmark of the Native suites (end to end and client CPU, several sessions).

## Analysis (unverified)

- `state=Managed` puts the stuck thread in managed code, not in a native call without `@blocking` (the runtime's
  first suggestion).
- So it was most likely in a loop that never polls for a safepoint, while the allocating benchmark thread started a
  collection and waited for it. Candidates:
  - the harness's control thread, waiting on the `@volatile` iteration flag or a timer in a loop that
    `release-full` optimisation left without a safepoint poll;
  - a race at iteration start or stop between the benchmark thread and the control thread.
- No stack of the stuck thread exists: the fork aborted before anything sampled it.

## Next steps to pin it down

1. Rerun `Utf8.jdkEncode` (and other allocation-heavy benchmarks) in a loop with many forks, e.g. `-f 50`, with
   `SCALANATIVE_GC_SYNC_TIMEOUT_MS` raised or set to `0`. On a stall, sample the process
   (`sample <pid>`, or `lldb -p <pid>` then `thread backtrace all`) to get the stuck thread's stack.
2. With a stack, report it to scala-benchmark (if it is the harness's control loop) or to Scala Native (if the
   optimiser drops a safepoint poll from a loop that should keep one), together with this log.

## Second occurrence (2026-11-22, AC power)

**Status update:** seen twice now, in two sessions. Both times the same symptom, and the same thread ID in the log.

| | |
|---|---|
| Session | `scala-native-jdbc-postgres-bench/target/bench-results/20261121-213109/` (`bench.sh --suite all`), code at 001ba56 plus the uncommitted phase 3 work (benchmarks only; the driver was as committed) |
| Power | AC (the first occurrence was on battery, so battery is not the cause) |
| Build | same as above: Scala 3.3.9, Scala Native 0.5.12, `release-full`, multithreading, Immix |
| Harness options | `-wi 4 -w 1s -i 5 -r 1s -f 2` |
| Benchmark | `bench.cpu.Utf8.decode` with `size=16, text=ascii`: `encoding.decode(bytes, 0, 16)` (our `Encoding`, into javalib's UTF-8 decoder), allocating one 16-character `String` per call, about 136 ns per call |
| When | the first combination of the Native `Utf8` invocation, so early in the process's life. First warning 00:06:35 local time, so the stall began about 00:06:25 |
| Result | fork aborted after 60 s, exit code 134; `# FAILED bench.cpu.Utf8.decode: requirement failed: Benchmark fork exited with 134` |

Log excerpt (`native-Utf8.log` of the session; the 20 s to 50 s warnings repeat the same lines):

```
# Running bench.cpu.Utf8.decode [avgt; size=16, text=ascii]
[00:06:35.647] [scala-native-jdbc-postgres-bench:6858] [ScalaNative GC|Warning] Waiting for 1 thread(s) to reach safepoint (10.0s elapsed)
[00:06:35.648] [scala-native-jdbc-postgres-bench:6858] [ScalaNative GC|Warning] 1 thread(s) not reaching safepoint:
[00:06:35.648] [scala-native-jdbc-postgres-bench:6858] [ScalaNative GC|Warning]   Thread id=8597017344, stackBottom=0x16ae60000, state=Managed, alive=yes
...
[00:07:25.647] [scala-native-jdbc-postgres-bench:6858] [ScalaNative GC|Error] FATAL: Timeout after 60.0s waiting for 1 thread(s)
# FAILED bench.cpu.Utf8.decode: requirement failed: Benchmark fork exited with 134
```

What is new:

- **The same thread ID both times: `id=8597017344`** (0x2006D8000), in two different processes hours apart. Only
  `stackBottom` differs (0x16fa2c000 then 0x16ae60000). So the ID is probably not an address that differs per
  thread. It may be the same role in every fork: the same thread, by creation order, stalls each time. Which
  thread that is (the benchmark thread, the harness's control thread, or main) is the key question.
- **Again an allocation-heavy UTF-8 benchmark** (`decode` here, `jdkEncode` the first time), and again
  `state=Managed`. In both cases the allocating thread triggers frequent collections, and the other thread fails
  to reach a safepoint.
- **The rest of the session was clean.** 174 Native benchmark runs (end to end and client CPU) ran in it; this was
  the only stall. The rerun of the same combination, `-wi 4 -w 1s -i 5 -r 1s -f 2` (2 forks), completed:
  135.76 ns/op.
- Rate so far: 2 stalls in several hundred Native fork runs (three sessions; each benchmark run uses 2 or 3 forks).

Next step: as above, sample the process on a stall to get the stuck thread's stack. Also rerun with the Scala
Native 0.5.13 snapshot (0.5.13-20261120-e32ae08-SNAPSHOT), which is said to fix GC hangs.
