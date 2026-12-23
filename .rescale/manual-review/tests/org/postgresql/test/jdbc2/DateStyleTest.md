# test/jdbc2/DateStyleTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DateStyleTests.scala
Verdict: OK
Coverage: original 1 test method × 4 parameterized cases, port 4; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource("data")` → Scala `for (dateStyle, shouldPass) <- data do conn.test(...)` loop; each iteration produces a named munit test, preserving all 4 cases with the same input tuples.
- `con` field (injected by `BaseTest4.setUp`) → `c` parameter supplied by `conn.test { c => ... }`, which provides a fresh connection per case — matching JUnit's per-instance lifecycle for parameterized tests.
- Java `if (PSQLState.CONNECTION_FAILURE...) return; throw;` → Scala `if !PSQLState.CONNECTION_FAILURE... then throw` (negated guard, implicit fall-through); semantically identical.
- `fail()` sourced from JUnit static import → munit's inherited `fail()` on `FunSuite`; same semantics.
