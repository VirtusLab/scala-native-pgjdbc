# test/jdbc2/RefCursorTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/RefCursorTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4 (×2 cursor types via loop); missing: none

## Findings

- [S2] Scala teardown line 70–71 vs Java teardown lines 91–92: `DROP FUNCTION IF EXISTS` used instead of plain `drop FUNCTION`. This silently swallows a SQL error that would fire when the function was never created (e.g. if setup threw mid-way). The divergence is not marked with a comment. Impact: cleanup errors from partial-setup failures are hidden, making test failures harder to diagnose; no impact on the happy path. Marked: no

- [S2] Scala teardown line 72 (`stmt.close()`) vs Java teardown (no close): The Scala port adds `stmt.close()` before `TestUtil.dropTable`. The Java original leaks the statement in tearDown. This is an improvement but is not marked with a comment. Impact: none negative; resource-safety improvement only. Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass @MethodSource` → munit `for` loop over `cursorTypes` list with `FunFixture[Connection]`; both cursor-type variants (OTHER, REF_CURSOR) are exercised.
- `BaseTest4.assumeCallableStatementsSupported(con)` (static, testkit) → `TestUtil.assumeCallableStatementsSupported(con)`; logic is identical (checks `preferQueryMode != SIMPLE`).
- JUnit `assertTrue`/`assertFalse`/`assertEquals`/`assertNotNull` → munit `assert`/`assertEquals` with swapped argument order; semantically equivalent.
- `con.setAutoCommit(false)` moved from `setUp` to the `FunFixture` setup lambda; same point in test lifecycle.
