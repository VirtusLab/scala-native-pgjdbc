# test/jdbc2/CopyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CopyTests.scala
Verdict: S2
Coverage: original 20 test methods, port 20; missing: none

## Findings

- [S2] `lockReleaseOnCancelFailure` Scala line 358-359 vs Java lines 418-421: early `return` (test silently passes) replaced by `assume(false, ...)` (test is marked skipped/ignored) when PostgreSQL < 8.4. The test body is not reached in either case, but CI sees a "skipped" result instead of "passed". No comment in the port explains the divergence. Impact: low — no behavior difference on modern servers; CI reporting differs for old PostgreSQL. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture` — structurally equivalent; fixture setup/teardown logic preserved verbatim.
- `((PGConnection) con).getCopyAPI()` cast replaced by `con.unwrap(classOf[PGConnection]).getCopyAPI()` — semantically identical.
- `assertNotNull(copybytes)` replaced by `assertNotEquals(copybytes, null)` — identical check in munit's API.
- `RollbackThread` inner class adds `@volatile` to `rollbackException` field absent from the Java original — a correctness improvement for the multi-threaded case, not a divergence.
- `Rollback` inner class renamed to `RollbackThread` — no behavioral impact.
- Argument order in `assertEquals` calls swapped to match munit's `(obtained, expected)` convention throughout — test logic unchanged.
- `doCopyInByRow` helper extracted for tests that only need data seeded without re-asserting counts — count assertions remain in the `copyInByRow` test itself.
- `statementCopyIn` moves `stmt.close()` into a `finally` block rather than after the try-catch — only improves resource hygiene when `fail()` would throw.
