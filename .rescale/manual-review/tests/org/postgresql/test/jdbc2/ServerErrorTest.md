# test/jdbc2/ServerErrorTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ServerErrorTests.scala
Verdict: OK
Coverage: original 7 test cases, port 7; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `setUp`/`tearDown` converted to MUnit `FunFixture` with setup/teardown lambdas — standard JUnit→MUnit structural change; per-test isolation is preserved.
- `assertNull(x)` replaced by `assertEquals(x, null)` throughout — semantically equivalent for nullable Java-style return values.
- `assertEquals(expected, actual)` (JUnit 5 order) reordered to `assertEquals(obtained, expected)` (MUnit order) — consistent across all assertions; test semantics unchanged.
- `assumeMinimumServerVersion` converted to MUnit `assume(TestUtil.haveMinimumServerVersion(...))` — equivalent guard.
