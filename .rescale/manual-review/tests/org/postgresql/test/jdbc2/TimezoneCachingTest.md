# test/jdbc2/TimezoneCachingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TimezoneCachingTests.scala
Verdict: S3
Coverage: original 4 test methods, port 4 fixture test cases; missing: none

## Findings

None.

## Accepted adaptations

- `getTimeZoneCache` via `java.lang.reflect.Field` replaced by `PlatformTestAccess.timeZoneCache` → `org.postgresql.jdbc.NativeTestAccess.defaultTimeZone`. Scala Native has no `Class.getDeclaredField`; the accessor reads the same private field directly through a package-visible helper. Marked with comment in `PlatformTestAccess.scala`.
- `assumeFalse(x, msg)` (JUnit 5) replaced by `assume(!x, msg)` (MUnit). Logically equivalent.
- JUnit 4-style `setUp`/`tearDown` on `BaseTest4` replaced by `FunFixture[Connection]`. Setup and teardown logic (open connection, `assumeFalse` guard, `createTable` / `dropTable` / close) is faithfully reproduced.
- `assertEquals(expected, actual, message)` (JUnit 5 argument order) replaced by `assertEquals(obtained, expected, message)` (MUnit argument order) throughout, including in `checkTimestamp`. Semantics are identical; order follows the target framework's convention.
