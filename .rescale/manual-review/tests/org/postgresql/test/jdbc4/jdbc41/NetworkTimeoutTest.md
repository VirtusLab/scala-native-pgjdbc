# test/jdbc4/jdbc41/NetworkTimeoutTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NetworkTimeoutTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4; missing: none

## Findings
- [S2] `setNetworkTimeout` test: port wraps body in `try/finally { TestUtil.closeDB(conn) }`, but the original leaves the connection unclosed after the test body. The original has a resource leak; the port silently fixes it. No comment marks this divergence. Impact: none on test assertions or outcomes, but the port diverges from the original structure without explanation.
- [S2] `setNetworkTimeoutValid` test: same pattern — port adds `try/finally { TestUtil.closeDB(conn) }`, original omits cleanup. No comment marks this divergence. Impact: same as above — test-outcome identical, but unexplained structural difference from the original.

## Accepted adaptations
- JUnit 5 (`@Test`, `assertDoesNotThrow`, `fail()`, try/catch) -> munit (`test("...")`, plain call that fails naturally on exception, `intercept[SQLException]`): expected JVM->Scala/munit idiom change.
- `assertEquals(expected, actual)` JUnit argument order -> `assertEquals(obtained, expected)` munit argument order in `setNetworkTimeoutValid`: only affects failure-message wording, not correctness.
- `(int) TimeUnit.SECONDS.toMillis(5)` Java cast -> `.toInt` Scala method: same semantics.
- `munitTimeout` override added for the suite: reasonable guard for a test that intentionally waits for a 1-2 second network timeout.
