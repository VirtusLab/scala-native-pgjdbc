# test/jdbc3/SqlCommandParseTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SqlCommandParseTests.scala
Verdict: OK
Coverage: original 11 test cases (1 parameterized method), port 11; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource("data")` replaced by munit `testCases.foreach { tc => test(...) }`: standard munit idiom for parameterized tests; all 11 cases are registered.
- `assertEquals(expected, actual, message)` (JUnit 5 order) rewritten as `assertEquals(obtained, expected, clue)` (munit order): argument names differ but semantics are preserved — the test still fails iff the parsed type does not equal the expected type.
- `munitTimeout` set to 30 s: extra configuration not present in the original; harmless.
