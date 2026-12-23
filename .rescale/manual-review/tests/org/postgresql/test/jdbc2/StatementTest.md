# test/jdbc2/StatementTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/StatementTests.scala
Verdict: S2
Coverage: original 43 test cases, port 43; missing: none

## Findings

- [S2] `ensureSyntaxException` (Scala line 1012) vs `ensureSyntaxException` (Java line 1160): port hardcodes `"42601"` instead of `PSQLState.SYNTAX_ERROR.getState()`. Impact: none in practice (42601 is SYNTAX_ERROR), but diverges from original without explanation. Marked: no

- [S2] `cancelQueryWithBrokenNetwork` (Scala lines 676-694) vs Java lines 854-869: port sets up proxy connection via `TestUtil.openDB("localhost", proxyServer.getServerPort(), props)` with `props.setProperty("cancelSignalTimeout", "1")`, instead of original's `TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, ...)` / `TestUtil.setTestUrlProperty(props, PGProperty.PG_PORT, ...)` / `PGProperty.CANCEL_SIGNAL_TIMEOUT.set(props, 1)`. Impact: likely equivalent but the two TestUtil call paths may differ in URL construction; unmarked. Marked: no

## Accepted adaptations

- JUnit @BeforeEach/@AfterEach → munit `FunFixture` with setup/teardown lambdas; structural equivalence
- Java `break` from loop in `closeInProgressStatementImpl` → `scala.util.boundary` / `boundary.break()` (standard Scala Native approach for breaking out of a for loop)
- `updateCount`: version guard `if (TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_0))` removed with comment `// Server >= 9.0 (all modern PG)`, which is a valid assumption for any currently supported PostgreSQL
- `assertNotNull(x)` → `assertNotEquals(x, null)` in dollarInComment tests (semantically identical)
- Timeout tests: `if (sqle.getSQLState().compareTo("57014") != 0) { throw sqle; }` → `assert(sqle.getSQLState() == "57014", ...)` — both fail on wrong SQLState, different diagnostic style
- `setQueryTimeout`: `start = System.nanoTime()` moved before try block (was after `setQueryTimeout(1)` call in original); negligible timing difference, no semantic impact
- `System.out.println` logging removed in `fastCloses` — not a test assertion
- `concurrentIsValid`: lambda → `new Runnable { override def run() }` with manual iterator; equivalent logic
- `multipleCancels`: try-with-resources on connections/statements → manual try/finally blocks; equivalent cleanup
