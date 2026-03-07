# Project Notes

## Build

- Always use `sbtn` instead of `sbt` for faster iteration and lower token usage.
- If any changes are made to `.sbt` files (build.sbt, project/*.sbt, etc.), run `sbtn reload` before the next command so sbt picks up the changes.

## Running Tests

- Postgres tests (JVM, against real pgjdbc): `sbtn scala-native-jdbc-postgres-testsJVM/test`
- Postgres tests (Native): `sbtn scala-native-jdbc-postgres-testsNative/test`
- Run a single test class: `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.StatementTests"`
- Run a single test by name: `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.StatementTests -- --include-tags=*close*"`
- SQLite tests (JVM): `sbtn scala-native-jdbc-sqlite-testsJVM/test`
- DuckDB tests (JVM): `sbtn scala-native-jdbc-duckdb-testsJVM/test`
- Tests require a running PostgreSQL instance. TestUtil will attempt `docker compose up -d` if PG is not reachable.
- Override connection with env vars: `PG_TEST_URL`, `PG_TEST_USER`, `PG_TEST_PASSWORD`.

## Test Porting

- This project is a Scala Native reimplementation of pgjdbc. The goal is a DROP-IN REPLACEMENT that is fully compatible with pgjdbc behavior.
- When porting tests from pgjdbc Java to Scala, port ALL tests — including those that use pgjdbc-internal APIs (PgStatement, PSQLState, SharedTimer, LazyCleaner, PGProperty, StrangeProxyServer, etc.).
- Internal pgjdbc APIs will be reimplemented in this project, so tests that reference them are valid and expected.
- Test suites must be AS COMPLETE AS POSSIBLE. Never skip a test just because it uses pgjdbc internals — those internals are part of the driver we're building.
- The only acceptable reason to skip a test is if it requires infrastructure that genuinely cannot exist yet (and even then, leave a TODO).

## Analysis Scripts (scala-cli)

- `depgraph.sc` — Builds pgjdbc internal dependency graph (import + same-package analysis). Outputs `pgjdbc-deps.dot` (DOT graph) and text summary with leaves/deps.
- `type-tests.sc` — Bidirectional mapping: type→tests and test→types. Outputs `type-tests.json`. Query with `QUERY=PgStatement scala-cli run type-tests.sc` (auto-detects type vs test name).
- `clusters.sc` — Connected-component clustering of types+tests using union-find over dep graph + test refs. Outputs `clusters.json`. Currently produces one giant cluster due to bridge types (GT, PSQLException, PSQLState, Nullness).
- `pgjdbc.lst` — All 292 pgjdbc source files (relative paths).
- `leaves.lst` — Types with no outgoing deps in the dep graph.
- `orphans.lst` — Types completely disconnected from the dep graph.
