# test/util/PasswordUtilTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PasswordUtilTests.scala
Verdict: S2
Coverage: original 8 test cases, port 8; missing: none

## Findings
- [S2] `customScramParams` (Scala line 70) vs Java `customScramParams`: the Scala port adds `disabledIfServerVersionBelow10()` at the top of the test, which is absent from the Java original (no `@DisabledIfServerVersionBelow` annotation there). On PG < 10 the Java test would fail (SCRAM-SHA-256 unsupported) while the Scala test is silently skipped. The guard may be intentional, but no comment explains the addition. Impact: test not exercised on PG 9.x where the original would surface a failure. Marked: no

## Accepted adaptations
- `munitTimeout` raised to 120 s with an explanatory comment (pgjdbc has no timeout; munit default of 30 s is too short for tests that create 7 users with SCRAM key derivation).
- try-with-resources replaced by explicit try/finally throughout — no behavioral difference.
- JUnit 5 `assertArrayEquals` / `assertEquals` / `assertNotEquals` replaced with munit equivalents; argument order adjusted to munit's (obtained, expected) convention — same pass/fail semantics.
- `@DisabledIfServerVersionBelow` annotation replaced by inline `disabledIfServerVersionBelow10()` helper calls — equivalent skip logic.
- `assertThrows` replaced by `intercept` — equivalent.
- Loss of the custom failure message on `assertInvalidUsernamePassword` ("User should not be able to authenticate") is noted inline with a comment — marked.
