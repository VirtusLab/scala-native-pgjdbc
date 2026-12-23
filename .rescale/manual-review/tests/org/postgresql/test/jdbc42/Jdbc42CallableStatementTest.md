# test/jdbc42/Jdbc42CallableStatementTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/Jdbc42CallableStatementTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4; missing: none

## Findings

- [S2] `beforeAll()` calls `assumeCallableStatementsSupported` for all 4 tests vs original's per-test guard only on 2: In the original, only `testGetResultSetWithoutArg` and `testGetResultSetWithoutArgUnsupportedConversion` call `assumeCallableStatementsSupported()`; `testRegisterOutParameter` and `testRegisterInoutParameter` have no such guard. In the port, `beforeAll()` applies the assumption to the entire suite, skipping all 4 tests in environments where callable statements are not supported, whereas the original would still run the two registration-only tests (which do not call `execute()` and may work without full callable-statement support). No comment in the port explains this widening of the skip condition. Marked: no.

## Accepted adaptations

- JUnit `setUp`/`tearDown` lifecycle replaced by munit `FunFixture[Connection]` (connFixture) with per-test setup and teardown: idiomatic munit pattern, functionally equivalent for all 4 tests.
- `fail("...")` after an expected exception replaced by `intercept[SQLException] { ... }`: standard munit idiom; test still fails if the exception is not thrown.
- Try-with-resources on `CallableStatement` and `ResultSet` replaced by explicit `try/finally` with `.close()` calls: equivalent resource management under Scala Native.
- `ArrayList<Integer>` → `java.util.ArrayList[Int]`: Scala boxes `Int` to `java.lang.Integer` in Java collections; equals comparison with `Collections.singletonList(1)` is correct.
