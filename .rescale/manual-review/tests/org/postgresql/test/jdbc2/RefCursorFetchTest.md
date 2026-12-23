# test/jdbc2/RefCursorFetchTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/RefCursorFetchTests.scala
Verdict: S2
Coverage: original 1 test method (`fetchAllRows`), port 1 (loop over `allParams`); missing: none

## Findings
- [S2] `afterAll` / `TestUtil.dropFunction(con, "test_blob", "REFCURSOR, int4")` vs `TestUtil.execute(con, "DROP FUNCTION IF EXISTS test_blob(REFCURSOR, int4) CASCADE")`: the port replaces the helper with a raw SQL statement that adds `IF EXISTS` and `CASCADE`. `TestUtil.dropFunction` does not exist in the Scala TestUtil (confirmed by grep), so the substitution was necessary, but no comment in the port source explains the change. Impact: teardown is slightly more lenient (`IF EXISTS` suppresses missing-function errors; `CASCADE` could silently drop dependent objects) — no correctness impact for this test, but the divergence is unmarked. Marked: no

## Accepted adaptations
- Parameterized class (`@ParameterizedClass` / `@MethodSource`) rewritten as a for-comprehension over `allParams` with `FunFixture`-based tests: standard munit pattern, no test cases lost.
- `setUp` override replaced by `FunFixture` setup/teardown, which opens and closes one `Connection` per test case: equivalent lifecycle.
- `try-with-resources` for `CallableStatement` and `ResultSet` replaced by explicit `try/finally` with `.close()`: identical resource semantics.
- `assertEquals(expected, actual, message)` (JUnit 5 order) rewritten as `assertEquals(obtained, expected, hint)` (munit order): same comparison, different error-message phrasing.
- Lazy lambda message `() -> "..."` replaced by eager string interpolation `s"..."`: no behavioral difference.
- `TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v9_0)` (static, no connection in Java) rewritten to open a connection first and call `TestUtil.haveMinimumServerVersion(con, ...)`: functionally equivalent; connection is closed in the `finally` block.
