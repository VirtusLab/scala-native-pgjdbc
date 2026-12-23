# test/jdbc2/TimestampTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TimestampTests.scala
Verdict: S2
Coverage: original 5 @Test methods + 2 private helpers, port 5 test cases + 2 private helpers (all present); missing: none

## Findings
- [S2] `tableFixture.teardown` vs `BaseTest4.tearDown`: The original `setUp` saves `TimeZone.getDefault()` into `currentTZ` and `tearDown` restores it via `TimeZone.setDefault(currentTZ)`. The port's `tableFixture` teardown drops tables and closes the connection but never restores the default timezone. No comment explains the omission. Impact: if any other test suite mutates the JVM default timezone before or during this suite's run, subsequent test cases here could compare timestamps against a shifted default zone, causing silent wrong-value passes or spurious failures. Marked: no
- [S3] `testSetTimestampWOTZ` assertion: original `assertEquals` for the Date/Time insert loop carries a descriptive failure message (`"insert into TSWOTZ_TABLE via setObject(1, " + date + ", Types.TIMESTAMP) -> expecting one row inserted"`). Port omits it. Impact: diagnostic quality only; assertion logic is identical. Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource("data")` replaced with munit `FunFixture` iterated over `BinaryMode.values` — expected JVM→Native framework change; both modes are still exercised.
- `private static final` constants (`TS1WTZ`, etc.) changed to `private val` instance fields — values are identical; construction is deferred to instance creation rather than class loading, with no behavioral difference for these constant string inputs.
- `assertNotNull(x)` replaced with `assertNotEquals(x, null)` throughout — semantically equivalent in munit.
- `getTimestamp` helper: Java version wraps `SimpleDateFormat.parse` in try/catch and calls `fail(msg)` on exception; Scala version propagates the exception directly. For the fixed constant inputs used here, both paths are dead; a parse failure still causes test failure in both cases.
- `assumeTrue(...)` → `assume(...)` (munit's skip mechanism) — standard munit idiom.
