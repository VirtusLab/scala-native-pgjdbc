# org/postgresql/test/jdbc2/ArrayTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ArrayTests.scala (lines 1-938; jdbc4.ArrayTest follows from line 940)
Verdict: S2
Coverage: original 22 test cases (x2 BinaryMode), port 22 (x2 BinaryMode: Regular, Force); missing: none

## Findings
- [S2] `arrayFixture` / `testSetArraysWithAnsiTypeNames`: `TestUtil.createTempTable(...)` vs `TestUtil.createTable(...)` in `setUp()` and the ansiarraytest test: the port creates TEMP tables, the original creates regular tables. Impact: none on the asserted behavior (same columns, still dropped explicitly), but it is an unexplained change. Marked: no
- [S2] private `escapeString(con, value)` (port l.47-50) vs `TestUtil.escapeString(conn, ...)`: the local helper silently returns the value unescaped when the connection is not a `PgConnection`. pgjdbc's helper always goes through `BaseConnection.escapeString`. Impact: none in practice (the connection is always a PgConnection), but the fallback could hide a wrong connection type. Marked: no
- [S2] `testSetArraysWithAnsiTypeNames`: the port asserts `tzarr.length` / `tzarr2.length` == 2, while the original asserts `times.length` (a copy-paste slip in pgjdbc) for columns 5 and 6. Impact: the port's check is stricter than the original's, so no assertion is lost. It is an unmarked change to the expected checks. Marked: no

## Accepted adaptations
- JUnit `@ParameterizedClass` over BinaryMode becomes a `for binaryMode <- List(Regular, Force)` loop with a per-test `FunFixture` (open conn with `binaryMode.connProps`, create table / drop table and close). This matches BaseTest4's setUp/tearDown.
- `preferQueryMode` from BaseTest4 is computed locally by `getPreferQueryMode` (unwrap PgConnection, default EXTENDED), the same as in BaseTest4.setUp.
- `try { ...; fail() } catch (PSQLException)` becomes `intercept[PSQLException]`, which is equivalent.
- Java autoboxed `Object[]` / primitive multi-dim arrays become `Array.ofDim[Any]` / `asInstanceOf[Array[Object]]` casts. The element types are the same (Integer from `i / 10` int division, as in Java).
- Float delta assertions compare via `.toDouble` (munit has no float overload), which is equivalent for the exact values 0f and 3f.
- `testEscaping`: the SQL is built as a single literal instead of `"SELECT " + 'E' + "..."`. The resulting string is identical.
- One comment in `testStringEscaping` is shortened. The assertion is unchanged.
