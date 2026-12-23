# test/jdbc2/optional/PoolingDataSourceTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PoolingDataSourceTests.scala
Verdict: S3
Coverage: original 6 test methods (5 @Test + 1 @Override of base @Test), port 6; missing: none

## Findings
- [S3] `testPooledConnection` (Scala line 57) vs `testNotPooledConnection` (Java line 57): Java directly overrides the inherited `testNotPooledConnection()` method to assert pooled behavior. Scala disables the base class test via `testNotPooledEnabled = false` and registers a new fixture test `testPooledConnection` with the identical body. The test body, assertions, and expected message are identical; only the structural mechanism differs. The comment on line 54 (`// Override: pooling DS *should* pool, so skip the base class non-pooled assertion`) marks the reason. Impact: none — same assertion runs, base class non-pool test is suppressed in both approaches. Marked: yes (line 54).

## Accepted adaptations
- `testNotPooledEnabled = false` flag + separate `testPooledConnection` test: munit FunSuite does not support direct test method override the way JUnit does; using a boolean guard on the base-class test registration is the idiomatic munit equivalent. Marked with comment.
- `compareJndiDataSource` parameter renamed from `bds` to `newbds` to avoid shadowing the class field `bds`; reference-identity check (`eq`) is semantically identical to `assertSame`.
- `dsFixture` overridden as a `lazy val` in the subclass to include pool-specific teardown (`PoolingDataSource.close()`); exceptions are swallowed in teardown consistent with the pattern established in `BaseDataSourceTests.dsFixture` teardown (which also wraps `con.close()` in try/catch). The base class Java `tearDown()` did not catch, but the Scala base fixture already adopted the swallow-on-teardown convention uniformly.
- All munit fixture wiring (`dsFixture.test(...)`) in place of JUnit `@Test` annotations: expected framework adaptation.
