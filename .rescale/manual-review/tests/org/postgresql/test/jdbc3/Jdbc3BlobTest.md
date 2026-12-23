# test/jdbc3/Jdbc3BlobTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/Jdbc3BlobTests.scala
Verdict: S2
Coverage: original 12 test cases, port 12; missing: none

## Findings

- [S2] `truncate` test body (Scala lines 154-178) vs Java `truncate` method: the Scala port adds `rs.close()` and `ps.close()` calls at the end of the `truncate` test that are absent in the Java original (which leaks those resources). The added cleanup does not change test assertions or logic, but it is an unmarked structural divergence. Impact: none on correctness; a slight behavioral change in resource-management order relative to teardown. Marked: no.

- [S2] `readWrite` / `readWriteStream` / `pattern` helpers: `assertArrayEquals(data, rspData, msg)` (JUnit, expected-first) becomes `assertEquals(rspData.toSeq, data.toSeq, msg)` (munit, obtained-first). The comparison is equivalent; only the error-message labelling of "expected" vs "obtained" differs. No comment marks the argument-order swap as intentional. Impact: none on correctness. Marked: no.

- [S3] `truncate` early-return: Java `return;` when server < 8.3 becomes `assume(false, "requires server >= 8.3")`. munit `assume` causes a "skipped" outcome instead of "passed", which is the idiomatic and correct munit equivalent of a version guard. Impact: none on effective test coverage. Marked: no, but clearly idiomatic.

## Accepted adaptations

- `@BeforeEach`/`@AfterEach` with instance `conn` field replaced by `FunFixture[Connection]` — standard JUnit 5 → munit structural adaptation; teardown logic is identical.
- Helper methods promoted from no-arg instance methods to private methods taking `conn: Connection` explicitly — required by munit's functional-test model; logic unchanged.
- `assertArrayEquals(expected, actual)` replaced by `assertEquals(obtained.toSeq, expected.toSeq)` — idiomatic munit equivalent when no `assertArrayEquals` is available; semantics identical.
