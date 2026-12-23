# test/jdbc2/CleanupSavepointsWithFastpathTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CleanupSavepointsWithFastpathTests.scala
Verdict: S2
Coverage: original 5 test cases, port 5; missing: none

## Findings
- [S2] `assertEquals(readBack.toList, data.toList, ...)` vs `assertArrayEquals(data, readBack, ...)` (lines 63 and 138): JUnit's `assertArrayEquals` is replaced with munit's `assertEquals` after converting both arrays to `List`. The result is semantically equivalent (element-wise comparison), and this adaptation is forced by munit not providing `assertArrayEquals`. However, no comment in the port explains the change. Impact: none observable. Marked: no.

## Accepted adaptations
- JUnit `@ParameterizedClass`/`@MethodSource("data")` replaced by a `for`-loop over `allParams` with `FunFixture`-based parameterization in munit; covers the same `BinaryMode` values.
- Try-with-resources blocks converted to explicit `try`/`finally` with manual `.close()` calls; semantically identical.
- `con.setAutoCommit(false)` moved from the beginning of each test body into the shared `fixture` setup lambda; equivalent since each test receives a fresh connection.
- `con.unwrap(PGConnection.class)` → `con.unwrap(classOf[PGConnection])`: idiomatic Scala class literal.
