# test/jdbc2/GetXXXTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GetXXXTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] Column `final` renamed to `final_` throughout (CREATE TABLE and SELECT): `final` is a Scala keyword but is only ever used inside SQL string literals here, so the rename is unnecessary. It is not harmful (both DDL and query are updated consistently) but there is no comment explaining the choice. Marked: no

## Accepted adaptations
- `assertNotNull(str)` / `assertNotNull(obj)` adapted to `assertNotEquals(str, null)` / `assertNotEquals(obj, null)` — expected JUnit → munit idiom change; semantics are equivalent.
- `TestUtil.createTempTable` + `TestUtil.dropTable` replaced by inline `CREATE TEMP TABLE` with no explicit DROP; connection close handles cleanup automatically for a temp table. Expected JVM → Native / framework adaptation.
- Wrong comment in `getUDT` ("it should not be an instance of PGInterval" while `assertTrue(obj instanceof PGInterval)`) corrected in port to "it should be an instance of PGInterval". This is a comment fix, not a logic change.
- `FunFixture` used instead of `@BeforeEach`/`@AfterEach`; fixture-scoped connection and statement replace class-level field. Expected munit adaptation.
