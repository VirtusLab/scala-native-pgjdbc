# test/jdbc3/ProcedureTransactionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ProcedureTransactionTests.scala
Verdict: S2
Coverage: original 5 test cases, port 5; missing: none

## Findings
- [S2] No equivalent of `@BeforeAll` `assumeCallableStatementsSupported(con)` guard: the original
  skips the entire class if the connection does not support `CallableStatement`; the port has no such
  check. Unmarked divergence. Impact: negligible in practice — PostgreSQL always supports callable
  statements — but the guard is silently dropped without explanation. Marked: no
- [S2] `testProcAutoCommitFalse` uses `v = 5` where the original uses `val = 4` (via the shared
  private helper `testProcAutoCommit()`). Unmarked divergence. Impact: none — the rollback inside
  the procedure prevents insertion regardless of the value — but the constant change is unexplained.
  Marked: no

## Accepted adaptations
- JUnit `@BeforeAll` / `setUp` / `tearDown` / `@Test` structure converted to munit `FunSuite` with
  `FunFixture`; connection lifecycle and schema setup/teardown moved into fixture setup/teardown.
- Per-test `assumeMinimumServerVersion(ServerVersion.v11)` guards (original tests + private helper)
  consolidated into a single `assume` in the fixture setup — equivalent: if the check fails, the
  fixture short-circuits before any object is created.
- Private helper `testProcAutoCommit()` inlined into `testProcAutoCommitTrue` and
  `testProcAutoCommitFalse` (no semantic change; the original helper existed only to share code).
- Teardown version-check (`haveMinimumServerVersion`) removed; safe because the fixture's setup
  `assume` guarantees the objects exist whenever teardown runs.
