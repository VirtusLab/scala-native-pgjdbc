# test/jdbc3/ParameterMetaDataTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ParameterMetaDataTests.scala
Verdict: S1
Coverage: original 4 test methods (each run per BinaryMode — 2 modes — giving 8 effective executions), port 4 test cases run once; missing: BinaryMode parameterization (all 4 tests run only in default mode)

## Findings
- [S1] `ParameterMetaDataTests` (plain FunSuite) vs `ParameterMetaDataTest` (`@ParameterizedClass @MethodSource("data")`): The original is a parameterized class that runs all 4 tests for each `BinaryMode` value (BINARY and EXTENDED). The port is a plain FunSuite with no connection-mode variation. The binary protocol path is never exercised by any of the ported tests. No comment explains this reduction. Impact: bugs in binary parameter encoding or binary metadata handling would go undetected. Marked: no.
- [S1] `fixture` setup (no skip guard) vs `setUp()` (`assumeTrue(preferQueryMode != PreferQueryMode.SIMPLE, "...")`): The original skips all tests when the connection is in SIMPLE query mode because SIMPLE mode does not support describe-statement requests. The port has no equivalent guard. If SIMPLE mode is ever used, the tests will fail rather than be skipped, masking the real cause. No comment explains the omission. Marked: no.

## Accepted adaptations
- JUnit 5 `@Test` + `BaseTest4` setUp/tearDown replaced with munit `FunFixture`; equivalent setup and teardown logic preserved.
- `try { ... fail() } catch (SQLException e) {}` pattern replaced with `intercept[SQLException]`; semantically equivalent.
- `pstmt.close()` added in `testFailsOnBadIndex` and `testTypeChangeWithUnknown` (resource hygiene improvement; no semantic change to assertions).
