# test/jdbc42/TimestampUtilsTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TimestampUtilsTests.scala
Verdict: S2
Coverage: original 5 test methods, port 5; missing: none

## Findings
- [S2] `assertToLocalTimeBin` clue string (Scala line 122) vs Java line 122: Scala uses `"timestampUtils.toLocalTimeBin("` while Java has `"timestampUtils.toLocalTime("` (a copy-paste error in the original that was silently corrected in the port). Impact: only affects the diagnostic message shown on test failure, not pass/fail semantics. Marked: no

## Accepted adaptations
- JUnit `@BeforeEach` / `setUp` → munit `beforeEach(context: BeforeEach)` override; structural equivalence.
- `TimeZone::getDefault` method reference → `() => TimeZone.getDefault` lambda; equivalent.
- `assertEquals(expected, actual, message)` (JUnit) → `assertEquals(obtained, expected, clue)` (munit); argument order swapped throughout to match munit's signature.
- `new byte[8]` → `scala.Array.ofDim[Byte](8)`; equivalent.
