# test/jdbc3/CompositeQueryParseTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CompositeQueryParseTests.scala
Verdict: OK
Coverage: original 25 test cases, port 25; missing: none

## Findings
None.

## Accepted adaptations
- assertEquals argument order swapped throughout: JUnit 5 `assertEquals(expected, actual[, msg])` -> munit `assertEquals(obtained, expected[, hint])`. Semantics identical.
- `assertTrue(cond, msg)` / `assertFalse(cond, msg)` -> `assert(cond, msg)` / `assert(!cond, msg)`. Semantics identical.
- `sb.length() != 0` -> `sb.nonEmpty` in toString helper. Semantics identical.
- Java `for (NativeQuery q : queries)` -> Scala `for query <- queries.asScala do` via `scala.jdk.CollectionConverters`. Correct conversion.
