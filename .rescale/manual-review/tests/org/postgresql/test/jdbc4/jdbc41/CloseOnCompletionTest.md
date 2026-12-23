# test/jdbc4/jdbc41/CloseOnCompletionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CloseOnCompletionTests.scala
Verdict: S2
Coverage: original 6 test cases, port 6; missing: none

## Findings
- [S2] `closeOnCompletionExecuteTwice`: `assertEquals(ex.getSQLState(), PSQLState.OBJECT_NOT_IN_STATE.getState())` vs `assertEquals(PSQLState.OBJECT_NOT_IN_STATE.getState(), ex.getSQLState(), "Expecting <<This statement has been closed>>")`: argument order is swapped relative to JUnit 5 convention (expected, actual) versus munit convention (obtained, expected); the failure diagnostic message is also dropped. Test pass/fail conditions are identical (same two values compared for equality). No explanatory comment. Impact: none on correctness; failure messages would differ. Marked: no

## Accepted adaptations
- JUnit 5 `@BeforeEach`/`@AfterEach` → munit `FunFixture` with setup/teardown lambdas: standard JUnit→munit structural adaptation.
- `assertTrue(x)` / `assertFalse(x)` → `assert(x)` / `assert(!x)`: idiomatic munit equivalents.
