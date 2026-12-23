# test/jdbc3/TestReturningTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TestReturningTests.scala
Verdict: S2
Coverage: original 1 test method (`testMixedCase`) × 10 parameterized instances (5 `ColumnsReturned` × 2 `quoteReturning`), port 2 test instances (1 per `quoteReturning`); missing: 8 redundant but explicit runs (see finding below)

## Findings
- [S2] Scala for-loop iterates only `quoteReturningOptions` (2 values) vs Java cross-product of `ColumnsReturned × returningOptions` (10 instances): the `ColumnsReturned` enum is defined in the Scala port but never iterated. The original `testMixedCase()` body never reads `this.columnsReturned`, so the 8 "extra" Java runs are behaviorally duplicate. The reduction is therefore equivalent in coverage, but there is no comment in the port explaining why the cross-product parameterization was dropped. Marked: no.

## Accepted adaptations
- MUnit `FunFixture` replaces JUnit `setUp`/`tearDown`; teardown calls `c.close()` matching `BaseTest4.tearDown` behaviour.
- `assertEquals(rs.getInt(1), 1)` argument order follows MUnit convention (obtained first) rather than JUnit (expected first); semantics identical.
- Manual try/finally replaces Java try-with-resources for `PreparedStatement`; standard Scala idiom (no `AutoCloseable` syntax sugar in Scala Native at this target level).
- `@ParameterizedClass` / `@MethodSource` → for-loop with `FunFixture.test` name containing the parameter; expected JUnit-5 → munit structural change.
