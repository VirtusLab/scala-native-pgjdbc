# test/jre8/core/SocksProxyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SocksProxyTests.scala
Verdict: S3
Coverage: original 2 test cases (1 @Test + 1 @AfterEach), port 2; missing: none

## Findings
- [S3] `assert(con != null)` vs `assertNotNull(con)`: Standard JUnit→munit idiom change. The assertion still fails when `con` is null; only the diagnostic message differs. No semantic impact. Marked: no (expected idiom mapping, not a divergence).

## Accepted adaptations
- `override val munitTimeout = scala.concurrent.duration.Duration(30, "s")`: Original has no timeout; munit's own default is 30s, so this is equivalent. The port makes it explicit with a comment explaining the reason (prevent a hang if the connection goes through the fake SOCKS proxy instead of bypassing it). Marked: yes.
