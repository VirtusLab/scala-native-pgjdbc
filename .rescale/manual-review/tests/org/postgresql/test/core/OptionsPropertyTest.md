# test/core/OptionsPropertyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OptionsPropertyTests.scala
Verdict: S2
Coverage: original 1 test cases, port 1; missing: none

## Findings
- [S2] `beforeAll()`/`afterAll()` vs `@BeforeEach`/`@AfterEach`: The original uses JUnit 5's per-test lifecycle hooks; the port uses munit's suite-level hooks. With only one test the behavior is identical, but the semantics differ: if more tests are added, the schema will no longer be freshly created/dropped around each test. No comment marks this change. Impact: negligible with current test count; could cause test interference if more tests are added. Marked: no

## Accepted adaptations
- `assert(rs.next(), msg)` replaces `if (!rs.next()) { fail(msg); }` — equivalent assertion idiom in munit.
- `assertEquals(obtained, expected, msg)` argument order follows munit convention (obtained first) vs JUnit (expected first); the assertion still verifies the same values.
- try-finally resource cleanup in the test body is an improvement over the original's unchecked close calls.
