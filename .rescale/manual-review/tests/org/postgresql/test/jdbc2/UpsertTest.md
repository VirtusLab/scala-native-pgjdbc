# test/jdbc2/UpsertTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UpsertTests.scala
Verdict: S2
Coverage: original 8 test methods, port 8 (all present, each run 4 times via BinaryMode x rewrite loop); missing: none

## Findings

- [S2] `upsertFixture` setup line `stmt.close()` vs original `TestUtil.closeQuietly(stmt)`: the original deliberately suppresses any exception thrown by `Statement.close()` so that a spurious close failure cannot mask a real setUp failure; the port propagates it, which would cause the fixture to report a setup error rather than the test failing naturally. Unmarked. Impact: low in practice (Statement.close rarely throws), but the defensive intent is lost and no comment explains the change.

## Accepted adaptations

- JUnit 5 `@ParameterizedClass @MethodSource("data")` replaced by a Scala `for` loop over `allParams` generating munit `FunFixture` tests per parameter combination — equivalent coverage.
- `ReWriteBatchedInserts` enum replaced by `Boolean` with `PGProperty.REWRITE_BATCHED_INSERTS.set(props, ...)` — both values still exercised, semantically equivalent.
- `assumeMinimumServerVersion(ServerVersion.v9_5)` (BaseTest4 helper) replaced by `assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v9_5), ...)` — equivalent assumption.
- `BatchExecuteTest.assertBatchResult` / `assertSimpleInsertBatch` inlined as private helpers (since the cross-class static call is not available in the same form in munit) with correct munit argument order (`obtained, expected`) — functionally identical to the originals.
- `assertEquals(expected, actual, msg)` (JUnit 5) consistently rewritten as `assertEquals(actual, expected, msg)` (munit obtained-first convention) throughout all test cases.
