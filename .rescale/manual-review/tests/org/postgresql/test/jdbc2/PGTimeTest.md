# test/jdbc2/PGTimeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGTimeTests.scala
Verdict: OK
Coverage: original 2 test methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- JUnit4/5 lifecycle (`BaseTest4` setUp/tearDown + `con` field) replaced by munit `FunFixture[Connection]` — standard JVM→munit structural adaptation.
- `assumeTrue(...)` (JUnit 5 `Assumptions`) replaced by munit `assume(...)` — equivalent skip semantics.
- `assertTrue(rs.next())` / `assertNotNull(rs)` replaced by `assert(...)` — munit idiom, same assertion strength.
- `assertEquals(expected, actual)` argument order (JUnit convention) flipped to `assertEquals(obtained, expected)` (munit convention) for numeric row-count checks; comparisons of `Time` objects retain same-ordering. No behavioral difference — both orderings test equality identically; only error-message labels differ.
- Private helpers gained an explicit `con: Connection` parameter to pass the fixture-scoped connection; functionally identical to the original's inherited `con` field.
