# test/java/org/postgresql/jdbc/LargeObjectManagerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/LargeObjectManagerTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] Multiple `assertEquals` calls have their arguments transposed: Java JUnit 5 uses `assertEquals(expected, actual[, message])` while munit uses `assertEquals(obtained, expected[, clue])`. All three call sites (`assertEquals(PSQLState.UNDEFINED_OBJECT.getState(), e.getSQLState())` → `assertEquals(e.getSQLState(), PSQLState.UNDEFINED_OBJECT.getState())`; `assertEquals(originalApplicationName, con.getParameterStatus(...))` → reversed; `assertEquals(expectedLength, lo.tell(), ...)` → reversed) are transposed to follow the munit parameter order. Pass/fail behavior is identical; only the auto-generated failure message ordering differs. No comment marks these as an intentional adaptation. Marked: no

## Accepted adaptations
- `intercept[PSQLException]` replaces the `try { loManager.open(0, false); fail(...); } catch (PSQLException e) { assertEquals(...); }` pattern — the comment in the port explains that `intercept` already fails if no exception is thrown, making the `fail` call redundant.
- JUnit 5 `try-with-resources` for `PgConnection`, `Statement`, and `LargeObject` replaced by manual `try/finally` close blocks — standard Scala adaptation.
- JUnit 5 `assumeTrue(condition, message)` replaced by munit `assume(condition, message)` — equivalent skip semantics.
- Java `for` loop in `objectWriteThenRead` converted to a `while` loop with explicit `i += 1` — semantically identical.
- Java anonymous `Throwable` subclass with `fillInStackTrace` override faithfully ported as an inline Scala anonymous class override.
