# test/jdbc2/DateTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DateTests.scala
Verdict: S2
Coverage: original 2 test methods (testGetDate, testSetDate) + 1 helper (dateTest), port 2 test cases (getDate, setDate) generated per parameter combination + 1 helper (dateTest); missing: none

## Findings
- [S2] `assertNotEquals(rs, null)` / `assertNotEquals(d, null)` in Scala `dateTest` vs `assertNotNull(rs)` / `assertNotNull(d)` in Java `dateTest()`: The null-check assertions were replaced with `assertNotEquals(..., null)`. Semantically equivalent — same failure condition (value is null) — but the failure message on a failing assertion will differ ("values are not the same" instead of "value was null"). No comment marks this substitution. Impact: none on passing tests; different diagnostic output on failure. Marked: no.

## Accepted adaptations
- `@ParameterizedClass`/constructor-based parameterization replaced by a for-comprehension over `(type, zoneId, binaryMode)` triples, registering `test(...)` blocks inline — documented in the port comment.
- `static final TimeZone saveTZ` class field moved to a local `val saveTZ = TimeZone.getDefault` inside each test block, with save/restore in `try/finally` — semantically equivalent and more robust under for-comprehension execution.
- Class-level `con` from `BaseTest4.setUp()` replaced by per-test `TestUtil.openDB(binaryMode.connProps)` with explicit close in `finally`, since there is no parameterized class lifecycle (setUp/tearDown) in munit.
- Table setup moved from `setUp()` / `tearDown()` into the test body (`DROP TABLE IF EXISTS` + `CREATE TABLE` before, `TestUtil.dropTable` in `finally`), required by the per-test connection model.
- `dateTest()` ported to `dateTest(con: Connection)` to receive the per-test connection as a parameter rather than relying on a shared field.
- `assumeTrue(...)` (JUnit) replaced by `assume(...)` (munit) with identical predicate and message — expected JUnit→munit adaptation.
- `assertTrue(rs.next())` / `assertFalse(rs.next())` replaced by `assert(rs.next())` / `assert(!rs.next())` — idiomatic munit, semantically identical.
