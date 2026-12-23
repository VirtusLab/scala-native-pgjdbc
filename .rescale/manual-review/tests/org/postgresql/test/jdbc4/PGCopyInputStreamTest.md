# test/jdbc4/PGCopyInputStreamTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGCopyInputStreamTests.scala
Verdict: S2
Coverage: original 4 test cases, port 4; missing: none

## Findings
- [S2] `CopySql` (Scala line 30) vs `COPY_SQL` (Java line 35): The Java constant embeds the arithmetic in the SQL string literal — `"COPY (SELECT i FROM generate_series(0, %d - 1) i) TO STDOUT"` formatted with `NUM_TEST_ROWS=4` → SQL text contains `4 - 1` evaluated by PostgreSQL. The Scala version evaluates `NumTestRows - 1` at interpolation time → SQL text contains the literal `3`. Both produce identical PostgreSQL results (range 0..3), so there is no observable behavioral difference, but the divergence is unmarked. Impact: none in practice; worth noting for auditing fidelity. Marked: no

## Accepted adaptations
- `@BeforeEach`/`@AfterEach` → munit `FunFixture` (standard JUnit→munit lifecycle adaptation)
- `try`-with-resources → `try`/`finally` with explicit `in.close()` (no JVM auto-closeable sugar in Scala Native munit context)
- `assertArrayEquals(expected, actual)` → `assertEquals(actual.toSeq, expected.toSeq)` in `mixedAPI` (Array lacks structural equality in Scala; `.toSeq` gives value equality — semantically equivalent)
- `do { ... } while (true)` → `while (continue) { ... }` with a flag variable in `readFully` (boundary/break unavailable in this context; logically equivalent)
- JUnit 5 `assertEquals(expected, actual, msg)` → munit `assertEquals(obtained, expected, clue)` argument reorder (follows munit API convention; assertion semantics unchanged)
