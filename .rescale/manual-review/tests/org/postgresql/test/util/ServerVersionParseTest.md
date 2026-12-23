# test/util/ServerVersionParseTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`ServerVersionParseTests`)
Verdict: OK
Coverage: original 1 parameterized test method (39 cases), port 39 individual munit tests; missing: none

## Findings
None.

## Accepted adaptations
- JUnit5 `@ParameterizedTest` + `@MethodSource("data")` → munit `for`-loop over `private val data: Seq[...]` expanding into 39 individual `test(...)` blocks; functionally identical.
- `assertEquals(expected, actual, message)` (JUnit5 order) → `assertEquals(obtained, expected, clue)` (munit order): argument order is framework-conventional and does not affect pass/fail outcome.
- `public static Iterable<Object[]> data()` → `private val data: Seq[(String, Int, String | Null)]`: Scala idiomatic; no semantic change.
- Catch block `if (rejectReason != null) { return; } throw e;` → `if rejectReason == null then throw e`: logically equivalent (fall-through replaces explicit return).
