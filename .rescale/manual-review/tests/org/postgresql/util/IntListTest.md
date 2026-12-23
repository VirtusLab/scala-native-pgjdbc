# util/IntListTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/IntListTests.scala
Verdict: OK
Coverage: original 5 test cases, port 5; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@Test` methods → munit `test(...)` blocks (framework migration).
- `assertThrows(X.class, lambda)` → `intercept[X] { ... }` (munit equivalent).
- `assertSame(a, b)` → `assert(a eq b)` (Scala reference-equality operator; identical semantics).
- `assertArrayEquals(a, b)` → `assert(java.util.Arrays.equals(a, b))` (content comparison; identical semantics).
- `assertEquals(expected, actual)` JUnit argument order → `assertEquals(actual, expected)` munit order; pass/fail behavior is unchanged.
