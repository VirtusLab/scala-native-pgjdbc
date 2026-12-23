# test/jdbc42/SetObject310InfinityTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SetObject310InfinityTests.scala
Verdict: S2
Coverage: original 3 test methods × 2 BinaryMode parameterizations (6 effective cases), port 6 test cases (3 types × 2 BinaryModes via list comprehension); missing: none

## Findings
- [S2] `setUp()` double `super.setUp()` call not replicated: The original Java setUp() (lines 49, 51) calls `super.setUp()` twice — once before the `assumeTrue` guard and again after it — which opens the database connection a second time without closing the first (potential leak). The port's FunFixture setup opens the connection once per test, which is correct. The divergence is not marked with a comment in the port source. Impact: none in practice (the original double-call is itself a bug), but the adaptation is unmarked. Marked: no

## Accepted adaptations
- `@ParameterizedClass @MethodSource("data")` → `testCases` list comprehension (munit has no parameterized-class mechanism; each combination registered individually via `fixture.test`)
- JUnit setup/teardown lifecycle (setUp/tearDown on BaseTest4) → `FunFixture` per test case (standard munit idiom for per-test resource management)
- `assertNotNull(rs)` → `assertNotEquals(rs, null)` (semantically identical; `Statement.executeQuery` never returns null anyway)
- JUnit `assertEquals(expected, actual)` argument order → munit `assertEquals(obtained, expected)` order throughout (correct munit convention)
- `Integer type` nullable parameter → `Option[Int]` with pattern match in `insert()` (idiomatic Scala; logic identical)
