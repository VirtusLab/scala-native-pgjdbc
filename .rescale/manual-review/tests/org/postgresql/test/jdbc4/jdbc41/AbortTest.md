# test/jdbc4/jdbc41/AbortTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/AbortTests.scala
Verdict: S2
Coverage: original 3 test cases, port 3; missing: none

## Findings
- [S2] `fail("Statement execution should have been aborted")` vs `fail("Statement execution should have been aborted, thus throwing an exception")`: the failure message in `testAbort` is truncated. The assertion still fires under the same condition (workerException == null) so behavior is preserved, but the divergence is unlabeled. Impact: none observable; test still fails correctly. Marked: no

## Accepted adaptations
- `conn.test` fixture (munit) replaces `@Test` with field-based `con` — standard munit test structure.
- `intercept[SQLException]` replaces `assertThrows(SQLException.class, ...)` — equivalent munit idiom.
- `assert(...)` replaces `assertTrue(...)` — equivalent.
- `munitTimeout = Duration(30, "s")` override — appropriate since `testAbort` can block up to 30 s waiting for pg_sleep; unlabeled but obvious necessity for a 30-second async test.
- `return e` inside `Callable.call()` — valid local return in Scala 3; semantically identical to Java.
