# test/jdbc3/EscapeSyntaxCallModeCallTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EscapeSyntaxCallModeTests.scala
Verdict: S3
Coverage: original 3 test cases, port 3; missing: none

## Findings
- [S3] `assertEquals(ex.getSQLState(), expected.getState())` vs `assertEquals(expected.getState(), ex.getSQLState())`: argument order follows munit convention (obtained, expected) instead of JUnit 5 convention (expected, actual). The equality check is symmetric so the test passes/fails under identical conditions; only failure message wording differs. Impact: none on test correctness. Marked: no (idiomatic framework difference, expected).

## Accepted adaptations
- Three-level class hierarchy (BaseTest4 -> EscapeSyntaxCallModeBaseTest -> EscapeSyntaxCallModeCallTest) collapsed into a single munit FunSuite with per-mode FunFixture; setup/teardown logic merged faithfully from the base class.
- `updateProperties` override replaced by passing properties directly to `TestUtil.openDB(props)` inside the fixture setup.
- `assumeCallableStatementsSupported()` / `assumeMinimumServerVersion()` instance methods replaced by `TestUtil.assumeCallableStatementsSupported(con)` / `assume(TestUtil.haveMinimumServerVersion(con, ...))` - identical semantics.
- JUnit 5 `@Test` methods prefixed with mode label ("call - testInvokeFunction" etc.) to distinguish all three modes sharing the same suite class.
