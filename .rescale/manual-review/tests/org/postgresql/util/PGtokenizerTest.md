# test/java/org/postgresql/util/PGtokenizerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGtokenizerTests.scala
Verdict: OK
Coverage: original 5 test methods, port 5 test cases; missing: none

## Findings
None.

## Accepted adaptations
- `assertEquals(actual, expected)` argument order follows munit convention (actual-first) instead of JUnit convention (expected-first); semantics unchanged.
