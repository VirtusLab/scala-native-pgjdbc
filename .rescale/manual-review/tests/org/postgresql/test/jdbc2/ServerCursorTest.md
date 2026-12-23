# test/jdbc2/ServerCursorTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ServerCursorTests.scala
Verdict: S3
Coverage: original 2 test methods, port 2 test cases; missing: none

## Findings
- [S3] `assertEquals(rs.getInt(1), 1, ...)` / `assertEquals(new String(...), DATA_STRING, ...)` vs JUnit `assertEquals(expected, actual, message)`: munit's `assertEquals(obtained, expected, clue)` convention is used throughout — arguments are swapped relative to JUnit. Pass/fail behavior is unaffected (equality is commutative); only failure-message labels differ. Marked: no (standard JUnit→munit idiom adaptation).

## Accepted adaptations
- JUnit `setUp`/`tearDown` lifecycle replaced by munit `FunFixture[Connection]` — correct structural adaptation; setup/teardown logic is identical (openDB, createTable, setAutoCommit(false) / rollback, setAutoCommit(true), dropTable, closeDB).
- `munitTimeout = 30 s` added — no equivalent in the original; reasonable for DB tests.
- `createRows` and test methods add `stmt.close()` / `rs.close()` calls absent in the original — minor resource-management improvement, no semantic change.
- SQL column-list whitespace: `"value integer,data bytea"` → `"value integer, data bytea"` — cosmetic only, PostgreSQL accepts both.
