# test/java/org/postgresql/core/CommandCompleteParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/core/CommandCompleteParserTests.scala
Verdict: OK
Coverage: original 1 test method (15 parameterized cases), port 15 test cases; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource("data")` replaced by munit `for`-loop generating one named `test(...)` per data row — structural equivalence, all 15 cases present.
- `assertEquals(expected, actual, input)` (JUnit: expected-first) rewritten as `assertEquals(actual, expected, input)` (munit: obtained-first) — argument order follows each framework's convention; semantics are identical.
