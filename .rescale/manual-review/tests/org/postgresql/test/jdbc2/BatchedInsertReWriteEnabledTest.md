# test/jdbc2/BatchedInsertReWriteEnabledTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BatchedInsertReWriteEnabledTests.scala
Verdict: S2
Coverage: original 14 test cases (11 @Test + testNBinds helper called by 3), port 14; missing: none

## Findings

- [S2] `testNBinds` exception printing (Scala lines 123-130) vs Java lines 436-445: Java calls `e.printStackTrace()` *before* fetching `e.getNextException()`, so the BatchUpdateException itself is always printed first, then each chained exception. Scala calls `next.printStackTrace()` *after* fetching next, skipping the first exception (`be`) entirely and printing only subsequent chained exceptions. The re-thrown exception is the same (last in chain), so test pass/fail is unaffected, but diagnostic output is degraded. Marked: no.

- [S2] `testReWriteDisabledForPlainBatch` (Scala lines 339-357) vs Java lines 374-389: Java reassigns the class-level `con` field (`con = TestUtil.openDB(new Properties())`), which leaks the original fixture connection (the one with REWRITE_BATCHED_INSERTS) — it is never closed in the original. Scala opens a local `plainCon`, uses it for the test, and closes both it and `stmt` in a finally block, correctly managing resources. The test logic (verify non-rewritten batch returns `[1,1]`) is identical; teardown still operates correctly on the fixture connection. Marked: no.

## Accepted adaptations

- JUnit 5 `@ParameterizedClass @MethodSource("data")` replaced by a manual `for params <- allParams` loop producing `FunFixture`-based munit tests — expected JUnit→munit adaptation.
- `BatchExecuteTest.assertSimpleInsertBatch` / `assertBatchResult` duplicated locally (comment at line 53 explains they are private in the Scala port of `BatchExecuteTests`); implementation is a faithful translation of the Java originals at lines 1307-1327 of `BatchExecuteTest.java`.
- `assertEquals(expected, actual, msg)` (JUnit 5) becomes `assertEquals(obtained, expected, hint)` (munit) throughout — argument order differs by convention; assertion semantics are identical.
- `AutoCommit` and `BinaryMode` enums are inlined in the Scala class rather than inherited from `BaseTest4` — expected structural change.
