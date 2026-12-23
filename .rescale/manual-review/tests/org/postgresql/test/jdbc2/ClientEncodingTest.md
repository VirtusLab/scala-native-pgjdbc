# test/jdbc2/ClientEncodingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ClientEncodingTests.scala
Verdict: S2
Coverage: original 2 test methods × 2 param sets = 4 cases, port 4 cases; missing: none

## Findings
- [S2] `fail("...sql_ascii...")` vs `fail("...aql_ascii...")`: The port silently fixes a typo in the original's failure message ("aql_ascii" → "sql_ascii"). No comment marks this change. Impact: none on test pass/fail behavior; the assertion still fires under the same condition. Marked: no

## Accepted adaptations
- JUnit5 `@ParameterizedClass` / `@MethodSource` → munit `FunSuite` with a manual `for params <- allParams` loop and `FunFixture[Connection]`: structurally different but semantically equivalent parameterization.
- Early `return` after catching `SQLException` in `setEncodingAscii` replaced by `encodingChanged` boolean flag; logic is equivalent.
- `assertEquals("abc", rs.getString(1))` (JUnit: expected first) → `assertEquals(rs.getString(1), "abc")` (munit: obtained first): standard JUnit→munit argument-order convention, no behavioral difference.
- Connection held as instance field `con` on `BaseTest4` → passed explicitly as `con: Connection` fixture parameter: correct adaptation for munit's stateless fixture model.
