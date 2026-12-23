# test/jdbc2/optional/BaseDataSourceFailoverUrlsTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BaseDataSourceFailoverUrlsTests.scala
Verdict: S2
Coverage: original 7 test cases, port 7; missing: none

## Findings
- [S2] `wrongNumberOfPorts`: `assertThrows(IllegalArgumentException.class, bds::getUrl, "Number of ports…")` → `intercept[IllegalArgumentException] { bds.getUrl() }`. The JUnit 5 failure message (third arg to `assertThrows`) is silently dropped; munit's `intercept` has no equivalent parameter. The exception-type check is preserved so the test still catches regressions, but diagnostic output on failure is lost. No comment in the port explains the omission. Impact: test noise on failure only; no coverage gap. Marked: no

## Accepted adaptations
- `assertUrlWithoutParamsEquals` swaps assertEquals argument order: JUnit5 `assertEquals(expected, actual)` → munit `assertEquals(obtained, expected)` — correct idiomatic adaptation.
- `roundTripFromUrl` removes `throws NamingException, ClassNotFoundException, IOException` declaration — not required in Scala.
- `newDS()` uses Scala anonymous-class syntax instead of Java's; identical semantics.
- JUnit `@Test` → munit `test("…") {}` for all seven tests.
