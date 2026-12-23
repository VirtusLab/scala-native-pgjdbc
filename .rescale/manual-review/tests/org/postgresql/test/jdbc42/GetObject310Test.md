# test/jdbc42/GetObject310Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GetObject310Tests.scala
Verdict: OK
Coverage: original 13 test methods, port 13 test methods × 2 BinaryModes = 26 fixture tests; missing: none

## Findings
None.

## Accepted adaptations
- `@ParameterizedClass` / `@MethodSource("data")` JUnit 5 parameterization replaced by a `for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)` loop generating MUnit `FunFixture` tests. BinaryMode enum confirmed to have exactly two cases (Regular, Force), matching Java's REGULAR/FORCE.
- Class-level `static final TimeZone saveTZ` with restoration in `tearDown()` replaced by per-call local `saveTZ` with try/finally inside `localDate()` and `localTimestamps()`. Semantically equivalent; Scala approach is self-contained and equally correct.
- `assertNull(x)` replaced by `assertEquals(x, null)` in `testGetLocalTimeNull`. Functionally equivalent under MUnit.
- Try-with-resources replaced by explicit try/finally throughout. Equivalent resource-management semantics.
- `assumeMinimumServerVersion(ServerVersion.v8_4)` (from `BaseTest4`) replaced by `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4), ...)`. Equivalent guard behavior.
- `Stream.iterate().limit(long).collect(Collectors.toList())` replaced by `Iterator.iterate().take(int).toList` in proleptic calendar tests. Range length is at most 17 days, so the `.toInt` narrowing cannot overflow.
- `runProlepticTests` accumulates into `java.util.ArrayList` and compares with `range.asJava` (Scala List converted to Java List). Both sides are `java.util.List` so `List.equals` is element-wise as in the original.
