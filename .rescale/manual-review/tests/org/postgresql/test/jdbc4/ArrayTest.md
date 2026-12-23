# org/postgresql/test/jdbc4/ArrayTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ArrayTests.scala (lines 940-1586, `jdbc4Fixture` section)
Verdict: S3
Coverage: original 30 test cases (x2 BinaryMode = 60), port 30 (x2 BinaryMode = 60); missing: none

## Findings
- [S3] `testSetObjectFromJavaArray` (Scala 1283-1307) vs Java's two expected-`PSQLException` blocks: when `TestUtil.referenceArrayTypesErased` is true (Scala Native), the test expects `setObject(objCopy[, Types.ARRAY])` to succeed (asserts update count 1) instead of failing. Impact: on Native the "generic Object[] is rejected" behaviour is not verified; that can't be helped, because Native reference arrays have no element type, so `Object[]` and `String[]` look the same. The JVM path keeps pgjdbc's assertions unchanged. Marked: yes (comment that points to docs/ARRAYS.md sections 6.7 and 7).
- [S3] teardown (Scala 968-970) also drops `"Evil.Table"`, which pgjdbc's tearDown leaves behind. Impact: only test-database hygiene. Marked: yes.
- [S3] `testCasingBuiltinAlias`/`testCasingBuiltinNonAlias`: `assertArrayEquals(Integer[], Integer[])` became `java.util.Arrays.equals` on Object arrays. It still uses Object.equals on each element, so a wrong boxed type still fails. Marked: yes.
- [S3] `testCreateArrayOfMultiJson`: the early `return` when the server is older than 9.2 became an `if ... then` wrapper. Same behaviour, idiom only. Marked: no (idiom).

## Accepted adaptations
- BaseTest4 `@ParameterizedClass` over BinaryMode became a `for binaryMode <- List(Regular, Force)` loop. `BinaryMode.Force.connProps` sets `prepareThreshold=-1` and `binaryTransferEnable=Oid.BOOL`, which matches `forceBinary`.
- `preferQueryMode` field replaced by `getPreferQueryMode(conn)`, which reads it from the PgConnection.
- `assertInstanceOf` became `isInstanceOf` plus an assert. `assertArrayEquals(byte[])` became a local `assertBytesEquals` built on `Arrays.equals`, which treats null as equal to null, like JUnit.
- Hamcrest `RegexMatcher.matchesPattern` (`Matcher.matches()`) became `String.matches` with the same regex. It also asserts that the value is non-null, as Hamcrest's TypeSafeMatcher does.
- try-with-resources became nested try/finally. `assumeTrue`/`assumeMinimumServerVersion` became munit `assume`.
- Java primitive and boxed arrays are passed as `scala.Array[...]`, cast to `Array[Object]` where the overload needs it. Values and expected results are the same.
