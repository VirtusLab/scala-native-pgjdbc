# test/jdbc4/BinaryStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BinaryStreamTests.scala
Verdict: S2
Coverage: original 10 test methods, port 10 test cases; missing: none

## Findings
- [S2] `validateContent` uses `assert(java.util.Arrays.equals(data, actualData), msg)` vs `assertArrayEquals(data, actualData, msg)`: Both fail when arrays differ, so the test is not neutered, but the port loses element-by-element diff output on failure (JUnit shows the first differing index; munit just prints the message string). No comment explaining why `assertArrayEquals` was not used. Marked: no

## Accepted adaptations
- `FunFixture[Connection]` for per-test connection open/table create/table drop/close, replacing JUnit `setUp`/`tearDown` — idiomatic munit equivalent.
- `testData` ByteBuffer promoted to a class-level `val` (shared across tests); `getTestData` always calls `rewind()` before reading, so the shared state is reset each time — functionally equivalent to the JUnit per-instance fresh buffer.
- Typo fix: `insertStreamKownLength` → `insertStreamKnownLength` — benign rename.
- `testUnknownLengthEmpty` faithfully uses `getTestData(2 * 1024)` (matches the original's misleading name/body).
