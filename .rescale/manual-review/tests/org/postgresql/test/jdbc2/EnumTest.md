# test/jdbc2/EnumTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EnumTests.scala
Verdict: S3
Coverage: original 2 test methods (each parameterized across 2 BinaryModes = 4 effective runs), port 4 named tests; missing: none

## Findings

- [S3] `enumArrayArray` — class-name assertion for sub-arrays is guarded by `if (!TestUtil.referenceArrayTypesErased)`; on the false branch a different element-level check replaces the original `"[Ljava.lang.String;, [Ljava.lang.String;"` assertion. Marked: yes (comment at lines 77-84 explains Scala Native reference-array type erasure via `TestUtil.NoTypedReferenceArrays`).

## Accepted adaptations

- JUnit5 `@ParameterizedClass / @MethodSource("data")` replaced by a `for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)` loop registering `FunFixture`-backed munit tests — equivalent parameterization.
- `setUp / tearDown` via `BaseTest4` replaced by `FunFixture` with setup/teardown lambdas — equivalent lifecycle.
- `rs.next()` call is additionally asserted (`assert(rs.next())`) in the port — strictly stronger than the original, not a weakening.
- `assertNotNull(array, msg)` replaced by `assertNotEquals(array, null, msg)` — functionally identical.
- `assertEquals(expected, actual, msg)` (JUnit5 arg order) replaced by `assertEquals(actual, expected, msg)` (munit arg order) throughout — no semantic change.
