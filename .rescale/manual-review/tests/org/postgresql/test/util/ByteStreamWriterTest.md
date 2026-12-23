# test/util/ByteStreamWriterTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ByteStreamWriterTests.scala
Verdict: OK
Coverage: original 13 test cases, port 13; missing: none

## Findings
None.

## Accepted adaptations
- `BaseTest4` setUp/tearDown replaced by munit `FunFixture[Connection]` (open DB, createTempTable, closeDB) — structurally different, semantically equivalent.
- `assertArrayEquals` replaced by `assert(java.util.Arrays.equals(...))` — equivalent deep comparison.
- `assertInstanceOf(IOException.class, cause, ...)` replaced by `assert(cause.isInstanceOf[IOException], ...)` — equivalent.
- JUnit 5 `assertEquals(expected, actual, msg)` vs munit `assertEquals(obtained, expected, hint)` arg-order swap — both sides evaluate to equality checks; test pass/fail semantics identical.
- `munitTimeout` overridden to 60 s (vs JUnit default of none) — marked with comment explaining Native needs extra time for large bytea round trips.
- `ExceptionThrowingByteStreamWriter.writeTo` has an extra `case _ => ()` branch unreachable by construction (constructor assertion guarantees only RuntimeException or IOException); no behavioral difference.
