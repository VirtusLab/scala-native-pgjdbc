# test/jdbc2/JBuilderTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/JBuilderTests.scala
Verdict: S3
Coverage: original 1 test case (`money`), port 1 test case (`money`); missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@BeforeEach`/`@AfterEach` replaced by munit `FunFixture[Connection]`: the fixture opens one connection in setup, passes it to the test, and closes it in teardown; the original used three separate connections (one each in setUp, money, tearDown). Behavior is equivalent for this test; standard munit idiom.
- `assertNotNull(rs)` replaced by `assertNotEquals(rs, null)`: semantically equivalent null check using the munit API surface available in this codebase.
