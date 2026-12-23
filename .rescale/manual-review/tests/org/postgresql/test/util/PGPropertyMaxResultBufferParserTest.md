# test/util/PGPropertyMaxResultBufferParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`PGPropertyMaxResultBufferParserTests`)
Verdict: S3
Coverage: original 2 test methods (1 parameterized × 10 cases + 1 simple), port 11 tests (10 generated + 1); missing: none

## Findings
- [S3] `assertEquals(result, expectedResult)` vs Java `assertEquals(expectedResult, result)`: argument order follows munit's (obtained, expected) convention instead of JUnit 5's (expected, actual). Test pass/fail semantics are identical; only the failure message wording differs. Impact: none on correctness. Marked: no (idiomatic munit adaptation).

## Accepted adaptations
- `assertDoesNotThrow` removed; comment explains that an unhandled exception already fails the munit test (`// assertDoesNotThrow: an exception fails the test either way`).
- `assertThrows(PSQLException.class, ...)` → `intercept[PSQLException] { ... }`: idiomatic munit equivalent.
- `@ParameterizedTest @MethodSource("data")` → `for (valueToParse, expectedResult) <- data() do test(...)`: standard JUnit→munit parameterization pattern.
- `heapMax` extracted as a `def` from the inline `ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()` calls: de-duplication with no semantic change.
