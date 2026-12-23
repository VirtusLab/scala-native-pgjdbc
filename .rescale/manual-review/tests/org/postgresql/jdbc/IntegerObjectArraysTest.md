# org/postgresql/jdbc/IntegerObjectArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/IntegerObjectArraysTests.scala
Verdict: OK
Coverage: original 0 test cases (all inherited from AbstractArraysTest), port 0; missing: none

## Findings
None.

## Accepted adaptations
- Static field `ints` moved to companion object `IntegerObjectArraysTests` — idiomatic Scala equivalent of a Java `static final` field, no behavior change.
