# test/xa/XADataSourceTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/XADataSourceTests.scala
Verdict: S3
Coverage: original 29 test methods, port 29; missing: none

## Findings

- [S3] `recover` second-loop comparison `xaRes.equals(aRecoveredXidArray)` vs `xid.equals(aRecoveredXidArray)`:
  The original uses `xaRes` (an `XAResource`) where `xid` (a `Xid`) was clearly intended, so the second `assertFalse`
  is vacuously true and never actually verifies the rollback. The port preserves this verbatim and marks it with the
  comment "pgjdbc compares xaRes (not xid) here; kept verbatim to stay 1:1 with the upstream test." Verdict: bug in
  origin, faithfully propagated and marked. Impact: the second half of the `recover` test cannot catch a regression
  where a rolled-back xid is still returned by recover, but this is an upstream deficiency, not a port deficiency.
  Marked: yes.

## Accepted adaptations

- JUnit `@BeforeAll` / `@BeforeEach` / `@AfterEach` lifecycle hooks replaced by munit `override def beforeAll()` and
  per-test `FunFixture[Unit]` (`xaFixture`); all 29 tests use the fixture so setup/teardown coverage is identical.
- `BaseDataSourceTest.setupDataSource` (static pgjdbc test-internal method) copied inline as a private method with an
  explanatory comment, identical to what `CaseOptimiserDataSourceTests` does.
- Static inner class `CustomXid` moved to companion object; `rand` field is still a single shared instance per class.
- `assertEquals` / `assertNotEquals` argument order uniformly swapped from JUnit `(expected, actual)` to munit
  `(obtained, expected)` throughout; semantics unchanged.
- `Arrays.asList` / enhanced for-loop with `break` in `recover` replaced by `Array.exists`; marked with inline comment.
- Checked exception declarations (`throws SQLException, XAException`) dropped; Scala propagates unchecked.
- Try-with-resources in `beforeAll` replaced by `try … finally con.close()`.
- `@Xa` class-level tag annotation not ported (pgjdbc test-suite filtering, no runtime effect).
