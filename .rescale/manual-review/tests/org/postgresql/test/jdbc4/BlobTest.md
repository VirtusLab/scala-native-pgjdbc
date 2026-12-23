# test/jdbc4/BlobTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BlobTests.scala
Verdict: S2
Coverage: original 5 test cases + setUp/tearDown, port 5 (all present, in `jdbc4BlobFixture` section); missing: none

## Findings

- [S2] `setBlobWithStream` / `setBlobWithStreamAndLength` (port lines 482, 509): `assertArrayEquals(data, actualBytes)` replaced by `assert(java.util.Arrays.equals(data, actualBytes))` with no comment. The test can still fail when arrays differ, so no S0, but `assertArrayEquals` produces a per-element diff on failure while the assert form yields a bare "assertion failed". Applies to both JDBC4 blob-with-stream tests. Impact: degraded failure diagnostics only, correctness unchanged. Marked: no.

- [S2] Table name in jdbc4BlobFixture setup/teardown (port lines 447, 455, 464, etc.): original uses `testblob`; port uses `testblob4`. No comment explains the rename. The rename is clearly necessary to avoid clashing with the JDBC2 `testblob` fixture in the same file, but the justification is not documented. Impact: test isolation only, behavior equivalent. Marked: no.

## Accepted adaptations
- `data.length` (Java int, widened implicitly) → `.toLong` explicit cast in `setBlob(…, long)` call — required by Scala's stricter numeric coercions.
- JUnit `try/catch (Exception e) {}` empty catch → Scala `catch case _: Exception => ()` — idiomatic Scala, semantically identical.
- JUnit `assertEquals(expected, actual)` argument order → munit `assertEquals(obtained, expected)` convention — expected munit adaptation.
- Separate `jdbc4BlobFixture` with per-test create/drop lifecycle mirrors the original's `@BeforeEach`/`@AfterEach` correctly.
