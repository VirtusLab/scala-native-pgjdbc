# test/java/org/postgresql/util/BigDecimalByteConverterTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BigDecimalByteConverterTests.scala
Verdict: S3
Coverage: original 3 test methods (1 parameterized over 45 data values + 2 single tests = 47 effective cases), port 47 munit tests; missing: none

## Findings
- [S3] `testSpecialNumericValues`: NaN/Inf assertion changed from JUnit5 `assertEquals(Double.NaN, nan)` to `assert(java.lang.Double.valueOf(Double.NaN).equals(nan), ...)`. Marked with an in-code comment explaining that munit/Scala `==` compares NaN numerically (NaN != NaN) while JUnit5 `assertEquals(Object,Object)` uses `.equals()` (NaN.equals(NaN) == true). Adaptation is correct and justified. Marked: yes

## Accepted adaptations
- Parameterized `@MethodSource` test replaced with individual munit tests via `data.zipWithIndex`, preserving all 45 input values identically.
- `assertEquals(number, actual)` (JUnit5: expected first) became `assertEquals(actual, number)` (munit: obtained first) — standard convention difference, no semantic change.
- NaN/Inf assertions use `java.lang.Double.valueOf(...).equals(...)` instead of JUnit5 `assertEquals`, properly marked with a comment explaining the Scala numeric equality semantics difference.
