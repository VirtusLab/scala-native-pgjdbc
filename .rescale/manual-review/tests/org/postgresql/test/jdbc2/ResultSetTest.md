# org/postgresql/test/jdbc2/ResultSetTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ResultSetTests.scala
Verdict: S2
Coverage: original 41 test cases (x2 BinaryMode), port 41 (x2 BinaryMode) + 1 extra (`holdableResultSet`); missing: none

## Findings
- [S2] `TestUtil.createTempTable(c, ...)` (fixture setup) vs `TestUtil.createTable(con, ...)`: every fixture table is created as `CREATE TEMP TABLE` rather than a regular table. Impact: none of the assertions depend on persistence across sessions (each test uses its own connection), so this looks harmless, but it is unexplained. Marked: no
- [S2] `getOutOfBounds`: `intercept[SQLException] { rs.getInt(-9) }` / `{ rs.getInt(1000) }` vs Java `try { rs.getInt(-9); } catch (SQLException) {}` with no `fail()`: the original passes whether or not an exception is thrown, but the port requires one. Impact: the port is stricter than pgjdbc. pgjdbc does throw here, so behaviour matches, but the change is not explained. Marked: no
- [S2] `getLong` overflow loop: `var continue` + `while` with `catch case e: munit.FailException => throw e` vs Java `do { try {...} catch (SQLException e) {} } while (rs.next())`. Equivalent: the Java `fail`/`assertEquals` raise `AssertionError`, which the `SQLException` catch does not swallow, and munit's `ComparisonFailException` is a `FailException`. The FailException catch only spells this out, and the first-row and rows-1..21 checks were folded into the `queryLong`/`queryLongFails` helpers. Same queries and expected values. Marked: no
- [S2] `holdableResultSet` (jdbc3Fixture): a test from `jdbc3/ResultSetTest.java` is merged into this suite with its own fixture. Its logic was not reviewed against the jdbc3 original here, because that file is outside this pair. Impact: none for this pair, but the jdbc3 file has no port of its own, so coverage tracking may miscount. Marked: no (only the comment "jdbc3 holdable result set test")
- [S3] `SelectTimestampManyTimes.call`: the early `return year` is replaced by a `done` flag that ends both loops. Same result. try/finally replaces try-with-resources.
- [S3] `testBoolean`: `assertEquals(expected.booleanValue(), ...)`, and `fail()` + catch becomes `intercept[SQLException]`. Equivalent.
- [S3] `booleanToNumericConversionDisabled`: explicit `rs.close()`/`stmt.close()` at the end of the test replace try-with-resources. A failed assertion would skip the closes, but the fixture closes the connection anyway.
- [S3] `namedPreparedStatementResultSetColumnMappingCache`: `preferQueryMode` comes from `PgConnection.getPreferQueryMode()` (`getPreferQueryMode` helper) instead of the BaseTest4 field. Equivalent.

## Accepted adaptations
- The field read through reflection (`getResultSetColumnNameIndexMap`) is replaced by `PlatformTestAccess.columnNameIndexMap` (Native: direct `PgResultSet.columnNameIndexMap` access; JVM: reflection). Marked and justified.
- JUnit `@ParameterizedClass` over BinaryMode is replaced by a `for binaryMode <- List(Regular, Force)` loop with a per-mode `FunFixture` (open connection with `binaryMode.connProps`, setUp/tearDown bodies preserved).
- The Float/Long overflow expressions for rows 12-15 of `testboolfloat` are reproduced with `.toFloat` plus explanatory comments. This matches Java's overload choice, `StrictMath.nextDown(float)`.
- `assertEquals(double, long, delta)` becomes `assertEqualsDouble(..., l.toDouble, 1.0e11)`; `assertSame` becomes `eq`; `assumeTrue` becomes `assume`.
