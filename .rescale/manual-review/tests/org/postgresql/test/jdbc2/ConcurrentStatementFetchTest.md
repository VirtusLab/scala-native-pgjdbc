# test/jdbc2/ConcurrentStatementFetchTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ConcurrentStatementFetchTests.scala
Verdict: OK
Coverage: original 1 test case (testFetchTwoStatements, parameterized), port 1; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource` → munit `FunFixture` + `for` loop generating one named test per parameter set; all 12 combinations (2 AutoCommit × 3 fetchSize × 2 BinaryMode) are reproduced.
- `BaseTest4` setUp/tearDown inheritance replaced by inline `FunFixture` setup/teardown; equivalent connection lifecycle.
- Local `AutoCommit` enum defined in the test class (original came from `BaseTest4`); values YES/NO are identical.
- `assumeTrue(autoCommit == YES || serverVersion >= 8.4)` rewritten as `if autoCommit == NO then assume(serverVersion >= 8.4)` — logically equivalent.
- `assertEquals(expected, actual, msg)` (JUnit 5) → `assertEquals(obtained, expected, msg)` (munit) with arguments swapped to match munit's convention; same assertion semantics.
- `assertTrue(x)` / `assertFalse(x)` → `assert(x)` / `assert(!x)`.
- `munitTimeout = 30 s` added; not in the original but harmless and appropriate for a network test.
