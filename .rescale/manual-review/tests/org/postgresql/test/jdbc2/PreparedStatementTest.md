# org/postgresql/test/jdbc2/PreparedStatementTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PreparedStatementTests.scala
Verdict: S1
Coverage: original 51 test cases (x2 BinaryMode), port 51 (x2 BinaryMode); missing: none

## Findings
- [S1] `assertEquals(rs.getObject(n), <boxed number>)` (lines 138-150, 171-178, 981-982, 1085-1086, 1136-1137, 1196-1197) vs JUnit `assertEquals(Object, Object)` in `checkInfinityLiterals`, `checkNaNParams`, `testSetFloatInteger`, `testSetTinyIntFloat`, `testSetSmallIntFloat`, `testSetBooleanDouble`: munit compares with Scala `==`, which uses cooperative numeric equality across boxed types (`Integer(127) == Long(127)`, `Float(Inf) == Double(Inf)`, `Integer(2147483647) == Double(2147483647.0)` are all true). JUnit's `Object.equals` also checks the boxed class. Impact: these assertions no longer catch `getObject` returning the wrong Java type, e.g. Float instead of Double for float8/numeric, or Long/Short instead of Integer for int4. That class check is the main point of these tests. Fix by also asserting `getClass` or comparing with `.equals`. Marked: no
- [S2] Fixture `prepStmtFixture` (lines 49-56) vs `setUp`: uses `TestUtil.createTempTable` where the original uses `TestUtil.createTable`, so all five tables are temporary. No test depends on the tables persisting, so behavior is the same. Marked: no
- [S2] `testBadBoolean` (line 885) vs line 1000: the port prepares `INSERT INTO bool_tab VALUES (?)` where the original prepares `INSERT INTO bad_bool VALUES (?)`. The statement is never executed (only `setObject` is called), so there is no observable difference. Marked: no
- [S2] `testNoParametersNPE` (line 1612) vs lines 1765-1774: the port adds `fail("Should throw a SQLException")` when `setString` does not throw. The original passes silently in that case. The port is stricter, not weaker. Marked: no
- [S2] local `BrokenInputStream.read` (lines 38-42) vs `org.postgresql.test.util.BrokenInputStream`: it is re-implemented inline, and `numRead` is incremented only on the breaking path instead of on every call (`numRead++`). The throw/pass sequence is the same for any `breakOn`. Marked: no

## Accepted adaptations
- JUnit `@ParameterizedClass` over BinaryMode becomes a `for binaryMode <- BinaryMode.values` loop with a per-mode `FunFixture`. `BinaryMode.Force` sets prepareThreshold=-1 and binaryTransferEnable=Oid.BOOL, which matches `BaseTest4.forceBinary`.
- `@DisabledIfServerVersionGreater("19")` becomes `assume(!haveMinimumServerVersion(con, ServerVersion.from("190000")))`. It is marked with a comment and has the same `>= 19` cutoff as `ServerVersionGreaterCondition`.
- `assumeBinaryModeForce()` becomes an explicit `assume(Force)` plus `assume(preferQueryMode != SIMPLE)`, which matches the BaseTest4 helper.
- `assertDoesNotThrow(pstmt::toString, ...)` wrappers become direct `toString()` calls. Any exception still fails the test.
- `runBrokenStream` drops the `assertThrows` message supplier; only the failure message is lost.
- `TestUtil.getStandardConformingStrings(con)` is inlined as `PgConnection.getStandardConformingStrings()`, which is what the original helper does.
- try-with-resources becomes try/finally, `assumeMinimumServerVersion` becomes `assume(haveMinimumServerVersion)`, and boxed literals are ascribed for the `setObject` overloads.
