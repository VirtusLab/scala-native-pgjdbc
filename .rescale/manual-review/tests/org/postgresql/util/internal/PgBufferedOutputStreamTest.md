# test/java/org/postgresql/util/internal/PgBufferedOutputStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/util/internal/PgBufferedOutputStreamTests.scala
Verdict: OK
Coverage: original 9 test methods (2 single-byte, 2 Int2, 2 Int4, 2 ZeroTests parameterized, 1 writeAndCompare) + 1 helper; port same count with parameterized cases unrolled via for-loops; missing: none

## Findings

None.

## Accepted adaptations

- JUnit `@Nested` classes → munit test-name prefixes (e.g. `"SingleByteTests.writeOneByteDoesNotThrow"`); structural only, no test cases lost.
- JUnit `@ParameterizedTest @ValueSource` / `@MethodSource` → `for` loops that register one `test(...)` per value; same inputs, same coverage.
- JUnit 5 `assertAll` (collect all failures) → custom `assertAll` that runs every check and attaches failures after the first as suppressed throwables; functionally equivalent for test correctness; marked by comment.
- `assertEquals(expected, actual, msg)` (JUnit 5) → `assertEquals(obtained, expected, clue)` (munit); argument order correctly swapped throughout.
- `munitTimeout` raised to 60 s to give headroom for the 5-second `writeAndCompare` loop on slow Native/debug builds; marked by comment; no assertion changed.
- `AssertBufferedWrites` moved from inner class to companion object; uses `munit.Assertions.assertEquals` / `munit.Assertions.fail` directly since it does not extend `FunSuite`; semantically identical.
- `zerosOffsetAndNumber` returns `Seq[(Int, Int)]` instead of `List<Arguments>`; `zipWithIndex` added to deduplicate test names for the repeated `ZEROS_BUFFER_SIZE-1` and `ZEROS_BUFFER_SIZE*2-1` values (JUnit numbered them automatically); marked by comment.
- Lazy `() -> "message"` suppliers in JUnit assertions become plain `String` arguments; munit's clue is by-name so they remain lazily evaluated on failure; marked by comment.
