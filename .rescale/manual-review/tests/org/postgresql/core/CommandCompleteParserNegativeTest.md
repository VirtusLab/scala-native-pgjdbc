# test/java/org/postgresql/core/CommandCompleteParserNegativeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/CommandCompleteParserNegativeTests.scala
Verdict: OK
Coverage: original 1 parameterized test method (3 cases), port 3 individual tests; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedTest` + `@MethodSource("data")` replaced with munit `for input <- data do test(...)` idiom: expected JVM->Native framework adaptation; all 3 input cases are preserved identically.
- `Object[][]` parameter source replaced with `List[String]`: semantically equivalent since each original row held exactly one `String`.
- Java catch block replaced with Scala `catch case e: PSQLException =>`: fully equivalent logic (null-cause re-throw, non-NFE-cause re-throw, accept NFE).
