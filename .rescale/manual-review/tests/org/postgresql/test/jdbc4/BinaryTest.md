# test/jdbc4/BinaryTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BinaryTests.scala
Verdict: S1
Coverage: original 6 test cases, port 6; missing: none

## Findings
- [S1] `setUp()` `assumeTrue(preferQueryMode != PreferQueryMode.SIMPLE, ...)` vs no guard in port: The original guards all six tests with an assumption that skips them when the connection runs in `PreferQueryMode.SIMPLE` (server-prepared statements are not supported there). The port has no equivalent guard and does not import `PreferQueryMode` at all. If the test connection is configured in simple mode, the binary-protocol assertions will see TEXT_FORMAT instead of BINARY_FORMAT and fail noisily, or behave unexpectedly. Impact: tests that should be skipped in simple mode will instead fail. Marked: no.

## Accepted adaptations
- JUnit 5 (`@Test`, shared `statement`/`results` fields, `setUp`) replaced by munit `FunFixture[Connection]` with per-test statement creation; functionally equivalent since each test sets its own `setPrepareThreshold` before executing.
- `assertEquals(expected, actual)` (JUnit) reversed to `assertEquals(obtained, expected)` (munit) throughout; semantics unchanged.
- `testGetMetaDataBeforeExecuteQuery` drops the try/finally cleanup in favour of direct close calls; acceptable for test code where the fixture closes the connection on failure.
