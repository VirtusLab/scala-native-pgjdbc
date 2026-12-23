# test/core/FixedLengthOutputStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/FixedLengthOutputStreamTests.scala
Verdict: OK
Coverage: original 4 test cases, port 4; missing: none

## Findings
None.

## Accepted adaptations
- Instance fields (`targetStream`, `fixedLengthStream`) moved to local variables inside each test body. munit reuses one instance across all tests (unlike JUnit 5 which creates a new instance per test), so this is a required adaptation to preserve per-test isolation. Behaviorally equivalent.
- `assertArrayEquals(expected, actual)` replaced by `assertEquals(actual.toSeq, expected.toSeq)`. munit lacks a native array-equality assertion; converting to `Seq` gives the same structural comparison. Behaviorally equivalent.
- `verifyExpectedOutput(byte[])` signature extended to `(ByteArrayOutputStream, Array[Byte])` to receive the now-local `targetStream`. Pure structural consequence of the fields→locals adaptation.
- try/catch/`fail()` pattern replaced by munit `intercept[IOException]`. Semantically identical: both fail the test if no exception is thrown and both capture the exception for message checking.
