# test/jdbc4/JsonbTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/JsonbTests.scala
Verdict: S2
Coverage: original 4 test methods (each run for 2 BinaryMode values = 8 effective test cases), port 4 fixture tests × 2 BinaryMode values = 8 cases; missing: none

## Findings
- [S2] `jsonArrayGet` in Scala drops the lazy failure-message suppliers (`() -> "..."`) from both `assertEquals` calls that the Java original passes as a third argument. The assertions still fire on the same conditions and produce a failure — but on failure the diagnostic output is less informative. This is an unmarked divergence with no observable pass/fail behavior change. Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass @MethodSource("data")` replaced by a `for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)` loop with munit `FunFixture`; exhaustive because Scala `BinaryMode` has exactly the same two cases (`Regular`, `Force`) as the Java enum (`REGULAR`, `FORCE`).
- `assertEquals(expected, actual)` JUnit 5 argument order swapped to `assertEquals(obtained, expected)` munit order throughout; semantics unchanged.
- `setUp`/`tearDown` lifecycle replaced by `FunFixture` setup/teardown lambdas; connection is explicitly closed in teardown (equivalent to `super.tearDown()` in `BaseTest4`).
- `assumeTrue` (JUnit) replaced by munit `assume`; same skip semantics.
- `rs.getArray()` cast from `Object[]` to `Array[Object]` is the Scala equivalent of the Java `(Object[])` cast.
