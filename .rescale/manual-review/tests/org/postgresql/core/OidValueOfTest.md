# test/java/org/postgresql/core/OidValueOfTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OidValueOfTests.scala
Verdict: OK
Coverage: original 1 parameterized test method (4 cases), port 4 generated tests; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@ParameterizedTest` + `@MethodSource("data")` replaced by munit `for … do test(…)` loop — idiomatic munit equivalent, all 4 cases preserved.
- `assertEquals(expected, actual)` (JUnit order) flipped to `assertEquals(obtained, expected)` (munit order) — semantically identical; only failure-message labels differ.
- `throws PSQLException` omitted — Scala has no checked exceptions; unchecked propagation is equivalent.
