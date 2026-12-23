# test/jdbc2/ServerPreparedStmtTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ServerPreparedStmtTests.scala
Verdict: S1
Coverage: original 13 test methods, port 13 test cases; missing: none

## Findings

- [S1] `spsFixture` setup vs Java `setUp()`: Java `setUp()` calls `assumeTrue(preferQueryMode != PreferQueryMode.SIMPLE, "Server-prepared statements are not supported in simple protocol, thus ignoring the tests")`, which skips all 13 tests when the connection is configured for simple-protocol mode. The Scala port has no equivalent `assume(con.unwrap(...).getPreferQueryMode() != PreferQueryMode.SIMPLE, ...)` guard anywhere — not in the fixture setup, not in any individual test body. If the driver connection runs in SIMPLE mode (e.g. `preferQueryMode=simple` in the JDBC URL or test config), all 13 tests will execute against a simple-protocol connection where server-prepared statements are unsupported, producing spurious failures or false passes. Impact: entire test class runs under unsupported conditions instead of being skipped. Marked: no

- [S2] `testSPSToggle`, `testBytea`, `testCreateTable`, `testMultistatement`, `testTypeChange` (Scala lines 197, 209, 222, 247, 263–270): the Scala port adds `pstmt.close()`, `rs.close()`, and `check.close()` calls that are absent in the Java originals. No behavioral change under normal conditions, but these are unmarked structural additions. Marked: no

## Accepted adaptations

- JUnit `assertEquals(expected, actual)` → munit `assertEquals(obtained, expected)` argument-order flip throughout; semantics preserved.
- JUnit `assumeTrue` idiom replaced by munit `assume` in other test files in the suite — the pattern is established, just not applied here (see S1 above).
- `@SuppressWarnings("deprecation")` on `setUseServerPrepare` dropped — Java-only annotation, no Scala equivalent needed.
- `if (Boolean.getBoolean(...)) { return; }` early-return in `testPreparedStatementsNoBinds` and `testPreparedStatementsWithOneBind` restructured as `if !... then { ... }` block — logically equivalent.
- `FunFixture[Connection]` replaces JUnit `setUp`/`tearDown` lifecycle — expected munit adaptation.
