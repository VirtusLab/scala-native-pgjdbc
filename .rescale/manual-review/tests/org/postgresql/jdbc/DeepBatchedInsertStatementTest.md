# jdbc/DeepBatchedInsertStatementTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/DeepBatchedInsertStatementTests.scala
Verdict: S2
Coverage: original 3 test cases, port 3; missing: none

## Findings
- [S2] `assertSimpleInsertBatch` / `assertBatchResult` (inlined, lines 71-85) vs `BatchExecuteTest.assertSimpleInsertBatch` / `BatchExecuteTest.assertBatchResult` (static methods in a separate class): The port inlines the two assertion helpers locally instead of delegating to the ported `BatchExecuteTest`. A comment at line 70 notes origin ("pgjdbc: BatchExecuteTest.assertSimpleInsertBatch / assertBatchResult (public static there)") but does not explain why inlining was necessary (e.g. whether `BatchExecuteTest` is not yet ported). The inlined logic appears correct and there is no behavioral change, but the divergence is unmarked per the rule. Impact: none observable. Marked: no (comment notes origin, not reason).

## Accepted adaptations
- `getEncodedStatementName` delegates to `SimpleQueryTestAccess.getEncodedStatementName(bqd)` instead of using `Class.forName` / `Method.invoke` reflection; marked with an explicit Scala Native comment at lines 316-319 (Scala Native has no `Method.invoke`). Method is unused in both original and port.
- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture` (`conn`), and `@Test` methods replaced by `conn.test(...)`. Expected structural adaptation.
- `BaseTest4.updateProperties` override with `forceBinary(props)` and `PGProperty.REWRITE_BATCHED_INSERTS.set` replaced by `BinaryMode.Force.connProps` + setting the property; adapts the inheritance-based property injection to a value-level fixture.
- `assertEquals(expected, actual)` JUnit argument order replaced by `assertEquals(obtained, expected)` munit convention throughout.
