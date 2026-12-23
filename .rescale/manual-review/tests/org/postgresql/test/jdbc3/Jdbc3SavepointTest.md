# test/jdbc3/Jdbc3SavepointTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/Jdbc3SavepointTests.scala
Verdict: S2
Coverage: original 8 test cases, port 8; missing: none

## Findings
- [S2] `countRows` (port line 40-47) vs `countRows` (Java line 53-60): port adds `stmt.close()` after `rs.close()`, which the original omits. The change is a resource-cleanup improvement and has no observable behavior impact on test assertions, but it is an unmarked divergence. Impact: none on test correctness. Marked: no
- [S2] all 8 test methods vs Java originals: the `if (!hasSavepoints()) return;` guard is removed in all test cases. `hasSavepoints()` always returns `true`, so the guard is dead code and removal is functionally equivalent, but the divergence is unmarked. Impact: none. Marked: no

## Accepted adaptations
- JUnit `@BeforeEach`/`@AfterEach` replaced by munit `FunFixture` — idiomatic munit pattern, connection and table lifecycle preserved correctly.
- try/catch+`fail(...)` patterns replaced by `intercept[SQLException]` — semantically equivalent.
- `assertEquals(expected, actual)` (JUnit) reordered to `assertEquals(obtained, expected)` (munit) — same values compared, no behavior change.
- `addRow`/`countRows` converted from instance methods on `conn` field to explicit `conn` parameter — required by munit fixture design.
