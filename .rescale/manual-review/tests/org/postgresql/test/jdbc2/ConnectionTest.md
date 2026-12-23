# test/jdbc2/ConnectionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ConnectionTests.scala
Verdict: S2
Coverage: original 15 test methods, port 15; missing: none

## Findings

- [S2] `connFixture` setup calls `TestUtil.dropTable` before `TestUtil.createTable` for both tables — the original `setUp` does not. The defensive pre-drop is not marked with an explanatory comment. It is harmless in normal runs (teardown of the previous test already drops them) but it is an unmarked divergence. Impact: none in practice; a failure annotation would clarify intent.

## Accepted adaptations

- `pGStreamSettings`: reflection (`Field.getDeclaredField("pgStream")`) replaced by `PlatformTestAccess.pgStream(queryExecutor)` — marked with comment "pgjdbc reads the protected field through reflection; Scala Native has none, see PlatformTestAccess."
- `pGStreamSettings`: marked expected-to-fail on Linux/Scala Native with comment explaining the `SO_RCVBUF`/`SO_SNDBUF` doubling issue (scala-native#5826).
- JUnit `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture`; fixture teardown correctly reopens a connection when the test closed it (e.g. `isClosed`).
- `assertEquals` argument order consistently reversed to match munit convention (`obtained, expected` instead of JUnit's `expected, actual`); semantically equivalent.
- Tests that open their own connection with custom properties (`readOnly_*`, `warnings`, `doubleClose`, `getTypeMapEmpty`, `pGStreamSettings`) correctly ignore the fixture parameter with `_ =>` and manage their own connection lifecycle inside a `try/finally`.
- `readOnly_transaction`: copy-paste comment "Should not change!" in the original was corrected to "test that value changed" — the assertion value (`1111`) is identical; the fix aligns the comment with the actual intent.
