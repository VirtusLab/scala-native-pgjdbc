# test/jdbc2/ReplaceProcessingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ReplaceProcessingTests.scala
Verdict: OK
Coverage: original 9 test cases (2 commented-out), port 9; missing: none

## Findings
None.

## Accepted adaptations
- `@ParameterizedClass` / `@MethodSource("data")` + single `@Test run()` → `for` loop over a `List[(String,String)]` generating individual `conn.test(name) { ... }` entries: standard JUnit-parameterized → munit adaptation.
- Assertion argument order: JUnit5 `assertEquals(expected, actual, message)` → munit `assertEquals(obtained, expected)` with the input embedded in the test name instead of a failure message; same truth condition.
- `throws SQLException` absorbed by the `conn.test` harness: expected JVM→Native adaptation.
- Both commented-out cases (`SQL_TSI_QUARTER`, `SQL_TSI_FRAC_SECOND`) preserved as comments, matching the original.
