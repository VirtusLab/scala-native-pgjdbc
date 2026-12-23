# test/jdbc2/TypeCacheDLLStressTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TypeCacheDLLStressTests.scala
Verdict: S2
Coverage: original 1 test case, port 1; missing: none

## Findings
- [S2] `private val DURATION = 5` vs `Integer.getInteger("TypeCacheDLLStressTest.DURATION", 5)`: Port hardcodes the duration to 5 seconds instead of reading from the `TypeCacheDLLStressTest.DURATION` system property with 5 as default. This removes the ability to tune stress-test duration at runtime. Impact: Negligible in practice, but CI tuning is no longer possible without code change. Marked: no.
- [S2] `CREATE TABLE IF NOT EXISTS create_and_drop_table` vs `TestUtil.createTable(con, "create_and_drop_table", ...)`: Port adds `IF NOT EXISTS` to the initial table creation; original does not. The original relies on the base class / test isolation to guarantee a clean slate. Impact: None in normal runs, but masks a double-setup bug. Marked: no.
- [S2] `executor.shutdownNow()` added at end of test body: Original has no executor shutdown call (relies on GC / JVM exit). Port adds an explicit `shutdownNow()`. Impact: Improves resource cleanup; no behavior difference for the assertions. Marked: no.

## Accepted adaptations
- JUnit 4 lifecycle (`updateProperties`/`setUp`/`tearDown` on `BaseTest4`) replaced by munit `FunFixture` with explicit setup/teardown lambda — idiomatic munit pattern, logic equivalent.
- `munitTimeout = 30s` added to prevent munit's default timeout from killing a test expected to run for 5+ seconds — correct and necessary.
- Both connections opened with default `TestUtil.openDB()` instead of passing `Properties` from `updateProperties`; equivalent since the same test database configuration is used.
- SQL keyword casing `drop TABLE` → `DROP TABLE` — no semantic difference.
