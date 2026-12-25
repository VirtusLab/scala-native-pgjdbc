# JVM vs Native benchmark plan

Goal: a comparison of pgjdbc 42.7.10 on the JVM with our Scala Native port of the same version. It should be
broad enough that a user can trust it for "is the Native driver fast enough for my workload", and precise enough
to show where the port loses time.

Status (2026-11-21): harness chosen and validated (section 1). Phase 1 is built: the benchmark module runs on the
harness, with the original workloads, the libpq floor, the canaries, a native Postgres server and a report script.
Phase 2 is partly built: `bench.cpu` (UTF-8, value decoding and encoding, bytea, SQL parsing, authentication),
each driver path next to its plain-JDK twin and with a sanity check of its result in the trial setup. Arrays
and the stream/buffer layer need a backend and move to phase 5 (replay). First results:
`docs/benchmark-results/2026-11-21-cpu.md`, preliminary (taken on battery power).
First full AC session (phases 1–3): `docs/benchmark-results/2026-11-21-e2e.md`. Phase 3 is built: 30 benchmark classes in `bench.jdbc` (91
benchmark/parameter combinations), libpq floors for connections and the text scans. Every benchmark checks its
first result in the trial setup. A one-iteration smoke run passes on both platforms. Section 3.C lists what it
covers and where it departs from the plan.
First Linux session, on a Ryzen 7 5800X3D workstation with Immix and Commix side by side:
`docs/benchmark-results/2026-12-06-linux.md`. Commix brings nothing over Immix, and `Notify` exposes a Scala Native
socket-timeout problem on Linux.
Latest session, the same workstation on Scala Native 0.5.14: `docs/benchmark-results/2026-12-25-linux.md`. 1.23× the
JVM end to end (1.30× on 0.5.13), 1.56× in the CPU suite (3.16×).

**Running it:** `scala-native-jdbc-postgres-bench/scripts/bench.sh` (all groups), or
`bench.sh --suite e2e|cpu` for one suite, `bench.sh --groups "Select1 Rows100" -- -wi 3 -i 5 -f 3` for a subset
with custom JMH options. Run on AC power: the script records the power source and marks battery sessions as
preliminary. Results and
`report.md` go to `scala-native-jdbc-postgres-bench/target/bench-results/<timestamp>/`. The script publishes the
harness from the submodule on first use, starts the benchmark server, builds both platforms, then runs the
platforms in alternation group by group. `scripts/pg.sh start|stop|status|psql` manages the server. `--gc "immix commix"`
links one Native binary per GC and writes one session directory per GC (`<timestamp>-<gc>/`), sharing the JVM
runs. On Linux, `pg.sh` runs the `postgres:16` image's server with host networking, and `scripts/tuned.sh bench.sh ...`
fixes the CPU governor to `performance` with boost off for the run and restores both afterwards (`--restore` after
a `kill -9`).

**Charts:** each session also gets `dashboard.html`, and `target/bench-results/dashboard.html` covers all
sessions, with a session picker and a Native/JVM trend. The pages are self-contained, so they open offline. They
show the Native/JVM ratio per benchmark, per-benchmark bars with confidence intervals and every measured iteration,
and the canaries. To regenerate a dashboard by hand:
`scala-cli run scripts/dashboard.scala -- <out.html> <session dir | results dir>...` (template in
`scripts/dashboard/template.html`).

## 1. Harness: scala-benchmark (validated)

