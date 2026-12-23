# test/jdbc42/GetObject310InfinityTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GetObject310InfinityTests.scala
Verdict: S1
Coverage: original 1 test method (parameterized, ~12 effective cases), port 1 parameterized fixture loop (~12 effective cases); missing: none in test cases, but one setup guard missing (see Findings)

## Findings
- [S1] `setUp()` `assumeTrue` guard vs absent in port: The original `setUp()` calls `assumeTrue(!"date".equals(pgType) || TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4), "PostgreSQL 8.3 does not support 'infinity' for 'date'")`. The Scala port has no equivalent server-version guard. On PostgreSQL < 8.4 the `date`+infinity cases would run and fail (or error) instead of being skipped. Impact: test suite produces false failures on old servers where the original was designed to skip gracefully. Marked: no.

## Accepted adaptations
- Reflection (`klass.getField("MIN"/"MAX").get(null)`) replaced by direct constants (`LocalDate.MIN`/`MAX`, etc.); marked with comment citing absence of field reflection in Scala Native. Justified.
- JUnit parameterized class (`@ParameterizedClass`/constructor) replaced by munit `FunFixture` loop; structural JUnit→munit adaptation, semantically equivalent.
- `rs` and `stmt` are explicitly closed via `try/finally` in the port; original relies on GC/server-side close. Improvement, not a regression.
- `BinaryMode.values()` replaced by explicit `List(BinaryMode.Regular, BinaryMode.Force)`; acceptable if the Scala enum has exactly those two values (matches pgjdbc's `BinaryMode` enum).
- `assertEquals(expectedValue, res)` (JUnit: expected first) rewritten as `assertEquals(res, tc.expectedValue, clue)` (munit: obtained first); correct for munit's signature, semantically identical assertion.
