# test/jdbc4/CharacterStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CharacterStreamTests.scala
Verdict: S3
Coverage: original 18 test cases, port 18; missing: none

## Findings
- [S3] `validateContent` line 69: `assertEquals(actualData, data, msg)` vs Java `assertEquals(data, actualData, msg)`: argument order is swapped. In JUnit 5 the convention is `assertEquals(expected, actual)`; in munit it is `assertEquals(obtained, expected)`. The port follows the munit convention correctly, so the swap is semantically appropriate and test-failure detection is unaffected. Impact: only the "expected" / "obtained" labels in failure messages differ. Marked: no (expected idiomatic JUnit→munit adaptation).
- [S3] `insertStreamKnownLongLength`: `assumeTrue(false, msg)` (JUnit) replaced by `assume(false, msg)` (munit). Both skip the test with the same message. Impact: none. Marked: no (expected idiomatic adaptation).

## Accepted adaptations
- JUnit 5 class-level `setUp`/inheritance (`BaseTest4`) replaced by munit `FunFixture` per-test setup/teardown with explicit `dropTable` + `close` — standard munit pattern, semantically equivalent.
- Connection `con` moved from inherited field to explicit parameter on each helper method — necessary because munit fixtures pass the resource through the lambda, not via inheritance.
- Static initialiser block for SQL strings replaced by `val` members in the class body — no semantic difference.
