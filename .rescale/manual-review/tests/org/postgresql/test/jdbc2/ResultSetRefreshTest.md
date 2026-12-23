# test/jdbc2/ResultSetRefreshTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ResultSetRefreshTests.scala
Verdict: OK
Coverage: original 2 test methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@Test` + `BaseTest4` connection → munit `FunFixture[Connection]` (`refreshConn`) that opens/closes its own connection per test and drops the table in both setup and teardown; functionally equivalent.
- `assertTrue(rs.next())` → `assert(rs.next())`: idiomatic munit equivalent.
- `TestUtil.dropTable` moved from the start of each test body into fixture setup; teardown also calls `dropTable` for cleanup. Same net state before each test.
