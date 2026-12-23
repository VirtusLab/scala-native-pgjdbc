# test/jdbc2/SearchPathLookupTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SearchPathLookupTests.scala
Verdict: S2
Coverage: original 3 test cases, port 3; missing: none

## Findings
- [S2] Tests 1 & 2: `TestUtil.dropSchema` calls moved from inside `try` body to `finally` block vs Java where they sit after the last assertion inside `try`. In the original, a failing assertion would leave the schemas undroped; the port always cleans up. Better hygiene but not explained. Impact: none on correctness verification; affects cleanup-on-failure behavior. Marked: no
- [S2] `searchPathBackwardsCompatibleLookup`: Scala `finally` adds `TestUtil.closeQuietly(stmt)` where the Java original's `finally` only calls `TestUtil.closeDB(con)` and never closes `stmt`. Prevents a resource leak on error paths. Impact: none on what the test verifies. Marked: no

## Accepted adaptations
- JUnit `@BeforeEach` opening a `BaseConnection` replaced by `FunFixture[BaseConnection]` with per-test setup/teardown — standard JUnit→munit structural change.
- `assertTrue`/`assertFalse` replaced with `assert(...)` / `assert(!...)` — idiomatic munit equivalent.
