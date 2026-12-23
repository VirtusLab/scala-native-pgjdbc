# test/jdbc2/OuterJoinSyntaxTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OuterJoinSyntaxTests.scala
Verdict: OK
Coverage: original 6 test methods, port 6; missing: none

## Findings
None.

## Accepted adaptations
- JUnit `@Test` instance methods accessing inherited `con` field replaced by `conn.test("name") { con => ... }` registration pattern with explicit `Connection` parameter — standard JUnit→native test framework adaptation.
- Helper `testOuterJoinSyntax` gains an explicit `Connection` parameter to match the registration-callback style; callers pass `con` from the lambda. Semantically equivalent.
- All SQL strings, expected result lists, `assertEquals` arguments, and resource-cleanup sequences (`closeQuietly`) are reproduced verbatim.
