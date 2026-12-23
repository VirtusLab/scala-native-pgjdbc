# test/jdbc2/ColumnSanitiserEnabledTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ColumnSanitiserEnabledTests.scala
Verdict: S1
Coverage: original 9 test cases, port 9; missing: none

## Findings

- [S1] `findColumn` helper (Scala lines 45-56) vs Java lines 102-108: The port replaces `TestUtil.findColumn(query, label)` (which operates on the PreparedStatement metadata without executing) with an actual query execution followed by `rs.next()` gating the column lookup. Because `rs.findColumn(label)` is only called inside `if rs.next() then`, if the result set had no rows the test would silently pass (no assertion attempted) even when `failOnNotFound = true`. No comment explains this divergence. Impact: weakened guard — a column-not-found condition would go unreported if the table were empty; the specific test setup does insert a row so it does not silently pass today, but the logic is structurally weaker than the original. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture` setup/teardown — idiomatic and correct (the original's `tearDown()` method was not annotated with `@AfterEach` and would never be called by JUnit 5 anyway; the port actually improves this).
- `Boolean.FALSE.toString()` replaced by the string literal `"false"` — equivalent.
- Exception-based `rs.findColumn(label)` catching `SQLException` used in place of `TestUtil.findColumn` returning 0 — the semantics for the found/not-found distinction are equivalent given rows exist.
