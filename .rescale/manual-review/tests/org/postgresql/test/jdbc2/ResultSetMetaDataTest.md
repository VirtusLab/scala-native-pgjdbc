# test/jdbc2/ResultSetMetaDataTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ResultSetMetaDataTests.scala
Verdict: S2
Coverage: original 15 test cases (parameterized ×4 combinations), port 15; missing: none

## Findings

- [S2] `testSmallSerialColumns` fixture body vs Java test body: Scala port adds `TestUtil.dropTable(conn, "smallserial_test")` before `TestUtil.createTable(...)`, not present in the original. Impact: purely defensive cleanup for parameterized idempotency — no assertion or logic change — but the structural divergence is unmarked. Marked: no

- [S2] `testSmallSerialSequenceLikeColumns` fixture body vs Java test body: Scala port adds `TestUtil.dropTable(conn, "smallserial_test")` and `TestUtil.dropSequence(conn, "smallserial_test_a_seq")` at the top of the test body before the DDL, neither present in the original. Impact: same as above — defensive cleanup only, no logic or assertion change — but unmarked. Marked: no

## Accepted adaptations

- `testClassesMatch`: uses `PlatformTestAccess.jvmClassName(rs.getObject(i + 1).getClass())` instead of `rs.getObject(i + 1).getClass().getName()` to normalise Scala Native's internal array class names (e.g. `scala.scalanative.runtime.ByteArray` → `[B`). Comment in source explains the divergence. Marked: yes
- JUnit `@ParameterizedClass` / `@MethodSource("data")` replaced by explicit `for`-loop over `cacheParams` with `FunFixture` — structurally equivalent, same 4 (cacheFields, cacheFieldsMib) combinations.
- JUnit `assertEquals(expected, actual)` argument order swapped to munit `assertEquals(actual, expected)` throughout — semantics identical.
- `assertNull(rsmd)` → `assert(rsmd == null)`, `assertTrue`/`assertFalse` → `assert(...)` — functionally identical.
- `assumeTrue(...)` (JUnit Assumptions) → `assume(...)` (munit) — identical runtime behaviour.
- `(PGResultSetMetaData) rsmd` cast → `.asInstanceOf[PGResultSetMetaData]` — identical.
