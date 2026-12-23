# test/ssl/LibPQFactoryHostNameTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/LibPQFactoryHostNameTests.scala
Verdict: OK
Coverage: original 1 test method (18 parameterized cases), port 18 generated test cases; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource("data")` → munit `for`-loop calling `test(...)`: semantically equivalent; each of the 18 data rows becomes a named test case.
- `assertEquals(expected, actual, message)` (JUnit arg order) → `assertEquals(actual, expected, message)` (munit/obtained-first convention): test still fails iff values differ; only error-message labeling differs.
- `munitTimeout` set to 30 s: defensive addition not in the original; does not alter test semantics.
- Minor comment typo fixed: "al least" → "at least" on the last data row.
