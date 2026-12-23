# jdbc/ConnectionValidTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ConnectionValidTests.scala
Verdict: OK
Coverage: original 1 test case, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `@DisabledIfServerVersionBelow("9.4")` class annotation replaced by `TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v9_4)` in fixture setup; marked with a comment explaining munit has no such annotation.
- `@Timeout(30)` method annotation replaced by suite-wide `override val munitTimeout = Duration(30, "s")`; marked with a comment noting it is equivalent because `isValid` is the only test.
- `ConnectionBreaker` changed from a private static nested class to a private inner class of the suite; marked with a comment stating there is no behavioural difference.
- `breakConnection` field renamed to `breakConnectionFlag` to avoid a Scala name clash with the `breakConnection()` method; marked with a comment.
- `TestUtil.getPort()` returns `String` in this project (pgjdbc returns `int`), so `.toInt` is added in the constructor call; marked with a comment.
- Hamcrest `assertThat("Is connection valid?", result, equalTo(false))` → munit `assertEquals(result, false, "Is connection valid?")`: semantically equivalent.
- Lambda callables replaced with `new Callable[AnyRef] { override def call() = … }` to satisfy Scala Native / no SAM-for-Java-FI restriction; no behavioural change.
