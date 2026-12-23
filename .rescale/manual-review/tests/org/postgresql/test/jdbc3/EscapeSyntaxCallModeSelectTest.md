# test/jdbc3/EscapeSyntaxCallModeSelectTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EscapeSyntaxCallModeTests.scala
Verdict: OK
Coverage: original 3 test cases, port 3; missing: none

## Findings
None.

## Accepted adaptations
- JUnit class hierarchy (EscapeSyntaxCallModeSelectTest extends EscapeSyntaxCallModeBaseTest) collapsed into a single munit FunSuite with per-mode FunFixture; all setup/teardown logic is preserved.
- `assumeCallableStatementsSupported()` / `assumeMinimumServerVersion()` instance methods replaced with `TestUtil.assumeCallableStatementsSupported(con)` / `assume(TestUtil.haveMinimumServerVersion(con, ...))` — standard Scala Native / munit adaptation.
- `updateProperties` override replaced by passing `EscapeSyntaxCallMode.SELECT` directly to `modeFixture(...)` — equivalent behavior.
- `assertTrue((a == 1 && b == 10), msg)` replaced with `assert(a == 1 && b == 10, msg)` — identical semantics in munit.
