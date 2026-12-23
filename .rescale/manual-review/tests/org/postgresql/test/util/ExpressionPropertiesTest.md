# test/util/ExpressionPropertiesTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UtilTests.scala (`ExpressionPropertiesTests`)
Verdict: OK
Coverage: original 5 test cases, port 5; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `assertEquals(expected, actual, message)` → munit `assertEquals(obtained, expected, clue)` (argument order swap is the standard JUnit→munit idiom; semantics unchanged).
