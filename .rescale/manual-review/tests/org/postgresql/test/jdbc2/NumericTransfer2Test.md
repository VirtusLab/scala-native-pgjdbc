# test/jdbc2/NumericTransfer2Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NumericTransfer2Tests.scala
Verdict: S2
Coverage: original 2 test methods × 2 BinaryModes × 39 values, port 2 test methods × 2 BinaryModes × 39 values; missing: none

## Findings
- [S2] `sendReceiveValue` Scala line 110 `assert(rs.next())` vs Java line 109 bare `rs.next()`: the port adds an assertion on the return value of `rs.next()` that the original omits. The Java `sendReceiveValue` calls `rs.next()` without checking its return value; the Scala version adds `assert(rs.next())`. In practice this is harmless (a false return would cause the subsequent `getBigDecimal` call to throw anyway), but it is an unmarked deviation from the original. Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource` → munit `FunFixture` loop over `allParams`: connection is opened fresh per test with binary-mode props + `BINARY_TRANSFER_ENABLE=NUMERIC`, mirroring `updateProperties` in `BaseTest4`.
- `BaseTest4.con` field → `FunFixture[Connection]` with explicit `TestUtil.openDB` / `TestUtil.closeDB`.
- `assertEquals(expected, actual, msg)` (JUnit 5 convention) → `assertEquals(obtained, expected, clue)` (munit convention); assertion semantics are identical.
- `assertTrue(rs.next())` → `assert(rs.next())`: idiomatic munit equivalent.
- Try-with-resources → try/finally: resource cleanup is equivalent.
