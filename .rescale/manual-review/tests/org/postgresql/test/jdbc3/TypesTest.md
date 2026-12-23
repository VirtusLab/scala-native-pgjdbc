# test/jdbc3/TypesTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TypesTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4; missing: none

## Findings
- [S2] `testPreparedBoolean` line 48 vs Java lines 64-66: the `if (preferQueryMode != PreferQueryMode.SIMPLE)` guard is dropped; the port unconditionally asserts `rs.getObject(4).asInstanceOf[Boolean]`. The original skips this assertion in SIMPLE/V2 mode because `getObject` returns a `String` there, not a `Boolean` (casting would throw or give wrong results). The port's comment says "V3 protocol returns strongly typed Boolean" but does not state that SIMPLE mode is unsupported in Scala Native or that the guard is intentionally removed. No observable behavior change as long as SIMPLE mode is never used, but the divergence is unmarked. Marked: no

## Accepted adaptations
- JUnit `setUp`/`tearDown` → munit `FunFixture`: idiomatic munit lifecycle, semantically equivalent.
- `assumeCallableStatementsSupported()` instance method → `TestUtil.assumeCallableStatementsSupported(conn)`: equivalent skip helper, different call site.
- `rs.close()` / `pstmt.close()` / `stmt.close()` added in tests where the original omitted them: cleanup improvement, no logic change.
- Connection closed in `FunFixture` teardown (original delegated to `BaseTest4.tearDown`): equivalent resource management.
