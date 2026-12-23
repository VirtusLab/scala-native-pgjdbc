# test/jdbc3/EscapeSyntaxCallModeBaseTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EscapeSyntaxCallModeTests.scala
Verdict: S2
Coverage: original 2 lifecycle methods (setUp, tearDown), port: both captured in modeFixture; missing: none

## Findings
- [S2] `modeFixture` setup (Scala line 60) vs `setUp` (Java line 20–28): Scala adds `stmt.close()` after the CREATE statements in the setup phase; the original Java `setUp` leaves the statement open (the connection closure in `tearDown` / `super.tearDown()` is what reclaims it). The divergence has no observable behavioral impact because the created DB objects persist regardless of statement lifetime, but it is not marked with an explanatory comment. Impact: none in practice. Marked: no.

## Accepted adaptations
- JUnit 4/5 `setUp`/`tearDown` inheritance flattened into a per-test `FunFixture[Connection]` with explicit `con.close()` in teardown — standard JVM→munit structural change.
- `assumeMinimumServerVersion(ServerVersion.vN)` (BaseTest4 method) replaced by `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.vN))` — equivalent skip semantics.
- `assertTrue((a == 1 && b == 10), msg)` replaced by `assert(a == 1 && b == 10, msg)` — identical assertion.
- `assertEquals(expected, actual)` (JUnit argument order) replaced by `assertEquals(obtained, expected)` (munit argument order) — semantically equivalent.
- SQL keyword casing `drop function` → `DROP FUNCTION` / `drop procedure` → `DROP PROCEDURE` — no functional difference (SQL keywords are case-insensitive).
- Three subclasses merged into one `FunSuite` with mode-parametrized fixture — reduces boilerplate; all 9 tests (3 per mode × 3 modes) are present.
