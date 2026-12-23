# test/ssl/CommonNameVerifierTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CommonNameVerifierTests.scala
Verdict: OK
Coverage: original 1 parameterized test method / 7 data cases, port 7 generated tests; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource` replaced by munit `for … do test(…)` loop — structurally equivalent.
- `assertEquals(expected, actual, msg)` (JUnit 5) reordered to `assertEquals(obtained, expected, clue)` (munit) — library convention, semantics unchanged.
