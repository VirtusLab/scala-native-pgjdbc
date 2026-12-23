# test/util/LruCacheTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`LruCacheTests` class)
Verdict: OK
Coverage: original 6 test cases, port 6; missing: none

## Findings
None.

## Accepted adaptations
- JUnit per-test instance + `@BeforeEach setUp()` converted to a `State` class initialised via `FunFixture[State]`; `use()` and `assertEvict()` take `State` as a parameter. Marked by the class-level Scaladoc comment.
- `Entry` inner class moved to companion object `LruCacheTests` to allow reference from the outer class; identity equality preserved (no `equals`/`hashCode` override), noted with an inline comment.
- `assertEquals(expected, actual, msg)` (JUnit 5) becomes `assertEquals(obtained, expected, clue)` (munit) throughout — arguments swapped to match munit convention, semantics unchanged.
- Varargs forwarding via `java.util.Arrays.asList(expectEvict*)` — idiomatic Scala 3 spread syntax, equivalent to Java `Arrays.asList(expectEvict)`.
