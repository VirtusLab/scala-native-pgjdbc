# test/jdbc2/BatchExecuteTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BatchExecuteTests.scala
Verdict: S2
Coverage: original 33 test methods, port 33; missing: none

## Findings

- [S2] `batchReturningMixedNulls` catch block vs Java catch block: Port adds `if ex.getNextException() != null then` guard before calling `printStackTrace()`. The original would NPE if `getNextException()` returns null, which would replace the original SQLException with an NPE and could mask the failure. The fix is defensive and correct, but is unmarked. Impact: edge-case error masking prevented; no test logic changed. Marked: no

- [S2] `batchReturningMixedNulls` fixture: Port adds a `finally` block that drops `mixednulltest` after the test. The original relies on the connection teardown (the table is non-temporary). Impact: improves cross-test isolation; no assertion is weakened. Marked: no

- [S2] Fixture teardown drops `prep` and `batchUpdCnt` explicitly; the original `tearDown()` only drops `testbatch` (temp tables auto-drop on connection close). Impact: functionally equivalent since all three are TEMP tables, but the difference is unmarked. Marked: no

## Accepted adaptations

- JUnit 5 `@ParameterizedClass` / `@MethodSource("data")` → munit `FunSuite` with `for params <- allParams do` loop generating named tests; identical parameter matrix (BinaryMode x insertRewrite).
- JUnit `setUp()`/`tearDown()` per-test lifecycle → munit `FunFixture[Connection]`; one fresh connection per test, same as JUnit per-method lifecycle.
- JUnit `assertEquals(expected, actual[, message])` → munit `assertEquals(obtained, expected[, clue])`; argument order consistently swapped throughout.
- 7 individual `@Test testBatchWithAlternatingAndUnknownTypes{N}` methods that delegate to `testBatchWithAlternatingAndUnknownTypesN(n)` → single `for n <- 0 to 6` loop inside the params loop; produces identical 7 test registrations per param combination.
- `testSelectInBatchThrowsAutoCommit` calling `testSelectInBatchThrows()` → port inlines the shared logic directly; semantically identical.
- `assertTrue(!rs.next())` → `assert(!rs.next())`; `fail(msg)` → munit `fail(msg)`; `intercept[E]` replaces manual try/catch for `testStringAddBatchOnPreparedStatement`.
