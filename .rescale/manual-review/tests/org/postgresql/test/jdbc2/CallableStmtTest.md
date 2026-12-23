# test/jdbc2/CallableStmtTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CallableStmtTests.scala
Verdict: S2
Coverage: original 12 test methods, port 12; missing: none

## Findings
- [S2] `CallableStmtTests` (no equivalent) vs `CallableStmtTest.beforeClass()`: The original has a `@BeforeAll` class-level guard that calls `assumeCallableStatementsSupported(con)`, which causes the entire test class to be skipped when the connected PostgreSQL instance does not support callable statements. The port has no such guard. Other callable-statement test files in this project (`Jdbc3CallableStatementTests`, `EscapeSyntaxCallModeTests`, `RefCursorTests`) do call `TestUtil.assumeCallableStatementsSupported`. Impact: on a server that lacks callable statement support the tests will fail with an obscure JDBC error instead of being skipped, losing the intended skip-not-fail semantics. In practice, PostgreSQL always supports callable statements so no observable behavior change is expected during normal test runs. Marked: no

## Accepted adaptations
- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture[Connection]` with per-test setup/teardown — functionally equivalent to the original `setUp()`/`tearDown()`.
- `assertEquals(42, call.getShort(1))` becomes `assertEquals(call.getShort(1).toInt, 42)`: necessary because munit `assertEquals` is type-checked and `Short` would not unify with the `Int` literal; semantics identical.
- `assertNull` / `assertNotNull` replaced by `assert(x == null)` / `assert(x != null)` — equivalent.
- `assertInstanceOf(SQLException.class, e)` replaced by `assert(e.isInstanceOf[SQLException])` after `intercept[SQLException]` — equivalent.
- `warn` variable reassigned in Java (`warn = warn.getNextWarning()`) uses a fresh `val warn2` in Scala (vals are immutable); semantics identical.
- `tryOneBadStmt` helper gains an explicit `con: Connection` parameter because the port has no inherited `con` field — structurally equivalent.
