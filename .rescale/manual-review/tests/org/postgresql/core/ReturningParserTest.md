# test/java/org/postgresql/core/ReturningParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ReturningParserTests.scala
Verdict: S2
Coverage: original 1 parameterized test method (200 cases), port 200 dynamically-registered test cases; missing: none

## Findings
- [S2] `assertEquals(returningKeywordPresent, expectedReturning, ...)` vs Java `assertEquals(expectedReturning, returningKeywordPresent, ...)`: argument order is swapped. JUnit5 takes `(expected, actual, message)`; munit takes `(obtained, expected, clue)`. The swap follows the munit convention so the equality check is semantically identical (same pass/fail condition), but the error message would label expected/obtained in opposite roles compared to the original. No comment marks this as an intentional framework adaptation. Marked: no.

## Accepted adaptations
- JUnit5 `@ParameterizedTest` + `@MethodSource("data")` replaced by a top-level `for` loop over `data` generating munit `test(...)` cases — standard JUnit→munit structural adaptation.
- Static `data()` returning `Iterable<Object[]>` converted to a private `def data` returning `List[(String, String, String, String)]` — idiomatic Scala tuple in place of untyped object array.
