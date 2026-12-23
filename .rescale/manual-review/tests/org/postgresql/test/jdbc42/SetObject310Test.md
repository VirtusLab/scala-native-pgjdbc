# test/jdbc42/SetObject310Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SetObject310Tests.scala
Verdict: S2
Coverage: original 13 test methods (×2 BinaryMode = 26 runs), port 13 fixture tests ×2 BinaryMode = 26 runs; missing: none

## Findings

- [S2] `localTimestamps` and `offsetTimestamps` in port wrap their body in `val saveTZ = TimeZone.getDefault; try { ... } finally { TimeZone.setDefault(saveTZ) }`, but the original methods do not save/restore the default timezone (the class-level `saveTZ` is only restored in `@AfterAll`). The divergence is semantically neutral — each call to both methods explicitly sets the timezone to the target zone as its first action, so the restored value between calls has no effect on assertion outcomes — but it is unmarked. Impact: none observable; test outcomes are identical. Marked: no.

## Accepted adaptations

- `@ParameterizedClass @MethodSource("data")` / `BaseTest4` JUnit 5 parameterization replaced by munit `FunFixture` with an explicit `for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)` loop — covers both binary modes, structurally equivalent.
- `@BeforeAll createTables()` / `@AfterAll dropTables()` / `@Override setUp()` replaced by `tableFixture` FunFixture that creates and drops the table per test; table starts empty each time, so the per-test `delete from table1` in `setUp()` is not needed.
- JUnit 5 `assertNotNull(rs)` → munit `assertNotEquals(rs, null)`: semantically identical.
- JUnit 5 `assertEquals(expected, actual[, msg])` → munit `assertEquals(actual, expected[, msg])` argument-order swap throughout: semantically identical.
- `assumeBinaryModeRegular()` (BaseTest4 helper) → `assume(binaryMode == BinaryMode.Regular, "TODO: fix for binary")`: equivalent assumption guard.
- `IsoEra.BCE.getValue()` (returns `int`) → `.getValue.toLong` required by Scala's stricter overload resolution for `TemporalAdjuster.with(TemporalField, long)`.
- `BinaryMode.values()` enumeration → explicit `List(BinaryMode.Regular, BinaryMode.Force)`: covers all known enum constants.
