# test/jdbc2/optional/SimpleDataSourceTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SimpleDataSourceTests.scala
Verdict: S2
Coverage: original 1 test method + 1 setup override, port 1 test + 1 setup override; missing: none

## Findings
- [S2] `testTypoPostgresUrl` (Scala line 30) vs Java `assertThrows(…, () -> "protocols is wrong…")`: the custom failure-message supplier (third argument to `assertThrows`) is silently dropped; munit's `intercept` has no message overload. The test still correctly verifies that `IllegalArgumentException` is thrown, but on a spurious pass the diagnostic output will be less informative. No comment in the port explains the omission. Impact: test behavior on success path is identical; failure diagnostics are weaker. Marked: no

## Accepted adaptations
- JUnit 5 `@Test` + `assertThrows` → munit `dsFixture.test` + `intercept`: idiomatic JUnit→munit structural change, expected.
- `initializeDataSource()` return type changed from `throws PSQLException` (checked) to `Unit` (unchecked Scala): Scala Native has no checked exceptions.
