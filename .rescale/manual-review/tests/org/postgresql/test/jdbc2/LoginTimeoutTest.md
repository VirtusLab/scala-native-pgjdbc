# test/jdbc2/LoginTimeoutTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/LoginTimeoutTests.scala
Verdict: S2
Coverage: original 6 test cases, port 6; missing: none

## Findings
- [S2] `thread.setDaemon(true)` (port line 93) vs no daemon flag in original: the port sets the helper thread as a daemon thread; the original does not. On the happy path this makes no difference, but on failure (e.g. munit timeout fires before `helper.kill()`) a daemon thread is silently reaped while a non-daemon thread would keep the process alive. This is a sensible Native/test-harness adaptation to prevent process hangs, but it carries no explaining comment. Marked: no

## Accepted adaptations
- `testWithLoginTimeout` uses manual try/finally + `TestUtil.closeDB` instead of Java try-with-resources — equivalent behavior, idiomatic Scala.
- `2500L * 1e6` comparison: Java implicitly compares long to double; port uses `(2500L * 1e6).toLong` for an explicit Long — numerically identical.
- munit `munitTimeout = 30s` class-level timeout added — reasonable harness-level guard, not present in JUnit original but harmless.
