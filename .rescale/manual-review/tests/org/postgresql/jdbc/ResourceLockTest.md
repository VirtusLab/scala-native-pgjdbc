# test/java/org/postgresql/jdbc/ResourceLockTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ResourceLockTests.scala
Verdict: S2
Coverage: original 1 test cases, port 1; missing: none

## Findings
- [S2] `val ignore = lock.obtain(); try { ... } finally ignore.close()` vs Java `try (ResourceLock ignore = lock.obtain()) { ... }`: try-with-resources converted to try-finally without an explanatory comment. The semantic difference is exception handling when both the body and `close()` throw: try-with-resources propagates the body exception and suppresses the close exception; try-finally propagates the close exception and loses the body exception. No behavior change in this test because lock operations do not throw, but the divergence is unmarked. Impact: negligible for this test; could mask assertion failures if `close()` ever throws in future. Marked: no

## Accepted adaptations
- JUnit `@Test` / `assertFalse` / `assertTrue` converted to munit `test(...)` / `assert(!...)` / `assert(...)` — expected JUnit→munit structural change.
