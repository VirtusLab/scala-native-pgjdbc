# test/jdbc2/NotifyTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NotifyTests.scala
Verdict: S2
Coverage: original 10 test cases, port 10; missing: none

## Findings
- [S2] `notifyArgument` line 47: `assume(TestUtil.haveMinimumServerVersion(c, ServerVersion.v9_0))` vs Java `if (!TestUtil.haveMinimumServerVersion(conn, ServerVersion.v9_0)) { return; }`. The semantics are equivalent (skip the test when server version is below 9.0) but no comment explains the adaptation. Strictly S2: unmarked divergence with no observable behavior difference (JUnit early-return = test PASSED; munit assume = test CANCELLED — both mean "not run", but status codes differ in CI reporting). Marked: no

## Accepted adaptations
- `@BeforeEach`/`@AfterEach` lifecycle replaced by the `conn.test` fixture provided by `BaseTest`; connection lifecycle is equivalent.
- `@Timeout(60)` replaced by class-level `override val munitTimeout = Duration(60, "s")`; applies to all tests in the suite identically.
- `for (int i = 0; i < 3000; i++) { ... break; }` in `asyncNotify` converted to `while` loop with `i = 3000 // break` to exit; marked with `// break` comment; semantics identical.
- Anonymous `Runnable` classes in threading tests replaced with Scala lambda syntax; equivalent.
- `try { ...; fail(...) } catch (SQLException e) {}` replaced with `intercept[SQLException] { ... }`; equivalent: test fails if no exception is thrown, passes on SQLException.
- JUnit assertion argument order `assertEquals(expected, actual)` swapped to munit's `assertEquals(obtained, expected)` convention throughout; comparison semantics unchanged, only failure-message labels differ.
- `assertTrue(cond, msg)` replaced with `assert(cond, msg)`; equivalent.
- `Arrays.asList(notifications)` replaced with `Arrays.asList(notifications*)` (varargs splice); produces the same List and `.toString()` output.
