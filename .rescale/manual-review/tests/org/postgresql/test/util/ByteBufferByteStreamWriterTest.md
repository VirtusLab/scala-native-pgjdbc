# test/util/ByteBufferByteStreamWriterTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ByteBufferByteStreamWriterTests.scala
Verdict: S2
Coverage: original 3 test methods, port 3; missing: none

## Findings
- [S2] `assert(java.util.Arrays.equals(f.data, written), ...)` vs `assertArrayEquals(data, written, ...)` in `copiesDataCorrectly`: semantically equivalent (same pass/fail conditions) but loses the per-element diff in failure output that `assertArrayEquals` provides, making failures harder to diagnose. Unmarked.

## Accepted adaptations
- JUnit 5 `@BeforeEach` instance fields → munit `FunFixture`: creates a fresh `Fixture` instance per test, structurally equivalent.
- JUnit 5 `assertEquals(expected, actual, msg)` → munit `assertEquals(obtained, expected, clue)`: parameter order swapped per munit API convention; semantics unchanged.
- Anonymous Java `OutputStream` subclass → Scala anonymous class with `new OutputStream: override def write(...) = ...`: idiomatic Scala 3, no behavioral difference.
