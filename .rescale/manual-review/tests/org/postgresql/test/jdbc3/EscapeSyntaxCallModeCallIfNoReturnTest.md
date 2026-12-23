# test/jdbc3/EscapeSyntaxCallModeCallIfNoReturnTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EscapeSyntaxCallModeTests.scala (CALL_IF_NO_RETURN section, lines 73–131)
Verdict: OK
Coverage: original 3 test cases (testInvokeFunction, testInvokeFunctionHavingReturnParameter, testInvokeProcedure), port 3; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@BeforeEach`/`@AfterEach` inheritance (`EscapeSyntaxCallModeBaseTest extends BaseTest4`) replaced by munit `FunFixture[Connection]` (`modeFixture`): same setup SQL executed, same teardown SQL executed, connection opened/closed per test. The fixture pattern is the idiomatic munit equivalent; no logic dropped.
- `assumeCallableStatementsSupported()` and `assumeMinimumServerVersion(...)` (inherited instance methods from `BaseTest4`) replaced by `TestUtil.assumeCallableStatementsSupported(con)` and `assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v11))`: equivalent skip semantics.
- `assertTrue(cond, msg)` replaced by `assert(cond, msg)` in `testInvokeProcedure`: identical assertion.
- `assertEquals(expected.getState(), ex.getSQLState())` (JUnit argument order: expected, actual) becomes `assertEquals(ex.getSQLState(), expected.getState())` (MUnit argument order: obtained, expected): different parameter ordering to match each framework's convention, same equality check.
- `updateProperties` override replaced by passing `mode.value()` directly to `PGProperty.ESCAPE_SYNTAX_CALL_MODE.set` in the fixture: equivalent property configuration.
- Base-test `setUp` omits `stmt.close()` after DDL; port closes the statement. This is a resource-handling improvement, not a semantic divergence.
