# test/jdbc2/optional/SimpleDataSourceWithSetURLTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SimpleDataSourceWithSetURLTests.scala
Verdict: S3
Coverage: original 2 test methods, port 2 test cases; missing: none

## Findings
- [S3] `testGetURL` / `testSetURL`: `assertEquals` argument order is reversed in every call — JUnit convention is `(expected, actual)`, munit convention is `(obtained, expected)`. The port follows munit convention throughout; the values compared are identical so no assertion is weakened. Marked: no (but this is the standard JUnit→munit adaptation, expected S3).
- [S3] Port adds explicit `con.close()` at the end of the `testGetURL` test body. The original relies on base-class `@AfterEach` teardown to close the connection. The addition is harmless (extra cleanup) and does not remove or weaken any assertion. Marked: no.

## Accepted adaptations
- JUnit `@Test` methods replaced with `dsFixture.test(...)` lambdas — standard munit fixture style.
- `String.format(...)` replaced with Scala string interpolation — equivalent output.
- `Integer.toString(...)` replaced with `.toString` — equivalent.
