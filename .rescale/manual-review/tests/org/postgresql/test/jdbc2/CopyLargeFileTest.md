# test/jdbc2/CopyLargeFileTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CopyLargeFileTests.scala
Verdict: S2
Coverage: original 1 test case (`feedTableSeveralTimesTest`), port 1; missing: none

## Findings

- [S2] `feedTableAndCheck` catch block vs `feedTableAndCheckTableFeedIsOk` catch block: the original catches `Throwable`, adds a suppressed seed-hint message, then **falls through without rethrowing** — meaning every failure (including `assertEquals` assertion errors) is silently swallowed and the test always passes. The port adds `throw t` after `addSuppressed`, causing failures to propagate. This makes the assertion enforceable in the port but diverges from the original logic. Impact: test semantics differ on any failure path; in the original the test is effectively a no-op assertion, in the port it enforces the row-count check. Marked: no.

- [S2] `StrangeInputStream.skip()`: original uses `rand.nextLong() % (n + 1)` which can produce a negative value and calls `super.skip(negativeValue)`. Port wraps in `Math.abs(...)`, guaranteeing a non-negative argument. This changes the skip stress-testing behaviour. Impact: low (skip behaviour with negative values is unspecified in `InputStream`), but the divergence is unmarked. Marked: no.

- [S2] Seed parsing: original reads `Long.getLong("StrangeInputStream.seed")` which internally calls `Long.decode`, supporting hex (`0x…`) and octal (`0…`) literals. Port uses `System.getProperty("StrangeInputStream.seed").map(_.toLong)` which only parses decimal. Impact: negligible in practice (seeds are always decimal), but the semantics differ. Marked: no.

## Accepted adaptations

- `StrangeInputStream` and `BufferGenerator` inlined from separate utility classes into the test file — appropriate because those Java-only utility classes are not ported separately; logic is otherwise faithful to the originals.
- `FunFixture` used instead of `@BeforeEach`/`@AfterEach` — standard JUnit-to-munit structural adaptation.
- `munitTimeout = 120s` set on the suite — reasonable guard for a potentially slow large-file COPY test.
- `ROW_COUNT = 100000` hardcoded instead of referencing `BufferGenerator.ROW_COUNT` — matches the constant's value exactly.
- `java.io.BufferedInputStream(FileInputStream(...))` used instead of `FileUtils.newBufferedInputStream` — functionally equivalent for this use.
