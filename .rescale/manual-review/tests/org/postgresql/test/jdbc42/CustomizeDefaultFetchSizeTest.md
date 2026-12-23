# test/jdbc42/CustomizeDefaultFetchSizeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CustomizeDefaultFetchSizeTests.scala
Verdict: S2
Coverage: original 3 test cases, port 3; missing: none

## Findings
- [S2] `notAvailableSpecifyNegativeFetchSize` — port adds `TestUtil.closeDB(connection)` between `openDB` and `fail(...)`, which is absent in the original. In the original the connection is an instance field closed by `@AfterEach tearDown()`; in the port it is a local variable so the extra `closeDB` is a mechanical consequence of the teardown refactoring. No observable behavior change (exception is thrown at `openDB` on the happy path, so `closeDB` is never reached; on the failure path the test still fails), but the addition is not marked with a comment. Marked: no

## Accepted adaptations
- Instance field `connection` + `@AfterEach tearDown()` replaced by local variable + try/finally per test — standard JUnit-5 → munit idiom difference; each test opens and closes its own connection (noted by the comment "// Each test manages its own connection since they need different properties.").
- `assertThrows(SQLException.class, λ)` → `intercept[SQLException] { ... }` — equivalent munit idiom.
- `CoreMatchers.equalTo` Hamcrest matcher → `assertEquals` — equivalent assertion.
