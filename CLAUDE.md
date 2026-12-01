# CLAUDE.md

scala-native-jdbc is a Scala Native port of pgjdbc — a **DROP-IN REPLACEMENT**
that provides the same `org.postgresql.*` package, public API and behavior. pgjdbc is ported
1:1 **including its own wire-protocol implementation** (`PGStream`, `QueryExecutorImpl`,
`ConnectionFactoryImpl`, auth). The driver does **not** wrap libpq: that plan was abandoned
in 2026-10 (see `PLAN.md`), and code that still calls or assumes libpq must be re-ported from pgjdbc.

## Build Rules

- Scala **3.3.9**, sbt build
- JDK: Temurin 21 (`.sdkmanrc`; `sdk env`, or automatic with `sdkman_auto_env=true`). Not GraalVM: the benchmark
  harness's JVM forks lose compiler blackholes there (docs/BENCHMARK.md). The sbt server keeps the JDK it was
  started with: run `sbtn shutdown` after switching.
- Always use `sbtn` instead of `sbt` for faster iteration and lower token usage.
- If any changes are made to `.sbt` files (build.sbt, project/*.sbt, etc.), run `sbtn reload` before the next command so sbt picks up the changes.
- **sbt hangs on build.sbt errors**: kill with `pgjdbc-dev proc kill-sbt`, fix, retry
- **Fix bugs, don't work around them**: when a test reveals a pre-existing bug, fix it in source

## License headers

The project is Apache-2.0 (`LICENSE`); `NOTICE` lists the code it derives from. Every Scala file starts with one of:

- **A port of a pgjdbc file** (main or test): pgjdbc's header copied verbatim from the original (its
  `Copyright (c) YEAR, PostgreSQL Global Development Group` line(s), and an `Open Cloud Limited` line if the
  original has one), then the block
  `Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.` /
  `The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.`
- **A port of an OnGres file** (`com.ongres.*`): OnGres's header verbatim, then the same block naming
  `OnGres's license (BSD-2-Clause) is in LICENSE-ongres`.
- **Code from scala-native-jdbc (Lorenzo Gabriele) or Scala Native javalib**: keep their header, add the
  `Modified by VirtusLab in 2026` block when changing the file.
- **Anything else (our own code, including JDK-shaped shims written here)**:
  `/*` / ` * Copyright (c) 2026 VirtusLab` / ` * SPDX-License-Identifier: Apache-2.0` / ` */`.
  Never put the PostgreSQL Global Development Group header on a file that does not port pgjdbc code.

## Project Structure

| Directory | Purpose |
|-----------|---------|
| `scala-native-jdbc/` | Core JDBC API (java.sql types for Scala Native) |
| `scala-native-jdbc-postgres/` | PostgreSQL driver (pgjdbc ported to Scala Native) |
| `scala-native-jdbc-postgres-bench/` | Benchmark: pgjdbc (JVM) vs our driver (Native) vs raw libpq baseline |
| `scala-native-libpq/` | libpq bindings — legacy, used only by the benchmark baseline; the driver must not depend on it |
| `.rescale/data/` | re-scale databases: per-file migration status, audit verdicts, issues |
| `scala-native-jdbc-sqlite/` | SQLite driver (amalgamation) |
| `scala-native-jdbc-duckdb/` | DuckDB driver |
| `scala-native-jdbc-postgres-tests/` | PostgreSQL tests (JVM + Native cross-compiled) |
| `scala-native-jdbc-sqlite-tests/` | SQLite tests (JVM + Native cross-compiled) |
| `scala-native-jdbc-duckdb-tests/` | DuckDB tests (JVM + Native cross-compiled) |
| `vendor/pgjdbc/` | Reference pgjdbc source (git submodule, not compiled) |
| `vendor/scala-benchmark/` | JMH-style harness for JVM and Native benchmarks (git submodule, published locally; docs/BENCHMARK.md) |
| `scripts/` | `pgjdbc-dev` CLI toolkit (Scala CLI, no sbt) |
| `scripts/data/` | TSV databases (migration, issues, audit) |

## CLI Toolkit: `pgjdbc-dev`

**Use `pgjdbc-dev` commands for development tasks where one fits.** The PreToolUse hook blocks only
`sbt` and `rm -rf` (see Bash Restrictions).

**It's not `./pgjdbc-dev` — your hooks add `scripts/bin/` to `$PATH`, so just use `pgjdbc-dev` directly.
It's defined in `scripts/bin/pgjdbc-dev` and delegates to `scala-cli run scripts/src/`.**

| Command | Purpose |
|---------|---------|
| `pgjdbc-dev build compile [--jvm/--native/--all] [--module M]` | Compile |
| `pgjdbc-dev build compile --errors-only` | Compile showing only errors |
| `pgjdbc-dev build compile-fmt` | Compile, format, compile again |
| `pgjdbc-dev build fmt` | Scalafmt |
| `pgjdbc-dev build reload` | Reload sbt build definition |
| `pgjdbc-dev build kill-sbt` | Kill sbt server |
| `pgjdbc-dev test unit [--jvm/--native/--all] [--module M] [--only SUITE]` | Unit tests |
| `pgjdbc-dev test verify` | Full JVM+Native compilation verification |
| `pgjdbc-dev quality scan [--todo/--java-syntax/--stub/--ignored/--all] [--summary]` | Quality scans |
| `pgjdbc-dev quality grep <pattern> [--count/--files-only]` | Code search |
| `pgjdbc-dev compare file <path>` | Show original/reimpl file paths |
| `pgjdbc-dev compare package <pkg>` | List files in original package |
| `pgjdbc-dev compare find <pattern>` | Find files in original source |
| `pgjdbc-dev compare status` | Porting status |
| `pgjdbc-dev compare next-batch [-n N]` | Suggest next files to port |
| `pgjdbc-dev git status/diff/log/blame/branch/tags` | Git read-only |
| `pgjdbc-dev git stage/commit/push` | Git write |
| `pgjdbc-dev git gh pr list/view/diff/checks` | GitHub PR operations |
| `pgjdbc-dev git gh issue list/view` | GitHub issues |
| `pgjdbc-dev db migration stats/list/get/set/sync` | Migration database |
| `pgjdbc-dev db issues stats/list/add/resolve` | Issues database |
| `pgjdbc-dev db audit stats/list/get/set` | Audit database |
| `pgjdbc-dev proc list/kill/kill-sbt` | Process management |

**Porting status is tracked with re-scale** (`re-scale db migration|audit|issues ...`, data in `.rescale/data/`).
It is the source of truth after the 2026-10 audit. The `pgjdbc-dev db` tables in `scripts/data/` predate the
direction change and are stale. Never read or edit the TSV files directly.

## Running Tests

**NATIVE ONLY.** JVM tests are already verified correct (they run against real pgjdbc). Never run JVM tests.
Only compile and test against Scala Native.

- Compile Native: `sbtn "scala-native-jdbc-postgres-testsNative/compile"`
- Run all Native tests: `sbtn "scala-native-jdbc-postgres-testsNative/test"`
- Run a single test class: `sbtn "scala-native-jdbc-postgres-testsNative/testOnly tests.StatementTests"`
- Run a single test by name: `sbtn "scala-native-jdbc-postgres-testsNative/testOnly tests.StatementTests -- --include-tags=*close*"`
- Tests require a running PostgreSQL instance. TestUtil will attempt `docker compose up -d` if PG is not reachable.
- Override connection with env vars: `PG_TEST_URL`, `PG_TEST_USER`, `PG_TEST_PASSWORD`.

## Bash Restrictions

The PreToolUse hook (`scripts/src/hook/RuleEngine.scala`) blocks only two things:

- `sbt`: use `sbtn`
- `rm` with `-r`/`-f` (`rm -rf` and variants)

Everything else is allowed. `pgjdbc-dev` remains the convenient entry point for builds, tests and process management.

## Test Porting

- This project is a Scala Native reimplementation of pgjdbc. The goal is a DROP-IN REPLACEMENT that is fully compatible with pgjdbc behavior.
- When porting tests from pgjdbc Java to Scala, port ALL tests — including those that use pgjdbc-internal APIs (PgStatement, PSQLState, SharedTimer, LazyCleaner, PGProperty, StrangeProxyServer, etc.).
- Internal pgjdbc APIs will be reimplemented in this project, so tests that reference them are valid and expected.
- Test suites must be AS COMPLETE AS POSSIBLE. Never skip a test just because it uses pgjdbc internals — those internals are part of the driver we're building.
- The only acceptable reason to skip a test is if it requires infrastructure that genuinely cannot exist yet (and even then, leave a TODO).

## Skill Dispatch Rules

Load the relevant skill when working on specific areas:

| Context | Skill to load |
|---------|---------------|
| Converting a pgjdbc Java type to Scala | `/guide-conversion` |
| Source→reimpl class/package renames | `/guide-type-mappings` |
| Post-conversion verification | `/guide-verification` |
| sbt build config, module layout | `/arch-build` |
| Porting a test suite | `/port-test-suite <TestName>` |
| Verifying a ported test suite | `/verify-ported-suite <TestName>` |
| Migrating a pgjdbc class end-to-end | `/migrate-class <Type>` |

## Source Reference

| Original Path | Reimplementation Path |
|--------------|----------------------|
| `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/` | `scala-native-jdbc-postgres/src/main/scala/org/postgresql/` |
| `vendor/pgjdbc/pgjdbc/src/test/java/org/postgresql/test/` | `scala-native-jdbc-postgres-tests/src/test/scala/tests/` |

**Never fetch from GitHub** — always use the local `vendor/pgjdbc/` submodule copy.

## Analysis Scripts (scala-cli)

- `depgraph.sc` — Builds pgjdbc internal dependency graph (import + same-package analysis). Outputs `pgjdbc-deps.dot` (DOT graph) and text summary with leaves/deps.
- `type-tests.sc` — Bidirectional mapping: type→tests and test→types. Outputs `type-tests.json`. Query with `QUERY=PgStatement scala-cli run type-tests.sc` (auto-detects type vs test name).
- `clusters.sc` — Connected-component clustering of types+tests using union-find over dep graph + test refs. Outputs `clusters.json`. Currently produces one giant cluster due to bridge types (GT, PSQLException, PSQLState, Nullness).
- `slices.sc` — Static SCCs and per-suite closures joined with re-scale status. The closures are degenerate (every suite reaches ~246 files through `Driver`); use it for SCCs only.
- `coverage.sc` — **The slice picker.** Per-suite runtime coverage of real pgjdbc, joined with re-scale status: the core every connecting suite executes, per-suite unported files, a greedy slice order, `--suite`/`--file` queries. Input comes from `sbtn scala-native-jdbc-postgres-coverage/test`, which runs every suite on the JVM against pgjdbc with JaCoCo (about 5 minutes). That run is the one exception to "never run JVM tests": it measures pgjdbc, it does not test our driver.
- `pgjdbc.lst` — All 292 pgjdbc source files (relative paths).
- `leaves.lst` — Types with no outgoing deps in the dep graph.
- `orphans.lst` — Types completely disconnected from the dep graph.
