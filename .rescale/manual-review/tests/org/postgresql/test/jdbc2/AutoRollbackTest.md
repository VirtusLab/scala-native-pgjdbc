# test/jdbc2/AutoRollbackTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/AutoRollbackTests.scala
Verdict: S2
Coverage: original 1 test method (`run`) with ~hundreds of parameterized combinations; port same combinations via `for params <- allParams do test(...)`; missing: none

## Findings
- [S2] `munitTimeout = 60s` (Scala line 28) vs no timeout in original: The Scala port overrides munit's default timeout with 60 seconds per test case. The original Java test has no `@Timeout` annotation and can run indefinitely. Any parameterized case that blocks (e.g. a hanging server call) will now time out and fail in Scala but not in Java. Impact: Legitimate slow cases would spuriously fail; difference is bounded to timeout-sensitive scenarios (mostly test infrastructure). Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass @MethodSource("data")` replaced by munit `for params <- allParams do test(...)` — semantically identical parameter enumeration
- `BaseTest4` lifecycle (`setUp`/`tearDown` via `@BeforeEach`/`@AfterEach`) replaced by explicit `try/finally` with per-test `openConnection`/`TestUtil.closeDB` — equivalent resource management; `super.updateProperties(props)` not called but verified harmless: `BaseTest4.updateProperties` sets nothing for this class (all base fields null/unset since `AutoRollbackTest` never sets `binaryMode`, `reWriteBatchedInserts`, or `stringType`)
- `static final AtomicInteger counter` → `private val counter` instance field: equivalent because munit creates one suite instance, so the counter is shared across all parameterized tests just as Java's `static` field was
- `switch (failMode) { ... default: fail(...) }` → exhaustive Scala `match` without explicit default: Scala compiler enforces exhaustiveness statically; safer than the Java runtime-default
- JUnit `assertEquals(expected, actual, msg)` / `assertNotEquals(unexpected, actual, msg)` argument order correctly swapped to munit `assertEquals(obtained, expected, clue)` / `assertNotEquals(obtained, unexpected, clue)` throughout
- `assumeTrue(...)` (JUnit) → `assume(...)` (munit) — same skip-on-false semantics
- `assertTrue(con.isValid(4), msg)` → `assert(con.isValid(4), msg)` — equivalent
- Assumes reordered to precede `createTable`; semantics unchanged (skipped tests never create the table)