[scala-benchmark](https://github.com/WojciechMazur/scala-benchmark) (Wojciech Mazur) runs JMH 1.37 benchmarks
written in Scala 3 from one source tree. On Native a macro derives each benchmark's harness at compile time, with
the benchmark call inlined into the measured loop, and the same runtime executes it.

### How we use it

- **Not published yet** (0.1.0-SNAPSHOT). It is the git submodule `vendor/scala-benchmark`, pinned at commit
  `39bf1ae`. Publish it to the local Ivy repository before building the benchmarks:
  `cd vendor/scala-benchmark && sbtn "interface/publishLocal; interfaceNative/publishLocal; runtime/publishLocal;
  runtimeNative/publishLocal; scalaBenchmark/publishLocal; scalaBenchmarkNative/publishLocal"` (it is an sbt 2.0.11
  build, which `sbtn` launches by itself; run `sbtn shutdown` there afterwards). Move the pin deliberately, and
  rerun the calibration canaries when you do.
- **No sbt plugin.** The plugin is sbt 2 only, and our build is sbt 1.11. The library alone is enough: a main that
  calls `scala.benchmark.run(args)(suite[A], suite[B], ...)`. The same JMH command line (`-wi -i -f -rf json` ...)
  then works on both platforms.
  - Consequence: on the JVM the harness is the library's macro-derived one, not upstream JMH. Its execution
    semantics are tested against upstream JMH by its own suite (below). If a JVM number ever looks suspicious,
    cross-check that benchmark with upstream JMH in a small sbt 2 side project (`JmhPlugin` + the library's plugin).
- **Scala 3.3.9 minimum.** With 3.3.4 and 3.3.7, the `scala.benchmark.*` re-exports of the JMH enums are rejected
  as annotation arguments ("Annotation argument is not a constant"); 3.3.9 compiles. The build moved to 3.3.9 on
  2026-11-20 for this.
- **Native build:** `release-full`, multithreading enabled (the iteration timer runs on a separate thread and stops
  the loop through a `@volatile` flag).

### Validation done (2026-11-20)

Calibration benchmarks with independently known costs, on Native and on the JVM. Fresh forks: 2 forks × 5
measurement iterations of 1 s, after 3 warmup iterations. The project is in the session scratchpad; it becomes part
of the suite (section 4.1). Ground truth was established three ways:

| Check | Expected | Native | JVM (Temurin 21) |
|---|---|---|---|
| Busy-spin on the clock, 1 / 10 / 100 µs | 1 / 10 / 100 µs | 1.03 / 10.12 / 100.15 | 1.02 / 10.09 / 100.19 |
| Throughput vs average time (5 µs spin) | thrpt = 1 / avgt | 0.1968 ops/µs vs 5.07 µs | 0.1978 vs 5.07 |
| Sample mode mean (5 µs spin) | ≈ avgt | 5.17 µs | 5.16 µs |
| Same work timed by a plain stopwatch loop, no harness (1000-element hash loop) | harness ≈ stopwatch | 990 ns vs 984 ns | 1001 ns vs 1007 ns (both on GraalVM; see pitfall 1) |
| Result returned vs passed to `Blackhole` | equal | 992 vs 990 ns | 946 vs 946 ns |
| Result discarded (dead code) | may collapse | 982 ns (LLVM keeps it) | 0.7 ns (C2 deletes it) |
| Loopback TCP echo round trip | equal (OS-bound) | 46.8 µs | 46.3 µs |
| `Thread.sleep(1)` | ≥ 1 ms | 1.36 ms | 1.54 ms (stopwatch agrees: a real JVM difference) |

The library's own suite (`sbtn runtime/test`, 101 tests) passes. It includes parity tests that run the same
benchmarks through upstream JMH and through the library: invocation counts, fixture lifecycle order, and
statistics aggregation for every mode.

### Pitfalls found

1. **Use HotSpot (Temurin 21) for the JVM, not GraalVM.** On GraalVM CE 23 (`sdkman current`), the library's JVM
   forks inherit GraalVM's default `-XX:+UnlockExperimentalVMOptions -XX:+EnableJVMCIProduct
   -XX:-UnlockExperimentalVMOptions`. The harness appends them *after* its compiler-blackhole flags, so the
   trailing `-Unlock` disables `CompileCommand=blackhole` ("Blackhole compile option is experimental").
   - The forks also JIT with Graal, not C2. Users of pgjdbc mostly run HotSpot.
   - Worth reporting upstream (the fork should put its own flags last, or detect the relock).
2. **Return or consume every result.** C2 deleted an unconsumed 1 µs computation entirely. Every benchmark method
   returns its result or passes it to `Blackhole`. A JDBC call is never dead code, but row decoding can be when the
   decoded value is dropped.
3. **macOS timer and scheduler effects are real.** For example, `Thread.sleep` granularity differs between the
   platforms. Benchmarks must not sleep or wait on timers inside the measured region unless that is what they measure.

## 2. Environment and method

- **Contenders.** JVM: pgjdbc 42.7.10 (the version in `vendor/pgjdbc`) on Temurin 21 (the project's `.sdkmanrc`), `-Xms1g -Xmx1g`, defaults
  otherwise. Native: our driver, `release-full`, Immix GC.
- **Same machine, same server, alternating runs.** The script runs the JVM and Native suites in alternation
  (JVM, Native, JVM, Native ... per benchmark group). Thermal drift and server cache state then hit both
  contenders equally. Nothing else heavy runs during a session.
- **Forks.** At least 3, each a fresh process. Warmup long enough for C2 (check that the JVM's iteration times are
  flat before the measurement starts; section 4.5 measures the curve itself).
- **The server.** Postgres 16 in Docker (Colima VM) adds a network hop and VM scheduling noise. The noise floor
  is measured, not assumed:
  - a raw libpq baseline: the existing `scala-native-libpq` contender, the server's floor for the same SQL;
  - a raw socket echo, the floor of the transport.

  The driver's cost is then contender time minus the libpq floor. The server runs natively on the host
  (Homebrew `postgresql@16`, port 5440), not in Docker: no VM in the path (decision 2).
- **Reporting.**
  - The JSON from both platforms is merged into one table per group: Native/JVM ratio with 99.9% confidence
    intervals, plus absolute times, and the libpq floor where one exists.
  - Results go to `docs/benchmark-results/<date>.md`, together with the machine, OS, JDK, Scala Native version,
    Postgres version and git commit.
  - A ratio is reported only when the confidence intervals do not overlap; otherwise "no difference".
- **Canaries in every run.** The calibration benchmarks of section 1 run first. If spin or loopback numbers deviate
  more than 2% from expected, the session is discarded.

## 3. What has to be covered

The driver's time is spent in three layers. Each needs its own kind of benchmark, because each is dominated by a
different thing.

| Layer | What dominates | How to measure | Native/JVM signal |
|---|---|---|---|
| A. Client CPU: parsing, encoding, decoding, buffers, crypto | codegen, GC, intrinsics | in-memory microbenchmarks, no I/O | strongest: no server noise |
| B. Driver protocol stack: statement execution, result-set building | A plus socket I/O and locking | a fake backend replaying recorded server messages over loopback | full stack, still deterministic |
| C. End to end against Postgres | the server and the network, then the driver | the real server | what users see; driver share = minus libpq floor |
| D. Process level: startup, first query, memory | runtime start, JIT warmup, heap | single-shot forks, RSS | Native's expected strength; must be shown, not assumed |

### A. Client CPU microbenchmarks (no server)

Everything the driver does per value or per statement, at realistic sizes (`@Param` for size and shape):

- **SQL handling:** `Parser.parseJdbcSql` (plain, many `?`, quotes and comments, dollar quoting, `{fn}`/`{call}`
  escapes, multi-statement, `RETURNING`), `EscapedFunctions`, `NativeQuery` creation and statement-cache lookups
  (`LruCache`, `CachedQuery`).
- **Encoding values:** `ByteConverter` (int2/4/8, float4/8, numeric binary), `NumberParser`, `BigDecimal` text and
  binary, `TimestampUtils` (date, time, timetz, timestamp, timestamptz, `java.time` types, text and binary),
  UUID, bytea (hex decode, `PGbytea`), boolean, interval, hstore, the geometric types.
- **Arrays:** text and binary array encoding and decoding (`ArrayEncoding`/`ArrayDecoding`), primitive and boxed,
  1-D and n-D. The Native array design in `docs/ARRAYS.md` has a cost to measure.
- **Strings:** the UTF-8 `Encoding` encode/decode fast paths and our shadowed `UTF_8` decoder, against ASCII, Latin
  and CJK text; `Utils.escapeLiteral`/`escapeIdentifier`; `PGtokenizer`.
- **Buffers:** `VisibleBufferedInputStream`, `PgBufferedOutputStream` and `PGStream` send/receive over in-memory
  streams: message framing, `receiveTupleV3` for narrow and wide rows.
- **Authentication crypto:** SCRAM-SHA-256 client proof (PBKDF2, 4096 iterations; our port on Native vs the same
  library on the JVM), MD5 password hashing.
- **Shims we wrote:** whatever pgjdbc reaches through our JDK replacements on a hot path: `java.util.Timer`
  (query timeouts), `Arrays.toString`, `StrictMath`, and the TLS record layer (see C).

### B. Protocol stack without a server (replay backend)

An in-process fake backend on a loopback socket. During a recording run against the real server, it captures the
server's messages per scenario. It then answers the driver with them byte for byte: startup and authentication,
simple query, extended query (parse/bind/execute), result sets of N rows × M columns × types, `CommandComplete`
for batches, COPY data.

This measures the whole driver: `QueryExecutorImpl`, `PgResultSet`, `PgPreparedStatement`, locks, socket reads.
There is no server-side variance, and both platforms get exactly the same bytes. Built after A and C, because C
supplies the recordings.

### C. End to end against Postgres

The user-visible numbers. Each benchmark also runs on the libpq baseline where libpq can express it.

- **Connections:** connect and close with trust, md5, SCRAM and SSL; `PGSimpleDataSource` vs
  `PGConnectionPoolDataSource`/pooled checkout; `isValid`.
- **Simple statements:** `select 1` over `Statement` and `PreparedStatement`; behaviour around `prepareThreshold`
  (the first 5 executions unnamed, then server-prepared); `preferQueryMode` simple, extended and
  extendedForPrepared.
- **Point lookups:** a primary-key select with parameters of each common type (int, bigint, text, numeric,
  timestamptz, uuid, bytea, jsonb).
- **Result sets:**
  - rows (1, 100, 10k, 1M) × columns (1, 4, 20) × type mixes;
  - text vs binary transfer (`binaryTransfer`, `binaryTransferEnable`);
  - getter styles (typed `getInt`/`getString` vs `getObject` vs `getObject(i, Class)`);
  - streaming with `fetchSize` (cursor) vs everything at once;
  - adaptive fetch;
  - wide rows (1 MB bytea, large text);
  - scrollable and updatable result sets.
- **Writes:**
  - single-row insert, autocommit and inside one transaction;
  - `executeBatch` with `reWriteBatchedInserts` off and on, at batch sizes of 10, 100 and 1000;
  - `RETURNING`/generated keys;
  - update and delete by key.
- **COPY:** `CopyManager.copyIn`/`copyOut` throughput in MB/s, row-at-a-time and bulk, text and CSV.
- **Transactions:** begin and commit cost, savepoints, `autosave` modes; two-phase commit with XA (prepare and
  commit) now that it is ported.
- **Large objects:** `LargeObject` read and write throughput.
- **Callable statements:** a function with OUT parameters and a refcursor.
- **Metadata:** `DatabaseMetaData.getTables`/`getColumns`/`getPrimaryKeys` (server queries plus heavy client-side
  processing).
- **LISTEN/NOTIFY:** notification latency and throughput.
- **SSL:** handshake cost, and large-result throughput over TLS. Our OpenSSL-backed `SSLSocket` against JSSE is the
  most "different code" part of the comparison.
- **Concurrency:** `@Threads(1, 4, 8, 16)`, each thread with its own connection (throughput scaling: locks,
  `SharedTimer`, GC under parallel allocation); plus one shared pooled data source.
- **Timeouts and cancel:** the overhead of `setQueryTimeout` on fast queries (timer scheduling), and cancel latency.

**As built (2026-11-21).** `Connections.scala`, `Types.scala`, `Results.scala`, `Writes.scala`, `Features.scala` in
`bench.jdbc`; the schema is `Db.seedE2E` (version-stamped, deterministic data, so results can be checked); the
server roles, `pg_hba.conf` and TLS certificate are `scripts/pg.sh`. Departures from the list above:

- **SSL is opt-in.** The server has `ssl = on` for the SSL benchmarks, so every other benchmark (phase 1
  included) connects with `sslmode=disable`, and the libpq floor with `sslmode=disable gssencmode=disable`.
  The drivers' default `prefer` would otherwise switch them to TLS.
- **Connections:** `ConnectAuth` (trust, md5, SCRAM, SCRAM over TLS), `PooledCheckout` (a logical connection from
  `PGConnectionPoolDataSource`'s pooled connection), `IsValid`. A shared pooled data source across threads is
  not built: pgjdbc has no real pool (`PGPoolingDataSource` is deprecated).
- **Statements:** `ProtocolMode` covers server-prepared (default), `prepareThreshold=0` and
  `preferQueryMode=simple`. `extendedForPrepared` behaves like the default for prepared statements, so it is
  left out.
- **Result sets:** `Scan` covers rows 1/100/10k × columns 1/4/20 × text/binary. 1M rows is the separate
  `ScanMillion` (4 columns), so the 20-column grid stays affordable. `Getters`, `FetchSize` (all / cursor /
  adaptive), `WideRow` (1 MiB bytea, text) and `ScrollUpdate` complete the list.
- **Writes:** `InsertSingle`, `Batch` (10/100/1000 × rewrite off/on), `Returning`, `UpdateDelete`, `Copy` (in:
  text, CSV, row by row; out: text, CSV; 10k rows), `Txn` (commit, savepoint, autosave), `Xa`, `LargeObjects`
  (1 MiB; `write` includes the unlink, so the database does not grow).
- **Other:** `Callable`, `Metadata`, `Notify`, `SslQuery`, and `Concurrent1/4/8/16`. The concurrency benchmarks
  report average time per operation per thread, with one connection per thread.
- **Timeouts:** `QueryTimeout` (0 vs 10 s on `SELECT 1`). Cancel latency is `CancelLatency`: `pg_sleep(5)` with
  a 1 s timeout, so each operation is about 1000 ms, and the excess over that is the timer plus the cancel
  round trip.
- **libpq floors:** `ConnectAuth` and the text `Scan`/`ScanMillion`. Binary results would need hand-written
  decoders in the baseline.

### D. Process level (startup, warmup, footprint)

- **Time to first query:** process start, then connect, `select 1`, exit. Single-shot mode with many forks
  (`-bm ss -f 30`), plus an external wall-clock run of the binary or `java -jar` to include runtime startup, which
  the harness cannot see.
- **JIT warmup curve:** single-shot iterations with no warmup (`-wi 0 -i 200 -bm ss`) for a typical
  query-and-decode operation. This gives per-iteration time from the first call until the JVM reaches steady state.
  It shows how many operations a short-lived JVM process never amortizes.
- **Memory:**
  - peak RSS of a fixed scenario: connect plus read 1M rows, and N idle connections;
  - bytes per open connection;
  - binary size vs JVM install plus jar.

  The harness has no profilers on Native: read `getrusage` through `@AuxCounters`, or measure externally with
  `/usr/bin/time -l`.
- **GC sensitivity:** large result sets under Native Immix vs Commix (and Boehm, for reference), and under the
  JVM's G1. Each Native GC is a separate build; see the matrix below.

### Build matrix (run the core subset of A and C on each)

- Native: `release-full` (headline) vs `release-fast`; Immix (headline) vs Commix; LTO none vs thin.
- JVM: Temurin 21 (headline); optionally 17 and 25.

## 4. Phases

1. **Integration.**
   - Replace the hand-written harness in `scala-native-jdbc-postgres-bench` with `scala-benchmark` (one `run(...)`
     main per platform, sources shared).
   - Port the 7 existing workloads (connect, select1, pointPrepared, rows100, largeResult, largeResult4col,
     batchInsert1000) and the libpq contender.
   - Add the calibration benchmarks as canaries.
   - Write the runner script: build both, alternate the runs, merge the JSON, write the markdown report.
   - First report, which also tells us the server noise floor.
2. **A: client CPU.** The largest number of benchmarks, cheapest to run, clearest signal. Expected to show where
   the port is slower than HotSpot: decoding, strings, GC.
3. **C: end to end**, the full list above, with the libpq floor.
4. **D: process level:** startup, warmup curve, memory.
5. **B: replay backend**, using recordings from phase 3, then the protocol-stack runs.
6. **Matrix runs and the published report**, then follow-ups: an issue per significant Native slowdown, with the
   microbenchmark that shows it.

## 5. Decisions needed

1. ~~The SNAPSHOT dependency~~: decided 2026-11-20, a git submodule (`vendor/scala-benchmark`), published locally.
2. ~~Server placement~~: decided 2026-11-20, a native Postgres 16 (Homebrew `postgresql@16`) on the host, port
   5440, managed by `scala-native-jdbc-postgres-bench/scripts/pg.sh`. Data in the module's `target/pgdata`;
   `synchronous_commit = off` and the other settings are listed and justified in the script.
3. **Upstream feedback for scala-benchmark.** Two findings so far, both for you to decide whether to send:
   - GraalVM's default flags relock compiler blackholes in JVM forks (section 1, pitfall 1);
   - the Scala 3.3.9 minimum is enforced only by a confusing compile error.
