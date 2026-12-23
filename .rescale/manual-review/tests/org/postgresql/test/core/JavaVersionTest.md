# test/core/JavaVersionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/JavaVersionTests.scala
Verdict: S2
Coverage: original 1 test cases, port 1; missing: none

## Findings
- [S2] `assertEquals(JavaVersion.v1_8, JavaVersion.getRuntimeVersion(), msg)` (Scala line 25) vs same call (Java line 22): JUnit 5 convention is `assertEquals(expected, actual, message)` so `v1_8` is the expected value and `getRuntimeVersion()` is the actual. munit's convention is `assertEquals(obtained, expected, clue)`, so the roles are reversed in the error label (obtained becomes `v1_8`, expected becomes `getRuntimeVersion()`). Pass/fail logic is unaffected (both sides must be equal), but a failure would print misleading "obtained / expected" labels. Marked: no.

## Accepted adaptations
- JUnit 5 (`@Test`, `Assertions.assertEquals`) replaced with munit `FunSuite` and its `assertEquals`: expected structural change.
