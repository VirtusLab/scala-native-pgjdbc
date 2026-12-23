# util/internal/IntSetTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/IntSetTests.scala
Verdict: OK
Coverage: original 8 test methods (5 parameterized x 6 values + 3 regular), port 8 corresponding groups; missing: none

## Findings

None.

## Accepted adaptations

- Each test creates its own `val intSet = new IntSet()` locally instead of using a shared field, because munit does not create a fresh class instance per test unlike JUnit 5. This is marked with a Scaladoc comment on the class explaining the rationale.
- Parameterized tests (`@ParameterizedTest` / `@ValueSource`) replaced with `for oid <- values do test(...)` — semantically identical, covering the same 6 values.
- `assertFalse`/`assertTrue` replaced with `assert(!...)` / `assert(...)` — same semantics.
- `toMutableSet_contains_all_values` has no assertion on `toMutableSet()` in the original either (the original also stops after `intSet.addAll(values)`); the port faithfully reproduces this pre-existing incomplete test.
