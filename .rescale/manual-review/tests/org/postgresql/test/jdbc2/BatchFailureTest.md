# test/jdbc2/BatchFailureTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/BatchFailureTests.scala
Verdict: S2
Coverage: original 1 test method (`run()`), port same parameter combinations via per-params FunFixture tests; missing: none

## Findings
- [S2] `assertEquals(expectedRows - 1, finalCount - 1, ...)` and keys assertions (Scala lines 192–206) vs Java `assertEquals(expectedRows - 1, finalCount - 1, ...)`: munit's `assertEquals` has signature `(obtained, expected, clue)` while JUnit 5's has `(expected, actual, message)`. The argument order is semantically reversed — the Scala code passes `expectedRows - 1` as the "obtained" (actual) value and `finalCount - 1` as "expected", which is the inverse of the original test's intent. The equality check is symmetric so pass/fail logic is unaffected, but failure messages will describe obtained and expected in swapped roles. Same inversion applies to `assertEquals(keys.size, uniqueKeys.size, ...)` and `assertEquals(keys.size, finalCount - 1, ...)`. Impact: confusing failure messages when tests fail; test correctness is preserved. Marked: no

## Accepted adaptations
- `@ParameterizedClass`/`@MethodSource` replaced by a `for`-comprehension over `allParams` with one FunFixture per combination: same parameter space, appropriate munit idiom
- Scala sealed enum exhaustiveness replaces Java `default: throw new IllegalArgumentException(...)` in `injectFailure`; compile-time exhaustiveness provides equivalent safety
- `BinaryMode.Regular`/`Force` replaces Java's `DEFAULT`/`FORCE` naming; consistent with Scala enum case naming conventions
- `AutoCommit` enum redefined locally in the Scala file; in Java it was inherited from `BaseTest4`
- `getBatchUpdCount` closes `rs` and `ps` explicitly (Scala lines 104–105); Java original leaves them unclosed — a resource safety improvement
- Connection setup/teardown moved into FunFixture (`setup`/`teardown`) from `BaseTest4.setUp()`/`tearDown()` — expected structural adaptation for munit
