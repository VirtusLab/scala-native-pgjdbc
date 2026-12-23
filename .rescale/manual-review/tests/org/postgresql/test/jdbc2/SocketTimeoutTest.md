# test/jdbc2/SocketTimeoutTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SocketTimeoutTests.scala
Verdict: S2
Coverage: original 1 test cases, port 1; missing: none

## Findings
- [S2] `override val munitTimeout = scala.concurrent.duration.Duration(30, "s")` (port line 20) vs no test-level timeout in original: the port adds a 30-second munit timeout that the original does not have. If the socket timeout mechanism fails and pg_sleep(2) never raises, the test now fails with a timeout error after 30 s instead of hanging indefinitely. This is a behaviorally-safe guard rail but it is not marked with a comment explaining the reason. Impact: none on the happy path; changes failure mode on a buggy environment. Marked: no

## Accepted adaptations
- JUnit `@Test` -> munit `test(...)` structural change; test name extended with a description of the scenario.
- `assertTrue(conn.isClosed())` -> `assert(conn.isClosed(), "Connection should be closed after socket timeout")` — equivalent assertion with an added failure message, no semantic change.
