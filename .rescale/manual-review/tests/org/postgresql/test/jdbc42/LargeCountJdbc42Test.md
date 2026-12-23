# test/jdbc42/LargeCountJdbc42Test.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/LargeCountJdbc42Tests.scala
Verdict: S2
Coverage: original 14 test cases (12 active + 2 @Disabled), port 12; missing: testExecuteLargeUpdateBIG (skipped, marked), testExecuteLargeBatchStatementBIG (skipped, marked)

## Findings
- [S2] `TestUtil.createTempTable(c, "largetable", "a boolean")` vs `TestUtil.createUnloggedTable(con, "largetable", "a boolean")`: the port creates a session-scoped TEMP table instead of a persistent UNLOGGED table. For these count-only tests the observable results are the same (row counts are identical), but the table type is semantically different and no comment explains the substitution. Impact: negligible for correctness of count assertions; could matter if a future test variant checks visibility across sessions or transaction boundaries. Marked: no.

## Accepted adaptations
- Two @Disabled slow tests (testExecuteLargeUpdateBIG, testExecuteLargeBatchStatementBIG) skipped with comments naming the pgjdbc @Disabled annotation and the reason (insert Integer.MAX_VALUE+110 / 3 billion rows).
- JUnit @ParameterizedClass / @MethodSource replaced by munit FunFixture loop over BinaryMode x insertRewrite — structurally equivalent parameterization.
- assertArrayEquals replaced by assertEquals(actual.toList, expected.toList) — semantically equivalent under munit.
- assertEquals argument order swapped to munit's (obtained, expected) convention throughout — no semantic change.
- try-with-resources replaced by try/finally with explicit close() — equivalent resource management.
- Statement.SUCCESS_NO_INFO cast to Long via .toLong for type-safe comparison — correct.
