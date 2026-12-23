# core/OidToStringTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OidToStringTests.scala
Verdict: OK
Coverage: original 1 test method (3 parameterized cases), port 3; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource` replaced by munit `for … do test(…)` loop — standard JUnit→munit idiom; all 3 cases (`(142,"XML")`, `(0,"UNSPECIFIED")`, `(-235,"<unknown:-235>")`) are present with identical values.
- `assertEquals(expected, actual)` (JUnit 5 convention) becomes `assertEquals(obtained, expected)` (munit convention); semantics are identical, only the framework parameter order differs.
- `throws PSQLException` declaration on the test method omitted — Scala exceptions are unchecked, no equivalent needed.
