# test/jdbc2/ColumnSanitiserDisabledTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ColumnSanitiserDisabledTests.scala
Verdict: S2
Coverage: original 9 test cases, port 9; missing: none

## Findings

- [S2] `teardown` lambda vs `tearDown()`: The original `tearDown` calls
  `System.setProperty("disableColumnSanitiser", "false")` as a final cleanup step. The port's
  teardown omits this entirely. Because `disableColumnSanitiser` is configured via a `Properties`
  object (not a system property) in both original and port, there is no observable behavior change
  in practice, but the divergence is unmarked. Impact: negligible — the system property was likely a
  legacy cleanup guard. Marked: no.

- [S2] `findColumn` helper — silent pass when no rows: The original delegates to
  `TestUtil.findColumn(query, label)` which returns `0` when `rs.next()` is false (no rows), then
  the caller fails with `failOnNotFound`. The port wraps the entire lookup in `if rs.next() then`,
  so if the result set is empty the helper returns without failing even when `failOnNotFound=true`.
  Since the test setup always inserts exactly one row this path is never exercised, but the
  divergence is unmarked. Impact: none under current data setup; could mask regressions if teardown
  ordering or test isolation changes. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` replaced with munit `FunFixture` setup/teardown — standard
  JVM-to-munit structural adaptation.
- `TestUtil.findColumn(PreparedStatement, String)` inlined as `rs.findColumn(label)` on an executed
  ResultSet — equivalent to what `TestUtil.findColumn` does internally (execute, advance, call
  `rs.findColumn`), with the exception noted above.
- `Boolean.TRUE.toString()` replaced with the literal `"true"` — identical runtime value.
- `String.format("Expected to find the column with the label [%1$s].", label)` replaced with Scala
  string interpolation producing the same message.
