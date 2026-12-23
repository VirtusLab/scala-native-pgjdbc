# test/jdbc2/BlobTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BlobTests.scala
Verdict: S2
Coverage: original 13 test cases, port 13 (all present); missing: none. Port also includes 5 extra tests from jdbc4/BlobTest.java.

## Findings

- [S2] `compareBlobsLOAPI` / `compareBlobs` / `compareClobs` while-loop condition: original uses `& result` (bitwise AND, non-short-circuit) — `while (f >= 0 && b >= 0 & result)` — port uses `&& result` (short-circuit). No observable behavioral difference because `result` is a plain boolean variable with no side effects, but the change is unmarked. Impact: none in practice. Marked: no.

- [S2] `largeLargeObject` server-version guard: original does `return` (test silently passes), port calls `assume(false, "requires server >= 9.3")` (test is marked skipped). Both prevent the test body from running, but test-report semantics differ (passed vs skipped). Reasonable MUnit adaptation, but no explanatory comment. Impact: reporting only. Marked: no.

- [S2] `beforeAll` — `PreparedStatement` not in try-with-resources: Java wraps `pstmt` in `try (PreparedStatement pstmt = ...)`, ensuring close even on exception. Port calls `pstmt.close()` only on the happy path; if `executeUpdate()` throws, the statement leaks. Impact: resource leak on failure path only (and `beforeAll` failure aborts the suite anyway). Marked: no.

- [S2] `afterAll` — `con.close()` not guarded if `dropTable` throws: in the port the outer `finally` block calls `TestUtil.dropTable(...)` then `con.close()` on the same level; if `dropTable` throws, `con.close()` is skipped. Java try-with-resources on the connection guarantees close regardless. Impact: connection leak on cleanup-error path only. Marked: no.

- [S2] `uploadFile` LOOP branch — `t` accumulator dropped: original declares `int t; t = 0;` and increments `t += s;` inside the loop. Port omits it entirely. `t` is never read or returned (dead code in the original). Impact: none. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeAll`/`@AfterAll`/`@BeforeEach`/`@AfterEach` lifecycle → MUnit `beforeAll()`/`afterAll()` + `FunFixture` per-test setup/teardown.
- `@ParameterizedTest @ValueSource(ints = {...})` → `for length <- List(...) do blobFixture.test(...)` with per-iteration cleanup inside the test body.
- JUnit `assertTrue`/`assertEquals`/`assertNotNull`/`assertArrayEquals` → MUnit `assert`/`assertEquals`; `assertArrayEquals` → `java.util.Arrays.equals` wrapped in `assert`.
- Java `try`-with-resources → Scala `try`/`finally` with explicit `close()` calls throughout.
- `((PGConnection) con)` casts → `con.asInstanceOf[PGConnection]`.
- Port includes 5 extra jdbc4/BlobTest cases in the same file; they do not affect coverage of jdbc2 tests.
