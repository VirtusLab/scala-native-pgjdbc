# test/java/org/postgresql/core/ParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ParserTests.scala
Verdict: OK
Coverage: original 16 test methods, port 16; missing: none

## Findings
None.

## Accepted adaptations
- `@Disabled` on `insertSelectFakeReturning` mapped to `test("insertSelectFakeReturning".ignore)` with an inline comment citing the original `@Disabled` reason (returning-in-select ambiguity); test body is fully preserved.
- `assertTrue`/`assertFalse` → `assert`/`assert(!...)`: semantically equivalent.
- `assertNotNull(qry)` in `parseV14functions` → `assert(qry != null)`: semantically equivalent.
- `assertEquals(expected, actual)` (JUnit 5 order) → `assertEquals(obtained, expected)` (munit order) throughout: symmetric equality check, pass/fail behavior identical; only failure message labels differ.
- `@Test` → `test("...")`: standard JUnit → munit structural change.
- `returningColumns` passed as varargs via `returningColumns*` splice where Java passes `String[]` directly; equivalent when the target method accepts varargs.
