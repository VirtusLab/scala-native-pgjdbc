# jdbc/NoColumnMetadataIssue1613Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/NoColumnMetadataIssue1613Tests.scala
Verdict: OK
Coverage: original 1 test case, port 1; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@Test` + `BaseTest4` lifecycle replaced by `munit.FunSuite` + `FunFixture[Connection]`; setup/teardown logic is preserved identically (open DB, create temp table, close DB).
- `assertTrue(rs.next())` becomes `assert(rs.next())`; both assert the boolean is true.
